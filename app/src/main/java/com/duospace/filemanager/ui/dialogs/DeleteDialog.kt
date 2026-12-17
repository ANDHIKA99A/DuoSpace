package com.duospace.filemanager.ui.dialogs

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.duospace.filemanager.domain.model.FileItem

/** Confirms a permanent delete; files do not go to a trash, so the dialog says so plainly. */
@Composable
fun DeleteDialog(items: List<FileItem>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val folders = items.count { it.isDirectory }
    val files = items.size - folders
    val title = if (items.size == 1) "Hapus \"${items[0].name}\"?" else {
        val parts = buildList {
            if (folders > 0) add("$folders folder")
            if (files > 0) add("$files file")
        }.joinToString(" dan ")
        "Hapus $parts?"
    }
    val body = buildString {
        if (items.size > 1) {
            append(items.take(5).joinToString { it.name })
            if (items.size > 5) append(", dan ${items.size - 5} lainnya")
            append(".\n\n")
        }
        if (folders > 0) append("Folder dihapus beserta seluruh isinya. ")
        append("File tidak masuk tempat sampah dan tidak bisa dikembalikan.")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Hapus") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}
