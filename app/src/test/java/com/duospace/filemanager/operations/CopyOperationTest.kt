package com.duospace.filemanager.operations

import com.duospace.filemanager.domain.model.ConflictChoice
import com.duospace.filemanager.domain.model.OperationState
import com.duospace.filemanager.domain.model.OperationStatus
import com.duospace.filemanager.domain.model.TransferMode.COPY
import com.duospace.filemanager.fakes.FakeDocumentStorage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CopyOperationTest {

    private val fs = FakeDocumentStorage()

    @Test
    fun `copies nested folder with all subfolders, files and empty folders`() = runTest {
        fs.buildDataMod()
        fs.dir("Documents/Game")
        val before = fs.snapshot("Download/Data Mod")

        val result = Harness(this, fs).run(COPY, listOf("Download/Data Mod"), "Download", "Documents/Game")

        assertEquals(OperationStatus.SUCCESS, result.status)
        assertEquals(before, fs.snapshot("Documents/Game/Data Mod"))
        assertEquals("source must be untouched", before, fs.snapshot("Download/Data Mod"))
        assertEquals(5, result.filesTransferred)
        assertEquals(6, result.foldersCreated) // Data Mod, config, deep, nested, textures, empty
        assertTrue(result.errors.isEmpty())
    }

    @Test
    fun `copies several folders and files in one paste`() = runTest {
        fs.buildDataMod("Download/ModA")
        fs.file("Download/ModB/x.txt", "x")
        fs.file("Download/readme.txt", "hello")
        fs.dir("Documents/Game")

        val result = Harness(this, fs).run(
            COPY, listOf("Download/ModA", "Download/ModB", "Download/readme.txt"), "Download", "Documents/Game",
        )

        assertEquals(OperationStatus.SUCCESS, result.status)
        assertEquals(listOf("ModA", "ModB", "readme.txt"), fs.names("Documents/Game"))
        assertEquals(fs.snapshot("Download/ModA"), fs.snapshot("Documents/Game/ModA"))
        assertEquals("hello", fs.text("Documents/Game/readme.txt"))
    }

    @Test
    fun `copies an empty folder`() = runTest {
        fs.dir("Download/Empty")
        fs.dir("Documents")
        val result = Harness(this, fs).run(COPY, listOf("Download/Empty"), "Download", "Documents")
        assertEquals(OperationStatus.SUCCESS, result.status)
        assertTrue(fs.exists("Documents/Empty"))
        assertTrue(fs.names("Documents/Empty").isEmpty())
    }

    @Test
    fun `copies a large file over many buffers and reports full progress`() = runTest {
        val big = randomBytes(5 * 1024 * 1024 + 123)
        fs.file("Download/big.bin", big)
        fs.dir("Documents")
        val h = Harness(this, fs)

        val result = h.run(COPY, listOf("Download/big.bin"), "Download", "Documents")

        assertEquals(OperationStatus.SUCCESS, result.status)
        assertArrayEquals(big, fs.read("Documents/big.bin"))
        val progress = h.controller.progress.value
        assertEquals(big.size.toLong(), progress.totalBytes)
        assertEquals(big.size.toLong(), progress.processedBytes)
        assertEquals(1, progress.processedFiles)
        assertEquals(1f, progress.fraction)
    }

    @Test
    fun `skip leaves the existing file untouched`() = runTest {
        fs.file("Download/main.dat", "NEW")
        fs.file("Documents/main.dat", "OLD")
        val h = Harness(this, fs).apply { answerConflicts(ConflictChoice.SKIP) }

        val result = h.run(COPY, listOf("Download/main.dat"), "Download", "Documents")

        assertEquals(OperationStatus.SUCCESS, result.status)
        assertEquals(1, result.skipped)
        assertEquals("OLD", fs.text("Documents/main.dat"))
        assertEquals(1, h.conflictsSeen.size)
    }

    @Test
    fun `replace swaps content safely and leaves no temp or backup files`() = runTest {
        fs.file("Download/main.dat", "NEW CONTENT")
        fs.file("Documents/main.dat", "OLD")
        val h = Harness(this, fs).apply { answerConflicts(ConflictChoice.REPLACE) }

        val result = h.run(COPY, listOf("Download/main.dat"), "Download", "Documents")

        assertEquals(OperationStatus.SUCCESS, result.status)
        assertEquals(1, result.replaced)
        assertEquals("NEW CONTENT", fs.text("Documents/main.dat"))
        assertEquals(listOf("main.dat"), fs.names("Documents"))
    }

    @Test
    fun `replace also works on providers without rename support`() = runTest {
        fs.supportsRename = false
        fs.file("Download/main.dat", "NEW CONTENT")
        fs.file("Documents/main.dat", "OLD-OLD-OLD-OLD")
        val h = Harness(this, fs).apply { answerConflicts(ConflictChoice.REPLACE) }

        val result = h.run(COPY, listOf("Download/main.dat"), "Download", "Documents")

        assertEquals(OperationStatus.SUCCESS, result.status)
        assertEquals("NEW CONTENT", fs.text("Documents/main.dat"))
        assertEquals(listOf("main.dat"), fs.names("Documents"))
    }

    @Test
    fun `failed replace keeps the old file`() = runTest {
        fs.file("Download/locked.dat", "NEW")
        fs.file("Documents/locked.dat", "OLD")
        // Reading the source fails mid-replace. The old file is never opened by a replace
        // (it is only renamed), so this only affects the source.
        fs.unreadable += "locked.dat"
        val h = Harness(this, fs).apply { answerConflicts(ConflictChoice.REPLACE) }

        val result = h.run(COPY, listOf("Download/locked.dat"), "Download", "Documents")

        assertEquals(OperationStatus.FAILED, result.status)
        assertTrue(result.errors.single().message.startsWith("Gagal mengganti, file lama dipertahankan."))
        assertEquals("no temp file left", listOf("locked.dat"), fs.names("Documents"))
        assertEquals("OLD", fs.text("Documents/locked.dat"))
    }

    @Test
    fun `rename keeps both files`() = runTest {
        fs.file("Download/main.dat", "NEW")
        fs.file("Documents/main.dat", "OLD")
        val h = Harness(this, fs).apply { answerConflicts(ConflictChoice.RENAME) }

        val result = h.run(COPY, listOf("Download/main.dat"), "Download", "Documents")

        assertEquals(OperationStatus.SUCCESS, result.status)
        assertEquals(1, result.renamed)
        assertEquals("OLD", fs.text("Documents/main.dat"))
        assertEquals("NEW", fs.text("Documents/main (1).dat"))
    }

    @Test
    fun `replace all merges folders and replaces every clashing file without asking again`() = runTest {
        fs.buildDataMod()
        fs.file("Documents/Game/Data Mod/main.dat", "OLD MAIN")
        fs.file("Documents/Game/Data Mod/config/settings.ini", "OLD INI")
        fs.file("Documents/Game/Data Mod/keep.txt", "untouched")
        val h = Harness(this, fs).apply { answerConflicts(ConflictChoice.REPLACE_ALL) }

        val result = h.run(COPY, listOf("Download/Data Mod"), "Download", "Documents/Game")

        assertEquals(OperationStatus.SUCCESS, result.status)
        assertEquals("asked once, at the top-level folder", 1, h.conflictsSeen.size)
        assertTrue(h.conflictsSeen.single().isFolderMerge)
        assertEquals("MAIN", fs.text("Documents/Game/Data Mod/main.dat"))
        assertEquals("volume=7", fs.text("Documents/Game/Data Mod/config/settings.ini"))
        assertEquals("untouched", fs.text("Documents/Game/Data Mod/keep.txt"))
        assertEquals("level-data", fs.text("Documents/Game/Data Mod/config/deep/nested/level.bin"))
        assertEquals(2, result.replaced)
    }

    @Test
    fun `merge then skip all keeps every existing file`() = runTest {
        fs.buildDataMod()
        fs.file("Documents/Data Mod/main.dat", "OLD MAIN")
        fs.file("Documents/Data Mod/textures/a.png", "OLD A")
        val h = Harness(this, fs).apply { answerConflicts(ConflictChoice.REPLACE, ConflictChoice.SKIP_ALL) }

        val result = h.run(COPY, listOf("Download/Data Mod"), "Download", "Documents")

        assertEquals(OperationStatus.SUCCESS, result.status)
        // Asked for "Data Mod" (merge) and then for the existing "textures" folder (Skip All):
        // that skips the whole textures folder and, without asking, main.dat.
        assertEquals(listOf("Data Mod", "textures"), h.conflictsSeen.map { it.name })
        assertEquals("OLD MAIN", fs.text("Documents/Data Mod/main.dat"))
        assertEquals("OLD A", fs.text("Documents/Data Mod/textures/a.png"))
        assertFalse(fs.exists("Documents/Data Mod/textures/b.png"))
        assertEquals("non-clashing content still copied", "volume=7", fs.text("Documents/Data Mod/config/settings.ini"))
        assertEquals(2, result.skipped)
    }

    @Test
    fun `pasting into the same folder never replaces the item with itself`() = runTest {
        fs.file("Download/x.txt", "data")
        val h = Harness(this, fs).apply { answerConflicts(ConflictChoice.REPLACE_ALL) }

        val result = h.run(COPY, listOf("Download/x.txt"), "Download", "Download")

        assertEquals(OperationStatus.SUCCESS, result.status)
        assertTrue(h.conflictsSeen.single().isSameItem)
        assertFalse(h.conflictsSeen.single().canReplace)
        assertEquals(listOf("x (1).txt", "x.txt"), fs.names("Download"))
        assertEquals("data", fs.text("Download/x (1).txt"))
    }

    @Test
    fun `refuses to copy a folder into itself or its subfolder`() = runTest {
        fs.buildDataMod()
        val h = Harness(this, fs)
        val inside = h.controller.start(h.request(COPY, listOf("Download/Data Mod"), "Download", "Download/Data Mod/config"))
        val self = h.controller.start(h.request(COPY, listOf("Download/Data Mod"), "Download", "Download/Data Mod"))
        assertTrue(inside is OperationController.StartResult.Rejected)
        assertTrue(self is OperationController.StartResult.Rejected)
        assertEquals(OperationState.Idle, h.controller.state.value)
    }

    @Test
    fun `unreadable file is reported and everything else is copied`() = runTest {
        fs.buildDataMod()
        fs.dir("Documents")
        fs.unreadable += "a.png"

        val result = Harness(this, fs).run(COPY, listOf("Download/Data Mod"), "Download", "Documents")

        assertEquals(OperationStatus.PARTIAL, result.status)
        assertEquals(1, result.errors.size)
        assertEquals("Data Mod/textures/a.png", result.errors.single().path)
        assertFalse(fs.exists("Documents/Data Mod/textures/a.png"))
        assertEquals("PNGDATA-B", fs.text("Documents/Data Mod/textures/b.png"))
        assertEquals(4, result.filesTransferred)
    }

    @Test
    fun `unlistable folder is reported without crashing`() = runTest {
        fs.buildDataMod()
        fs.dir("Documents")
        fs.unlistable += "config"

        val result = Harness(this, fs).run(COPY, listOf("Download/Data Mod"), "Download", "Documents")

        assertEquals(OperationStatus.PARTIAL, result.status)
        assertTrue(result.errors.single().message.contains("Izin akses ditolak"))
        assertEquals("MAIN", fs.text("Documents/Data Mod/main.dat"))
        assertFalse("no empty copy of an unreadable folder", fs.exists("Documents/Data Mod/config"))
    }

    @Test
    fun `clipboard item deleted before paste is reported, the rest is copied`() = runTest {
        fs.file("Download/a.txt", "a")
        fs.file("Download/gone.txt", "g")
        fs.dir("Documents")
        val h = Harness(this, fs)
        val request = h.request(COPY, listOf("Download/a.txt", "Download/gone.txt"), "Download", "Documents")
        fs.delete(fs.item("Download/gone.txt"))

        val result = h.run(request)

        assertEquals(OperationStatus.PARTIAL, result.status)
        assertEquals("gone.txt", result.errors.single().path)
        assertEquals(listOf("a.txt"), fs.names("Documents"))
    }

    @Test
    fun `source file edited after COPY is copied with its new content`() = runTest {
        fs.file("Download/a.txt", "short")
        fs.dir("Documents")
        val h = Harness(this, fs)
        val request = h.request(COPY, listOf("Download/a.txt"), "Download", "Documents")
        fs.delete(fs.item("Download/a.txt"))
        val edited = fs.file("Download/a.txt", "a much longer edited text")
        val stale = request.copy(items = listOf(edited.copy(size = 5)))

        val result = h.run(stale)

        assertEquals(OperationStatus.SUCCESS, result.status)
        assertEquals("a much longer edited text", fs.text("Documents/a.txt"))
    }

    @Test
    fun `insufficient space is detected before writing anything`() = runTest {
        fs.file("Download/a.bin", randomBytes(4000))
        fs.dir("Documents")
        fs.capacity = fs.usedBytes() + 1000

        val result = Harness(this, fs).run(COPY, listOf("Download/a.bin"), "Download", "Documents")

        assertEquals(OperationStatus.FAILED, result.status)
        assertTrue(result.message!!.contains("tidak cukup"))
        assertTrue(fs.names("Documents").isEmpty())
    }

    @Test
    fun `storage full mid-copy aborts, removes the partial file and keeps finished ones`() = runTest {
        fs.file("Download/Mod/1-small.bin", randomBytes(1000, seed = 1))
        fs.file("Download/Mod/2-big.bin", randomBytes(300_000, seed = 2))
        fs.file("Download/Mod/3-after.bin", randomBytes(1000, seed = 3))
        fs.dir("Documents")
        fs.reportsFreeSpace = false
        fs.capacity = fs.usedBytes() + 100_000

        val result = Harness(this, fs).run(COPY, listOf("Download/Mod"), "Download", "Documents")

        assertEquals(OperationStatus.FAILED, result.status)
        assertTrue(result.message!!.contains("penuh"))
        assertEquals(listOf("1-small.bin"), fs.names("Documents/Mod"))
        assertArrayEquals(randomBytes(1000, seed = 1), fs.read("Documents/Mod/1-small.bin"))
    }

    @Test
    fun `cancel mid-file removes the partial copy and keeps the source`() = runTest {
        val data = randomBytes(2 * 1024 * 1024)
        fs.file("Download/big.bin", data)
        fs.file("Download/zz-later.bin", "later")
        fs.dir("Documents")
        val h = Harness(this, fs)
        fs.onRead = { name, total -> if (name == "big.bin" && total >= 512 * 1024) h.controller.cancel() }

        val result = h.run(COPY, listOf("Download/big.bin", "Download/zz-later.bin"), "Download", "Documents")

        assertEquals(OperationStatus.CANCELLED, result.status)
        assertTrue(fs.names("Documents").isEmpty())
        assertArrayEquals(data, fs.read("Download/big.bin"))
    }

    @Test
    fun `cancel while the conflict dialog is open stops cleanly`() = runTest {
        fs.file("Download/a.txt", "new")
        fs.file("Documents/a.txt", "old")
        val h = Harness(this, fs)
        h.controller.start(h.request(COPY, listOf("Download/a.txt"), "Download", "Documents"))
        advanceUntilIdle()
        assertNotNull(h.controller.pendingConflict.value)

        h.controller.cancel()
        advanceUntilIdle()

        val state = h.controller.state.value as OperationState.Finished
        assertEquals(OperationStatus.CANCELLED, state.result.status)
        assertEquals("old", fs.text("Documents/a.txt"))
        assertEquals(null, h.controller.pendingConflict.value)
    }

    @Test
    fun `a second paste is rejected while one is running`() = runTest {
        fs.file("Download/a.txt", "new")
        fs.file("Documents/a.txt", "old")
        val h = Harness(this, fs)
        h.controller.start(h.request(COPY, listOf("Download/a.txt"), "Download", "Documents"))
        advanceUntilIdle() // now waiting on the conflict
        val second = h.controller.start(h.request(COPY, listOf("Download/a.txt"), "Download", "Documents"))
        assertTrue(second is OperationController.StartResult.Rejected)
        h.controller.cancel()
        advanceUntilIdle()
    }

    @Test
    fun `copy keeps the clipboard so it can be pasted again`() = runTest {
        fs.file("Download/a.txt", "a")
        fs.dir("Documents")
        val h = Harness(this, fs)
        val req = h.request(COPY, listOf("Download/a.txt"), "Download", "Documents")
        h.clipboard.set(com.duospace.filemanager.domain.model.ClipboardState(req.items, COPY, req.sourceParent, "Download"))
        h.run(req)
        assertNotNull(h.clipboard.state.value)
    }
}
