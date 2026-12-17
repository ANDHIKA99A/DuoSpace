package com.duospace.filemanager.ui.dialogs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.duospace.filemanager.domain.model.OperationResult
import com.duospace.filemanager.domain.model.OperationStatus
import com.duospace.filemanager.domain.model.TransferMode
import com.duospace.filemanager.util.Formatters

@Composable
fun OperationResultDialog(result: OperationResult, onDismiss: () -> Unit) {
    val verb = if (result.mode == TransferMode.MOVE) "Pemindahan" else "Penyalinan"
    val (icon, tint, title) = when (result.status) {
        OperationStatus.SUCCESS -> Triple(Icons.Outlined.CheckCircle, MaterialTheme.colorScheme.tertiary, "$verb selesai")
        OperationStatus.PARTIAL -> Triple(Icons.Outlined.WarningAmber, MaterialTheme.colorScheme.secondary, "$verb selesai sebagian")
        OperationStatus.CANCELLED -> Triple(Icons.Outlined.Block, MaterialTheme.colorScheme.onSurfaceVariant, "$verb dibatalkan")
        OperationStatus.FAILED -> Triple(Icons.Outlined.ErrorOutline, MaterialTheme.colorScheme.error, "$verb gagal")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(icon, contentDescription = null, tint = tint) },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                result.message?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(10.dp))
                }
                val action = if (result.mode == TransferMode.MOVE) "dipindahkan" else "disalin"
                Line("Tujuan", result.destinationName)
                Line("File $action", "${result.filesTransferred}")
                if (result.foldersCreated > 0) Line("Folder dibuat", "${result.foldersCreated}")
                Line("Ukuran data", Formatters.size(result.bytesTransferred))
                if (result.replaced > 0) Line("Diganti", "${result.replaced}")
                if (result.renamed > 0) Line("Diberi nama baru", "${result.renamed}")
                if (result.skipped > 0) Line("Dilewati", "${result.skipped}")
                val working = (result.durationMillis - result.waitingMillis).coerceAtLeast(0)
                Line("Durasi", Formatters.duration(working))
                if (result.waitingMillis >= 1000) {
                    Line("Menunggu pilihan Anda", Formatters.duration(result.waitingMillis))
                }
                if (result.errors.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text("Masalah (${result.errors.size}):", style = MaterialTheme.typography.titleSmall)
                    result.errors.take(MAX_ERRORS).forEach { err ->
                        Spacer(Modifier.height(6.dp))
                        Text(err.path, style = MaterialTheme.typography.labelLarge)
                        Text(err.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (result.errors.size > MAX_ERRORS) {
                        Spacer(Modifier.height(6.dp))
                        Text("…dan ${result.errors.size - MAX_ERRORS} lainnya", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tutup") } },
    )
}

private const val MAX_ERRORS = 8

@Composable
private fun Line(label: String, value: String) {
    Text("$label: $value", style = MaterialTheme.typography.bodyMedium)
}
