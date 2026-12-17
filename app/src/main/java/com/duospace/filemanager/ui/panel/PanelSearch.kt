package com.duospace.filemanager.ui.panel

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ManageSearch
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.duospace.filemanager.domain.usecase.SearchFilesUseCase
import com.duospace.filemanager.domain.usecase.SearchHit
import com.duospace.filemanager.ui.browser.fileVisual
import com.duospace.filemanager.ui.browser.resolvedTint
import com.duospace.filemanager.viewmodel.PanelUiState
import com.duospace.filemanager.viewmodel.SearchState

/** Replaces the panel header while searching: back, the query field, and a status line. */
@Composable
internal fun SearchHeader(state: PanelUiState, search: SearchState, accent: Color, actions: PanelActions) {
    // Local text state keeps typing smooth; every change is pushed to the view model at once.
    var text by rememberSaveable { mutableStateOf(search.query) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Column(Modifier.fillMaxWidth().padding(start = 2.dp, end = 8.dp, top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { actions.onFocus(); actions.onCloseSearch() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Tutup pencarian")
            }
            TextField(
                value = text,
                onValueChange = {
                    text = it
                    actions.onFocus()
                    actions.onSearchQuery(it)
                },
                placeholder = {
                    Text(
                        "Cari di ${state.currentDir?.name.orEmpty()}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { actions.onSearchSubfolders() }),
                trailingIcon = if (text.isNotEmpty()) {
                    {
                        IconButton(onClick = { text = ""; actions.onSearchQuery("") }) {
                            Icon(Icons.Filled.Close, contentDescription = "Hapus teks pencarian")
                        }
                    }
                } else {
                    null
                },
                shape = RoundedCornerShape(10.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = accent,
                ),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester),
            )
        }
        SearchStatus(state, search, accent, actions)
    }
}

@Composable
private fun SearchStatus(state: PanelUiState, search: SearchState, accent: Color, actions: PanelActions) {
    val query = search.query.trim()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            !search.deep -> {
                Text(
                    if (query.isEmpty()) "Ketik nama file atau folder" else "${state.visibleItems.size} cocok di folder ini",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { actions.onFocus(); actions.onSearchSubfolders() },
                    enabled = query.isNotEmpty(),
                    colors = ButtonDefaults.textButtonColors(contentColor = accent),
                ) {
                    Icon(Icons.Outlined.ManageSearch, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Cari di semua subfolder")
                }
            }
            search.running -> {
                CircularProgressIndicator(Modifier.size(16.dp), color = accent, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    "Mencari… ${search.scannedFolders} folder diperiksa, ${search.hits.size} ditemukan",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { actions.onFocus(); actions.onStopSearch() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                ) { Text("Berhenti") }
            }
            else -> {
                val summary = buildString {
                    append("${search.hits.size} ditemukan di ${search.scannedFolders} folder")
                    if (search.truncated) append(", dibatasi ${SearchFilesUseCase.MAX_RESULTS} hasil pertama")
                    if (search.skippedFolders > 0) append(", ${search.skippedFolders} folder tidak bisa dibuka")
                }
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { actions.onFocus(); actions.onSearchQuery(search.query) },
                    colors = ButtonDefaults.textButtonColors(contentColor = accent),
                ) { Text("Folder ini saja") }
            }
        }
    }
}

/** Results of a subfolder search; tapping one opens the folder that holds it. */
@Composable
internal fun SearchResults(search: SearchState, accent: Color, actions: PanelActions) {
    val baseName = search.basePath.lastOrNull()?.name.orEmpty()
    when {
        search.hits.isEmpty() && search.running -> CenteredLoader(accent)
        search.hits.isEmpty() && search.error != null -> MessageState(
            icon = Icons.Outlined.ErrorOutline,
            title = "Pencarian gagal",
            body = search.error,
        )
        search.hits.isEmpty() -> MessageState(
            icon = Icons.Outlined.SearchOff,
            title = "Tidak ditemukan",
            body = "Tidak ada file atau folder dengan nama \"${search.query.trim()}\" di $baseName dan semua subfoldernya.",
        )
        else -> LazyColumn(Modifier.fillMaxSize()) {
            items(search.hits, key = { it.item.uri }) { hit ->
                SearchHitRow(hit, search.query.trim(), baseName, accent) {
                    actions.onFocus()
                    actions.onOpenHit(hit)
                }
            }
        }
    }
}

@Composable
private fun SearchHitRow(hit: SearchHit, query: String, baseName: String, accent: Color, onClick: () -> Unit) {
    val visual = fileVisual(hit.item)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClickLabel = if (hit.item.isDirectory) "Buka folder" else "Buka lokasi file", onClick = onClick)
            .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(visual.icon, contentDescription = null, tint = resolvedTint(visual), modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                highlight(hit.item.name, query, accent),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "di ${hit.location.ifEmpty { baseName }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
        )
    }
}

/** The matched part of the name in the panel colour, so it is clear why a row is listed. */
private fun highlight(name: String, query: String, accent: Color): AnnotatedString {
    val start = if (query.isEmpty()) -1 else name.lowercase().indexOf(query.lowercase())
    if (start < 0) return AnnotatedString(name)
    return buildAnnotatedString {
        append(name.substring(0, start))
        withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold)) {
            append(name.substring(start, start + query.length))
        }
        append(name.substring(start + query.length))
    }
}
