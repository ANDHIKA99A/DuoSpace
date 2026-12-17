package com.duospace.filemanager.util

object FileNameUtils {
    private val INVALID_CHARS = charArrayOf('/', '\\', ':', '*', '?', '"', '<', '>', '|', '\u0000')

    /**
     * Returns [name] if free, otherwise "name (1).ext", "name (2).ext"... Comparison is
     * case-insensitive because shared storage and SD cards (FAT/exFAT) are case-insensitive.
     */
    fun uniqueName(name: String, existingNames: Collection<String>, isDirectory: Boolean): String {
        val taken = existingNames.mapTo(HashSet()) { it.lowercase() }
        if (name.lowercase() !in taken) return name
        val (base, ext) = split(name, isDirectory)
        // Strip an existing " (n)" suffix so "a (1).txt" becomes "a (2).txt", not "a (1) (1).txt".
        val cleanBase = SUFFIX.find(base)?.let { base.substring(0, it.range.first) } ?: base
        var i = 1
        while (true) {
            val candidate = "$cleanBase ($i)$ext"
            if (candidate.lowercase() !in taken) return candidate
            i++
        }
    }

    /** Splits into base and extension (with dot). Hidden files like ".nomedia" have no extension. */
    fun split(name: String, isDirectory: Boolean): Pair<String, String> {
        if (isDirectory) return name to ""
        val dot = name.lastIndexOf('.')
        return if (dot > 0 && dot < name.length - 1) name.substring(0, dot) to name.substring(dot) else name to ""
    }

    /** Returns an error message for an invalid new file/folder name, or null if valid. */
    fun validateNewName(name: String, existingNames: Collection<String>): String? {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> "Nama tidak boleh kosong."
            trimmed == "." || trimmed == ".." -> "Nama tidak valid."
            trimmed.any { it in INVALID_CHARS } -> "Nama tidak boleh berisi / \\ : * ? \" < > |"
            trimmed.length > 255 -> "Nama terlalu panjang."
            existingNames.any { it.equals(trimmed, ignoreCase = true) } -> "Item dengan nama ini sudah ada."
            else -> null
        }
    }

    private val SUFFIX = Regex(""" \(\d+\)$""")
}
