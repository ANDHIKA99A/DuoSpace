package com.duospace.filemanager.viewmodel

import com.duospace.filemanager.data.open.FileOpener
import com.duospace.filemanager.data.open.OpenTarget
import com.duospace.filemanager.operations.ErrorMessages
import com.duospace.filemanager.util.ArchivePaths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duospace.filemanager.data.preferences.SettingsRepository
import com.duospace.filemanager.data.repository.FileBrowserRepository
import com.duospace.filemanager.data.shizuku.ShizukuManager
import com.duospace.filemanager.data.shizuku.ShizukuStatus
import com.duospace.filemanager.domain.model.AppSettings
import com.duospace.filemanager.domain.model.ClipboardState
import com.duospace.filemanager.domain.model.ConflictChoice
import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.model.OperationProgress
import com.duospace.filemanager.domain.model.OperationState
import com.duospace.filemanager.domain.model.StorageRoot
import com.duospace.filemanager.domain.model.TransferMode
import com.duospace.filemanager.domain.model.TransferRequest
import com.duospace.filemanager.operations.FileClipboard
import com.duospace.filemanager.operations.OperationController
import com.duospace.filemanager.operations.PendingConflict
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Clipboard, COPY / MOVE / PASTE commands and the running operation. */
class MainViewModel(
    private val fileClipboard: FileClipboard,
    private val controller: OperationController,
    settingsRepository: SettingsRepository,
    private val browserRepository: FileBrowserRepository,
    private val shizuku: ShizukuManager,
    private val fileOpener: FileOpener,
) : ViewModel() {

    val shizukuStatus: StateFlow<ShizukuStatus> = shizuku.status

    /** Android/data and Android/obb entries for the folder picker. */
    val shellRoots: List<StorageRoot> = browserRepository.shellRoots()

    fun refreshShizuku() = shizuku.refresh()

    fun requestShizukuPermission() = shizuku.requestPermission()

    fun shizukuLaunchIntent() = shizuku.launchIntent()

    val clipboard: StateFlow<ClipboardState?> = fileClipboard.state
    val operationState: StateFlow<OperationState> = controller.state
    val progress: StateFlow<OperationProgress> = controller.progress
    val pendingConflict: StateFlow<PendingConflict?> = controller.pendingConflict
    val settings: StateFlow<AppSettings?> =
        settingsRepository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _roots = MutableStateFlow<List<StorageRoot>>(emptyList())
    val roots: StateFlow<List<StorageRoot>> = _roots.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        refreshRoots()
        // One line per paste in logcat (tag DuoSpacePerf): where the time went, to find what is slow.
        viewModelScope.launch {
            controller.completed.collect { result ->
                android.util.Log.i("DuoSpacePerf", result.perfSummary + " " + shizuku.takeShellPerf())
            }
        }
    }

    fun refreshRoots() {
        viewModelScope.launch { _roots.value = browserRepository.grantedRoots() }
    }

    /** Persists access to a folder from the system picker. @return error message or null. */
    fun grantFolder(uri: Uri): String? = try {
        browserRepository.takePermission(uri)
        refreshRoots()
        null
    } catch (e: SecurityException) {
        "Android tidak memberikan akses permanen ke folder ini. Pilih folder lain."
    }

    fun putOnClipboard(mode: TransferMode, items: List<FileItem>, parent: FileItem?) {
        if (items.isEmpty() || parent == null) {
            message("Pilih file atau folder di panel Sumber terlebih dahulu.")
            return
        }
        if (mode == TransferMode.MOVE && ArchivePaths.isArchive(parent.uri)) {
            message("Isi arsip ZIP tidak bisa dipindah, hanya disalin. Tekan Salin.")
            return
        }
        fileClipboard.set(ClipboardState(items, mode, parent, parent.name))
        val verb = if (mode == TransferMode.COPY) "disalin" else "dipindahkan"
        message("${items.size} item siap $verb. Buka folder di panel Tujuan lalu tekan Tempel.")
    }

    fun paste(destination: FileItem?, destinationPath: List<FileItem>) {
        val clip = clipboard.value
        if (clip == null) {
            message("Belum ada item yang disiapkan. Pilih item lalu tekan Salin atau Pindah.")
            return
        }
        if (destination == null) {
            message("Buka folder di panel Tujuan terlebih dahulu.")
            return
        }
        val request = TransferRequest(
            mode = clip.mode,
            items = clip.items,
            sourceParent = clip.sourceParent,
            destination = destination,
            destinationPath = destinationPath,
            verifyChecksum = settings.value?.verifyChecksum ?: false,
        )
        when (val result = controller.start(request)) {
            is OperationController.StartResult.Rejected -> message(result.reason)
            OperationController.StartResult.Started -> Unit
        }
    }

    fun cancelOperation() = controller.cancel()

    fun respondConflict(choice: ConflictChoice) = controller.respond(choice)

    fun dismissResult() = controller.dismissResult()

    fun clearClipboard() = fileClipboard.clear()

    private val _openRequests = MutableSharedFlow<OpenTarget>(extraBufferCapacity = 1)

    /** Files ready for "Buka dengan"; the screen starts the chooser. */
    val openRequests: SharedFlow<OpenTarget> = _openRequests.asSharedFlow()

    private var openJob: Job? = null

    fun openFile(item: FileItem) {
        if (item.isDirectory) return
        if (item.extension == "apk") {
            message("DuoSpace tidak memasang APK. Buka file ini dari aplikasi File bawaan HP untuk memasangnya.")
            return
        }
        openJob?.cancel()
        openJob = viewModelScope.launch {
            val needsCopy = !item.uri.startsWith("content://")
            if (needsCopy) message("Menyiapkan \"${item.name}\"…")
            try {
                _openRequests.emit(fileOpener.prepare(item))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message("\"${item.name}\" tidak bisa dibuka. ${ErrorMessages.describe(e)}")
            }
        }
    }

    fun message(text: String) {
        _messages.tryEmit(text)
    }
}
