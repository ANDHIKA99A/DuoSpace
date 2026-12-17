package com.duospace.filemanager.operations

import com.duospace.filemanager.domain.model.ClipboardState
import com.duospace.filemanager.domain.model.ConflictChoice
import com.duospace.filemanager.domain.model.OperationStatus
import com.duospace.filemanager.domain.model.TransferMode.MOVE
import com.duospace.filemanager.fakes.FakeDocumentStorage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveOperationTest {

    private val fs = FakeDocumentStorage()

    @Test
    fun `native move relocates the folder in one step`() = runTest {
        fs.buildDataMod()
        fs.dir("Documents/Game")
        val before = fs.snapshot("Download/Data Mod")

        val result = Harness(this, fs).run(MOVE, listOf("Download/Data Mod"), "Download", "Documents/Game")

        assertEquals(OperationStatus.SUCCESS, result.status)
        assertEquals(before, fs.snapshot("Documents/Game/Data Mod"))
        assertFalse(fs.exists("Download/Data Mod"))
        assertEquals(5, result.filesTransferred)
    }

    @Test
    fun `fallback move copies, verifies, then deletes the source`() = runTest {
        fs.supportsMove = false
        fs.buildDataMod()
        fs.dir("Documents/Game")
        val before = fs.snapshot("Download/Data Mod")

        val result = Harness(this, fs).run(MOVE, listOf("Download/Data Mod"), "Download", "Documents/Game")

        assertEquals(OperationStatus.SUCCESS, result.status)
        assertEquals(before, fs.snapshot("Documents/Game/Data Mod"))
        assertFalse(fs.exists("Download/Data Mod"))
    }

    @Test
    fun `skipped items stay at the source and their folder is not deleted`() = runTest {
        fs.supportsMove = false
        fs.buildDataMod()
        fs.file("Documents/Data Mod/main.dat", "OLD MAIN")
        val h = Harness(this, fs).apply { answerConflicts(ConflictChoice.REPLACE, ConflictChoice.SKIP) }

        val result = h.run(MOVE, listOf("Download/Data Mod"), "Download", "Documents")

        assertEquals(OperationStatus.SUCCESS, result.status)
        assertEquals("OLD MAIN", fs.text("Documents/Data Mod/main.dat"))
        // Only the skipped file remains at the source; everything else moved.
        assertEquals(mapOf("main.dat" to "MAIN"), fs.snapshot("Download/Data Mod"))
        assertEquals("volume=7", fs.text("Documents/Data Mod/config/settings.ini"))
    }

    @Test
    fun `move with a conflict at top level uses the safe copy path`() = runTest {
        fs.file("Download/a.txt", "NEW")
        fs.file("Documents/a.txt", "OLD")
        val h = Harness(this, fs).apply { answerConflicts(ConflictChoice.REPLACE) }

        val result = h.run(MOVE, listOf("Download/a.txt"), "Download", "Documents")

        assertEquals(OperationStatus.SUCCESS, result.status)
        assertEquals("NEW", fs.text("Documents/a.txt"))
        assertFalse(fs.exists("Download/a.txt"))
    }

    @Test
    fun `unreadable file is never deleted from the source`() = runTest {
        fs.supportsMove = false
        fs.buildDataMod()
        fs.dir("Documents")
        fs.unreadable += "a.png"

        val result = Harness(this, fs).run(MOVE, listOf("Download/Data Mod"), "Download", "Documents")

        assertEquals(OperationStatus.PARTIAL, result.status)
        assertTrue(fs.exists("Download/Data Mod/textures/a.png"))
        assertFalse(fs.exists("Download/Data Mod/main.dat"))
        assertTrue(fs.exists("Documents/Data Mod/main.dat"))
    }

    @Test
    fun `moving into the folder the items already are in is rejected`() = runTest {
        fs.file("Download/a.txt", "a")
        val h = Harness(this, fs)
        val r = h.controller.start(h.request(MOVE, listOf("Download/a.txt"), "Download", "Download"))
        assertTrue(r is OperationController.StartResult.Rejected)
        assertEquals("a", fs.text("Download/a.txt"))
    }

    @Test
    fun `successful move clears the clipboard`() = runTest {
        fs.file("Download/a.txt", "a")
        fs.dir("Documents")
        val h = Harness(this, fs)
        val req = h.request(MOVE, listOf("Download/a.txt"), "Download", "Documents")
        h.clipboard.set(ClipboardState(req.items, MOVE, req.sourceParent, "Download"))

        h.run(req)

        assertNull(h.clipboard.state.value)
    }
}
