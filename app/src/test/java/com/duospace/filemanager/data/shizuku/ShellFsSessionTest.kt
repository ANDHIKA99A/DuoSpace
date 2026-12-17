package com.duospace.filemanager.data.shizuku

import com.duospace.filemanager.util.ShellEntryCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.random.Random

/**
 * Runs [ShellFs] against a local `sh` (Git Bash on Windows, /bin/sh elsewhere) to check the
 * shared-session protocol: framing, argument quoting, small writes through the session and
 * large ones through their own process. Skipped when no `sh` is available.
 */
class ShellFsSessionTest {
    @get:Rule val temp = TemporaryFolder()

    private lateinit var fs: ShellFs
    private lateinit var dir: String
    private var launches = 0

    @Before
    fun setUp() {
        val hasShell = runCatching { ProcessBuilder("sh", "-c", "exit 0").start().waitFor() == 0 }.getOrDefault(false)
        assumeTrue("no sh on this machine", hasShell)
        // cmd is ["sh", "-c", script, name, args...]. The script goes through a file: Windows
        // process arguments cannot carry its quotes intact (Android passes argv as is).
        fs = ShellFs { cmd ->
            launches++
            val script = temp.newFile().apply { writeText(cmd[2]) }
            ProcessBuilder(listOf("sh", script.path.replace('\\', '/')) + cmd.drop(4)).start()
        }
        dir = temp.newFolder("files").path.replace('\\', '/')
    }

    private fun entry(encoded: String) = ShellEntryCodec.decode(encoded)

    @Test
    fun `odd names, small and large files, replace and listing`() {
        val name = "it's a \"test\" \$HOME & `x`.ini"
        val created = entry(fs.create(dir, name, directory = false))
        assertEquals("$dir/$name", created.path)
        assertEquals(0L, created.size)

        val small = "fps=120\nmode=ultra\n".toByteArray()
        fs.openWrite(created.path, truncate = true).use { it.write(small) }
        assertArrayEquals(small, fs.openRead(created.path).use { it.readBytes() })

        // Same name again: a new file "name (1)" is made, the first is never overwritten.
        val second = entry(fs.create(dir, name, directory = false))
        assertEquals("$dir/it's a \"test\" \$HOME & `x` (1).ini", second.path)

        fs.delete(second.path)

        // Above the inline limit: written and read by their own process. Plain name here, because
        // Java on Windows cannot pass quotes in process arguments intact (Android passes argv as is).
        val big = entry(fs.create(dir, "big.bin", directory = false))
        val large = Random(7).nextBytes(700_000)
        fs.openWrite(big.path, truncate = true).use { it.write(large) }
        assertArrayEquals(large, fs.openRead(big.path).use { it.readBytes() })

        fs.replace(big.path, created.path)
        val replaced = entry(fs.stat(created.path)!!)
        assertEquals(created.path, replaced.path)
        assertEquals(700_000L, replaced.size)
        assertFalse(File(big.path).exists())

        val folder = entry(fs.create(dir, "MLBB Script", directory = true))
        val names = fs.list(dir).map { entry(it).path.substringAfterLast('/') }.sorted()
        assertEquals(listOf("MLBB Script", name), names)
        fs.delete(folder.path)
        assertEquals(1, fs.list(dir).size)
    }

    @Test
    fun `small writes keep every byte`() {
        // Text with quotes, backslashes, % and escape look-alikes: written by the shell builtin.
        val text = "a='b' \"c\" \\n \\0101 %s %% \\c \$HOME `id`\nbaris 2\r\n\t-\n".toByteArray()
        // Every byte value, mostly binary: goes through base64.
        val binary = ByteArray(1024) { it.toByte() }
        // Mostly text with a few control bytes and NULs: builtin with escapes.
        val mixed = "hdr\u0000\u0001\u00ff".toByteArray(Charsets.ISO_8859_1) + "x".repeat(200).toByteArray()
        for ((i, data) in listOf(text, binary, mixed, ByteArray(0)).withIndex()) {
            val e = entry(fs.create(dir, "w$i.bin", directory = false))
            fs.openWrite(e.path, truncate = true).use { it.write(data) }
            assertArrayEquals("case $i", data, File(e.path).readBytes())
            assertArrayEquals("case $i read", data, fs.openRead(e.path).use { it.readBytes() })
        }
    }

    @Test
    fun `many small commands share one process`() {
        val before = launches
        val start = System.nanoTime()
        repeat(60) { i ->
            val e = entry(fs.create(dir, "f$i.txt", directory = false))
            fs.openWrite(e.path, truncate = true).use { it.write("isi $i".toByteArray()) }
            assertEquals(5L + i.toString().length - 1, entry(fs.stat(e.path)!!).size)
        }
        val ms = (System.nanoTime() - start) / 1_000_000
        println("60 files through the session: $ms ms, processes started: ${launches - before}")
        // One session for everything; nothing above the inline limit, so no extra processes.
        assertEquals(1, launches - before)
        assertEquals("isi 59", fs.openRead("$dir/f59.txt").use { String(it.readBytes()) })
    }
}
