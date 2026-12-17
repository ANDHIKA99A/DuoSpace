package com.duospace.filemanager.ui.share

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Laptop
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.duospace.filemanager.share.LaptopShareState
import com.duospace.filemanager.share.ShareLogEntry
import com.duospace.filemanager.share.TransferStatus
import com.duospace.filemanager.viewmodel.AppViewModelFactory
import com.duospace.filemanager.viewmodel.LaptopShareViewModel
import com.duospace.filemanager.viewmodel.SharedFolderInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LaptopShareScreen(
    onBack: () -> Unit,
    vm: LaptopShareViewModel = viewModel(factory = AppViewModelFactory),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val uploads by vm.uploadsAllowed.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.loadFolders()
        vm.refreshAddresses()
    }
    // The notification carries the address and PIN; ask once, then start either way.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.start() }
    fun start() {
        val needsAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsAsk) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.start()
    }
    LaunchedEffect(state.running) { if (state.running) vm.dismissError() }

    LaptopShareContent(
        state = state,
        folders = folders,
        uploadsAllowed = uploads,
        error = error,
        onBack = onBack,
        onStart = ::start,
        onStop = vm::stop,
        onUploadsAllowedChange = vm::setUploadsAllowed,
    )
}

/** Stateless body of the screen, so it can be rendered in tests without a server. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LaptopShareContent(
    state: LaptopShareState,
    folders: List<SharedFolderInfo>?,
    uploadsAllowed: Boolean,
    error: String?,
    onBack: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onUploadsAllowedChange: (Boolean) -> Unit,
) {
    val uploads = uploadsAllowed
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sambung ke laptop") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.running) {
                item { ConnectCard(state) }
                if (state.transfers.isNotEmpty()) {
                    item { SectionTitle("Sedang berjalan") }
                    items(state.transfers) { TransferRow(it) }
                }
                item { KeepOpenNote() }
            } else {
                item { IntroCard() }
                state.stopReason?.let { reason -> item { Note(reason) } }
            }
            error?.let { msg -> item { ErrorNote(msg) } }

            item {
                SwitchRow(
                    title = "Laptop boleh mengubah file di HP",
                    subtitle = if (uploads) "Laptop bisa mengirim file, membuat folder, dan menghapus" else "Laptop hanya bisa melihat dan mengunduh",
                    checked = uploads,
                    onChange = onUploadsAllowedChange,
                )
            }

            item { SectionTitle("Folder yang bisa dibuka laptop") }
            when {
                folders == null -> item { Note("Memuat…") }
                folders!!.isEmpty() -> item { Note("Belum ada folder. Pilih folder di panel Sumber atau Tujuan dulu, lalu kembali ke sini.") }
                else -> items(folders!!) { FolderRow(it) }
            }

            if (state.running && state.log.isNotEmpty()) {
                item { SectionTitle("Aktivitas") }
                items(state.log) { LogRow(it) }
            }

            item {
                Spacer(Modifier.height(4.dp))
                if (state.running) {
                    OutlinedButton(
                        onClick = onStop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Berhenti", style = MaterialTheme.typography.titleMedium) }
                } else {
                    Button(
                        onClick = onStart,
                        enabled = !folders.isNullOrEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                        ),
                    ) { Text("Mulai", style = MaterialTheme.typography.titleMedium) }
                }
            }
            item {
                Text(
                    "Berhenti otomatis setelah 15 menit tanpa aktivitas. Siapa pun di WiFi yang sama yang tahu alamat dan PIN " +
                        "bisa membuka folder di atas, jadi jangan bagikan PIN-nya.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun IntroCard() {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(20.dp),
    ) {
        Route(Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
        Text("Buka file HP dari browser laptop", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(
            "Tanpa kabel dan tanpa instal apa pun di laptop. HP dan laptop harus tersambung ke WiFi yang sama, " +
                "atau laptop tersambung ke hotspot HP ini.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Phone (amber, where files leave) - - -> laptop (cyan), like the route line in the action bar. */
@Composable
private fun Route(modifier: Modifier = Modifier) {
    val amber = MaterialTheme.colorScheme.primary
    val cyan = MaterialTheme.colorScheme.secondary
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = "HP ke laptop" }, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.PhoneAndroid, contentDescription = null, tint = amber, modifier = Modifier.size(36.dp))
        Canvas(
            Modifier
                .weight(1f)
                .height(12.dp)
                .padding(horizontal = 10.dp),
        ) {
            val y = size.height / 2
            drawLine(
                brush = Brush.horizontalGradient(listOf(amber, cyan)),
                start = Offset(0f, y), end = Offset(size.width, y), strokeWidth = 3.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())),
            )
        }
        Icon(Icons.Outlined.Laptop, contentDescription = null, tint = cyan, modifier = Modifier.size(40.dp))
    }
}

@Composable
private fun ConnectCard(state: LaptopShareState) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(20.dp),
    ) {
        Text("Di laptop, buka browser lalu ketik:", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        val first = state.addresses.firstOrNull()
        SelectionContainer {
            Text(
                first?.let { state.url(it).removePrefix("http://") } ?: "—",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.secondary,
            )
        }
        if (first != null) {
            Text(first.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        for (other in state.addresses.drop(1)) {
            Spacer(Modifier.height(4.dp))
            SelectionContainer {
                Text(
                    "atau ${state.url(other).removePrefix("http://")} (${other.label})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        Spacer(Modifier.height(18.dp))
        Text("Kode PIN", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            state.pin.chunked(3).joinToString(" "),
            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 4.sp),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { contentDescription = "Kode PIN ${state.pin.toList().joinToString(" ")}" },
        )

        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val connected = state.clients.isNotEmpty()
            Box(
                Modifier
                    .size(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (connected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                if (connected) "Tersambung: ${state.clients.joinToString(", ")}" else "Menunggu laptop…",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun TransferRow(t: TransferStatus) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (t.incoming) Icons.Outlined.Download else Icons.Outlined.Upload,
                contentDescription = if (t.incoming) "Menerima dari laptop" else "Mengirim ke laptop",
                tint = if (t.incoming) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(t.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            t.fraction?.let {
                Spacer(Modifier.width(8.dp))
                Text("${(it * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
            }
        }
        Spacer(Modifier.height(8.dp))
        val fraction = t.fraction
        if (fraction != null) {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(6.dp))
        Text(t.summary(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Some OEM builds (seen on Infinix HiOS) kill the whole process, foreground service included,
 * when the task is swiped away from Recents, so the user has to be told.
 */
@Composable
private fun KeepOpenNote() {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            "Jangan tutup DuoSpace dari daftar aplikasi terbaru selama tersambung. Di beberapa HP, sambungan ke laptop ikut putus. " +
                "Tekan Home saja, atau kunci DuoSpace di daftar itu.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ErrorNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(14.dp),
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun FolderRow(folder: SharedFolderInfo) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(folder.name, style = MaterialTheme.typography.bodyLarge)
            Text(folder.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private val TIME = SimpleDateFormat("HH.mm", Locale.forLanguageTag("id-ID"))

@Composable
private fun LogRow(entry: ShareLogEntry) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val (icon, tint) = when (entry.incoming) {
            true -> Icons.Outlined.Download to MaterialTheme.colorScheme.secondary
            false -> Icons.Outlined.Upload to MaterialTheme.colorScheme.primary
            null -> Icons.Outlined.Laptop to MaterialTheme.colorScheme.onSurfaceVariant
        }
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(entry.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(TIME.format(Date(entry.time)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
