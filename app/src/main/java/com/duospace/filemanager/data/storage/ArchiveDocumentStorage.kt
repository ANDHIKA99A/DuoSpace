package com.duospace.filemanager.data.storage

import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.repository.DocumentStorage
import com.duospace.filemanager.util.ArchivePaths
import com.duospace.filemanager.util.ShellPaths
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.SeekableByteChannel
import java.security.MessageDigest

/** Failure inside an archive, with a message that can be shown to the user as is. */
class ArchiveException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** A random-access view of an archive file, and how to release it. */
class SeekableSource(val channel: SeekableByteChannel, private val release: () -> Unit) : Closeable {
    override fun close() {
        runCatching { channel.close() }
        runCatching { release() }
    }
}

/**
 * Read-only backend for the contents of ZIP archives, so a panel can open a .zip like a folder
 * and its files can be copied out with the normal Salin/Tempel flow.
 *
 * Entries are read in place when the archive's provider gives a seekable file ([openSeekable]);
 * otherwise (Shizuku files, a zip inside a zip, streaming providers) the archive is copied into
 * [cacheDir] once and read from there. Nothing is ever written into an archive.
 */
class ArchiveDocumentStorage(
    private val cacheDir: File,
    private val openSeekable: (archive: FileItem) -> SeekableSource?,
    private val source: () -> DocumentStorage,
) : DocumentStorage {

    private class Node(
        val path: String,
        val name: String,
        val isDirectory: Boolean,
        val size: Long,
        val time: Long,
        val entry: ZipArchiveEntry?,
    )

    private class Opened(
        val zip: ZipFile,
        val source: SeekableSource?,
        val cacheFile: File?,
        val nodes: Map<String, Node>,
        val children: Map<String, List<Node>>,
    ) {
        var readers = 0
        var retired = false

        fun close() {
            runCatching { zip.close() }
            source?.close()
            cacheFile?.delete()
        }
    }

    /** Archive files the panels opened, by URI, so they can be read back with the right backend. */
    private val archives = HashMap<String, FileItem>()
    private val opened = object : LinkedHashMap<String, Opened>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Opened>): Boolean {
            if (size <= MAX_OPEN) return false
            retire(eldest.value)
            return true
        }
    }

    init {
        // Copies left by a previous run that ended without closing them.
        cacheDir.listFiles()?.forEach { it.delete() }
    }

    /**
     * Top level of [archive] as a folder item. Re-reads the archive, so a zip that changed since
     * it was last opened is not shown from a stale index.
     */
    fun rootFor(archive: FileItem): FileItem {
        synchronized(this) {
            archives[archive.uri] = archive
            opened.remove(archive.uri)?.let { retire(it) }
        }
        val uri = ArchivePaths.rootUri(archive.uri)
        return FileItem(
            uri = uri,
            treeUri = uri,
            documentId = uri,
            name = archive.name,
            isDirectory = true,
            size = -1,
            lastModified = archive.lastModified,
            mimeType = DIRECTORY_MIME,
            canWrite = false,
            canDelete = false,
            canRename = false,
            canMove = false,
        )
    }

    override fun listChildren(directory: FileItem): List<FileItem> {
        val archiveUri = ArchivePaths.archiveOf(directory.uri)
        val archive = open(archiveUri)
        val path = ArchivePaths.entryOf(directory.uri)
        if (path.isNotEmpty() && archive.nodes[path]?.isDirectory != true) {
            throw FileNotFoundException("Folder \"${directory.name}\" tidak ada di dalam arsip.")
        }
        return archive.children[path].orEmpty().map { itemOf(archiveUri, it) }
    }

    override fun refresh(item: FileItem): FileItem? {
        val archiveUri = ArchivePaths.archiveOf(item.uri)
        val path = ArchivePaths.entryOf(item.uri)
        if (path.isEmpty()) return item
        val node = runCatching { open(archiveUri) }.getOrNull()?.nodes?.get(path) ?: return null
        return itemOf(archiveUri, node)
    }

    override fun openInput(file: FileItem): InputStream {
        val archiveUri = ArchivePaths.archiveOf(file.uri)
        val archive = open(archiveUri)
        val entry = archive.nodes[ArchivePaths.entryOf(file.uri)]?.entry
            ?: throw FileNotFoundException("\"${file.name}\" tidak ada di dalam arsip.")
        if (!archive.zip.canReadEntryData(entry)) {
            throw ArchiveException(
                "\"${file.name}\" tidak bisa dibaca: arsipnya memakai kata sandi atau cara kompresi " +
                    "yang belum didukung. Buka arsip ini dengan aplikasi lain, misalnya ZArchiver.",
            )
        }
        val stream = synchronized(this) {
            archive.readers++
            try {
                archive.zip.getInputStream(entry)
            } catch (e: Exception) {
                archive.readers--
                throw e
            }
        }
        return object : FilterInputStream(stream) {
            private var closed = false
            override fun close() {
                if (closed) return
                closed = true
                try {
                    super.close()
                } finally {
                    synchronized(this@ArchiveDocumentStorage) {
                        archive.readers--
                        if (archive.retired && archive.readers == 0) archive.close()
                    }
                }
            }
        }
    }

    override fun openOutput(file: FileItem, truncate: Boolean): OutputStream = throw readOnly()
    override fun createDirectory(parent: FileItem, name: String): FileItem = throw readOnly()
    override fun createFile(parent: FileItem, name: String): FileItem = throw readOnly()
    override fun delete(item: FileItem) = throw readOnly()
    override fun rename(item: FileItem, newName: String): FileItem = throw readOnly()
    override fun nativeMove(item: FileItem, sourceParent: FileItem, targetParent: FileItem): FileItem? = null

    override fun isSameOrDescendant(ancestor: FileItem, candidate: FileItem): Boolean {
        if (ArchivePaths.archiveOf(ancestor.uri) != ArchivePaths.archiveOf(candidate.uri)) return false
        val a = ArchivePaths.entryOf(ancestor.uri)
        val c = ArchivePaths.entryOf(candidate.uri)
        return a.isEmpty() || c == a || c.startsWith("$a/")
    }

    override fun isSameVolume(a: FileItem, b: FileItem): Boolean = false

    override fun availableBytes(directory: FileItem): Long? = null

    private fun readOnly() = ArchiveException("Isi arsip ZIP hanya bisa dibaca. Salin dulu isinya ke folder biasa.")

    private fun itemOf(archiveUri: String, node: Node): FileItem {
        val uri = ArchivePaths.entryUri(archiveUri, node.path)
        return FileItem(
            uri = uri,
            treeUri = ArchivePaths.rootUri(archiveUri),
            documentId = uri,
            name = node.name,
            isDirectory = node.isDirectory,
            size = if (node.isDirectory) -1 else node.size,
            lastModified = node.time,
            mimeType = if (node.isDirectory) DIRECTORY_MIME else "application/octet-stream",
            canWrite = false,
            canDelete = false,
            canRename = false,
            canMove = false,
        )
    }

    private fun open(archiveUri: String): Opened {
        synchronized(this) { opened[archiveUri]?.let { return it } }
        val archive = synchronized(this) { archives[archiveUri] } ?: placeholderFor(archiveUri)
        val fresh = load(archive)
        synchronized(this) {
            // Another thread may have opened it meanwhile; keep one.
            opened[archiveUri]?.let { fresh.close(); return it }
            opened[archiveUri] = fresh
            return fresh
        }
    }

    private fun load(archive: FileItem): Opened {
        val seekable = runCatching { openSeekable(archive) }.getOrNull()
        val cacheFile = if (seekable == null) copyToCache(archive) else null
        var zip: ZipFile? = null
        try {
            zip = if (seekable != null) {
                ZipFile.builder().setSeekableByteChannel(seekable.channel).get()
            } else {
                ZipFile.builder().setFile(cacheFile).get()
            }
            val (nodes, children) = index(zip)
            return Opened(zip, seekable, cacheFile, nodes, children)
        } catch (e: Exception) {
            runCatching { zip?.close() }
            seekable?.close()
            cacheFile?.delete()
            throw ArchiveException("\"${archive.name}\" tidak bisa dibuka sebagai ZIP: file rusak atau bukan arsip ZIP.", e)
        }
    }

    private fun copyToCache(archive: FileItem): File {
        cacheDir.mkdirs()
        val file = File(cacheDir, sha1(archive.uri) + ".zip")
        try {
            source().openInput(archive).use { input ->
                file.outputStream().use { input.copyTo(it, COPY_BUFFER) }
            }
        } catch (e: IOException) {
            file.delete()
            throw ArchiveException("\"${archive.name}\" tidak bisa disiapkan untuk dibuka: ${e.message ?: "gagal membaca"}", e)
        }
        return file
    }

    private fun index(zip: ZipFile): Pair<Map<String, Node>, Map<String, List<Node>>> {
        val nodes = LinkedHashMap<String, Node>()

        fun ensureFolder(path: String, time: Long) {
            if (nodes[path]?.isDirectory == true) return
            nodes[path] = Node(path, path.substringAfterLast('/'), true, -1, time, null)
        }

        for (entry in zip.entries) {
            val path = ArchivePaths.normalize(entry.name) ?: continue
            val time = entry.time.coerceAtLeast(0)
            val segments = path.split('/')
            for (i in 1 until segments.size) ensureFolder(segments.take(i).joinToString("/"), 0)
            if (entry.isDirectory) {
                ensureFolder(path, time)
            } else if (path !in nodes) {
                nodes[path] = Node(path, segments.last(), false, entry.size, time, entry)
            }
        }
        val children = nodes.values.groupBy { it.path.substringBeforeLast('/', "") }
        return nodes to children
    }

    private fun retire(archive: Opened) {
        archive.retired = true
        if (archive.readers == 0) archive.close()
    }

    /** Archive item when the panel that opened it is gone (e.g. after process restart). */
    private fun placeholderFor(archiveUri: String): FileItem {
        val name = archiveUri.substringAfterLast('/').substringAfterLast("%2F").substringAfterLast(':')
        return FileItem(
            uri = archiveUri,
            treeUri = archiveUri,
            documentId = if (ShellPaths.isShell(archiveUri)) ShellPaths.pathOf(archiveUri) else archiveUri,
            name = name,
            isDirectory = false,
            size = -1,
            lastModified = 0,
            mimeType = "application/zip",
            canWrite = false,
            canDelete = false,
            canRename = false,
            canMove = false,
        )
    }

    private fun sha1(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val MAX_OPEN = 3
        const val COPY_BUFFER = 256 * 1024
        const val DIRECTORY_MIME = "vnd.android.document/directory"
    }
}
