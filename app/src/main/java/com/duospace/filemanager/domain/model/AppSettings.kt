package com.duospace.filemanager.domain.model

enum class ThemeMode { DARK, LIGHT, SYSTEM }

enum class CompactLayout { TABS, SPLIT }

enum class PanelSide { SOURCE, DESTINATION }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val compactLayout: CompactLayout = CompactLayout.TABS,
    val showHiddenFiles: Boolean = false,
    val foldersFirst: Boolean = true,
    val showFileDetails: Boolean = true,
    val defaultSort: SortOption = SortOption(),
    val verifyChecksum: Boolean = false,
    val sourceRootUri: String? = null,
    val destinationRootUri: String? = null,
)
