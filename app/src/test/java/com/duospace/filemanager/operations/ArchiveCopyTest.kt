package com.duospace.filemanager.operations

import com.duospace.filemanager.data.storage.ArchiveDocumentStorage
import com.duospace.filemanager.data.storage.ArchiveException
import com.duospace.filemanager.data.storage.RoutingDocumentStorage
import com.duospace.filemanager.data.storage.SeekableSource
import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.model.OperationState
import com.duospace.filemanager.domain.model.OperationStatus
import com.duospace.filemanager.domain.model.TransferMode
import com.duospace.filemanager.domain.model.TransferRequest
import com.duospace.filemanager.domain.usecase.ValidateTransferUseCase
import com.duospace.filemanager.fakes.FakeDocumentStorage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A script pack in a .zip: browse it like a folder and copy its contents into Android/data. */
@OptIn(ExperimentalCoroutinesApi::class)
class ArchiveCopyTest {
    @get:Rule val temp = TemporaryFolder()

    private val saf = FakeDocumentStorage("com.android.externalstorage.documents")
    private val shell = FakeDocumentStorage("shell", uriScheme = "shizuku")
    private val payload = ByteArray(300_000) { (it * 31 % 251).toByte() }

    private fun zipBytes(vararg entries: Pair<String, ByteArray?>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, data) in entries) {
                zip.putNextEntry(ZipEntry(name))
                if (data != null) zip.write(data)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private val scriptZip = zipBytes(
        "MLBB Script/" to null,
        "MLBB Script/assets/config.ini" to "fps=120".toByteArray(),
        "MLBB Script/assets/skin.bundle" to payload,
        "MLBB Script/readme.txt" to "salin ke files".toByteArray(),
        // Crafted names must not escape the folder they are copied into.
        "../../evil.txt" to "x".toByteArray(),
        "MLBB Script\\win\\path.txt" to "w".toByteArray(),
    )

    /** Builds the backends; [seekable] true reads the zip in place like a SAF file descriptor. */
    private fun setup(seekable: Boolean): Triple<ArchiveDocumentStorage, RoutingDocumentStorage, FileItem> {
        val zipItem = saf.file("Download/script.zip", scriptZip)
        lateinit var router: RoutingDocumentStorage
        val archive = ArchiveDocumentStorage(
            cacheDir = temp.newFolder(),
            openSeekable = { item ->
                if (!seekable) {
                    null
                } else {
                    val file = File(temp.root, "seek-" + item.name).apply { writeBytes(saf.read("Download/script.zip")) }
                    SeekableSource(FileChannel.open(file.toPath(), StandardOpenOption.READ)) {}
                }
            },
            source = { router },
        )
        router = RoutingDocumentStorage(saf, shell, archive)
        return Triple(archive, router, archive.rootFor(zipItem))
    }

    private fun child(router: RoutingDocumentStorage, dir: FileItem, name: String): FileItem =
        router.listChildren(dir).first { it.name == name }

    @Test
    fun `lists the archive like folders with cleaned names`() {
        for (seekable in listOf(true, false)) {
            val (_, router, root) = setup(seekable)
            assertEquals(listOf("MLBB Script", "evil.txt"), router.listChildren(root).map { it.name }.sorted())
            val script = child(router, root, "MLBB Script")
            assertTrue(script.isDirectory)
            assertEquals(listOf("assets", "readme.txt", "win"), router.listChildren(script).map { it.name }.sorted())
            val assets = child(router, script, "assets")
            val ini = child(router, assets, "config.ini")
            assertEquals(7L, ini.size)
            assertEquals("fps=120", router.openInput(ini).use { String(it.readBytes()) })
            saf.delete(saf.item("Download/script.zip"))
        }
    }

    @Test
    fun `copies a folder out of the zip into Android data`() = runTest {
        for (seekable in listOf(true, false)) {
            val (_, router, root) = setup(seekable)
            val target = shell.dir("Android/data/com.mobile.legends/files")
            val script = child(router, root, "MLBB Script")
            val controller = OperationController(router, FileClipboard(), this)
            controller.start(
                TransferRequest(
                    mode = TransferMode.COPY,
                    items = listOf(script),
                    sourceParent = root,
                    destination = target,
                    destinationPath = shell.pathItems("Android/data/com.mobile.legends/files"),
                    verifyChecksum = true,
                ),
            )
            advanceUntilIdle()
            val result = (controller.state.value as OperationState.Finished).result
            assertEquals(OperationStatus.SUCCESS, result.status)
            val base = "Android/data/com.mobile.legends/files/MLBB Script"
            assertEquals("fps=120", shell.text("$base/assets/config.ini"))
            assertTrue(payload.contentEquals(shell.read("$base/assets/skin.bundle")))
            assertEquals("salin ke files", shell.text("$base/readme.txt"))
            assertEquals("w", shell.text("$base/win/path.txt"))
            shell.delete(shell.item("Android/data/com.mobile.legends/files/MLBB Script"))
            saf.delete(saf.item("Download/script.zip"))
        }
    }

    @Test
    fun `the archive is read only`() {
        val (_, router, root) = setup(seekable = true)
        try {
            router.createFile(root, "baru.txt")
            fail("Writing into a zip must fail")
        } catch (e: ArchiveException) {
            assertNotNull(e.message)
        }
        val validate = ValidateTransferUseCase(router)
        val script = child(router, root, "MLBB Script")
        val move = TransferRequest(
            mode = TransferMode.MOVE,
            items = listOf(script),
            sourceParent = root,
            destination = shell.dir("Android/data/com.mobile.legends/files"),
            destinationPath = emptyList(),
            verifyChecksum = false,
        )
        assertNotNull(validate(move))
        val pasteInto = move.copy(mode = TransferMode.COPY, items = listOf(saf.file("Download/a.txt", "a")), destination = root)
        assertTrue(validate(pasteInto)!!.contains("arsip ZIP"))
    }

    @Test
    fun `a file that is not a zip gives a clear message`() {
        val broken = saf.file("Download/bukan.zip", "ini bukan zip".toByteArray())
        lateinit var router: RoutingDocumentStorage
        val archive = ArchiveDocumentStorage(temp.newFolder(), { null }, { router })
        router = RoutingDocumentStorage(saf, shell, archive)
        try {
            router.listChildren(archive.rootFor(broken))
            fail("Expected ArchiveException")
        } catch (e: ArchiveException) {
            assertTrue(e.message!!.contains("bukan.zip"))
        }
    }
}
