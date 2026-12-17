package com.duospace.filemanager.data.storage

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.repository.DocumentStorage
import com.duospace.filemanager.util.DocumentPaths
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** [DocumentStorage] backed by the Storage Access Framework (DocumentsContract). */
class SafDocumentStorage(private val context: Context) : DocumentStorage {

    private val resolver: ContentResolver get() = context.contentResolver

    /** Root document of a granted tree, or null if it is gone. */
    fun rootOf(treeUri: String): FileItem? {
        val tree = Uri.parse(treeUri)
        val docId = DocumentsContract.getTreeDocumentId(tree)
        return query(tree, docId)
    }

    override fun listChildren(directory: FileItem): List<FileItem> {
        val tree = Uri.parse(directory.treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, directory.documentId)
        val cursor = resolver.query(childrenUri, PROJECTION, null, null, null)
            ?: throw FileNotFoundException("Folder \"${directory.name}\" tidak tersedia")
        return cursor.use { c ->
            val result = ArrayList<FileItem>(c.count.coerceAtLeast(0))
            while (c.moveToNext()) result += fromCursor(tree, c)
            result
        }
    }

    override fun refresh(item: FileItem): FileItem? =
        try {
            query(Uri.parse(item.treeUri), item.documentId)
        } catch (e: FileNotFoundException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }

    override fun createDirectory(parent: FileItem, name: String): FileItem =
        create(parent, Document.MIME_TYPE_DIR, name)

    // Files are always created as application/octet-stream: providers then keep the exact
    // display name instead of appending an extension derived from a MIME type.
    override fun createFile(parent: FileItem, name: String): FileItem =
        create(parent, MIME_BINARY, name)

    private fun create(parent: FileItem, mime: String, name: String): FileItem {
        val uri = DocumentsContract.createDocument(resolver, Uri.parse(parent.uri), mime, name)
            ?: throw IOException("Tidak dapat membuat \"$name\" di \"${parent.name}\"")
        val tree = Uri.parse(parent.treeUri)
        return query(tree, DocumentsContract.getDocumentId(uri))
            ?: throw IOException("\"$name\" dibuat tetapi tidak dapat dibaca kembali")
    }

    override fun openInput(file: FileItem): InputStream =
        resolver.openInputStream(Uri.parse(file.uri))
            ?: throw FileNotFoundException("Tidak dapat membaca \"${file.name}\"")

    override fun openOutput(file: FileItem, truncate: Boolean): OutputStream {
        val uri = Uri.parse(file.uri)
        val stream = if (truncate) {
            try {
                resolver.openOutputStream(uri, "wt")
            } catch (e: IllegalArgumentException) {
                resolver.openOutputStream(uri, "w") // provider without "t" support
            }
        } else {
            resolver.openOutputStream(uri, "w")
        }
        return stream ?: throw FileNotFoundException("Tidak dapat menulis \"${file.name}\"")
    }

    override fun delete(item: FileItem) {
        if (!DocumentsContract.deleteDocument(resolver, Uri.parse(item.uri))) {
            throw IOException("Tidak dapat menghapus \"${item.name}\"")
        }
    }

    override fun rename(item: FileItem, newName: String): FileItem {
        val tree = Uri.parse(item.treeUri)
        val renamed = DocumentsContract.renameDocument(resolver, Uri.parse(item.uri), newName)
        val docId = renamed?.let { DocumentsContract.getDocumentId(it) } ?: item.documentId
        return query(tree, docId) ?: throw IOException("\"$newName\" tidak ditemukan setelah rename")
    }

    override fun nativeMove(item: FileItem, sourceParent: FileItem, targetParent: FileItem): FileItem? {
        if (!item.canMove || item.authority != targetParent.authority) return null
        val moved = DocumentsContract.moveDocument(
            resolver,
            Uri.parse(item.uri),
            Uri.parse(sourceParent.uri),
            Uri.parse(targetParent.uri),
        ) ?: return null
        // The returned URI is built on the source tree; re-address it inside the target tree.
        val targetTree = Uri.parse(targetParent.treeUri)
        val newId = DocumentsContract.getDocumentId(moved)
        // The move already happened; never report failure here or the caller would try to
        // copy a source that no longer exists.
        return runCatching { query(targetTree, newId) }.getOrNull() ?: item.copy(
            uri = DocumentsContract.buildDocumentUriUsingTree(targetTree, newId).toString(),
            treeUri = targetTree.toString(),
            documentId = newId,
        )
    }

    override fun isSameOrDescendant(ancestor: FileItem, candidate: FileItem): Boolean {
        if (ancestor.authority != candidate.authority) return false
        return DocumentPaths.isSameOrDescendant(ancestor.documentId, candidate.documentId)
    }

    override fun isSameVolume(a: FileItem, b: FileItem): Boolean {
        if (a.authority != b.authority) return false
        if (a.authority != DocumentPaths.EXTERNAL_STORAGE_AUTHORITY) return true
        return DocumentPaths.volumeOf(a.documentId) == DocumentPaths.volumeOf(b.documentId)
    }

    override fun availableBytes(directory: FileItem): Long? {
        if (directory.authority != DocumentPaths.EXTERNAL_STORAGE_AUTHORITY) return null
        val volumeId = DocumentPaths.volumeOf(directory.documentId) ?: return null
        return try {
            val sm = context.getSystemService(StorageManager::class.java)
            val volume = if (volumeId == "primary") {
                sm.primaryStorageVolume
            } else {
                sm.storageVolumes.firstOrNull { it.uuid.equals(volumeId, ignoreCase = true) }
            }
            val dir = volume?.directory ?: return null
            StatFs(dir.path).availableBytes
        } catch (e: Exception) {
            null
        }
    }

    private fun query(tree: Uri, documentId: String): FileItem? {
        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, documentId)
        return resolver.query(uri, PROJECTION, null, null, null)?.use { c ->
            if (c.moveToFirst()) fromCursor(tree, c) else null
        }
    }

    private fun fromCursor(tree: Uri, c: Cursor): FileItem {
        val docId = c.getString(0)
        val mime = c.getString(2) ?: MIME_BINARY
        val flags = if (c.isNull(5)) 0 else c.getInt(5)
        val isDir = mime == Document.MIME_TYPE_DIR
        return FileItem(
            uri = DocumentsContract.buildDocumentUriUsingTree(tree, docId).toString(),
            treeUri = tree.toString(),
            documentId = docId,
            name = c.getString(1) ?: docId.substringAfterLast('/'),
            isDirectory = isDir,
            size = if (isDir || c.isNull(3)) -1L else c.getLong(3),
            lastModified = if (c.isNull(4)) 0L else c.getLong(4),
            mimeType = mime,
            canWrite = if (isDir) flags and Document.FLAG_DIR_SUPPORTS_CREATE != 0 else flags and Document.FLAG_SUPPORTS_WRITE != 0,
            canDelete = flags and Document.FLAG_SUPPORTS_DELETE != 0,
            canRename = flags and Document.FLAG_SUPPORTS_RENAME != 0,
            canMove = flags and Document.FLAG_SUPPORTS_MOVE != 0,
        )
    }

    companion object {
        private const val MIME_BINARY = "application/octet-stream"
        private val PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,
        )
    }
}
