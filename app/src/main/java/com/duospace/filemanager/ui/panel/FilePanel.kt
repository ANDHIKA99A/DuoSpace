package com.duospace.filemanager.ui.panel

import com.duospace.filemanager.util.ArchivePaths
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.model.PanelSide
import com.duospace.filemanager.domain.model.SortField
import com.duospace.filemanager.domain.model.SortOption
import com.duospace.filemanager.domain.usecase.SearchHit
import com.duospace.filemanager.ui.browser.FileRow
import com.duospace.filemanager.ui.theme.accentFor
import com.duospace.filemanager.viewmodel.PanelError
import com.duospace.filemanager.viewmodel.PanelUiState

fun sideLabel(side: PanelSide): String = if (side == PanelSide.SOURCE) "Sumber" else "Tujuan"

class PanelActions(
    val onPickFolder: () -> Unit,
    val onOpenFolder: (FileItem) -> Unit,
    val onToggleSelection: (FileItem) -> Unit,
    val onNavigateUp: () -> Unit,
    val onGoToRoot: () -> Unit,
    val onCrumb: (Int) -> Unit,
    val onRefresh: () -> Unit,
    val onSort: (SortOption) -> Unit,
    val onSelectAll: () -> Unit,
    val onClearSelection: () -> Unit,
    val onNewFolder: () -> Unit,
    val onFocus: () -> Unit,
    val onOpenSearch: () -> Unit = {},
    val onCloseSearch: () -> Unit = {},
    val onSearchQuery: (String) -> Unit = {},
    val onSearchSubfolders: () -> Unit = {},
    val onStopSearch: () -> Unit = {},
    val onOpenHit: (SearchHit) -> Unit = {},
    /** A .zip: shown inside the panel. */
    val onOpenArchive: (FileItem) -> Unit = {},
    /** Any other file: handed to another app ("Buka dengan"). */
    val onOpenFile: (FileItem) -> Unit = {},
    /** Asks to delete the selected items (the caller confirms first). */
    val onDelete: () -> Unit = {},
)

@Composable
fun FilePanel(
    side: PanelSide,
    state: PanelUiState,
    actions: PanelActions,
    focused: Boolean,
    modifier: Modifier = Modifier,
    /** Compact tabs layout: the selected tab above carries the stripe and joins this panel. */
    joinedTab: Boolean = false,
) {
    val accent = accentFor(side)
    val selectable = side == PanelSide.SOURCE
    val stripe by animateColorAsState(if (focused) accent else accent.copy(alpha = 0.28f), label = "panelStripe")
    Surface(
        modifier = modifier,
        shape = if (!joinedTab) RoundedCornerShape(8.dp) else RoundedCornerShape(
            topStart = if (side == PanelSide.SOURCE) 0.dp else 8.dp,
            topEnd = if (side == PanelSide.DESTINATION) 0.dp else 8.dp,
            bottomStart = 8.dp,
            bottomEnd = 8.dp,
        ),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.fillMaxSize()) {
            if (!joinedTab) Box(
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(stripe),
            )
            val search = state.search
            if (search != null) {
                SearchHeader(state, search, accent, actions)
            } else {
                PanelHeader(side, state, accent, actions, showLabel = !joinedTab)
            }
            if (state.path.isNotEmpty()) {
                Breadcrumbs(state, accent, actions)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                PanelContent(side, state, accent, selectable, actions)
                if (state.isLoading && state.items.isNotEmpty()) {
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = accent)
                }
            }
            AnimatedVisibility(
                visible = selectable && state.selection.isNotEmpty(),
                enter = expandVertically(),
                exit = shrinkVertically(),
            ) {
                SelectionBar(state, accent, actions)
            }
        }
    }
}

