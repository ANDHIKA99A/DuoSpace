package com.duospace.filemanager.ui.dialogs

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.duospace.filemanager.data.shizuku.ShizukuStatus

fun shizukuStatusLabel(status: ShizukuStatus): String = when (status) {
    ShizukuStatus.READY -> "Aktif, siap dipakai"
    ShizukuStatus.NO_PERMISSION -> "Berjalan, perlu izin untuk DuoSpace"
    ShizukuStatus.NOT_RUNNING -> "Terpasang, belum berjalan"
    ShizukuStatus.NOT_INSTALLED -> "Belum terpasang"
    ShizukuStatus.UNSUPPORTED -> "Versi terlalu lama"
}

/** How to get Shizuku running so DuoSpace can open Android/data and Android/obb. */
@Composable
fun ShizukuHelpDialog(
    status: ShizukuStatus,
    launchIntent: Intent?,
    onRequestPermission: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Bolt, contentDescription = null) },
        title = { Text("Akses Android/data via Shizuku") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Status: ${shizukuStatusLabel(status)}", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Android 11+ menutup Android/data dan Android/obb untuk aplikasi biasa. Shizuku memberi DuoSpace " +
                        "akses setara ADB (shell) yang Anda aktifkan sendiri, tanpa root.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(10.dp))
                Step("1. Pasang Shizuku dari Play Store atau GitHub (RikkaApps/Shizuku).")
                Step("2. Sambungkan ke Wi-Fi, lalu aktifkan Opsi pengembang → Debugging nirkabel.")
                Step("3. Di Shizuku tekan Pairing (cukup sekali, masukkan kode dari Debugging nirkabel), lalu tekan Start.")
                Step("4. Kembali ke DuoSpace, buka Android/data, lalu izinkan DuoSpace di jendela Shizuku.")
                Spacer(Modifier.height(8.dp))
                Text(
                    "Setelah HP restart, Shizuku perlu di-Start lagi. Perubahan file game online bisa terdeteksi " +
                        "anti-cheat dan berisiko akun diblokir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            when (status) {
                ShizukuStatus.NO_PERMISSION -> TextButton(onClick = { onRequestPermission(); onDismiss() }) { Text("Beri izin") }
                ShizukuStatus.NOT_INSTALLED -> TextButton(onClick = {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }) { Text("Pasang Shizuku") }
                else -> if (launchIntent != null) {
                    TextButton(onClick = { context.startActivity(launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
                        Text("Buka Shizuku")
                    }
                } else {
                    TextButton(onClick = onDismiss) { Text("Tutup") }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Tutup") } },
    )
}

@Composable
private fun Step(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(4.dp))
}
