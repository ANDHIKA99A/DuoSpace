package com.duospace.filemanager.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.duospace.filemanager.BuildConfig
import com.duospace.filemanager.data.shizuku.ShizukuStatus
import com.duospace.filemanager.ui.dialogs.ShizukuHelpDialog
import com.duospace.filemanager.ui.dialogs.shizukuStatusLabel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.duospace.filemanager.domain.model.CompactLayout
import com.duospace.filemanager.domain.model.SortField
import com.duospace.filemanager.domain.model.StorageRoot
import com.duospace.filemanager.domain.model.ThemeMode
import com.duospace.filemanager.ui.components.DuoSpaceLogo
import com.duospace.filemanager.ui.dialogs.AccessInfoDialog
import com.duospace.filemanager.viewmodel.AppViewModelFactory
import com.duospace.filemanager.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    vm: SettingsViewModel = viewModel(factory = AppViewModelFactory),
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val roots by vm.roots.collectAsStateWithLifecycle()
    val shizukuStatus by vm.shizukuStatus.collectAsStateWithLifecycle()
    var showShizukuHelp by rememberSaveable { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshShizuku() }
    var revokeTarget by remember { mutableStateOf<StorageRoot?>(null) }
    var showAccessInfo by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.addRoot(uri)?.let { msg -> scope.launch { snackbar.showSnackbar(msg) } }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Pengaturan") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            item { Section("Tema") }
            item {
                Segmented(
                    options = listOf(ThemeMode.DARK to "Gelap", ThemeMode.LIGHT to "Terang", ThemeMode.SYSTEM to "Ikuti sistem"),
                    selected = settings.themeMode,
                    onSelect = vm::setTheme,
                )
            }

            item { Section("Tampilan file") }
            item {
                SwitchRow("Tampilkan file tersembunyi", "Nama yang diawali titik, mis. .nomedia", settings.showHiddenFiles, vm::setShowHidden)
            }
            item { SwitchRow("Folder di atas", "Folder ditampilkan sebelum file", settings.foldersFirst, vm::setFoldersFirst) }
            item { SwitchRow("Tampilkan detail", "Ukuran dan tanggal di bawah nama", settings.showFileDetails, vm::setShowDetails) }
            item { Label("Urutan bawaan") }
            item {
                Segmented(
                    options = listOf(SortField.NAME to "Nama", SortField.SIZE to "Ukuran", SortField.DATE to "Tanggal"),
                    selected = settings.defaultSort.field,
                    onSelect = { vm.setDefaultSort(settings.defaultSort.copy(field = it)) },
                )
            }
            item {
                Segmented(
                    options = listOf(true to "Naik", false to "Turun"),
                    selected = settings.defaultSort.ascending,
                    onSelect = { vm.setDefaultSort(settings.defaultSort.copy(ascending = it)) },
                )
            }
            item { Label("Tata letak di layar kecil") }
            item {
                Segmented(
                    options = listOf(CompactLayout.TABS to "Tab", CompactLayout.SPLIT to "Atas-bawah"),
                    selected = settings.compactLayout,
                    onSelect = vm::setCompactLayout,
                )
            }

            item { Section("Operasi") }
            item {
                SwitchRow(
                    "Periksa ulang hasil salinan",
                    "Membaca ulang file hasil salinan untuk dicocokkan (lebih lambat). Hasil pindah selalu diperiksa sebelum file asal dihapus.",
                    settings.verifyChecksum,
                    vm::setVerifyChecksum,
                )
            }

            item { Section("Akses penuh: Download, root, Android/data & obb (Shizuku)") }
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Status: ${shizukuStatusLabel(shizukuStatus)}", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Diperlukan untuk membuka folder data game. Tanpa root, memakai izin shell yang Anda aktifkan di Shizuku.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (shizukuStatus == ShizukuStatus.NO_PERMISSION) {
                        TextButton(onClick = vm::requestShizukuPermission) { Text("Beri izin") }
                    } else {
                        TextButton(onClick = { showShizukuHelp = true }) { Text("Panduan") }
                    }
                }
            }

            item { Section("Izin folder") }
            item {
                Text(
                    "DuoSpace hanya dapat membuka folder yang Anda pilih sendiri. Mencabut izin tidak menghapus file apa pun.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
            if (roots.isEmpty()) {
                item {
                    Text(
                        "Belum ada folder yang diberi akses.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
            }
            items(roots, key = { it.treeUri }) { root ->
                RootRow(root, onRevoke = { revokeTarget = root })
            }
            item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    OutlinedButton(onClick = { picker.launch(null) }) {
                        Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Tambah folder")
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { showAccessInfo = true }) { Text("Batasan Android") }
                }
            }

            item { Section("Informasi aplikasi") }
            item {
                Row(
                    Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DuoSpaceLogo(40.dp)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("DuoSpace", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Versi ${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    "Pengelola file dua panel: buka folder sumber dan tujuan berdampingan, lalu salin, pindahkan, dan tempel " +
                        "tanpa bolak-balik. Memakai akses folder bawaan Android (Storage Access Framework); tidak meminta izin \"Kelola semua file\".",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
                )
            }
        }
    }

    revokeTarget?.let { root ->
        AlertDialog(
            onDismissRequest = { revokeTarget = null },
            title = { Text("Cabut akses?") },
            text = { Text("DuoSpace tidak akan bisa membuka \"${root.name}\" lagi sampai Anda memilihnya ulang. File di dalamnya tidak dihapus.") },
            confirmButton = {
                TextButton(onClick = { vm.revoke(root); revokeTarget = null }) { Text("Cabut akses") }
            },
            dismissButton = { TextButton(onClick = { revokeTarget = null }) { Text("Batal") } },
        )
    }
    if (showAccessInfo) AccessInfoDialog(onDismiss = { showAccessInfo = false })
    if (showShizukuHelp) {
        ShizukuHelpDialog(
            status = shizukuStatus,
            launchIntent = vm.shizukuLaunchIntent(),
            onRequestPermission = vm::requestShizukuPermission,
            onDismiss = { showShizukuHelp = false },
        )
    }
}

@Composable
private fun Section(title: String) {
    Column {
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
        )
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 2.dp),
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 10.dp),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(label, maxLines = 1) }
        }
    }
}

@Composable
private fun RootRow(root: StorageRoot, onRevoke: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (root.isAvailable) Icons.Outlined.Folder else Icons.Outlined.FolderOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
            val access = buildList {
                if (root.canRead) add("Baca")
                if (root.canWrite) add("Tulis")
                if (!root.isAvailable) add("Tidak tersedia")
            }.joinToString(", ")
            Text(access, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        IconButton(onClick = onRevoke) { Icon(Icons.Outlined.Delete, contentDescription = "Cabut akses ${root.name}") }
    }
}
