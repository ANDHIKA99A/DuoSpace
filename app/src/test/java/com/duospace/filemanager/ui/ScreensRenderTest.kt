package com.duospace.filemanager.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duospace.filemanager.domain.model.ClipboardState
import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.model.OperationPhase
import com.duospace.filemanager.domain.model.OperationProgress
import com.duospace.filemanager.domain.model.PanelSide
import com.duospace.filemanager.domain.model.TransferMode
import com.duospace.filemanager.ui.components.ActionBar
import com.duospace.filemanager.ui.components.DuoSpaceLogo
import com.duospace.filemanager.ui.home.PanelTabs
import com.duospace.filemanager.ui.panel.FilePanel
import com.duospace.filemanager.ui.panel.PanelActions
import com.duospace.filemanager.ui.theme.DuoSpaceTheme
import com.duospace.filemanager.share.LaptopShareState
import com.duospace.filemanager.share.ShareAddress
import com.duospace.filemanager.share.ShareLogEntry
import com.duospace.filemanager.share.TransferStatus
import com.duospace.filemanager.ui.share.LaptopShareContent
import com.duospace.filemanager.viewmodel.SharedFolderInfo
import com.duospace.filemanager.viewmodel.PanelUiState
import com.duospace.filemanager.viewmodel.SearchState
import com.duospace.filemanager.domain.usecase.SearchHit
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders key screens to build/screens/ so the visual design can be reviewed without a device. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensRenderTest {

    private val day = 1765843200000L // 2025-12-16

    private fun item(path: String, dir: Boolean, size: Long = -1, ageDays: Int = 0) = FileItem(
        uri = "content://demo/$path",
        treeUri = "content://demo/tree",
        documentId = path,
        name = path.substringAfterLast('/'),
        isDirectory = dir,
        size = size,
        lastModified = day - ageDays * 86_400_000L,
        mimeType = if (dir) "vnd.android.document/directory" else "application/octet-stream",
        canWrite = true, canDelete = true, canRename = true, canMove = true,
    )

    private val download = item("Download", true)
    private val downloadItems = listOf(
        item("Download/MLBB Skin Pack", true, ageDays = 1),
        item("Download/Telegram", true, ageDays = 4),
        item("Download/config_ultra_fps.ini", false, 2_318, 0),
        item("Download/skin_aamon_legend.zip", false, 48_734_208, 1),
        item("Download/Mod Menu v3.2.apk", false, 21_495_808, 2),
        item("Download/screenshot_20251214.png", false, 1_842_112, 2),
        item("Download/rekaman_rank.mp4", false, 312_901_632, 6),
        item("Download/panduan_install.pdf", false, 644_096, 9),
        item("Download/catatan.txt", false, 912, 12),
    )
    private val gamePath = listOf(
        item("Android/data", true),
        item("Android/data/com.mobile.legends", true),
        item("Android/data/com.mobile.legends/files", true),
    )
    private val gameItems = listOf(
        item("Android/data/com.mobile.legends/files/dragon2017", true, ageDays = 3),
        item("Android/data/com.mobile.legends/files/UnityCache", true, ageDays = 3),
        item("Android/data/com.mobile.legends/files/il2cpp", true, ageDays = 20),
        item("Android/data/com.mobile.legends/files/Setting.ini", false, 4_310, 1),
    )

    private val source = PanelUiState(
        path = listOf(download),
        items = downloadItems,
        isRestoring = false,
        selection = setOf(downloadItems[2].uri, downloadItems[3].uri),
    )
    private val dest = PanelUiState(path = gamePath, items = gameItems, isRestoring = false)
    private val clipboard = ClipboardState(
        items = listOf(downloadItems[2], downloadItems[3]),
        mode = TransferMode.COPY,
        sourceParent = download,
        sourceLabel = "Download",
    )

    private val noActions = PanelActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Frame(
        active: PanelSide,
        split: Boolean = false,
        wide: Boolean = false,
        clip: ClipboardState? = null,
        progress: OperationProgress? = null,
        sourceState: PanelUiState = source,
        destState: PanelUiState = dest,
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DuoSpaceLogo(26.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("DuoSpace", style = MaterialTheme.typography.titleLarge)
                        }
                    },
                    actions = {
                        IconButton({}) { Icon(Icons.Outlined.SwapHoriz, null) }
                        IconButton({}) { Icon(Icons.AutoMirrored.Outlined.HelpOutline, null) }
                        IconButton({}) { Icon(Icons.Outlined.Settings, null) }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            },
            bottomBar = {
                ActionBar(
                    clipboard = clip,
                    running = progress != null,
                    progress = progress ?: OperationProgress(),
                    selectionCount = sourceState.selection.size,
                    canPaste = clip != null && progress == null,
                    destinationName = dest.currentDir?.name,
                    onCopy = {}, onMove = {}, onPaste = {}, onClearClipboard = {}, onCancel = {},
                )
            },
            containerColor = MaterialTheme.colorScheme.background,
        ) { padding ->
            val m = Modifier
                .padding(padding)
                .fillMaxSize()
            when {
                wide -> Row(m.padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilePanel(PanelSide.SOURCE, sourceState, noActions, active == PanelSide.SOURCE, Modifier.weight(1f))
                    FilePanel(PanelSide.DESTINATION, destState, noActions, active == PanelSide.DESTINATION, Modifier.weight(1f))
                }
                split -> Column(m.padding(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilePanel(PanelSide.SOURCE, sourceState, noActions, active == PanelSide.SOURCE, Modifier.weight(1f))
                    FilePanel(PanelSide.DESTINATION, destState, noActions, active == PanelSide.DESTINATION, Modifier.weight(1f))
                }
                else -> Column(m) {
                    PanelTabs(active, sourceState, destState) {}
                    FilePanel(
                        active,
                        if (active == PanelSide.SOURCE) sourceState else destState,
                        noActions,
                        true,
                        Modifier
                            .weight(1f)
                            .padding(start = 8.dp, end = 8.dp, bottom = 6.dp),
                        joinedTab = true,
                    )
                }
            }
        }
    }

    private fun shot(name: String, dark: Boolean = true, content: @Composable () -> Unit) =
        captureRoboImage("build/screens/$name.png") { DuoSpaceTheme(darkTheme = dark) { content() } }

    @Test fun tabsSourceSelecting() = shot("1_tabs_source") { Frame(PanelSide.SOURCE) }

    @Test fun tabsDestinationClipboard() = shot("2_tabs_dest_clipboard") {
        Frame(PanelSide.DESTINATION, clip = clipboard, sourceState = source.copy(selection = emptySet()))
    }

    @Test fun tabsRunning() = shot("3_tabs_running") {
        Frame(
            PanelSide.DESTINATION,
            sourceState = source.copy(selection = emptySet()),
            progress = OperationProgress(
                mode = TransferMode.COPY, phase = OperationPhase.TRANSFERRING, destinationName = "files",
                currentName = "skin_aamon_legend.zip", processedFiles = 1, totalFiles = 2,
                processedBytes = 20_500_000, totalBytes = 48_736_526,
            ),
        )
    }

    @Test fun splitLight() = shot("4_split_light", dark = false) {
        Frame(PanelSide.SOURCE, split = true, clip = clipboard)
    }

    @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    @Test fun wideDark() = shot("5_wide") { Frame(PanelSide.DESTINATION, wide = true, clip = clipboard) }

    /** Small phone with the system font at 130%: names must ellipsize, buttons must not wrap. */
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    @Test fun smallPhoneLargeText() {
        RuntimeEnvironment.setFontScale(1.3f)
        shot("6_small_large_text") { Frame(PanelSide.DESTINATION, clip = clipboard) }
    }

    @Test fun searchFilter() = shot("8_search_filter") {
        Frame(
            PanelSide.SOURCE,
            sourceState = source.copy(selection = emptySet(), search = SearchState(query = "skin")),
        )
    }

    @Test fun searchDeep() = shot("9_search_deep") {
        val dragon = gameItems[0]
        Frame(
            PanelSide.DESTINATION,
            sourceState = source.copy(selection = emptySet()),
            destState = dest.copy(
                search = SearchState(
                    query = "setting", deep = true, finished = true, scannedFolders = 214, basePath = gamePath,
                    hits = listOf(
                        SearchHit(gameItems[3], emptyList()),
                        SearchHit(item("Android/data/com.mobile.legends/files/dragon2017/Settings", true), listOf(dragon)),
                        SearchHit(item("Android/data/com.mobile.legends/files/dragon2017/assets/setting_backup.ini", false, 1_204, 2), listOf(dragon, item("assets", true))),
                    ),
                ),
            ),
        )
    }

    @Test fun insideZip() = shot("10_inside_zip") {
        val zip = item("Download/MLBB_Script_v5.zip", true).copy(canWrite = false, canDelete = false, canRename = false, canMove = false)
        val entries = listOf(
            item("zip/assets", true, ageDays = 30), item("zip/Android", true, ageDays = 30),
            item("zip/config_ultra_fps.ini", false, 2_318, 30), item("zip/BACA DULU.txt", false, 1_204, 30),
        ).map { it.copy(canWrite = false, canDelete = false, canRename = false, canMove = false) }
        Frame(
            PanelSide.SOURCE,
            sourceState = source.copy(path = listOf(download, zip), items = entries, selection = setOf(entries[0].uri)),
        )
    }

    @Config(qualifiers = "w640dp-h360dp-xhdpi")
    @Test fun landscapePhone() = shot("7_landscape") { Frame(PanelSide.SOURCE, wide = true, clip = clipboard) }

    private val sharedFolders = listOf(
        SharedFolderInfo("Download", "Penyimpanan internal / Download • via Shizuku"),
        SharedFolderInfo("Camera", "Penyimpanan internal / DCIM / Camera"),
        SharedFolderInfo("data", "Penyimpanan internal / Android / data • via Shizuku"),
    )

    @Test fun laptopStopped() = shot("11_laptop_stopped") {
        LaptopShareContent(LaptopShareState(), sharedFolders, uploadsAllowed = true, error = null, onBack = {}, onStart = {}, onStop = {}, onUploadsAllowedChange = {})
    }

    @Test fun laptopRunning() = shot("12_laptop_running") {
        val state = LaptopShareState(
            running = true, port = 8686, pin = "482913",
            addresses = listOf(ShareAddress("192.168.1.5", "WiFi"), ShareAddress("192.168.43.1", "Hotspot HP")),
            clients = listOf("192.168.1.7"),
            transfers = listOf(TransferStatus("Rekaman_liburan.mp4", incoming = true, done = 126L shl 20, total = 200L shl 20, bytesPerSecond = 4_400_000)),
            log = listOf(
                ShareLogEntry(day + 3_660_000, "Diterima laporan_akhir.pdf (614 KB) ke Download", true),
                ShareLogEntry(day + 3_600_000, "Dikirim ke laptop: IMG_0001.jpg (2,3 MB)", false),
                ShareLogEntry(day + 3_540_000, "Laptop tersambung (192.168.1.7)", null),
            ),
        )
        LaptopShareContent(state, sharedFolders, uploadsAllowed = true, error = null, onBack = {}, onStart = {}, onStop = {}, onUploadsAllowedChange = {})
    }
}
