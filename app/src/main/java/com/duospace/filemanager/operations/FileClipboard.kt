package com.duospace.filemanager.operations

import com.duospace.filemanager.domain.model.ClipboardState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** In-app clipboard holding the picked items and their source URIs (not the system clipboard). */
class FileClipboard {
    private val _state = MutableStateFlow<ClipboardState?>(null)
    val state: StateFlow<ClipboardState?> = _state.asStateFlow()

    fun set(state: ClipboardState) {
        _state.value = state
    }

    fun clear() {
        _state.value = null
    }
}
