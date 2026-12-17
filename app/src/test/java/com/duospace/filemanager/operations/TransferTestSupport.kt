package com.duospace.filemanager.operations

import com.duospace.filemanager.domain.model.ConflictChoice
import com.duospace.filemanager.domain.model.ConflictInfo
import com.duospace.filemanager.domain.model.OperationResult
import com.duospace.filemanager.domain.model.OperationState
import com.duospace.filemanager.domain.model.TransferMode
import com.duospace.filemanager.domain.model.TransferRequest
import com.duospace.filemanager.fakes.FakeDocumentStorage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import kotlin.random.Random

class Harness(val scope: TestScope, val fs: FakeDocumentStorage) {
    val clipboard = FileClipboard()
    val controller = OperationController(fs, clipboard, scope)
    val conflictsSeen = mutableListOf<ConflictInfo>()
    private var responder: kotlinx.coroutines.Job? = null

    /** Answers every conflict with the next choice from [choices] (the last one repeats). */
    fun answerConflicts(vararg choices: ConflictChoice) {
        var i = 0
        responder?.cancel()
        responder = scope.launch {
            controller.pendingConflict.filterNotNull().collect { pending ->
                conflictsSeen += pending.info
                controller.respond(choices[minOf(i, choices.lastIndex)])
                i++
            }
        }
    }

    fun request(
        mode: TransferMode,
        items: List<String>,
        sourceParent: String,
        destination: String,
        verifyChecksum: Boolean = true,
    ) = TransferRequest(
        mode = mode,
        items = items.map(fs::item),
        sourceParent = if (sourceParent.isEmpty()) fs.pathItems("").first() else fs.item(sourceParent),
        destination = fs.item(destination),
        destinationPath = fs.pathItems(destination),
        verifyChecksum = verifyChecksum,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    fun run(request: TransferRequest): OperationResult {
        val start = controller.start(request)
        if (start is OperationController.StartResult.Rejected) fail("Rejected: ${start.reason}")
        scope.advanceUntilIdle()
        responder?.cancel() // let runTest finish; the responder never completes on its own
        val state = controller.state.value
        assertTrue("Operation did not finish: $state", state is OperationState.Finished)
        return (state as OperationState.Finished).result
    }

    fun run(mode: TransferMode, items: List<String>, sourceParent: String, destination: String) =
        run(request(mode, items, sourceParent, destination))
}

fun randomBytes(size: Int, seed: Int = size): ByteArray = Random(seed).nextBytes(size)

/** Source layout used by several tests (the "Data Mod" example from the brief). */
fun FakeDocumentStorage.buildDataMod(base: String = "Download/Data Mod") {
    file("$base/config/settings.ini", "volume=7")
    file("$base/config/deep/nested/level.bin", "level-data")
    file("$base/textures/a.png", "PNGDATA")
    file("$base/textures/b.png", "PNGDATA-B")
    file("$base/main.dat", "MAIN")
    dir("$base/empty")
}
