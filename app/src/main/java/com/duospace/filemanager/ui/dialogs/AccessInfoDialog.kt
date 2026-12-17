package com.duospace.filemanager.ui.dialogs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Explains which folders Android 11+ does not let apps pick, and what to use instead. */
@Composable
fun AccessInfoDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Info, contentDescription = null) },
        title = { Text("Folder yang tidak bisa dipilih") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Para("Sejak Android 11, sistem tidak mengizinkan aplikasi memilih folder berikut lewat pemilih folder:")
                Bullet("Root penyimpanan internal dan root kartu SD")
                Bullet("Folder Download itu sendiri (subfolder di dalamnya tetap boleh)")
                Bullet("Android/data dan Android/obb beserta seluruh isinya")
                Spacer(Modifier.height(10.dp))
                Para("Pemilih folder biasa (SAF) tidak bisa membuka folder di atas. Izin \"Kelola semua file\" pun tidak membuka Android/data.")
                Spacer(Modifier.height(10.dp))
                Text("Android/data dan Android/obb", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Para("Gunakan entri Android/data atau Android/obb di pemilih folder. DuoSpace membukanya lewat Shizuku: akses shell (setara ADB) yang Anda aktifkan sendiri lewat Wireless debugging, tanpa root.")
                Spacer(Modifier.height(10.dp))
                Text("Alternatif yang diizinkan", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Bullet("Pilih subfolder, misalnya Download/Data Mod, atau folder seperti Documents, Pictures, Music.")
                Bullet("Di pemilih folder, buat folder baru (mis. Documents/Game), lalu pilih folder itu.")
                Bullet("Tanpa Shizuku: gunakan fitur impor/ekspor aplikasi tersebut atau salin lewat komputer (USB).")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Mengerti") } },
    )
}

@Composable
private fun Para(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Bullet(text: String) {
    Text("•  $text", style = MaterialTheme.typography.bodyMedium, modifier = Modifier)
    Spacer(Modifier.height(2.dp))
}
