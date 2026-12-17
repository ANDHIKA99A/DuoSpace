package com.duospace.filemanager.util

import com.duospace.filemanager.domain.model.FileItem
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * URIs for entries inside a ZIP archive: "zip://archive/<encoded archive uri>!/<entry path>".
 * The archive's own URI is encoded, so it can be a SAF document, a Shizuku file or an entry of
 * another archive.
 */
object ArchivePaths {
    const val PREFIX = "zip://archive/"
    private const val SEPARATOR = "!/"
    private val BROWSABLE = setOf("zip")

    fun isArchive(uri: String): Boolean = uri.startsWith(PREFIX)

    /** Files DuoSpace opens like a folder. RAR, 7z and others go to another app instead. */
    fun canBrowse(item: FileItem): Boolean = !item.isDirectory && item.extension in BROWSABLE

    fun rootUri(archiveUri: String): String = PREFIX + URLEncoder.encode(archiveUri, "UTF-8") + SEPARATOR

    fun entryUri(archiveUri: String, entryPath: String): String = rootUri(archiveUri) + entryPath

    fun archiveOf(uri: String): String =
        URLDecoder.decode(uri.removePrefix(PREFIX).substringBefore(SEPARATOR), "UTF-8")

    /** Entry path inside the archive; "" for the archive's top level. */
    fun entryOf(uri: String): String = uri.removePrefix(PREFIX).substringAfter(SEPARATOR, "")

    /**
     * Cleans an entry name from the archive: forward slashes, no leading slash, and no "." or ".."
     * segments, so a crafted name cannot point outside the folder it is copied into.
     * Returns null when nothing usable is left.
     */
    fun normalize(name: String): String? =
        name.replace('\\', '/')
            .split('/')
            .filter { it.isNotEmpty() && it != "." && it != ".." }
            .joinToString("/")
            .ifEmpty { null }
}
