package com.duospace.filemanager.ui.home

import android.content.ActivityNotFoundException
import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Laptop
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.duospace.filemanager.data.shizuku.ShizukuStatus
import com.duospace.filemanager.ui.dialogs.ShizukuHelpDialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.duospace.filemanager.domain.model.CompactLayout
import com.duospace.filemanager.domain.model.OperationState
import com.duospace.filemanager.domain.model.PanelSide
import com.duospace.filemanager.domain.model.TransferMode
import com.duospace.filemanager.ui.components.ActionBar
import com.duospace.filemanager.ui.components.DuoSpaceLogo
import com.duospace.filemanager.ui.dialogs.AccessInfoDialog
import com.duospace.filemanager.ui.dialogs.ConflictDialog
import com.duospace.filemanager.ui.dialogs.DeleteDialog
import com.duospace.filemanager.ui.dialogs.NewFolderDialog
import com.duospace.filemanager.ui.dialogs.OperationResultDialog
import com.duospace.filemanager.ui.dialogs.RootPickerSheet
import com.duospace.filemanager.ui.panel.FilePanel
import com.duospace.filemanager.ui.panel.PanelActions
import com.duospace.filemanager.ui.panel.sideLabel
import com.duospace.filemanager.ui.theme.accentFor
import com.duospace.filemanager.viewmodel.AppViewModelFactory
import com.duospace.filemanager.viewmodel.DestinationViewModel
import com.duospace.filemanager.viewmodel.LaptopShareViewModel
import com.duospace.filemanager.viewmodel.MainViewModel
import com.duospace.filemanager.viewmodel.PanelUiState
import com.duospace.filemanager.viewmodel.PanelViewModel
import com.duospace.filemanager.viewmodel.SourceViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onOpenLaptop: () -> Unit = {},
    mainVm: MainViewModel = viewModel(factory = AppViewModelFactory),
    sourceVm: SourceViewModel = viewModel(factory = AppViewModelFactory),
    destVm: DestinationViewModel = viewModel(factory = AppViewModelFactory),
    laptopVm: LaptopShareViewModel = viewModel(factory = AppViewModelFactory),
) {
    val context = LocalContext.current
    val source by sourceVm.state.collectAsStateWithLifecycle()
    val dest by destVm.state.collectAsStateWithLifecycle()
    val clipboard by mainVm.clipboard.collectAsStateWithLifecycle()
    val opState by mainVm.operationState.collectAsStateWithLifecycle()
    val progress by mainVm.progress.collectAsStateWithLifecycle()
    val conflict by mainVm.pendingConflict.collectAsStateWithLifecycle()
    val settings by mainVm.settings.collectAsStateWithLifecycle()
    val roots by mainVm.roots.collectAsStateWithLifecycle()
    val shizukuStatus by mainVm.shizukuStatus.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { mainVm.refreshShizuku() }
    val laptop by laptopVm.state.collectAsStateWithLifecycle()
    // A file sent from the laptop shows up at once in a panel that has its folder open.
    val currentSource by rememberUpdatedState(source)
    val currentDest by rememberUpdatedState(dest)
    LaunchedEffect(Unit) {
        laptopVm.changedFolders.collect { uri ->
            if (currentSource.path.lastOrNull()?.uri == uri) sourceVm.refresh()
            if (currentDest.path.lastOrNull()?.uri == uri) destVm.refresh()
        }
    }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        mainVm.messages.collect {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(it)
        }
    }
    LaunchedEffect(Unit) {
        mainVm.openRequests.collect { target ->
            snackbar.currentSnackbarData?.dismiss()
            var flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (target.writable) flags = flags or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            val view = Intent(Intent.ACTION_VIEW).setDataAndType(target.uri, target.mimeType).addFlags(flags)
            val chooser = Intent.createChooser(view, "Buka \"${target.name}\" dengan").addFlags(flags)
            try {
                context.startActivity(chooser)
            } catch (e: ActivityNotFoundException) {
                mainVm.message("Tidak ada aplikasi di HP ini yang bisa membuka \"${target.name}\".")
            }
        }
    }

    var activeSide by rememberSaveable { mutableStateOf(PanelSide.SOURCE) }
    var pickerFor by rememberSaveable { mutableStateOf<PanelSide?>(null) }
    var grantFor by rememberSaveable { mutableStateOf<PanelSide?>(null) }
    var newFolderFor by rememberSaveable { mutableStateOf<PanelSide?>(null) }
    var deleteFor by rememberSaveable { mutableStateOf<PanelSide?>(null) }
    var showAccessInfo by rememberSaveable { mutableStateOf(false) }
    var askedNotifications by rememberSaveable { mutableStateOf(false) }
    var showShizukuHelp by rememberSaveable { mutableStateOf(false) }
    // Android/data or obb root waiting for the Shizuku permission answer: side + tree URI.
    var pendingShellSide by rememberSaveable { mutableStateOf<PanelSide?>(null) }
    var pendingShellUri by rememberSaveable { mutableStateOf<String?>(null) }

    fun vmFor(side: PanelSide): PanelViewModel = if (side == PanelSide.SOURCE) sourceVm else destVm
    fun stateFor(side: PanelSide): PanelUiState = if (side == PanelSide.SOURCE) source else dest

    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val side = grantFor
        grantFor = null
        if (uri != null && side != null) {
            val error = mainVm.grantFolder(uri)
            if (error != null) mainVm.message(error) else vmFor(side).openTree(uri.toString())
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    val running = opState == OperationState.Running

    BackHandler(enabled = stateFor(activeSide).canGoUp) { vmFor(activeSide).navigateUp() }
    // Registered later, so it wins: Back closes an open search before leaving the folder.
    BackHandler(enabled = stateFor(activeSide).search != null) { vmFor(activeSide).closeSearch() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        DuoSpaceLogo(26.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("DuoSpace", style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                actions = {
                    IconButton(onClick = onOpenLaptop) {
                        Icon(
                            Icons.Outlined.Laptop,
                            contentDescription = if (laptop.running) "Sambung ke laptop (aktif)" else "Sambung ke laptop",
                            tint = if (laptop.running) MaterialTheme.colorScheme.secondary else androidx.compose.material3.LocalContentColor.current,
                        )
                    }
                    IconButton(onClick = {
                        val s = sourceVm.snapshot()
                        val d = destVm.snapshot()
                        sourceVm.restore(d)
                        destVm.restore(s)
                    }) { Icon(Icons.Outlined.SwapHoriz, contentDescription = "Tukar panel Sumber dan Tujuan") }
                    IconButton(onClick = { showAccessInfo = true }) {
                        Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = "Batasan akses folder")
                    }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, contentDescription = "Pengaturan") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            ActionBar(
                clipboard = clipboard,
                running = running,
                progress = progress,
                selectionCount = source.selection.size,
                canPaste = clipboard != null && dest.currentDir != null && !running,
                destinationName = dest.currentDir?.name,
                onCopy = {
                    mainVm.putOnClipboard(TransferMode.COPY, source.selectedItems, source.currentDir)
                    sourceVm.clearSelection()
                    activeSide = PanelSide.DESTINATION
                },
                onMove = {
                    mainVm.putOnClipboard(TransferMode.MOVE, source.selectedItems, source.currentDir)
                    sourceVm.clearSelection()
                    activeSide = PanelSide.DESTINATION
                },
                onPaste = {
                    if (Build.VERSION.SDK_INT >= 33 && !askedNotifications &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        askedNotifications = true
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    mainVm.paste(dest.currentDir, dest.path)
                },
                onClearClipboard = mainVm::clearClipboard,
                onCancel = mainVm::cancelOperation,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        BoxWithConstraints(
            Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            val wide = maxWidth >= 600.dp
            val layout = settings?.compactLayout ?: CompactLayout.TABS

            @Composable
            fun Panel(side: PanelSide, modifier: Modifier, joinedTab: Boolean = false) {
                val vm = vmFor(side)
                FilePanel(
                    side = side,
                    state = stateFor(side),
                    focused = activeSide == side,
                    modifier = modifier,
                    joinedTab = joinedTab,
                    actions = PanelActions(
                        onPickFolder = { mainVm.refreshRoots(); pickerFor = side },
                        onOpenFolder = vm::openFolder,
                        onToggleSelection = vm::toggleSelection,
                        onNavigateUp = { vm.navigateUp() },
                        onGoToRoot = vm::goToRoot,
                        onCrumb = vm::navigateTo,
                        onRefresh = vm::refresh,
                        onSort = vm::setSort,
                        onSelectAll = vm::selectAll,
                        onClearSelection = vm::clearSelection,
                        onNewFolder = { newFolderFor = side },
                        onDelete = {
                            // A running copy may be reading these very items.
                            if (running) mainVm.message("Tunggu salin/pindah selesai dulu.") else deleteFor = side
                        },
                        onFocus = { activeSide = side },
                        onOpenSearch = vm::openSearch,
                        onCloseSearch = vm::closeSearch,
                        onSearchQuery = vm::setSearchQuery,
                        onSearchSubfolders = vm::searchSubfolders,
                        onStopSearch = vm::stopSearch,
                        onOpenHit = vm::openHit,
                        onOpenArchive = vm::openArchive,
                        onOpenFile = mainVm::openFile,
                    ),
                )
            }

            when {
                wide -> Row(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Panel(PanelSide.SOURCE, Modifier.weight(1f))
                    Panel(PanelSide.DESTINATION, Modifier.weight(1f))
                }
                layout == CompactLayout.SPLIT -> Column(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Panel(PanelSide.SOURCE, Modifier.weight(1f))
                    Panel(PanelSide.DESTINATION, Modifier.weight(1f))
                }
                else -> Column(Modifier.fillMaxSize()) {
                    PanelTabs(activeSide, source, dest) { activeSide = it }
                    Panel(
                        activeSide,
                        Modifier
                            .weight(1f)
                            .padding(start = 8.dp, end = 8.dp, bottom = 6.dp),
                        joinedTab = true,
                    )
                }
            }
        }
    }

    pickerFor?.let { side ->
        RootPickerSheet(
            side = side,
            roots = roots,
            shellRoots = mainVm.shellRoots,
            shizukuStatus = shizukuStatus,
            onSelectShell = { root ->
                pickerFor = null
                when (shizukuStatus) {
                    ShizukuStatus.READY -> vmFor(side).openTree(root.treeUri)
                    ShizukuStatus.NO_PERMISSION -> {
                        pendingShellSide = side
                        pendingShellUri = root.treeUri
                        mainVm.requestShizukuPermission()
                    }
                    else -> showShizukuHelp = true
                }
            },
            currentTreeUri = stateFor(side).rootDir?.treeUri,
            onSelect = { root ->
                pickerFor = null
                vmFor(side).openTree(root.treeUri)
            },
            onAddFolder = {
                pickerFor = null
                grantFor = side
                try {
                    treePicker.launch(null)
                } catch (e: android.content.ActivityNotFoundException) {
                    grantFor = null
                    mainVm.message("Pemilih folder sistem tidak tersedia di perangkat ini.")
                }
            },
            onShowAccessInfo = { showAccessInfo = true },
            onDismiss = { pickerFor = null },
        )
    }

    newFolderFor?.let { side ->
        NewFolderDialog(
            parentName = stateFor(side).currentDir?.name.orEmpty(),
            onCreate = { name, onResult -> vmFor(side).createFolder(name, onResult) },
            onDismiss = { newFolderFor = null },
        )
    }

    deleteFor?.let { side ->
        val items = stateFor(side).selectedItems
        if (items.isEmpty()) {
            deleteFor = null
        } else {
            DeleteDialog(
                items = items,
                onConfirm = {
                    deleteFor = null
                    // Items waiting on the clipboard would no longer exist at Paste.
                    val gone = items.map { it.uri }.toSet()
                    if (clipboard?.items?.any { it.uri in gone } == true) mainVm.clearClipboard()
                    vmFor(side).deleteSelected { msg -> mainVm.message(msg) }
                },
                onDismiss = { deleteFor = null },
            )
        }
    }

    if (showAccessInfo) AccessInfoDialog(onDismiss = { showAccessInfo = false })

    // Open the requested Android/data or obb folder as soon as Shizuku grants access.
    LaunchedEffect(shizukuStatus, pendingShellUri) {
        val side = pendingShellSide
        val uri = pendingShellUri
        if (shizukuStatus == ShizukuStatus.READY && side != null && uri != null) {
            vmFor(side).openTree(uri)
            pendingShellSide = null
            pendingShellUri = null
        }
    }

    if (showShizukuHelp) {
        ShizukuHelpDialog(
            status = shizukuStatus,
            launchIntent = mainVm.shizukuLaunchIntent(),
            onRequestPermission = mainVm::requestShizukuPermission,
            onDismiss = { showShizukuHelp = false },
        )
    }

    conflict?.let { pending ->
        ConflictDialog(
            info = pending.info,
            onChoice = mainVm::respondConflict,
            onCancelOperation = mainVm::cancelOperation,
        )
    }

    (opState as? OperationState.Finished)?.let { finished ->
        OperationResultDialog(finished.result, onDismiss = mainVm::dismissResult)
    }
}

/** Two folder tabs; the selected one shares the panel's surface, so it reads as one sheet. */
@Composable
internal fun PanelTabs(active: PanelSide, source: PanelUiState, dest: PanelUiState, onSelect: (PanelSide) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectableGroup()
            .padding(start = 8.dp, end = 8.dp, top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(PanelSide.SOURCE to source, PanelSide.DESTINATION to dest).forEach { (side, st) ->
            val selected = active == side
            val accent = accentFor(side)
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                    .background(if (selected) MaterialTheme.colorScheme.surfaceContainerLow else Color.Transparent)
                    .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(side) }),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(if (selected) accent else accent.copy(alpha = 0.28f)),
                )
                Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 7.dp, bottom = 8.dp)) {
                    Text(
                        sideLabel(side),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val sub = when {
                        side == PanelSide.SOURCE && st.selection.isNotEmpty() -> "${st.selection.size} dipilih"
                        else -> st.currentDir?.name ?: "Belum dipilih"
                    }
                    Text(
                        sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
