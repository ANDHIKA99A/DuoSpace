package com.duospace.filemanager.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duospace.filemanager.share.LaptopShareController
import com.duospace.filemanager.share.LaptopShareState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A shared folder as listed on the phone before/while the laptop connects. */
data class SharedFolderInfo(val name: String, val description: String)

class LaptopShareViewModel(private val controller: LaptopShareController) : ViewModel() {
    val state: StateFlow<LaptopShareState> = controller.state
    val uploadsAllowed: StateFlow<Boolean> = controller.uploadsAllowed
    val changedFolders: SharedFlow<String> = controller.changedFolders

    private val _folders = MutableStateFlow<List<SharedFolderInfo>?>(null)
    /** Null while loading. */
    val folders: StateFlow<List<SharedFolderInfo>?> = _folders.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun loadFolders() {
        viewModelScope.launch {
            _folders.value = runCatching { controller.sharedRoots() }.getOrDefault(emptyList())
                .map { SharedFolderInfo(it.name, it.description) }
        }
    }

    fun start() {
        _error.value = controller.start()
    }

    fun stop() = controller.stop()

    fun setUploadsAllowed(allowed: Boolean) = controller.setUploadsAllowed(allowed)

    fun refreshAddresses() = controller.refreshAddresses()

    fun dismissError() {
        _error.value = null
    }
}
