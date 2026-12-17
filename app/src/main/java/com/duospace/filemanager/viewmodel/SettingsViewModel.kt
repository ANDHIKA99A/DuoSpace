package com.duospace.filemanager.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duospace.filemanager.data.preferences.SettingsRepository
import com.duospace.filemanager.data.repository.FileBrowserRepository
import com.duospace.filemanager.data.shizuku.ShizukuManager
import com.duospace.filemanager.data.shizuku.ShizukuStatus
import com.duospace.filemanager.domain.model.AppSettings
import com.duospace.filemanager.domain.model.CompactLayout
import com.duospace.filemanager.domain.model.PanelSide
import com.duospace.filemanager.domain.model.SortOption
import com.duospace.filemanager.domain.model.StorageRoot
import com.duospace.filemanager.domain.model.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val browserRepository: FileBrowserRepository,
    private val shizuku: ShizukuManager,
) : ViewModel() {

    val shizukuStatus: StateFlow<ShizukuStatus> = shizuku.status

    fun refreshShizuku() = shizuku.refresh()

    fun requestShizukuPermission() = shizuku.requestPermission()

    fun shizukuLaunchIntent() = shizuku.launchIntent()

    val settings: StateFlow<AppSettings> =
        settingsRepository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val _roots = MutableStateFlow<List<StorageRoot>>(emptyList())
    val roots: StateFlow<List<StorageRoot>> = _roots.asStateFlow()

    init {
        refreshRoots()
    }

    fun refreshRoots() {
        viewModelScope.launch { _roots.value = browserRepository.grantedRoots() }
    }

    fun addRoot(uri: Uri): String? = try {
        browserRepository.takePermission(uri)
        refreshRoots()
        null
    } catch (e: SecurityException) {
        "Android tidak memberikan akses permanen ke folder ini."
    }

    fun revoke(root: StorageRoot) {
        viewModelScope.launch {
            // Release first: clearing the saved panel root then makes open panels re-check access and close.
            browserRepository.releasePermission(root.treeUri)
            val current = settingsRepository.settings.first()
            if (current.sourceRootUri == root.treeUri) settingsRepository.setPanelRoot(PanelSide.SOURCE, null)
            if (current.destinationRootUri == root.treeUri) settingsRepository.setPanelRoot(PanelSide.DESTINATION, null)
            _roots.value = browserRepository.grantedRoots()
        }
    }

    fun setTheme(mode: ThemeMode) = launch { settingsRepository.setThemeMode(mode) }
    fun setCompactLayout(layout: CompactLayout) = launch { settingsRepository.setCompactLayout(layout) }
    fun setShowHidden(value: Boolean) = launch { settingsRepository.setShowHidden(value) }
    fun setFoldersFirst(value: Boolean) = launch { settingsRepository.setFoldersFirst(value) }
    fun setShowDetails(value: Boolean) = launch { settingsRepository.setShowDetails(value) }
    fun setVerifyChecksum(value: Boolean) = launch { settingsRepository.setVerifyChecksum(value) }
    fun setDefaultSort(sort: SortOption) = launch { settingsRepository.setDefaultSort(sort) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
