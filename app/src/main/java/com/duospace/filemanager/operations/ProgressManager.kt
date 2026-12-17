package com.duospace.filemanager.operations

import com.duospace.filemanager.domain.model.OperationPhase
import com.duospace.filemanager.domain.model.OperationProgress
import com.duospace.filemanager.domain.model.TransferMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Collects progress from the single coroutine running an operation and publishes it,
 * throttled so copying many small files does not flood the UI.
 */
class ProgressManager(
    private val clockNanos: () -> Long = System::nanoTime,
    private val intervalNanos: Long = 80_000_000L,
) {
    private val _progress = MutableStateFlow(OperationProgress())
    val progress: StateFlow<OperationProgress> = _progress.asStateFlow()

    private var state = OperationProgress()
    private var lastEmit = 0L

    val current: OperationProgress get() = state

    fun begin(mode: TransferMode, destinationName: String, topLevelItems: Int) {
        state = OperationProgress(
            mode = mode,
            phase = OperationPhase.PREPARING,
            destinationName = destinationName,
            topLevelItems = topLevelItems,
        )
        emitNow()
    }

    fun scanning(name: String) {
        state = state.copy(phase = OperationPhase.SCANNING, currentName = name)
        emitThrottled()
    }

    fun setTotals(files: Int, bytes: Long) {
        state = state.copy(
            phase = OperationPhase.TRANSFERRING,
            totalFiles = files,
            totalBytes = bytes,
            processedFiles = 0,
            processedBytes = 0,
            currentName = "",
        )
        emitNow()
    }

    fun setPhase(phase: OperationPhase) {
        if (state.phase == phase) return
        state = state.copy(phase = phase)
        emitNow()
    }

    fun startFile(name: String) {
        state = state.copy(currentName = name)
        emitThrottled()
    }

    fun addBytes(count: Int) {
        state = state.copy(processedBytes = state.processedBytes + count)
        emitThrottled()
    }

    fun fileCompleted() {
        state = state.copy(processedFiles = state.processedFiles + 1)
        emitThrottled()
    }

    /** Counts files/bytes as processed without transferring them (skipped, failed, moved natively). */
    fun advance(files: Int, bytes: Long) {
        state = state.copy(
            processedFiles = state.processedFiles + files,
            processedBytes = state.processedBytes + bytes.coerceAtLeast(0),
        )
        emitThrottled()
    }

    fun flush() = emitNow()

    private fun emitThrottled() {
        val now = clockNanos()
        if (now - lastEmit >= intervalNanos) {
            lastEmit = now
            _progress.value = state
        }
    }

    private fun emitNow() {
        lastEmit = clockNanos()
        _progress.value = state
    }
}
