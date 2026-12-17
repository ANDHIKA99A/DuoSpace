package com.duospace.filemanager.domain.model

data class ConflictInfo(
    val name: String,
    val destinationName: String,
    val sourceIsDirectory: Boolean,
    val existingIsDirectory: Boolean,
    val sourceSize: Long,
    val existingSize: Long,
    val sourceModified: Long,
    val existingModified: Long,
    /** The "existing" entry is the source item itself (pasting into its own folder). */
    val isSameItem: Boolean,
) {
    /**
     * Replacing is only offered between two files, or two folders (which merges).
     * A file never replaces a folder (or vice versa) and an item never replaces itself.
     */
    val canReplace: Boolean get() = !isSameItem && sourceIsDirectory == existingIsDirectory
    val isFolderMerge: Boolean get() = sourceIsDirectory && existingIsDirectory
}

/** Choices shown in the conflict dialog. */
enum class ConflictChoice { REPLACE, SKIP, RENAME, REPLACE_ALL, SKIP_ALL }

/** What the copy engine does for one conflict. */
enum class ConflictResolution { REPLACE, SKIP, RENAME }
