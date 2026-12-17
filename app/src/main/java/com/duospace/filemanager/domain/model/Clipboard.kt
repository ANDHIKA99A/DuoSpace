package com.duospace.filemanager.domain.model

enum class TransferMode { COPY, MOVE }

/** Items picked with COPY or MOVE, waiting to be pasted into the destination panel. */
data class ClipboardState(
    val items: List<FileItem>,
    val mode: TransferMode,
    /** Folder the items were selected in; needed by DocumentsContract.moveDocument. */
    val sourceParent: FileItem,
    val sourceLabel: String,
) {
    val folderCount: Int get() = items.count { it.isDirectory }
    val fileCount: Int get() = items.size - folderCount
}
