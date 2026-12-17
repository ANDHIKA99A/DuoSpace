package com.duospace.filemanager.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.duospace.filemanager.domain.model.AppSettings
import com.duospace.filemanager.domain.model.CompactLayout
import com.duospace.filemanager.domain.model.PanelSide
import com.duospace.filemanager.domain.model.SortField
import com.duospace.filemanager.domain.model.SortOption
import com.duospace.filemanager.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "duospace_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val COMPACT_LAYOUT = stringPreferencesKey("compact_layout")
        val SHOW_HIDDEN = booleanPreferencesKey("show_hidden")
        val FOLDERS_FIRST = booleanPreferencesKey("folders_first")
        val SHOW_DETAILS = booleanPreferencesKey("show_details")
        val SORT_FIELD = stringPreferencesKey("sort_field")
        val SORT_ASC = booleanPreferencesKey("sort_ascending")
        val VERIFY_CHECKSUM = booleanPreferencesKey("verify_checksum")
        val SOURCE_ROOT = stringPreferencesKey("source_root")
        val DEST_ROOT = stringPreferencesKey("destination_root")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            themeMode = enumOr(p[Keys.THEME], ThemeMode.DARK),
            compactLayout = enumOr(p[Keys.COMPACT_LAYOUT], CompactLayout.TABS),
            showHiddenFiles = p[Keys.SHOW_HIDDEN] ?: false,
            foldersFirst = p[Keys.FOLDERS_FIRST] ?: true,
            showFileDetails = p[Keys.SHOW_DETAILS] ?: true,
            defaultSort = SortOption(enumOr(p[Keys.SORT_FIELD], SortField.NAME), p[Keys.SORT_ASC] ?: true),
            verifyChecksum = p[Keys.VERIFY_CHECKSUM] ?: false,
            sourceRootUri = p[Keys.SOURCE_ROOT],
            destinationRootUri = p[Keys.DEST_ROOT],
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) = context.dataStore.edit { it[Keys.THEME] = mode.name }
    suspend fun setCompactLayout(layout: CompactLayout) = context.dataStore.edit { it[Keys.COMPACT_LAYOUT] = layout.name }
    suspend fun setShowHidden(value: Boolean) = context.dataStore.edit { it[Keys.SHOW_HIDDEN] = value }
    suspend fun setFoldersFirst(value: Boolean) = context.dataStore.edit { it[Keys.FOLDERS_FIRST] = value }
    suspend fun setShowDetails(value: Boolean) = context.dataStore.edit { it[Keys.SHOW_DETAILS] = value }
    suspend fun setVerifyChecksum(value: Boolean) = context.dataStore.edit { it[Keys.VERIFY_CHECKSUM] = value }

    suspend fun setDefaultSort(sort: SortOption) = context.dataStore.edit {
        it[Keys.SORT_FIELD] = sort.field.name
        it[Keys.SORT_ASC] = sort.ascending
    }

    suspend fun setPanelRoot(side: PanelSide, treeUri: String?) = context.dataStore.edit {
        val key = if (side == PanelSide.SOURCE) Keys.SOURCE_ROOT else Keys.DEST_ROOT
        if (treeUri == null) it.remove(key) else it[key] = treeUri
    }

    private inline fun <reified T : Enum<T>> enumOr(value: String?, default: T): T =
        value?.let { v -> enumValues<T>().firstOrNull { it.name == v } } ?: default
}
