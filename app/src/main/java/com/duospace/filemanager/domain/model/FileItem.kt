package com.duospace.filemanager.domain.model

/**
 * A document inside a Storage Access Framework tree. URIs are kept as strings so the
 * domain and operations layers stay free of android.* types and can be unit tested.
 */
data class FileItem(
    val uri: String,
    val treeUri: String,
    val documentId: String,
    val name: String,
    val isDirectory: Boolean,
    /** Size in bytes, or -1 when the provider does not report it. */
    val size: Long,
    /** Epoch millis, or 0 when unknown. */
    val lastModified: Long,
    val mimeType: String,
    /** File: content can be written. Directory: children can be created. */
    val canWrite: Boolean,
    val canDelete: Boolean,
    val canRename: Boolean,
    val canMove: Boolean,
) {
    val authority: String get() = authorityOf(uri)

    val extension: String
        get() = if (isDirectory) "" else name.substringAfterLast('.', "").lowercase()

    val isHidden: Boolean get() = name.startsWith(".")

    fun isSameDocument(other: FileItem): Boolean =
        authority == other.authority && documentId == other.documentId

    companion object {
        fun authorityOf(uri: String): String =
            uri.substringAfter("://", "").substringBefore('/')
    }
}
