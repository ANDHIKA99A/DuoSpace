package com.duospace.filemanager.domain.model

data class TransferRequest(
    val mode: TransferMode,
    val items: List<FileItem>,
    val sourceParent: FileItem,
    val destination: FileItem,
    /** Breadcrumb of the destination panel (tree root first), used to detect self-copies. */
    val destinationPath: List<FileItem>,
    val verifyChecksum: Boolean,
)

enum class OperationPhase { PREPARING, SCANNING, TRANSFERRING, WAITING_FOR_USER, FINISHING }

data class OperationProgress(
    val mode: TransferMode = TransferMode.COPY,
    val phase: OperationPhase = OperationPhase.PREPARING,
    val destinationName: String = "",
    val currentName: String = "",
    val processedFiles: Int = 0,
    /** -1 while still unknown (scanning). */
    val totalFiles: Int = -1,
    val processedBytes: Long = 0,
    val totalBytes: Long = -1,
    val topLevelItems: Int = 0,
) {
    /** 0..1, or null when totals are not known yet. */
    val fraction: Float?
        get() = when {
            totalBytes > 0 -> (processedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
            totalFiles > 0 -> (processedFiles.toFloat() / totalFiles).coerceIn(0f, 1f)
            totalFiles == 0 && phase == OperationPhase.TRANSFERRING -> 1f
            else -> null
        }
}

enum class OperationStatus { SUCCESS, PARTIAL, CANCELLED, FAILED }

data class OperationError(val path: String, val message: String)

data class OperationResult(
    val mode: TransferMode,
    val status: OperationStatus,
    val filesTransferred: Int,
    val foldersCreated: Int,
    val skipped: Int,
    val replaced: Int,
    val renamed: Int,
    val bytesTransferred: Long,
    val errors: List<OperationError>,
    /** Main explanation for FAILED / CANCELLED results. */
    val message: String?,
    val destinationName: String,
    val durationMillis: Long,
    /** Part of [durationMillis] spent waiting for the user to answer a name conflict. */
    val waitingMillis: Long = 0,
    /** Time per stage, for the log (not shown in the app). */
    val perfSummary: String = "",
)

sealed interface OperationState {
    data object Idle : OperationState
    data object Running : OperationState
    data class Finished(val result: OperationResult) : OperationState
}
