package com.duospace.filemanager.data.storage

import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.repository.DocumentStorage
import com.duospace.filemanager.util.ArchivePaths
import com.duospace.filemanager.util.ShellPaths
import java.io.InputStream
import java.io.OutputStream

/**
 * Sends each call to the backend that owns the item: the read-only ZIP reader for entries inside
 * an archive, Shizuku for shell paths, SAF for everything else. Copies between backends work
 * through streams.
 */
class RoutingDocumentStorage(
    private val saf: DocumentStorage,
    private val shell: DocumentStorage,
    private val archive: DocumentStorage,
) : DocumentStorage {

    private fun of(item: FileItem): DocumentStorage = when {
        ArchivePaths.isArchive(item.uri) -> archive
        ShellPaths.isShell(item.uri) -> shell
        else -> saf
    }

    override fun listChildren(directory: FileItem) = of(directory).listChildren(directory)
    override fun refresh(item: FileItem) = of(item).refresh(item)
    override fun createDirectory(parent: FileItem, name: String) = of(parent).createDirectory(parent, name)
    override fun createFile(parent: FileItem, name: String) = of(parent).createFile(parent, name)
    override fun openInput(file: FileItem): InputStream = of(file).openInput(file)
    override fun openOutput(file: FileItem, truncate: Boolean): OutputStream = of(file).openOutput(file, truncate)
    override fun delete(item: FileItem) = of(item).delete(item)
    override fun rename(item: FileItem, newName: String) = of(item).rename(item, newName)

    override fun replaceWith(temp: FileItem, target: FileItem): FileItem? =
        if (of(temp) !== of(target)) null else of(target).replaceWith(temp, target)

    override fun nativeMove(item: FileItem, sourceParent: FileItem, targetParent: FileItem): FileItem? =
        if (of(item) !== of(targetParent)) null else of(item).nativeMove(item, sourceParent, targetParent)

    override fun isSameOrDescendant(ancestor: FileItem, candidate: FileItem) =
        of(ancestor) === of(candidate) && of(ancestor).isSameOrDescendant(ancestor, candidate)

    override fun isSameVolume(a: FileItem, b: FileItem) = of(a) === of(b) && of(a).isSameVolume(a, b)

    override fun availableBytes(directory: FileItem) = of(directory).availableBytes(directory)
}