@Composable
private fun PanelHeader(side: PanelSide, state: PanelUiState, accent: Color, actions: PanelActions, showLabel: Boolean) {
    var sortOpen by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showLabel) {
            Text(
                sideLabel(side),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = accent,
                modifier = Modifier.padding(start = 4.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = "Pilih folder") { actions.onFocus(); actions.onPickFolder() }
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                state.rootDir?.name ?: "Pilih folder",
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.isReadOnly) {
                Icon(
                    Icons.Outlined.Lock,
                    contentDescription = "Hanya baca",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        if (state.currentDir != null) {
            IconButton(onClick = { actions.onFocus(); actions.onOpenSearch() }) {
                Icon(Icons.Filled.Search, contentDescription = "Cari file atau folder")
            }
            Box {
                IconButton(onClick = { actions.onFocus(); sortOpen = true }) {
                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Urutkan")
                }
                SortMenu(sortOpen, state.sort, onDismiss = { sortOpen = false }, onSort = actions.onSort)
            }
            Box {
                IconButton(onClick = { actions.onFocus(); moreOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Menu lainnya")
                }
                DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                    if (side == PanelSide.SOURCE) {
                        DropdownMenuItem(
                            text = { Text("Pilih semua") },
                            leadingIcon = { Icon(Icons.Filled.SelectAll, null) },
                            enabled = state.items.isNotEmpty(),
                            onClick = { moreOpen = false; actions.onSelectAll() },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Muat ulang") },
                        leadingIcon = { Icon(Icons.Filled.Refresh, null) },
                        onClick = { moreOpen = false; actions.onRefresh() },
                    )
                    DropdownMenuItem(
                        text = { Text("Folder baru") },
                        leadingIcon = { Icon(Icons.Filled.CreateNewFolder, null) },
                        enabled = !state.isReadOnly,
                        onClick = { moreOpen = false; actions.onNewFolder() },
                    )
                    DropdownMenuItem(
                        text = { Text("Ganti folder…") },
                        leadingIcon = { Icon(Icons.Outlined.FolderOpen, null) },
                        onClick = { moreOpen = false; actions.onPickFolder() },
                    )
                }
            }
        }
    }
}

@Composable
private fun SortMenu(expanded: Boolean, sort: SortOption, onDismiss: () -> Unit, onSort: (SortOption) -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        val fields = listOf(SortField.NAME to "Nama", SortField.SIZE to "Ukuran", SortField.DATE to "Tanggal")
        fields.forEach { (field, label) ->
            DropdownMenuItem(
                text = { Text(label) },
                trailingIcon = { if (sort.field == field) Icon(Icons.Filled.Check, null) },
                onClick = { onSort(sort.copy(field = field)); onDismiss() },
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text("Naik (A→Z, kecil→besar, lama→baru)") },
            trailingIcon = { if (sort.ascending) Icon(Icons.Filled.Check, null) },
            onClick = { onSort(sort.copy(ascending = true)); onDismiss() },
        )
        DropdownMenuItem(
            text = { Text("Turun") },
            trailingIcon = { if (!sort.ascending) Icon(Icons.Filled.Check, null) },
            onClick = { onSort(sort.copy(ascending = false)); onDismiss() },
        )
    }
}

@Composable
private fun Breadcrumbs(state: PanelUiState, accent: Color, actions: PanelActions) {
    val listState = rememberLazyListState()
    LaunchedEffect(state.path.size) {
        if (state.path.isNotEmpty()) listState.animateScrollToItem(state.path.lastIndex)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 2.dp, end = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { actions.onFocus(); actions.onNavigateUp() }, enabled = state.canGoUp) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali ke folder sebelumnya")
        }
        IconButton(onClick = { actions.onFocus(); actions.onGoToRoot() }, enabled = state.canGoUp) {
            Icon(Icons.Outlined.Home, contentDescription = "Ke root folder")
        }
        LazyRow(
            state = listState,
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            itemsIndexed(state.path, key = { i, item -> "$i:${item.documentId}" }) { index, crumb ->
                val isLast = index == state.path.lastIndex
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (index > 0) {
                        Icon(
                            Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        crumb.name,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isLast) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = !isLast) { actions.onFocus(); actions.onCrumb(index) }
                            .heightIn(min = 48.dp)
                            .wrapContentHeight(Alignment.CenterVertically)
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PanelContent(
    side: PanelSide,
    state: PanelUiState,
    accent: Color,
    selectable: Boolean,
    actions: PanelActions,
) {
    val error = state.error
    when {
        error != null -> ErrorState(error, state, actions)
        state.path.isEmpty() && (state.isRestoring || state.isLoading) -> CenteredLoader(accent)
        state.path.isEmpty() -> NoFolderState(side, accent, actions)
        state.search?.deep == true -> SearchResults(state.search, accent, actions)
        state.isLoading && state.items.isEmpty() -> CenteredLoader(accent)
        state.items.isEmpty() -> MessageState(
            icon = Icons.Outlined.Folder,
            title = "Folder kosong",
            body = if (side == PanelSide.DESTINATION) "Tekan Tempel untuk menaruh item di sini." else "Tidak ada file atau folder di sini.",
        )
        state.visibleItems.isEmpty() -> MessageState(
            icon = Icons.Outlined.SearchOff,
            title = "Tidak ada yang cocok di folder ini",
            body = "Tekan \"Cari di semua subfolder\" untuk mencari juga di dalam folder-folder di sini.",
        )
        else -> {
            val listState = rememberLazyListState()
            val shown = state.visibleItems
            LaunchedEffect(state.currentDir?.documentId) { listState.scrollToItem(0) }
            // After opening a search result, bring the found file into view.
            LaunchedEffect(state.focusUri, shown) {
                val index = shown.indexOfFirst { it.uri == state.focusUri }
                if (index >= 0) listState.scrollToItem(index)
            }
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                items(shown, key = { it.uri }) { item ->
                    val selected = item.uri in state.selection || item.uri == state.focusUri
                    FileRow(
                        item = item,
                        selected = selected,
                        selectable = selectable,
                        showDetails = state.showDetails,
                        accent = accent,
                        onClick = {
                            actions.onFocus()
                            // While picking items a tap keeps picking; otherwise it opens. Selecting is
                            // also always available from the checkbox and a long press.
                            when {
                                selectable && state.selection.isNotEmpty() && !item.isDirectory -> actions.onToggleSelection(item)
                                item.isDirectory -> actions.onOpenFolder(item)
                                ArchivePaths.canBrowse(item) -> actions.onOpenArchive(item)
                                else -> actions.onOpenFile(item)
                            }
                        },
                        onLongClick = {
                            actions.onFocus()
                            if (selectable) actions.onToggleSelection(item)
                        },
                        onToggleSelection = { actions.onFocus(); actions.onToggleSelection(item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectionBar(state: PanelUiState, accent: Color, actions: PanelActions) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${state.selection.size} dipilih",
            style = MaterialTheme.typography.labelLarge,
            color = accent,
            modifier = Modifier.weight(1f),
        )
        val deletable = state.selectedItems.isNotEmpty() && state.selectedItems.all { it.canDelete }
        IconButton(onClick = actions.onDelete, enabled = deletable) {
            Icon(
                Icons.Outlined.Delete,
                contentDescription = "Hapus item yang dipilih",
                tint = if (deletable) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            )
        }
        TextButton(onClick = actions.onSelectAll) { Text("Semua") }
        TextButton(onClick = actions.onClearSelection) { Text("Batal") }
    }
}

@Composable
internal fun CenteredLoader(accent: Color) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = accent)
    }
}

@Composable
private fun NoFolderState(side: PanelSide, accent: Color, actions: PanelActions) {
    val body = if (side == PanelSide.SOURCE) {
        "Pilih folder yang berisi file atau folder yang ingin disalin atau dipindahkan."
    } else {
        "Pilih folder tujuan tempat item akan ditempel."
    }
    MessageState(icon = Icons.Outlined.FolderOpen, title = "Belum ada folder", body = body) {
        Button(
            onClick = { actions.onFocus(); actions.onPickFolder() },
            colors = ButtonDefaults.buttonColors(containerColor = accent),
        ) { Text("Pilih folder") }
    }
}

@Composable
private fun ErrorState(error: PanelError, state: PanelUiState, actions: PanelActions) {
    val icon = if (error is PanelError.Unavailable) Icons.Outlined.FolderOff else Icons.Outlined.ErrorOutline
    val title = when (error) {
        is PanelError.PermissionLost -> "Akses ditolak"
        is PanelError.Unavailable -> "Folder tidak tersedia"
        is PanelError.Generic -> "Gagal membuka folder"
    }
    MessageState(icon = icon, title = title, body = error.message) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (error) {
                is PanelError.PermissionLost -> Button(onClick = actions.onPickFolder) { Text("Pilih ulang folder") }
                is PanelError.Unavailable -> {
                    if (state.canGoUp) OutlinedButton(onClick = actions.onGoToRoot) { Text("Ke root") }
                    Button(onClick = actions.onPickFolder) { Text("Pilih folder") }
                }
                is PanelError.Generic -> {
                    if (state.path.isNotEmpty()) OutlinedButton(onClick = actions.onRefresh) { Text("Coba lagi") }
                    Button(onClick = actions.onPickFolder) { Text("Pilih folder") }
                }
            }
        }
    }
}

@Composable
internal fun MessageState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            action()
        }
    }
}
