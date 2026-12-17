package com.duospace.filemanager.operations

import com.duospace.filemanager.domain.model.ConflictChoice
import com.duospace.filemanager.domain.model.ConflictInfo
import com.duospace.filemanager.domain.model.ConflictResolution
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PendingConflict(
    val info: ConflictInfo,
    internal val answer: CompletableDeferred<ConflictChoice>,
)

/**
 * Suspends the copy engine until the user decides what to do with a name clash.
 * Nothing is ever overwritten without an explicit Replace / Replace All.
 */
class ConflictManager {
    private val _pending = MutableStateFlow<PendingConflict?>(null)
    val pending: StateFlow<PendingConflict?> = _pending.asStateFlow()

    @Volatile
    private var applyToAll: ConflictResolution? = null

    fun reset() {
        applyToAll = null
        _pending.value?.answer?.cancel()
        _pending.value = null
    }

    /**
     * @param onWaitingChanged called with true before showing the dialog and false after,
     *        only when the user is actually asked.
     */
    suspend fun resolve(
        info: ConflictInfo,
        onWaitingChanged: (Boolean) -> Unit = {},
    ): ConflictResolution {
        when (applyToAll) {
            ConflictResolution.SKIP -> return ConflictResolution.SKIP
            ConflictResolution.REPLACE -> if (info.canReplace) return ConflictResolution.REPLACE
            else -> Unit
        }
        val deferred = CompletableDeferred<ConflictChoice>()
        onWaitingChanged(true)
        _pending.value = PendingConflict(info, deferred)
        val choice = try {
            deferred.await()
        } finally {
            _pending.value = null
            onWaitingChanged(false)
        }
        return when (choice) {
            ConflictChoice.REPLACE -> if (info.canReplace) ConflictResolution.REPLACE else ConflictResolution.RENAME
            ConflictChoice.SKIP -> ConflictResolution.SKIP
            ConflictChoice.RENAME -> ConflictResolution.RENAME
            ConflictChoice.REPLACE_ALL -> {
                applyToAll = ConflictResolution.REPLACE
                if (info.canReplace) ConflictResolution.REPLACE else ConflictResolution.RENAME
            }
            ConflictChoice.SKIP_ALL -> {
                applyToAll = ConflictResolution.SKIP
                ConflictResolution.SKIP
            }
        }
    }

    fun respond(choice: ConflictChoice) {
        _pending.value?.answer?.complete(choice)
    }
}
