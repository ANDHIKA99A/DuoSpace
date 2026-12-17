package com.duospace.filemanager.domain.model

/** A folder the user granted DuoSpace persistent access to via ACTION_OPEN_DOCUMENT_TREE. */
data class StorageRoot(
    val treeUri: String,
    val name: String,
    /** Human readable location such as "Internal storage / Download / Data Mod". */
    val description: String,
    val canRead: Boolean,
    val canWrite: Boolean,
    /** False when the folder was deleted, the SD card removed, or access revoked. */
    val isAvailable: Boolean,
)
