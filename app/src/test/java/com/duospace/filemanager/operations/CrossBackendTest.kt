package com.duospace.filemanager.operations

import com.duospace.filemanager.data.storage.RoutingDocumentStorage
import com.duospace.filemanager.domain.model.ClipboardState
import com.duospace.filemanager.domain.model.OperationState
import com.duospace.filemanager.domain.model.OperationStatus
import com.duospace.filemanager.domain.model.TransferMode
import com.duospace.filemanager.domain.model.TransferRequest
import com.duospace.filemanager.fakes.FakeDocumentStorage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** SAF (Download) -> shell backend (Android/data): copy and move must go through streams. */
@OptIn(ExperimentalCoroutinesApi::class)
class CrossBackendTest {
    private val saf = FakeDocumentStorage("com.android.externalstorage.documents")
    private val shell = FakeDocumentStorage("shell", uriScheme = "shizuku")
    private val router = RoutingDocumentStorage(saf, shell, FakeDocumentStorage("archive"))

    private fun request(mode: TransferMode) = TransferRequest(
        mode = mode,
        items = listOf(saf.item("Download/Data Mod")),
        sourceParent = saf.item("Download"),
        destination = shell.item("Android/data/com.game/files"),
        destinationPath = shell.pathItems("Android/data/com.game/files"),
        verifyChecksum = true,
    )

    @Test
    fun `copy from Download into Android data`() = runTest {
        saf.buildDataMod()
        shell.dir("Android/data/com.game/files")
        val controller = OperationController(router, FileClipboard(), this)
        controller.start(request(TransferMode.COPY))
        advanceUntilIdle()
        val result = (controller.state.value as OperationState.Finished).result
        assertEquals(OperationStatus.SUCCESS, result.status)
        assertEquals(saf.snapshot("Download/Data Mod"), shell.snapshot("Android/data/com.game/files/Data Mod"))
    }

    @Test
    fun `move across backends copies then deletes the source`() = runTest {
        saf.buildDataMod()
        shell.dir("Android/data/com.game/files")
        val before = saf.snapshot("Download/Data Mod")
        val clipboard = FileClipboard()
        val controller = OperationController(router, clipboard, this)
        val req = request(TransferMode.MOVE)
        clipboard.set(ClipboardState(req.items, TransferMode.MOVE, req.sourceParent, "Download"))
        controller.start(req)
        advanceUntilIdle()
        val result = (controller.state.value as OperationState.Finished).result
        assertEquals(OperationStatus.SUCCESS, result.status)
        assertEquals(before, shell.snapshot("Android/data/com.game/files/Data Mod"))
        assertFalse(saf.exists("Download/Data Mod"))
    }
}
