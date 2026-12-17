package com.duospace.filemanager.ui.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.duospace.filemanager.domain.model.ConflictChoice
import com.duospace.filemanager.domain.model.ConflictInfo
import com.duospace.filemanager.util.Formatters

/** Asked whenever a pasted name already exists. Cannot be dismissed without a decision. */
@Composable
fun ConflictDialog(info: ConflictInfo, onChoice: (ConflictChoice) -> Unit, onCancelOperation: () -> Unit) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
    ) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
            ) {
                Icon(
                    Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    if (info.sourceIsDirectory) "Folder sudah ada" else "File sudah ada",
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "\"${info.name}\" sudah ada di \"${info.destinationName}\".",
                    style = MaterialTheme.typography.bodyMedium,
                )
                when {
                    info.isSameItem -> Note("Ini adalah item yang sama dengan sumbernya, jadi hanya bisa dilewati atau disalin dengan nama baru.")
                    info.sourceIsDirectory != info.existingIsDirectory ->
                        Note("Yang ada di tujuan adalah ${if (info.existingIsDirectory) "folder" else "file"}, jadi tidak bisa diganti.")
                    info.isFolderMerge ->
                        Note("Ganti akan menggabungkan isi folder. File dengan nama sama di dalamnya akan ditanyakan lagi.")
                }
                Spacer(Modifier.height(14.dp))
                Compare("Sumber (baru)", info.sourceIsDirectory, info.sourceSize, info.sourceModified)
                Spacer(Modifier.height(6.dp))
                Compare("Sudah ada", info.existingIsDirectory, info.existingSize, info.existingModified)
                Spacer(Modifier.height(18.dp))

                if (info.canReplace) {
                    Button(onClick = { onChoice(ConflictChoice.REPLACE) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.FileCopy, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (info.isFolderMerge) "Ganti (gabungkan folder)" else "Ganti")
                    }
                    Spacer(Modifier.height(8.dp))
                }
                FilledTonalButton(onClick = { onChoice(ConflictChoice.RENAME) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.DriveFileRenameOutline, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Beri nama baru (simpan keduanya)")
                }
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(onClick = { onChoice(ConflictChoice.SKIP) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.SkipNext, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Lewati")
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (info.canReplace) {
                        OutlinedButton(onClick = { onChoice(ConflictChoice.REPLACE_ALL) }, modifier = Modifier.weight(1f)) {
                            Text("Ganti semua")
                        }
                    }
                    OutlinedButton(onClick = { onChoice(ConflictChoice.SKIP_ALL) }, modifier = Modifier.weight(1f)) {
                        Text("Lewati semua")
                    }
                }
                Spacer(Modifier.height(4.dp))
                androidx.compose.material3.TextButton(
                    onClick = onCancelOperation,
                    modifier = Modifier.align(Alignment.End),
                ) { Text("Batalkan operasi") }
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Spacer(Modifier.height(6.dp))
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Compare(label: String, isDir: Boolean, size: Long, modified: Long) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                val detail = buildList {
                    add(if (isDir) "Folder" else Formatters.size(size))
                    Formatters.date(modified).takeIf { it.isNotEmpty() }?.let { add(it) }
                }.joinToString(", ")
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
