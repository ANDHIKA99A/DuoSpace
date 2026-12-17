package com.duospace.filemanager.util

/**
 * Compact encoding of a file entry sent from the shell-side service: "d|f/size/mtime/absolutePath".
 * The path goes last because it contains slashes; a file name itself can never contain one.
 */
object ShellEntryCodec {
    data class Entry(val path: String, val isDirectory: Boolean, val size: Long, val lastModified: Long) {
        val name: String get() = path.trimEnd('/').substringAfterLast('/')
    }

    fun encode(path: String, isDirectory: Boolean, size: Long, lastModified: Long): String =
        "${if (isDirectory) 'd' else 'f'}/${if (isDirectory) -1 else size}/$lastModified/$path"

    fun decode(value: String): Entry {
        val parts = value.split('/', limit = 4)
        require(parts.size == 4 && parts[3].isNotEmpty()) { "Bad entry: $value" }
        return Entry(
            path = parts[3],
            isDirectory = parts[0] == "d",
            size = parts[1].toLongOrNull() ?: -1,
            lastModified = parts[2].toLongOrNull() ?: 0,
        )
    }
}
