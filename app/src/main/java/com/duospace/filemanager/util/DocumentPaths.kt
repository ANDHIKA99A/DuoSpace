package com.duospace.filemanager.util

/**
 * Helpers for path-like document IDs, as used by the external storage provider
 * ("primary:Download/Data Mod", "1A2B-3C4D:Music") and the downloads provider ("raw:/storage/...").
 */
object DocumentPaths {
    const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    fun isSameOrDescendant(ancestorId: String, candidateId: String): Boolean {
        if (ancestorId == candidateId) return true
        val prefix = if (ancestorId.endsWith(":") || ancestorId.endsWith("/")) ancestorId else "$ancestorId/"
        return candidateId.startsWith(prefix)
    }

    /** "primary:Download/Data Mod" -> "primary". Null if the ID is not volume based. */
    fun volumeOf(documentId: String): String? =
        documentId.substringBefore(':', "").takeIf { it.isNotEmpty() }

    /** Readable location for an external storage document ID. */
    fun describe(documentId: String): String {
        val volume = volumeOf(documentId) ?: return documentId
        val path = documentId.substringAfter(':')
        val volumeLabel = if (volume == "primary") "Penyimpanan internal" else "Kartu SD ($volume)"
        return if (path.isEmpty()) volumeLabel else "$volumeLabel / " + path.split('/').joinToString(" / ")
    }

    /** Last path segment, or the volume label for a volume root. */
    fun lastSegment(documentId: String): String {
        val path = documentId.substringAfter(':', documentId)
        return path.trimEnd('/').substringAfterLast('/').ifEmpty { describe(documentId) }
    }
}
