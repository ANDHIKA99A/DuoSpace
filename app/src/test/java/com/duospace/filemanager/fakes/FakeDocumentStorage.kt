package com.duospace.filemanager.fakes

import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.repository.DocumentStorage
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * In-memory document tree that behaves like the external storage provider where it matters:
 * creating an existing name auto-renames to "name (1)", writes can hit ENOSPC, and rename /
 * move support can be switched off.
 */
class FakeDocumentStorage(
    private val authority: String = "test.provider",
    private val uriScheme: String = "content",
) : DocumentStorage {

    inner class Node(
        val id: String,
        var name: String,
        val isDir: Boolean,
        var parent: Node?,
    ) {
        val children = mutableListOf<Node>()
        var data: ByteArray = ByteArray(0)
        var modified: Long = 1_700_000_000_000L
    }

    private var nextId = 0
    private val nodes = HashMap<String, Node>()
    val root: Node = newNode("root", isDir = true, parent = null)

    /** Total bytes the volume can hold. */
    var capacity: Long = Long.MAX_VALUE
    /** When false, availableBytes() returns null (unknown), forcing mid-write ENOSPC. */
    var reportsFreeSpace = true
    var supportsRename = true
    var supportsMove = true
    /** File names whose content cannot be read. */
    val unreadable = mutableSetOf<String>()
    /** Folder names that cannot be listed. */
    val unlistable = mutableSetOf<String>()
    /** Called with the running byte count of every read stream. */
    var onRead: ((name: String, bytesSoFar: Long) -> Unit)? = null

    // ------------------------------------------------------------ test helpers

    fun dir(path: String): FileItem = toItem(ensureDir(path))

    fun file(path: String, content: ByteArray): FileItem {
        val parentPath = path.substringBeforeLast('/', "")
        val parent = if (parentPath.isEmpty()) root else ensureDir(parentPath)
        val node = newNode(path.substringAfterLast('/'), isDir = false, parent = parent)
        node.data = content
        return toItem(node)
    }

    fun file(path: String, text: String): FileItem = file(path, text.toByteArray())

    fun item(path: String): FileItem = toItem(find(path) ?: error("No such path: $path"))

    /** Items from the root to [path], like a panel breadcrumb. */
    fun pathItems(path: String): List<FileItem> {
        val parts = path.split('/').filter { it.isNotEmpty() }
        return (0..parts.size).map { i -> toItem(if (i == 0) root else find(parts.take(i).joinToString("/"))!!) }
    }

    fun exists(path: String) = find(path) != null

    fun read(path: String): ByteArray = find(path)?.data ?: error("No such file: $path")

    fun text(path: String) = String(read(path))

    fun names(path: String): List<String> = (if (path.isEmpty()) root else find(path)!!).children.map { it.name }.sorted()

    /** Every file path under [path] with its content, relative to [path]. */
    fun snapshot(path: String): Map<String, String> {
        val start = if (path.isEmpty()) root else find(path)!!
        val out = sortedMapOf<String, String>()
        fun walk(node: Node, prefix: String) {
            for (c in node.children) {
                val p = if (prefix.isEmpty()) c.name else "$prefix/${c.name}"
                if (c.isDir) {
                    out["$p/"] = ""
                    walk(c, p)
                } else {
                    out[p] = String(c.data)
                }
            }
        }
        walk(start, "")
        return out
    }

    fun usedBytes(): Long = nodes.values.filter { !it.isDir }.sumOf { it.data.size.toLong() }

    // ------------------------------------------------------------ DocumentStorage

    override fun listChildren(directory: FileItem): List<FileItem> {
        val node = nodeOf(directory)
        if (!node.isDir) throw IOException("Not a directory")
        if (node.name in unlistable) throw SecurityException("Permission denied: ${node.name}")
        return node.children.map(::toItem)
    }

    override fun refresh(item: FileItem): FileItem? = nodes[item.documentId]?.let(::toItem)

    override fun createDirectory(parent: FileItem, name: String): FileItem =
        toItem(newNode(uniqueChildName(nodeOf(parent), name), isDir = true, parent = nodeOf(parent)))

    override fun createFile(parent: FileItem, name: String): FileItem =
        toItem(newNode(uniqueChildName(nodeOf(parent), name), isDir = false, parent = nodeOf(parent)))

    override fun openInput(file: FileItem): InputStream {
        val node = nodeOf(file)
        if (node.name in unreadable) throw FileNotFoundException("Cannot read ${node.name}")
        val data = node.data.copyOf()
        return object : InputStream() {
            private val inner = ByteArrayInputStream(data)
            private var total = 0L
            override fun read(): Int = inner.read().also { if (it >= 0) report(1) }
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                // Return at most 64 KiB per call so long files take several reads.
                val n = inner.read(b, off, minOf(len, 64 * 1024))
                if (n > 0) report(n)
                return n
            }
            private fun report(n: Int) {
                total += n
                onRead?.invoke(node.name, total)
            }
        }
    }

    override fun openOutput(file: FileItem, truncate: Boolean): OutputStream {
        val node = nodeOf(file)
        node.data = ByteArray(0)
        return object : OutputStream() {
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(b: ByteArray, off: Int, len: Int) {
                if (usedBytes() + len > capacity) throw IOException("write failed: ENOSPC (No space left on device)")
                node.data = node.data + b.copyOfRange(off, off + len)
            }
        }
    }

    override fun delete(item: FileItem) {
        val node = nodes[item.documentId] ?: throw FileNotFoundException(item.name)
        node.parent?.children?.remove(node)
        removeRecursively(node)
    }

    override fun rename(item: FileItem, newName: String): FileItem {
        if (!supportsRename) throw UnsupportedOperationException("Rename not supported")
        val node = nodeOf(item)
        if (node.parent!!.children.any { it !== node && it.name.equals(newName, ignoreCase = true) }) {
            throw IllegalStateException("Already exists: $newName")
        }
        node.name = newName
        return toItem(node)
    }

    override fun nativeMove(item: FileItem, sourceParent: FileItem, targetParent: FileItem): FileItem? {
        if (!supportsMove) return null
        val node = nodeOf(item)
        val target = nodeOf(targetParent)
        if (target.children.any { it.name.equals(node.name, ignoreCase = true) }) throw IllegalStateException("Already exists")
        node.parent!!.children.remove(node)
        node.parent = target
        target.children += node
        return toItem(node)
    }

    override fun isSameOrDescendant(ancestor: FileItem, candidate: FileItem): Boolean {
        var current: Node? = nodes[candidate.documentId]
        while (current != null) {
            if (current.id == ancestor.documentId) return true
            current = current.parent
        }
        return false
    }

    override fun isSameVolume(a: FileItem, b: FileItem) = true

    override fun availableBytes(directory: FileItem): Long? =
        if (!reportsFreeSpace || capacity == Long.MAX_VALUE) null else capacity - usedBytes()

    // ------------------------------------------------------------ internals

    private fun newNode(name: String, isDir: Boolean, parent: Node?): Node {
        val node = Node("doc${nextId++}", name, isDir, parent)
        nodes[node.id] = node
        parent?.children?.add(node)
        return node
    }

    private fun removeRecursively(node: Node) {
        nodes.remove(node.id)
        node.children.toList().forEach(::removeRecursively)
    }

    private fun uniqueChildName(parent: Node, name: String): String {
        val taken = parent.children.map { it.name.lowercase() }.toSet()
        if (name.lowercase() !in taken) return name
        var i = 1
        while ("$name ($i)".lowercase() in taken) i++
        return "$name ($i)"
    }

    private fun ensureDir(path: String): Node {
        var current = root
        for (part in path.split('/').filter { it.isNotEmpty() }) {
            current = current.children.firstOrNull { it.name == part && it.isDir }
                ?: newNode(part, isDir = true, parent = current)
        }
        return current
    }

    private fun find(path: String): Node? {
        var current = root
        for (part in path.split('/').filter { it.isNotEmpty() }) {
            current = current.children.firstOrNull { it.name == part } ?: return null
        }
        return current
    }

    private fun nodeOf(item: FileItem): Node =
        nodes[item.documentId] ?: throw FileNotFoundException("Missing document ${item.name}")

    private fun toItem(node: Node) = FileItem(
        uri = "$uriScheme://$authority/tree/root/document/${node.id}",
        treeUri = "$uriScheme://$authority/tree/root",
        documentId = node.id,
        name = node.name,
        isDirectory = node.isDir,
        size = if (node.isDir) -1 else node.data.size.toLong(),
        lastModified = node.modified,
        mimeType = if (node.isDir) "vnd.android.document/directory" else "application/octet-stream",
        canWrite = true,
        canDelete = true,
        canRename = supportsRename,
        canMove = supportsMove,
    )
}
