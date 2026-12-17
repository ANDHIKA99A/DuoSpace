package com.duospace.filemanager.ui.browser

import com.duospace.filemanager.util.ArchivePaths
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.util.Formatters

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRow(
    item: FileItem,
    selected: Boolean,
    selectable: Boolean,
    showDetails: Boolean,
    accent: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visual = fileVisual(item)
    val tint = resolvedTint(visual)
    val background by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent, label = "rowBackground",
    )
    val marker by animateColorAsState(
        if (selected) accent else Color.Transparent, label = "rowMarker",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .background(background)
            .drawBehind { drawRect(marker, size = Size(3.dp.toPx(), size.height)) }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(visual.icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (item.isDirectory) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showDetails) {
                Row {
                    val date = Formatters.date(item.lastModified)
                    Text(
                        if (item.isDirectory) "Folder" else Formatters.size(item.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    if (date.isNotEmpty()) {
                        Spacer(Modifier.width(12.dp))
                        Text(
                            date,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (selectable) {
            Checkbox(
                checked = selected,
                onCheckedChange = { onToggleSelection() },
                colors = CheckboxDefaults.colors(
                    checkedColor = accent,
                    checkmarkColor = MaterialTheme.colorScheme.surface,
                    uncheckedColor = MaterialTheme.colorScheme.outline,
                ),
            )
        } else if (item.isDirectory || ArchivePaths.canBrowse(item)) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
    }
}

/** Theme-aware icon colour: folders use onSurfaceVariant; type tints are darkened on the light theme. */
@Composable
fun resolvedTint(visual: FileVisual): Color {
    val lightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    return when {
        visual.tint == Color.Unspecified -> MaterialTheme.colorScheme.onSurfaceVariant
        // Shared tints are tuned for dark panels; darken them to keep 3:1 on the light theme.
        lightSurface -> lerp(visual.tint, Color.Black, 0.35f)
        else -> visual.tint
    }
}
