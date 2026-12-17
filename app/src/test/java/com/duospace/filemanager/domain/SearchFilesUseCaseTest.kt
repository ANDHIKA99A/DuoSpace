package com.duospace.filemanager.domain

import com.duospace.filemanager.domain.usecase.SearchFilesUseCase
import com.duospace.filemanager.fakes.FakeDocumentStorage
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchFilesUseCaseTest {
    private val fs = FakeDocumentStorage().apply {
        file("Android/data/com.game/files/Setting.ini", "a")
        file("Android/data/com.game/files/dragon2017/assets/setting_backup.ini", "b")
        file("Android/data/com.game/cache/log.txt", "c")
        file("Android/data/com.other/files/.hidden_setting", "d")
        dir("Android/data/com.other/Settings")
    }
    private val search = SearchFilesUseCase(fs)

    @Test
    fun `finds files and folders in all subfolders, case-insensitive, nearest first`() = runTest {
        val result = search(fs.item("Android/data"), "SETTING", showHidden = false).last()

        assertTrue(result.done)
        assertFalse(result.truncated)
        // Breadth first: com.other/Settings and com.game/files/Setting.ini before the deep match.
        assertEquals(listOf("Settings", "Setting.ini", "setting_backup.ini"), result.hits.map { it.item.name })
        val deep = result.hits.single { it.item.name == "setting_backup.ini" }
        assertEquals("com.game/files/dragon2017/assets", deep.location)
        // The chain lets the panel open the exact folder: Android/data + folders.
        assertEquals(listOf("com.game", "files", "dragon2017", "assets"), deep.folders.map { it.name })
    }

    @Test
    fun `hidden files only when asked`() = runTest {
        val hidden = search(fs.item("Android/data"), "setting", showHidden = true).last()
        assertTrue(hidden.hits.any { it.item.name == ".hidden_setting" })
    }

    @Test
    fun `unreadable folder is skipped, search continues`() = runTest {
        fs.unlistable += "com.other"
        val result = search(fs.item("Android/data"), "setting", showHidden = false).last()
        assertEquals(1, result.skippedFolders)
        assertEquals(setOf("Setting.ini", "setting_backup.ini"), result.hits.map { it.item.name }.toSet())
    }

    @Test
    fun `blank query finds nothing`() = runTest {
        val result = search(fs.item("Android/data"), "   ", showHidden = true).last()
        assertTrue(result.done)
        assertTrue(result.hits.isEmpty())
    }
}
