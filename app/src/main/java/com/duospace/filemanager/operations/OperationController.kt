package com.duospace.filemanager.operations

import com.duospace.filemanager.domain.model.ConflictChoice
import com.duospace.filemanager.domain.model.OperationProgress
import com.duospace.filemanager.domain.model.OperationResult
import com.duospace.filemanager.domain.model.OperationState
import com.duospace.filemanager.domain.model.OperationStatus
import com.duospace.filemanager.domain.model.TransferMode
import com.duospace.filemanager.domain.model.TransferRequest
import com.duospace.filemanager.domain.repository.DocumentStorage
import com.duospace.filemanager.domain.usecase.ValidateTransferUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Runs one paste at a time in an application-wide scope, so it survives screen rotation
 * and the activity being closed. A foreground service (started via [onStarted]) keeps the
 * process alive while it runs.
 */
class OperationController(
    private val storage: DocumentStorage,
    private val clipboard: FileClipboard,
    private val scope: CoroutineScope,
    private val onStarted: () -> Unit = {},
    private val clockMillis: () -> Long = System::currentTimeMillis,
) {
    sealed interface StartResult {
        data object Started : StartResult
        data class Rejected(val reason: String) : StartResult
    }

    private val conflicts = ConflictManager()
    private val progressManager = ProgressManager()
    private val copyManager = CopyManager(storage, conflicts, progressManager)
    private val moveManager = MoveManager(storage, copyManager, progressManager)
    private val validate = ValidateTransferUseCase(storage)

    private val _state = MutableStateFlow<OperationState>(OperationState.Idle)
    val state: StateFlow<OperationState> = _state.asStateFlow()
    val progress: StateFlow<OperationProgress> = progressManager.progress
    val pendingConflict: StateFlow<PendingConflict?> = conflicts.pending

    private val _completed = MutableSharedFlow<OperationResult>(extraBufferCapacity = 8)
    val completed: SharedFlow<OperationResult> = _completed.asSharedFlow()

    private var job: Job? = null

    val isRunning: Boolean get() = job?.isActive == true

    @Synchronized
    fun start(request: TransferRequest): StartResult {
        if (isRunning) return StartResult.Rejected("Masih ada operasi yang berjalan. Tunggu hingga selesai atau batalkan.")
        validate(request)?.let { return StartResult.Rejected(it) }

        conflicts.reset()
        val session = TransferSession(request)
        progressManager.begin(request.mode, request.destination.name, request.items.size)
        _state.value = OperationState.Running
        val startedAt = clockMillis()

        job = scope.launch {
            var cancelled = false
            var fatal: String? = null
            try {
                copyManager.prepare(session)
                when (request.mode) {
                    TransferMode.COPY -> copyManager.execute(session)
                    TransferMode.MOVE -> moveManager.execute(session)
                }
            } catch (e: CancellationException) {
                cancelled = true
            } catch (e: StorageFullException) {
                fatal = "Penyimpanan tujuan penuh. File yang sedang ditulis sudah dihapus; " +
                    "item yang selesai sebelumnya tetap ada. Kosongkan ruang lalu coba lagi."
            } catch (e: Exception) {
                fatal = ErrorMessages.describe(e)
            }
            progressManager.flush()
            val result = buildResult(session, cancelled, fatal, clockMillis() - startedAt)
            if (request.mode == TransferMode.MOVE &&
                (result.status == OperationStatus.SUCCESS || result.status == OperationStatus.PARTIAL)
            ) {
                clipboard.clear()
            }
            _state.value = OperationState.Finished(result)
            _completed.tryEmit(result)
        }
        onStarted()
        return StartResult.Started
    }

    fun cancel() {
        job?.cancel()
    }

    fun respond(choice: ConflictChoice) = conflicts.respond(choice)

    fun dismissResult() {
        if (_state.value is OperationState.Finished) _state.value = OperationState.Idle
    }

    private fun buildResult(
        session: TransferSession,
        cancelled: Boolean,
        fatal: String?,
        duration: Long,
    ): OperationResult {
        val s = session.stats
        val nothingDone = s.filesTransferred == 0 && s.foldersCreated == 0 && s.nativeMoves == 0
        val status = when {
            cancelled -> OperationStatus.CANCELLED
            fatal != null -> OperationStatus.FAILED
            s.errors.isNotEmpty() && nothingDone && s.skipped == 0 -> OperationStatus.FAILED
            s.errors.isNotEmpty() -> OperationStatus.PARTIAL
            else -> OperationStatus.SUCCESS
        }
        val message = when {
            cancelled && session.mode == TransferMode.MOVE ->
                "Dibatalkan. Item yang sudah dipindahkan ada di tujuan; sisanya tetap di lokasi sumber."
            cancelled -> "Dibatalkan. File yang sedang disalin sudah dihapus; item yang selesai tetap ada di tujuan."
            else -> fatal
        }
        return OperationResult(
            mode = session.mode,
            status = status,
            filesTransferred = s.filesTransferred,
            foldersCreated = s.foldersCreated,
            skipped = s.skipped,
            replaced = s.replaced,
            renamed = s.renamed,
            bytesTransferred = s.bytesTransferred,
            errors = s.errors.toList(),
            message = message,
            destinationName = session.request.destination.name,
            durationMillis = duration,
            waitingMillis = session.perf.waitNs / 1_000_000,
            perfSummary = "files=${s.filesTransferred} bytes=${s.bytesTransferred} ms=$duration " + session.perf.summary(),
        )
    }
}
