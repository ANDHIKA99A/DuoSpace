package com.duospace.filemanager.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.duospace.filemanager.domain.model.ClipboardState
import com.duospace.filemanager.domain.model.OperationPhase
import com.duospace.filemanager.domain.model.OperationProgress
import com.duospace.filemanager.domain.model.TransferMode
import com.duospace.filemanager.util.Formatters

private val ButtonShape = RoundedCornerShape(10.dp)

@Composable
fun ActionBar(
    clipboard: ClipboardState?,
    running: Boolean,
    progress: OperationProgress,
    selectionCount: Int,
    canPaste: Boolean,
    destinationName: String?,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onPaste: () -> Unit,
    onClearClipboard: () -> Unit,
    onCancel: () -> Unit,
) {
    // The clipboard may be emptied when a paste starts; keep the route's origin on screen.
    var lastSource by remember { mutableStateOf("") }
    if (clipboard != null) lastSource = clipboard.sourceLabel

    // Short screens (phone landscape): status and buttons share one row so the panels keep their height.
    val compact = LocalConfiguration.current.screenHeightDp < 480

    val status: @Composable (Modifier) -> Unit = { modifier ->
        AnimatedContent(
            modifier = modifier,
            targetState = when {
                running -> 2
                clipboard != null -> 1
                else -> 0
            },
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "statusArea",
        ) { mode ->
            when (mode) {
                2 -> OperationProgressCard(progress, lastSource, onCancel)
                1 -> if (clipboard != null) ClipboardInfo(clipboard, destinationName, onClearClipboard)
                else -> Text(
                    if (selectionCount > 0) "$selectionCount item dipilih. Tekan Salin atau Pindah."
                    else "Pilih item di Sumber, tekan Salin atau Pindah, buka folder di Tujuan, lalu Tempel.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
        }
    }
    val buttons: @Composable (Modifier) -> Unit = { modifier ->
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SourceButton("Salin", Icons.Outlined.ContentCopy, enabled = selectionCount > 0 && !running, onClick = onCopy, modifier = Modifier.weight(1f))
            SourceButton("Pindah", Icons.AutoMirrored.Outlined.DriveFileMove, enabled = selectionCount > 0 && !running, onClick = onMove, modifier = Modifier.weight(1f))
            Button(
                onClick = onPaste,
                enabled = canPaste,
                shape = ButtonShape,
                modifier = Modifier
                    .weight(1.2f)
                    .height(48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                ),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Icon(Icons.Outlined.ContentPaste, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Tempel")
            }
        }
    }

    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val padded = Modifier
                .navigationBarsPadding()
                .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp)
            if (compact) {
                Row(padded, verticalAlignment = Alignment.CenterVertically) {
                    status(Modifier.weight(1f))
                    Spacer(Modifier.width(16.dp))
                    buttons(Modifier.widthIn(max = 380.dp))
                }
            } else {
                Column(padded) {
                    status(Modifier)
                    Spacer(Modifier.height(10.dp))
                    buttons(Modifier)
                }
            }
        }
    }
}

@Composable
private fun SourceButton(label: String, icon: ImageVector, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shape = ButtonShape,
        modifier = modifier.height(48.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) {
        Icon(icon, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label)
    }
}

/**
 * The route the items travel: source folder (amber) to destination folder (cyan).
 * Dashed while waiting for Paste; during a transfer the line fills from the source end.
 */
@Composable
fun RouteRail(from: String, to: String, fraction: Float?, modifier: Modifier = Modifier) {
    val amber = MaterialTheme.colorScheme.primary
    val cyan = MaterialTheme.colorScheme.secondary
    val track = MaterialTheme.colorScheme.outlineVariant
    val filled by animateFloatAsState(fraction ?: 0f, label = "routeFill")
    val description = buildString {
        append("Dari $from ke $to")
        if (fraction != null) append(", ${(fraction * 100).toInt()} persen")
    }
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            from,
            style = MaterialTheme.typography.labelLarge,
            color = amber,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 140.dp),
        )
        Canvas(
            Modifier
                .weight(1f)
                .height(14.dp)
                .padding(horizontal = 10.dp),
        ) {
            val y = size.height / 2
            val stroke = 2.dp.toPx()
            val head = 6.dp.toPx()
            val end = size.width - stroke
            val gradient = Brush.horizontalGradient(listOf(amber, cyan), startX = 0f, endX = end)
            if (fraction == null) {
                drawLine(
                    gradient, Offset(0f, y), Offset(end, y), stroke,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
                )
            } else {
                drawLine(track, Offset(0f, y), Offset(end, y), stroke, cap = StrokeCap.Round)
                val x = end * filled
                if (x > 0f) drawLine(gradient, Offset(0f, y), Offset(x, y), stroke * 1.5f, cap = StrokeCap.Round)
                drawCircle(gradient, radius = stroke * 2f, center = Offset(x.coerceAtLeast(stroke * 2f), y))
            }
            val tipColor = if (fraction == null || filled >= 1f) cyan else track
            drawLine(tipColor, Offset(end - head, y - head * 0.75f), Offset(end, y), stroke, cap = StrokeCap.Round)
            drawLine(tipColor, Offset(end - head, y + head * 0.75f), Offset(end, y), stroke, cap = StrokeCap.Round)
        }
        Text(
            to,
            style = MaterialTheme.typography.labelLarge,
            color = cyan,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 140.dp),
        )
    }
}

@Composable
private fun ClipboardInfo(clipboard: ClipboardState, destinationName: String?, onClear: () -> Unit) {
    val isMove = clipboard.mode == TransferMode.MOVE
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            RouteRail(clipboard.sourceLabel, destinationName ?: "pilih tujuan", fraction = null)
            Spacer(Modifier.height(4.dp))
            val parts = buildList {
                if (clipboard.folderCount > 0) add("${clipboard.folderCount} folder")
                if (clipboard.fileCount > 0) add("${clipboard.fileCount} file")
            }.joinToString(", ")
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    "${if (isMove) "Pindah" else "Salin"} $parts",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    clipboard.items.joinToString { it.name },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onClear) { Icon(Icons.Filled.Close, contentDescription = "Batalkan item yang disiapkan") }
    }
}

@Composable
fun OperationProgressCard(progress: OperationProgress, sourceName: String, onCancel: () -> Unit) {
    val verb = if (progress.mode == TransferMode.MOVE) "Memindahkan" else "Menyalin"
    val fraction = progress.fraction
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RouteRail(
                from = sourceName.ifEmpty { "Sumber" },
                to = progress.destinationName,
                fraction = fraction,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onCancel,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            ) { Text("Batal") }
        }
        val status = when (progress.phase) {
            OperationPhase.PREPARING, OperationPhase.SCANNING -> "Menghitung item… ${progress.currentName}"
            OperationPhase.WAITING_FOR_USER -> "Menunggu keputusan Anda"
            OperationPhase.FINISHING -> "Menyelesaikan…"
            OperationPhase.TRANSFERRING -> "$verb ${progress.currentName}"
        }
        Text(
            status,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (progress.totalFiles >= 0) {
            Row {
                Text(
                    "${progress.processedFiles} / ${progress.totalFiles} file",
                    style = MaterialTheme.typography.labelMedium,
                )
                if (progress.totalBytes > 0) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "${Formatters.size(progress.processedBytes)} / ${Formatters.size(progress.totalBytes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (fraction != null) {
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${(fraction * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }
    }
}
