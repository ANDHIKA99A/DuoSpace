package com.duospace.filemanager.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.duospace.filemanager.data.shizuku.ShizukuStatus
import com.duospace.filemanager.domain.model.PanelSide
import com.duospace.filemanager.domain.model.StorageRoot
import com.duospace.filemanager.ui.theme.accentFor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RootPickerSheet(
    side: PanelSide,
    roots: List<StorageRoot>,
    shellRoots: List<StorageRoot>,
    shizukuStatus: ShizukuStatus,
    currentTreeUri: String?,
    onSelect: (StorageRoot) -> Unit,
    onSelectShell: (StorageRoot) -> Unit,
    onAddFolder: () -> Unit,
    onShowAccessInfo: () -> Unit,
    onDismiss: () -> Unit,
) {
    val accent = accentFor(side)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Text(
                if (side == PanelSide.SOURCE) "Folder Sumber" else "Folder Tujuan",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Text(
                "Folder yang sudah diberi akses. Tambahkan folder baru lewat pemilih folder Android.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            if (roots.isEmpty()) {
                Text(
                    "Belum ada folder. Tekan \"Tambah folder\" untuk memilih.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(20.dp),
                )
            } else {
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(roots, key = { it.treeUri }) { root ->
                        RootRow(root, root.treeUri == currentTreeUri, accent) { onSelect(root) }
                    }
                }
            }
            Text(
                "Akses penuh lewat Shizuku: ${shizukuStatusLabel(shizukuStatus)}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 2.dp),
            )
            shellRoots.forEach { root ->
                RootRow(root, root.treeUri == currentTreeUri, accent, accessLabel = if (shizukuStatus == ShizukuStatus.READY) "Baca & tulis via Shizuku" else "Butuh Shizuku") {
                    onSelectShell(root)
                }
            }
            Button(
                onClick = onAddFolder,
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Tambah folder (SAF)")
            }
            TextButton(onClick = onShowAccessInfo, modifier = Modifier.padding(horizontal = 12.dp)) {
                Icon(Icons.Outlined.Info, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Android/data atau Download tidak bisa dipilih?")
            }
        }
    }
}

@Composable
private fun RootRow(
    root: StorageRoot,
    isCurrent: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    accessLabel: String? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = root.isAvailable, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accent.copy(alpha = if (isCurrent) 0.25f else 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (root.isAvailable) Icons.Outlined.Folder else Icons.Outlined.FolderOff,
                contentDescription = null,
                tint = if (root.isAvailable) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(root.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                root.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val access = accessLabel ?: when {
                !root.isAvailable -> "Tidak tersedia"
                root.canWrite -> "Baca & tulis"
                else -> "Hanya baca"
            }
            Text(access, style = MaterialTheme.typography.labelSmall, color = if (root.isAvailable) accent else MaterialTheme.colorScheme.error)
        }
        if (isCurrent) Text("Aktif", style = MaterialTheme.typography.labelSmall, color = accent)
    }
}
