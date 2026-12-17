package com.duospace.filemanager.data.storage

import android.os.Environment
import com.duospace.filemanager.data.shizuku.ShellFs
import com.duospace.filemanager.data.shizuku.ShizukuManager
import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.repository.DocumentStorage
import com.duospace.filemanager.operations.BackendUnavailableException
import com.duospace.filemanager.util.DocumentPaths
import com.duospace.filemanager.util.ShellEntryCodec
import com.duospace.filemanager.util.ShellPaths
import java.io.InputStream
import java.io.OutputStream

/**
 * [DocumentStorage] for Android/data, Android/obb and other folders the picker refuses, reached as
 * the shell user through Shizuku ([ShellFs]). Items use "shizuku://shell/<absolute path>" URIs and the absolute path
 * as document ID.
 */
class ShizukuDocumentStorage(private val manager: ShizukuManager) : DocumentStorage {

    data class ShellRoot(val path: String, val name: String)

    val roots: List<ShellRoot> by lazy {
        val base = Environment.getExternalStorageDirectory().absolutePath
        listOf(
            // Folders the system folder picker refuses on Android 11+ (storage root, Download itself,
            // Android/data, Android/obb) can be opened directly through the shell.
            ShellRoot(base, "Penyimpanan internal"),
            ShellRoot("$base/Download", "Download"),
            ShellRoot("$base/Android/data", "Android/data"),
            ShellRoot("$base/Android/obb", "Android/obb"),
        )
    }

    fun rootOf(treeUri: String): FileItem? {
        val path = ShellPaths.pathOf(treeUri)
        val entry = call { it.stat(path) } ?: return null
        val name = roots.firstOrNull { it.path == path }?.name
        return toItem(ShellEntryCodec.decode(entry), treeUri).let { if (name != null) it.copy(name = name) else it }
    }

    override fun listChildren(directory: FileItem): List<FileItem> =
        call { it.list(directory.documentId) }.map { toItem(ShellEntryCodec.decode(it), directory.treeUri) }

    override fun refresh(item: FileItem): FileItem? =
        call { it.stat(item.documentId) }?.let { toItem(ShellEntryCodec.decode(it), item.treeUri) }

    override fun createDirectory(parent: FileItem, name: String): FileItem =
        toItem(ShellEntryCodec.decode(call { it.create(parent.documentId, name, true) }), parent.treeUri)

    override fun createFile(parent: FileItem, name: String): FileItem =
        toItem(ShellEntryCodec.decode(call { it.create(parent.documentId, name, false) }), parent.treeUri)

    override fun openInput(file: FileItem): InputStream =
        call { it.openRead(file.documentId) }

    override fun openOutput(file: FileItem, truncate: Boolean): OutputStream =
        call { it.openWrite(file.documentId, truncate) }

    override fun delete(item: FileItem) = call { it.delete(item.documentId) }

    override fun rename(item: FileItem, newName: String): FileItem =
        toItem(ShellEntryCodec.decode(call { it.rename(item.documentId, newName) }), item.treeUri)

    // The temp file was just written and checked, so its size and date describe the result.
    override fun replaceWith(temp: FileItem, target: FileItem): FileItem {
        call { it.replace(temp.documentId, target.documentId) }
        val entry = ShellEntryCodec.encode(target.documentId, isDirectory = false, size = temp.size, lastModified = temp.lastModified)
        return toItem(ShellEntryCodec.decode(entry), target.treeUri)
    }

    override fun nativeMove(item: FileItem, sourceParent: FileItem, targetParent: FileItem): FileItem? =
        call { it.move(item.documentId, targetParent.documentId) }
            ?.let { toItem(ShellEntryCodec.decode(it), targetParent.treeUri) }

    override fun isSameOrDescendant(ancestor: FileItem, candidate: FileItem): Boolean =
        DocumentPaths.isSameOrDescendant(ancestor.documentId, candidate.documentId)

    override fun isSameVolume(a: FileItem, b: FileItem): Boolean = true

    override fun availableBytes(directory: FileItem): Long? =
        runCatching { call { it.freeSpace(directory.documentId) } }.getOrNull()?.takeIf { it > 0 }

    private fun <T> call(block: (ShellFs) -> T): T {
        val fs = manager.requireFs()
        try {
            return block(fs)
        } catch (e: BackendUnavailableException) {
            manager.onServiceLost()
            throw e
        } catch (e: SecurityException) {
            manager.onServiceLost()
            throw BackendUnavailableException("Izin Shizuku untuk DuoSpace dicabut. Buka folder lagi untuk memberi izin.")
        }
    }

    private fun toItem(entry: ShellEntryCodec.Entry, treeUri: String) = FileItem(
        uri = ShellPaths.uriOf(entry.path),
        treeUri = treeUri,
        documentId = entry.path,
        name = entry.name,
        isDirectory = entry.isDirectory,
        size = if (entry.isDirectory) -1 else entry.size,
        lastModified = entry.lastModified,
        mimeType = if (entry.isDirectory) DIR_MIME else "",
        canWrite = true,
        canDelete = true,
        canRename = true,
        canMove = true,
    )

    private companion object {
        const val DIR_MIME = "vnd.android.document/directory"
    }
}
