package com.duospace.filemanager.data.open

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.repository.DocumentStorage
import com.duospace.filemanager.util.FileCategory
import com.duospace.filemanager.util.FileTypes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** What another app needs to open a file: a URI it may read, its type, and whether it may save back. */
data class OpenTarget(val uri: Uri, val mimeType: String, val writable: Boolean, val name: String)

/**
 * Prepares a file for "Buka dengan". SAF documents are handed over directly (an editor can save
 * back). Files reached through Shizuku or inside a ZIP have no URI other apps can read, so a copy
 * is placed in the cache and shared read-only through a FileProvider.
 */
class FileOpener(private val context: Context, private val storage: DocumentStorage) {
    private val dir = File(context.cacheDir, "open")

    suspend fun prepare(item: FileItem): OpenTarget = withContext(Dispatchers.IO) {
        val mime = mimeTypeOf(item)
        if (item.uri.startsWith("content://")) {
            return@withContext OpenTarget(Uri.parse(item.uri), mime, item.canWrite, item.name)
        }
        // One file at a time: the previous copy is no longer needed.
        dir.deleteRecursively()
        val folder = File(dir, System.currentTimeMillis().toString()).apply { mkdirs() }
        val copy = File(folder, safeName(item.name))
        val free = context.cacheDir.usableSpace
        if (item.size > 0 && item.size > free - RESERVE_BYTES) {
            throw IOException("Ruang penyimpanan tidak cukup untuk menyiapkan \"${item.name}\".")
        }
        try {
            storage.openInput(item).use { input -> copy.outputStream().use { input.copyTo(it, BUFFER) } }
        } catch (e: Exception) {
            folder.deleteRecursively()
            throw e
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", copy)
        OpenTarget(uri, mime, writable = false, name = item.name)
    }

    private fun safeName(name: String): String =
        name.replace(Regex("[/\\\\:*?\"<>|\\u0000]"), "_").ifBlank { "file" }

    private companion object {
        const val BUFFER = 256 * 1024
        const val RESERVE_BYTES = 64L * 1024 * 1024

        fun mimeTypeOf(item: FileItem): String {
            val category = FileTypes.categorize(item)
            // Config and script files: any text editor should be offered, whatever the extension.
            if (category == FileCategory.TEXT || category == FileCategory.CODE) return "text/plain"
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(item.extension)?.let { return it }
            return item.mimeType.takeIf { it.isNotBlank() && it != "application/octet-stream" } ?: "*/*"
        }
    }
}
