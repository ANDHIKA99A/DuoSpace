package com.duospace.filemanager.operations

import com.duospace.filemanager.domain.repository.DocumentStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * MOVE: uses the provider's own move (DocumentsContract.moveDocument) when source and
 * destination share a volume and nothing clashes. Otherwise falls back to
 * [CopyManager] in MOVE mode, which deletes each source only after its copy is verified.
 */
class MoveManager(
    private val storage: DocumentStorage,
    private val copyManager: CopyManager,
    private val progress: ProgressManager,
) {
    suspend fun execute(session: TransferSession) {
        val request = session.request
        val destination = request.destination
        val index = copyManager.loadIndex(destination)
        for (item in session.items) {
            currentCoroutineContext().ensureActive()
            val canTryNative = index.get(item.name) == null && item.canMove && storage.isSameVolume(item, destination)
            if (canTryNative) {
                progress.startFile(item.name)
                val moved = try {
                    storage.nativeMove(item, request.sourceParent, destination)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null // provider refused; fall back to copy + verify + delete
                }
                if (moved != null) {
                    index.put(moved)
                    val totals = session.totalsOf(item)
                    progress.advance(totals.files, totals.bytes)
                    session.stats.filesTransferred += totals.files
                    session.stats.bytesTransferred += totals.bytes
                    session.stats.nativeMoves++
                    continue
                }
            }
            copyManager.transferItem(item, destination, index, session, item.name, depth = 0)
        }
    }
}
