package com.duospace.filemanager.domain.repository

import com.duospace.filemanager.domain.model.FileItem
import java.io.InputStream
import java.io.OutputStream

/**
 * Low level document access. The production implementation talks to the Storage Access
 * Framework; tests use an in-memory fake. All calls are blocking and must run off the
 * main thread. Failures are reported with exceptions (IOException, SecurityException...).
 */
interface DocumentStorage {
    fun listChildren(directory: FileItem): List<FileItem>

    /** Re-reads metadata; null if the document no longer exists. */
    fun refresh(item: FileItem): FileItem?

    fun createDirectory(parent: FileItem, name: String): FileItem

    fun createFile(parent: FileItem, name: String): FileItem

    fun openInput(file: FileItem): InputStream

    fun openOutput(file: FileItem, truncate: Boolean = false): OutputStream

    fun delete(item: FileItem)

    fun rename(item: FileItem, newName: String): FileItem

    /**
     * Puts the verified [temp] file in place of [target] in one atomic step (both in the same
     * folder). Returns null when the backend has no such operation; the caller then uses the
     * slower rename-to-backup sequence.
     */
    fun replaceWith(temp: FileItem, target: FileItem): FileItem? = null

    /**
     * Provider-side move. Returns null when the provider cannot move between these
     * locations, so the caller falls back to copy + verify + delete.
     */
    fun nativeMove(item: FileItem, sourceParent: FileItem, targetParent: FileItem): FileItem?

    /** True if [candidate] is [ancestor] itself or lies anywhere inside it. */
    fun isSameOrDescendant(ancestor: FileItem, candidate: FileItem): Boolean

    fun isSameVolume(a: FileItem, b: FileItem): Boolean

    /** Free space on the volume holding [directory], or null when it cannot be determined. */
    fun availableBytes(directory: FileItem): Long?
}
