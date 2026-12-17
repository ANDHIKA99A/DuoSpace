package com.duospace.filemanager.viewmodel

import com.duospace.filemanager.util.ArchivePaths
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duospace.filemanager.data.preferences.SettingsRepository
import com.duospace.filemanager.data.repository.FileBrowserRepository
import com.duospace.filemanager.domain.model.AppSettings
import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.model.PanelSide
import com.duospace.filemanager.domain.model.SortOption
import com.duospace.filemanager.domain.usecase.SearchHit
import com.duospace.filemanager.operations.ErrorMessages
import com.duospace.filemanager.operations.OperationController
import com.duospace.filemanager.util.FileNameUtils
import com.duospace.filemanager.util.FileSorting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.FileNotFoundException

/**
 * Search inside a panel. Without [deep] the query only filters the open folder; with [deep]
 * it walks all subfolders of [basePath]'s last folder and lists [hits].
 */
data class SearchState(
    val query: String = "",
    val deep: Boolean = false,
    val running: Boolean = false,
    val finished: Boolean = false,
    val hits: List<SearchHit> = emptyList(),
    val scannedFolders: Int = 0,
    val skippedFolders: Int = 0,
    val truncated: Boolean = false,
    /** Panel path when the deep search started; hits are relative to its last folder. */
    val basePath: List<FileItem> = emptyList(),
    val error: String? = null,
)

sealed interface PanelError {
    val message: String

    data class PermissionLost(override val message: String) : PanelError
    data class Unavailable(override val message: String) : PanelError
    data class Generic(override val message: String) : PanelError
}

data class PanelUiState(
    /** Breadcrumb: the granted tree root first, current folder last. Empty = no folder chosen. */
    val path: List<FileItem> = emptyList(),
    val items: List<FileItem> = emptyList(),
    val isLoading: Boolean = false,
    val isRestoring: Boolean = true,
    val error: PanelError? = null,
    val selection: Set<String> = emptySet(),
    val sort: SortOption = SortOption(),
    val showDetails: Boolean = true,
    val search: SearchState? = null,
    /** Item to scroll to and mark after opening a search result. */
    val focusUri: String? = null,
) {
    /** Items on screen: the open folder, narrowed by the search text while not searching subfolders. */
    val visibleItems: List<FileItem>
        get() {
            val q = search?.query?.trim()?.lowercase()
            return if (search == null || q.isNullOrEmpty() || search.deep) items else items.filter { it.name.lowercase().contains(q) }
        }

    val currentDir: FileItem? get() = path.lastOrNull()
    val rootDir: FileItem? get() = path.firstOrNull()
    val canGoUp: Boolean get() = path.size > 1
    val selectedItems: List<FileItem> get() = items.filter { it.uri in selection }
    val isReadOnly: Boolean get() = currentDir?.canWrite == false
}

data class PanelSnapshot(val path: List<FileItem>)

