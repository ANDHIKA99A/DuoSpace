package com.duospace.filemanager.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.duospace.filemanager.data.storage.ArchiveDocumentStorage
import com.duospace.filemanager.data.storage.SafDocumentStorage
import com.duospace.filemanager.data.storage.ShizukuDocumentStorage
import com.duospace.filemanager.domain.repository.DocumentStorage
import com.duospace.filemanager.util.ShellPaths
import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.model.SortOption
import com.duospace.filemanager.domain.model.StorageRoot
import com.duospace.filemanager.domain.usecase.ListDirectoryUseCase
import com.duospace.filemanager.domain.usecase.SearchFilesUseCase
import com.duospace.filemanager.domain.usecase.SearchProgress
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import com.duospace.filemanager.util.DocumentPaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Folder roots (persisted SAF grants) and browsing for the panels. */
class FileBrowserRepository(
    private val context: Context,
    private val safStorage: SafDocumentStorage,
    private val storage: DocumentStorage,
    private val shellStorage: ShizukuDocumentStorage,
    private val archiveStorage: ArchiveDocumentStorage,
) {
    private val listDirectory = ListDirectoryUseCase(storage)
    private val searchFiles = SearchFilesUseCase(storage)

    /** Folders the user granted access to, newest first. */
    suspend fun grantedRoots(): List<StorageRoot> = withContext(Dispatchers.IO) {
        context.contentResolver.persistedUriPermissions
            .filter { isTreeUri(it.uri) }
            .sortedByDescending { it.persistedTime }
            .map { perm ->
                val treeUri = perm.uri.toString()
                val docId = runCatching { DocumentsContract.getTreeDocumentId(perm.uri) }.getOrDefault(treeUri)
                val root = runCatching { safStorage.rootOf(treeUri) }.getOrNull()
                StorageRoot(
                    treeUri = treeUri,
                    name = root?.name ?: DocumentPaths.lastSegment(docId),
                    description = DocumentPaths.describe(docId),
                    canRead = perm.isReadPermission,
                    canWrite = perm.isWritePermission && (root?.canWrite ?: true),
                    isAvailable = root != null,
                )
            }
    }

    fun hasPermission(treeUri: String): Boolean = ShellPaths.isShell(treeUri) ||
        context.contentResolver.persistedUriPermissions.any { it.uri.toString() == treeUri && it.isReadPermission }

    /**
     * Persists access to a folder picked with ACTION_OPEN_DOCUMENT_TREE. Asks for read+write
     * and falls back to read-only if the provider grants only that.
     */
    fun takePermission(uri: Uri) {
        val resolver = context.contentResolver
        try {
            resolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (e: SecurityException) {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun releasePermission(treeUri: String) {
        val uri = Uri.parse(treeUri)
        val perm = context.contentResolver.persistedUriPermissions.firstOrNull { it.uri == uri } ?: return
        var flags = 0
        if (perm.isReadPermission) flags = flags or Intent.FLAG_GRANT_READ_URI_PERMISSION
        if (perm.isWritePermission) flags = flags or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { context.contentResolver.releasePersistableUriPermission(uri, flags) }
    }

    suspend fun rootItem(treeUri: String): FileItem? = withContext(Dispatchers.IO) {
        if (ShellPaths.isShell(treeUri)) shellStorage.rootOf(treeUri) else safStorage.rootOf(treeUri)
    }

    /** Android/data and Android/obb, opened through Shizuku. */
    fun shellRoots(): List<StorageRoot> = shellStorage.roots.map {
        StorageRoot(
            treeUri = ShellPaths.uriOf(it.path),
            name = it.name,
            description = (if (it.name == "Penyimpanan internal") it.name else "Penyimpanan internal / ${it.name.replace("/", " / ")}") + " • via Shizuku",
            canRead = true,
            canWrite = true,
            isAvailable = true,
        )
    }

    /** A .zip as a read-only folder; its top level is added to the panel path like a subfolder. */
    fun archiveRoot(archive: FileItem): FileItem = archiveStorage.rootFor(archive)

    suspend fun refresh(item: FileItem): FileItem? = withContext(Dispatchers.IO) { storage.refresh(item) }

    suspend fun list(
        directory: FileItem,
        sort: SortOption,
        showHidden: Boolean,
        foldersFirst: Boolean,
    ): List<FileItem> = withContext(Dispatchers.IO) {
        listDirectory(directory, sort, showHidden, foldersFirst)
    }

    /** Name search below [root], including subfolders; works for SAF and Shizuku folders alike. */
    fun search(root: FileItem, query: String, showHidden: Boolean): Flow<SearchProgress> =
        searchFiles(root, query, showHidden).flowOn(Dispatchers.IO)

    suspend fun createFolder(parent: FileItem, name: String): FileItem = withContext(Dispatchers.IO) {
        storage.createDirectory(parent, name)
    }

    /** Deletes each item (folders with their contents). Returns the ones that failed and why. */
    suspend fun delete(items: List<FileItem>): List<Pair<FileItem, Exception>> = withContext(Dispatchers.IO) {
        items.mapNotNull { item ->
            try {
                storage.delete(item)
                null
            } catch (e: Exception) {
                item to e
            }
        }
    }

    private fun isTreeUri(uri: Uri): Boolean = runCatching {
        DocumentsContract.isTreeUri(uri)
    }.getOrDefault(false)
}