/** State of one independent file panel. Each panel keeps its own folder, history and selection. */
open class PanelViewModel(
    val side: PanelSide,
    private val repository: FileBrowserRepository,
    private val settingsRepository: SettingsRepository,
    operationController: OperationController,
) : ViewModel() {

    private val _state = MutableStateFlow(PanelUiState())
    val state: StateFlow<PanelUiState> = _state.asStateFlow()

    private var settings: AppSettings? = null
    private var loadJob: Job? = null
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            settingsRepository.settings.collect { s -> onSettings(s) }
        }
        viewModelScope.launch {
            operationController.completed.collect { refresh() }
        }
    }

    private fun onSettings(new: AppSettings) {
        val old = settings
        settings = new
        if (old == null) {
            _state.update { it.copy(sort = new.defaultSort, showDetails = new.showFileDetails) }
            val saved = if (side == PanelSide.SOURCE) new.sourceRootUri else new.destinationRootUri
            if (saved != null && repository.hasPermission(saved)) {
                openTree(saved, persist = false)
            } else {
                _state.update { it.copy(isRestoring = false) }
            }
            return
        }
        _state.update { it.copy(showDetails = new.showFileDetails) }
        if (old.defaultSort != new.defaultSort) setSort(new.defaultSort)
        if (old.showHiddenFiles != new.showHiddenFiles || old.foldersFirst != new.foldersFirst) refresh()
        // Access revoked from Settings: close the panel instead of showing stale content.
        val tree = _state.value.rootDir?.treeUri
        if (tree != null && !repository.hasPermission(tree)) close()
    }

    fun openTree(treeUri: String, persist: Boolean = true) = launchLoad {
        _state.update { it.copy(isLoading = true, error = null, selection = emptySet(), search = null, focusUri = null) }
        searchJob?.cancel()
        try {
            val root = repository.rootItem(treeUri)
                ?: throw FileNotFoundException("Folder tidak ditemukan")
            if (persist) settingsRepository.setPanelRoot(side, treeUri)
            _state.update { it.copy(path = listOf(root), items = emptyList()) }
            loadCurrent()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update {
                it.copy(path = emptyList(), items = emptyList(), isLoading = false, isRestoring = false, error = errorFor(e))
            }
        }
    }

    fun openFolder(item: FileItem) {
        if (!item.isDirectory) return
        launchLoad {
            endSearch()
            _state.update { it.copy(path = it.path + item, items = emptyList(), selection = emptySet()) }
            loadCurrent()
        }
    }

    /** Opens a .zip inside the panel like a subfolder (read-only); Back leaves it again. */
    fun openArchive(item: FileItem) {
        if (!ArchivePaths.canBrowse(item)) return
        launchLoad {
            endSearch()
            val root = repository.archiveRoot(item)
            _state.update { it.copy(path = it.path + root, items = emptyList(), selection = emptySet()) }
            loadCurrent()
        }
    }

    /** @return false when already at the root (so the caller can let Back close the app). */
    fun navigateUp(): Boolean {
        if (!_state.value.canGoUp) return false
        navigateTo(_state.value.path.lastIndex - 1)
        return true
    }

    fun navigateTo(index: Int) {
        val path = _state.value.path
        if (index !in path.indices) return
        if (index == path.lastIndex && _state.value.error == null) return
        launchLoad {
            endSearch()
            _state.update { it.copy(path = path.take(index + 1), items = emptyList(), selection = emptySet()) }
            loadCurrent()
        }
    }

    fun goToRoot() = navigateTo(0)

    fun refresh() = launchLoad { loadCurrent(keepSelection = true) }

    fun toggleSelection(item: FileItem) = _state.update {
        val sel = if (item.uri in it.selection) it.selection - item.uri else it.selection + item.uri
        it.copy(selection = sel)
    }

    // While the search text narrows the list, "select all" means everything that is shown.
    fun selectAll() = _state.update { st -> st.copy(selection = st.visibleItems.mapTo(HashSet()) { it.uri }) }

    fun clearSelection() = _state.update { it.copy(selection = emptySet()) }

    fun setSort(sort: SortOption) = _state.update {
        it.copy(sort = sort, items = FileSorting.sort(it.items, sort, settings?.foldersFirst ?: true))
    }

    fun createFolder(name: String, onResult: (String?) -> Unit) {
        val dir = _state.value.currentDir ?: return onResult("Belum ada folder yang dibuka.")
        FileNameUtils.validateNewName(name, _state.value.items.map { it.name })?.let { return onResult(it) }
        viewModelScope.launch {
            try {
                repository.createFolder(dir, name.trim())
                onResult(null)
                loadCurrent(keepSelection = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onResult("Gagal membuat folder: ${ErrorMessages.describe(e)}")
            }
        }
    }

    /** Deletes the selected items for good (no trash). [onResult] gets the message to show. */
    fun deleteSelected(onResult: (String) -> Unit) {
        val items = _state.value.selectedItems
        if (items.isEmpty()) return
        viewModelScope.launch {
            val failed = repository.delete(items)
            loadCurrent()
            val ok = items.size - failed.size
            onResult(
                when {
                    failed.isEmpty() -> if (ok == 1) "\"${items[0].name}\" dihapus" else "$ok item dihapus"
                    ok == 0 -> "Gagal menghapus: ${ErrorMessages.describe(failed[0].second)}"
                    else -> "$ok item dihapus, ${failed.size} gagal (${failed.joinToString { it.first.name }})"
                },
            )
        }
    }

    // --- search ----------------------------------------------------------------------------

    fun openSearch() {
        if (_state.value.currentDir == null) return
        _state.update { it.copy(search = it.search ?: SearchState(basePath = it.path)) }
    }

    fun closeSearch() = endSearch()

    /** Typing filters the open folder at once; a running subfolder search is dropped. */
    fun setSearchQuery(query: String) {
        searchJob?.cancel()
        _state.update { st -> st.copy(search = SearchState(query = query, basePath = st.path)) }
    }

    /** Looks for the query in the open folder and every folder below it. */
    fun searchSubfolders() {
        val st = _state.value
        val query = st.search?.query?.trim().orEmpty()
        val dir = st.currentDir ?: return
        if (query.isEmpty()) return
        searchJob?.cancel()
        _state.update { it.copy(search = SearchState(query = query, deep = true, running = true, basePath = it.path)) }
        searchJob = viewModelScope.launch {
            try {
                repository.search(dir, query, settings?.showHiddenFiles ?: false).collect { p ->
                    _state.update { s ->
                        s.copy(
                            search = s.search?.copy(
                                hits = p.hits,
                                scannedFolders = p.scannedFolders,
                                skippedFolders = p.skippedFolders,
                                truncated = p.truncated,
                                running = !p.done,
                                finished = p.done,
                            ),
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { s ->
                    s.copy(search = s.search?.copy(running = false, finished = true, error = ErrorMessages.describe(e)))
                }
            }
        }
    }

    /** Keeps the results found so far. */
    fun stopSearch() {
        searchJob?.cancel()
        _state.update { s -> s.copy(search = s.search?.copy(running = false, finished = true)) }
    }

    /**
     * Opens the folder that holds [hit] (or the folder itself), scrolls to it and, in SOURCE,
     * selects a matched file so it can be copied right away.
     */
    fun openHit(hit: SearchHit) {
        val base = _state.value.search?.basePath?.takeIf { it.isNotEmpty() } ?: return
        val target = base + hit.folders + listOfNotNull(hit.item.takeIf { it.isDirectory })
        launchLoad {
            endSearch()
            _state.update { it.copy(path = target, items = emptyList(), selection = emptySet()) }
            loadCurrent()
            if (!hit.item.isDirectory) {
                _state.update { st ->
                    val found = st.items.any { it.uri == hit.item.uri }
                    st.copy(
                        focusUri = hit.item.uri.takeIf { found },
                        selection = if (found && side == PanelSide.SOURCE) setOf(hit.item.uri) else st.selection,
                    )
                }
            }
        }
    }

    private fun endSearch() {
        searchJob?.cancel()
        searchJob = null
        _state.update { it.copy(search = null, focusUri = null) }
    }

    fun snapshot() = PanelSnapshot(_state.value.path)

    fun restore(snapshot: PanelSnapshot) {
        if (snapshot.path.isEmpty()) {
            close()
            viewModelScope.launch { settingsRepository.setPanelRoot(side, null) }
            return
        }
        launchLoad {
            settingsRepository.setPanelRoot(side, snapshot.path.first().treeUri)
            endSearch()
            _state.update { it.copy(path = snapshot.path, items = emptyList(), selection = emptySet(), error = null) }
            loadCurrent()
        }
    }

    fun close() {
        loadJob?.cancel()
        endSearch()
        _state.update { it.copy(path = emptyList(), items = emptyList(), selection = emptySet(), error = null, isLoading = false) }
    }

    private suspend fun loadCurrent(keepSelection: Boolean = false) {
        val dir = _state.value.currentDir
        if (dir == null) {
            _state.update { it.copy(isLoading = false, isRestoring = false) }
            return
        }
        val s = settings ?: AppSettings()
        _state.update { it.copy(isLoading = true, error = null) }
        try {
            val items = repository.list(dir, _state.value.sort, s.showHiddenFiles, s.foldersFirst)
            val fresh = repository.refresh(dir) ?: dir
            _state.update { st ->
                val uris = items.mapTo(HashSet()) { it.uri }
                st.copy(
                    path = st.path.dropLast(1) + fresh,
                    items = items,
                    isLoading = false,
                    isRestoring = false,
                    selection = if (keepSelection) st.selection.filterTo(HashSet()) { it in uris } else emptySet(),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(items = emptyList(), isLoading = false, isRestoring = false, error = errorFor(e)) }
        }
    }

    private fun launchLoad(block: suspend () -> Unit) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch { block() }
    }

    private fun errorFor(e: Exception): PanelError = when (e) {
        is SecurityException -> PanelError.PermissionLost(
            "Izin akses ke folder ini sudah tidak berlaku. Pilih ulang folder untuk memberikan akses.",
        )
        is com.duospace.filemanager.data.storage.ArchiveException -> PanelError.Generic(e.message ?: "Arsip ZIP tidak bisa dibuka.")
        is FileNotFoundException, is IllegalArgumentException -> PanelError.Unavailable(
            "Folder tidak tersedia. Mungkin sudah dihapus, dipindahkan, atau kartu SD dilepas.",
        )
        else -> PanelError.Generic(ErrorMessages.describe(e))
    }
}

class SourceViewModel(
    repository: FileBrowserRepository,
    settingsRepository: SettingsRepository,
    operationController: OperationController,
) : PanelViewModel(PanelSide.SOURCE, repository, settingsRepository, operationController)

class DestinationViewModel(
    repository: FileBrowserRepository,
    settingsRepository: SettingsRepository,
    operationController: OperationController,
) : PanelViewModel(PanelSide.DESTINATION, repository, settingsRepository, operationController)
