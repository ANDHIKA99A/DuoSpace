package com.duospace.filemanager.data.shizuku

import android.os.RemoteException
import com.duospace.filemanager.operations.BackendUnavailableException
import com.duospace.filemanager.util.FileNameUtils
import com.duospace.filemanager.util.ShellEntryCodec
import rikka.shizuku.Shizuku
import java.io.FileNotFoundException
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import kotlin.concurrent.thread

/**
 * File access as the shell user (uid 2000), which on Android 11+ may read and write
 * Android/data and Android/obb. Each call runs a small toybox command inside the running
 * Shizuku server through Shizuku's remote process API.
 *
 * This replaces a Shizuku "user service": starting one makes Shizuku build an Application
 * for this package inside app_process, which crashes on some Android 16 builds
 * (NullPointerException in LoadedApk.makeApplicationInner). A remote process needs none of that.
 *
 * Paths are always passed as separate arguments ($1, $2), never pasted into the script, so
 * file names with spaces, quotes or other shell characters are safe.
 * Entries use [ShellEntryCodec]. Script exit codes: 3 = not found, 4 = already exists.
 */
class ShellFs(
    /** Starts `cmd` as the shell user. Tests pass a local process launcher. */
    private val launcher: (Array<String>) -> Process = ::launchInShizuku,
) {

    private class Result(val exit: Int, val out: String, val err: String)

    fun list(path: String): List<String> {
        val r = run(
            """[ -d "$1" ] || exit 3; find "$1" -mindepth 1 -maxdepth 1 -exec stat -L -c '$STAT' {} +""",
            path,
        )
        if (r.exit == 3) throw FileNotFoundException(path)
        val lines = r.out.lineSequence().filter { it.isNotBlank() }.toList()
        // find exits non-zero when a single child cannot be stat'ed; keep the readable ones.
        if (r.exit != 0 && lines.isEmpty() && r.err.isNotBlank()) throw IOException(cleanError(r.err, path))
        return lines.mapNotNull(::toEntry)
    }

    fun stat(path: String): String? {
        val r = run("""[ -e "$1" ] || exit 3; stat -L -c '$STAT' -- "$1"""", path)
        if (r.exit == 3) return null
        r.check(path)
        return toEntry(r.out.trim()) ?: throw IOException("Tidak dapat membaca info $path")
    }

    fun create(parent: String, name: String, directory: Boolean): String {
        // Usual case, one command: the name is free. mkdir and noclobber (set -C) fail instead of
        // touching anything that exists; then the careful path below picks "name (1)".
        val quick = run(
            if (directory) {
                """mkdir -- "$1" 2>/dev/null || exit 4; out "directory|0|0|$1""""
            } else {
                """set -C; { : > "$1"; } 2>/dev/null || exit 4; out "regular file|0|0|$1""""
            },
            "${parent.trimEnd('/')}/$name",
        )
        if (quick.exit == 0) toEntry(quick.out.trim())?.let { return it }

        val listing = run("""[ -d "$1" ] || exit 3; ls -A -- "$1"""", parent)
        if (listing.exit == 3) throw FileNotFoundException(parent)
        listing.check(parent)
        // Same behaviour as the system provider: never overwrite, pick "name (1)" instead.
        val unique = FileNameUtils.uniqueName(name, listing.out.lines().filter { it.isNotEmpty() }, directory)
        val target = "${parent.trimEnd('/')}/$unique"
        val r = if (directory) {
            run("""mkdir -- "$1"""", target)
        } else {
            run("""set -C; : > "$1"""", target) // noclobber: fails instead of truncating
        }
        r.check(target)
        return stat(target) ?: throw IOException("Gagal membuat $unique")
    }

    /** Small files come through the shared session as base64; larger ones stream from their own `cat`. */
    fun openRead(path: String): InputStream {
        val r = run(
            """[ -f "$1" ] || exit 3; s=$(stat -L -c %s -- "$1") || exit 1; [ "${'$'}s" -le $INLINE_LIMIT ] || exit 7; base64 -- "$1"""",
            path,
        )
        return when (r.exit) {
            0 -> java.io.ByteArrayInputStream(java.util.Base64.getMimeDecoder().decode(r.out))
            3 -> throw FileNotFoundException(path)
            7 -> streamRead(path)
            else -> throw IOException(cleanError(r.err, path))
        }
    }

    private fun streamRead(path: String): InputStream {
        val process = start("""[ -f "$1" ] || { echo "No such file" >&2; exit 3; }; exec cat -- "$1"""", path)
        val stderr = drain(process.errorStream)
        return object : FilterInputStream(process.inputStream) {
            private var finished = false

            override fun read(): Int = super.read().also { if (it < 0) finish() }

            override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it < 0) finish() }

            // At end of data, make sure cat really succeeded: a failed read must never look like an empty file.
            private fun finish() {
                if (finished) return
                finished = true
                val exit = process.waitFor()
                if (exit == 3) throw FileNotFoundException(path)
                if (exit != 0) throw IOException(cleanError(stderr.text(), path))
            }

            override fun close() {
                try {
                    super.close()
                } finally {
                    if (!finished) process.destroy()
                }
            }
        }
    }

    /**
     * Buffers up to [INLINE_LIMIT] bytes and writes them through the shared session on close;
     * as soon as a file turns out larger, it switches to its own streaming `cat` process.
     */
    fun openWrite(path: String, truncate: Boolean): OutputStream = object : OutputStream() {
        private val buffer = java.io.ByteArrayOutputStream()
        private var stream: OutputStream? = null
        private var closed = false

        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

        override fun write(b: ByteArray, off: Int, len: Int) {
            stream?.let { return it.write(b, off, len) }
            if (buffer.size() + len <= INLINE_LIMIT) {
                buffer.write(b, off, len)
                return
            }
            val s = streamWrite(path, truncate)
            stream = s
            buffer.writeTo(s)
            buffer.reset()
            s.write(b, off, len)
        }

        override fun flush() {
            stream?.flush()
        }

        override fun close() {
            if (closed) return
            closed = true
            stream?.let { return it.close() }
            val bytes = buffer.toByteArray()
            val redirect = if (truncate) ">" else ">>"
            val escaped = escapeForWr(bytes)
            // Mostly text (configs, scripts): the shell's own print writes it, no program start.
            // Mostly binary: base64 is far shorter than escapes, worth its one program start.
            val script = if (escaped != null) {
                "wr '$escaped' $redirect \"\$1\""
            } else {
                val data = java.util.Base64.getMimeEncoder(76, byteArrayOf(10)).encodeToString(bytes)
                "base64 -d $redirect \"\$1\" <<'DUOSPACE_DATA'\n$data\nDUOSPACE_DATA"
            }
            val r = run(script, path)
            if (r.exit != 0) throw IOException(cleanError(r.err, path))
        }
    }

    /**
     * Bytes as a single-quoted argument for `wr`: printable ASCII and newlines as they are,
     * everything else (and ' and \\) as \\0ooo, which print and printf %b turn back into the
     * exact byte. Null when that would be more than about twice the size (binary data).
     */
    private fun escapeForWr(bytes: ByteArray): String? {
        val out = StringBuilder(bytes.size + 16)
        val limit = bytes.size * 2 + 64
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            if (v == 0x0A || (v in 0x20..0x7E && v != 0x5C && v != 0x27)) {
                out.append(v.toChar())
            } else {
                out.append("\\0").append(((v shr 6) and 7).digitToChar()).append(((v shr 3) and 7).digitToChar()).append((v and 7).digitToChar())
            }
            if (out.length > limit) return null
        }
        return out.toString()
    }

    private fun streamWrite(path: String, truncate: Boolean): OutputStream {
        val script = if (truncate) """exec cat > "$1"""" else """exec cat >> "$1""""
        val process = start(script, path)
        val stderr = drain(process.errorStream)
        drain(process.inputStream)
        return object : FilterOutputStream(process.outputStream) {
            private var closed = false

            override fun write(b: ByteArray, off: Int, len: Int) {
                try {
                    out.write(b, off, len)
                } catch (e: IOException) {
                    // The pipe breaks when cat stops early (e.g. disk full): report cat's own reason.
                    throw IOException(failureReason(process, stderr, path) ?: e.message, e)
                }
            }

            // Closing waits for cat to finish; ENOSPC and other write errors surface here.
            override fun close() {
                if (closed) return
                closed = true
                try {
                    out.flush()
                    out.close()
                } catch (e: IOException) {
                    throw IOException(failureReason(process, stderr, path) ?: e.message, e)
                }
                val exit = process.waitFor()
                if (exit != 0) throw IOException(cleanError(stderr.text(), path))
            }
        }
    }

    /**
     * Puts [tempPath] in place of the file at [targetPath] with one rename, which replaces the
     * old file atomically: either the new file is there or the old one is untouched.
     */
    fun replace(tempPath: String, targetPath: String) {
        val r = run("""[ -f "$1" ] || exit 3; [ -d "$2" ] && exit 4; mv -f -- "$1" "$2"""", tempPath, targetPath)
        when (r.exit) {
            3 -> throw FileNotFoundException(tempPath)
            4 -> throw IOException("Tujuan berupa folder: $targetPath")
        }
        r.check(targetPath)
    }

    fun delete(path: String) {
        val r = run("""[ -e "$1" ] || [ -L "$1" ] || exit 3; rm -rf -- "$1"""", path)
        if (r.exit == 3) throw FileNotFoundException(path)
        r.check(path)
    }

    fun rename(path: String, newName: String): String {
        val target = "${path.trimEnd('/').substringBeforeLast('/')}/$newName"
        val r = run("""[ -e "$1" ] || exit 3; [ -e "$2" ] && exit 4; mv -- "$1" "$2"""", path, target)
        when (r.exit) {
            3 -> throw FileNotFoundException(path)
            4 -> throw IOException("$newName sudah ada")
        }
        r.check(path)
        return stat(target) ?: throw IOException("Gagal mengganti nama ke $newName")
    }

    /**
     * Instant move within one filesystem. Returns null (caller falls back to copy + verify + delete)
     * when source and target are on different devices, so mv never silently copies.
     */
    fun move(path: String, targetDir: String): String? {
        val target = "${targetDir.trimEnd('/')}/${path.trimEnd('/').substringAfterLast('/')}"
        val r = run(
            """[ -e "$1" ] || exit 3; [ -e "$3" ] && exit 4
            |[ "$(stat -c %d -- "$1")" = "$(stat -c %d -- "$2")" ] || exit 5
            |mv -- "$1" "$3"""".trimMargin(),
            path, targetDir, target,
        )
        if (r.exit != 0) return null
        return stat(target)
    }

    fun freeSpace(path: String): Long {
        val r = run("""stat -f -c '%a %S' -- "$1"""", path)
        if (r.exit != 0) return -1
        val numbers = r.out.trim().split(' ').mapNotNull { it.toLongOrNull() }
        return if (numbers.size == 2) numbers[0] * numbers[1] else -1
    }

    // --- process plumbing -------------------------------------------------------------------

    /**
     * Runs a short command in the shared shell session. Starting a process through Shizuku costs
     * tens of milliseconds, and a copy needs several small commands per file, so they all go
     * through one long-lived `sh` instead. If the session died (Shizuku restarted) it is started
     * again once.
     */
    // Counters for the performance log line (commands through the session, own processes started).
    @Volatile private var commandCount = 0
    @Volatile private var commandNs = 0L
    @Volatile private var processCount = 0

    /** "cmds=… cmdMs=… procs=…" since the last call; resets the counters. */
    fun takePerfSummary(): String = synchronized(sessionLock) {
        val s = "cmds=$commandCount cmdMs=${commandNs / 1_000_000} procs=$processCount"
        commandCount = 0
        commandNs = 0
        processCount = 0
        s
    }

    private fun run(script: String, vararg args: String): Result = synchronized(sessionLock) {
        val started = System.nanoTime()
        try {
            runInSession(script, args)
        } finally {
            commandCount++
            commandNs += System.nanoTime() - started
        }
    }

    private fun runInSession(script: String, args: Array<out String>): Result {
        val first = session ?: Session().also { session = it }
        return try {
            first.run(script, args)
        } catch (e: SessionEndedException) {
            first.close()
            val fresh = Session().also { session = it }
            try {
                fresh.run(script, args)
            } catch (e2: SessionEndedException) {
                fresh.close()
                session = null
                throw BackendUnavailableException(
                    "Shizuku tidak berjalan. Buka aplikasi Shizuku lalu tekan Start (perlu diulang setelah HP restart).",
                )
            }
        }
    }

    private class SessionEndedException : IOException("shell session ended")

    private val sessionLock = Any()
    private var session: Session? = null

    /**
     * One `sh` in the Shizuku server. Each command runs in a subshell with stdin from /dev/null
     * (so it can never read the command stream), its arguments set with `set --` in single quotes,
     * and its output framed by a random marker followed by the exit code and stderr.
     */
    private inner class Session {
        private val process = start("exec sh")
        private val input = process.outputStream.bufferedWriter(Charsets.UTF_8)
        private val output = process.inputStream.bufferedReader(Charsets.UTF_8)
        private val mark = "__DUOSPACE_" + java.util.UUID.randomUUID().toString().replace("-", "") + "__"

        init {
            drain(process.errorStream)
            // out: one line, as is. wr: bytes from \0ooo escapes. Both built in (no program start):
            // mksh (Android) has print; elsewhere printf is a builtin. Android's printf is not.
            input.write("if [ -n \"\$KSH_VERSION\" ]; then out() { print -r -- \"\$1\"; }; wr() { print -n -- \"\$1\"; }; ")
            input.write("else out() { printf '%s\\n' \"\$1\"; }; wr() { printf %b \"\$1\"; }; fi\n")
            // Here-documents (small writes) need a writable temp dir for the shell user.
            input.write("[ -d /data/local/tmp ] && export TMPDIR=/data/local/tmp\n")
            input.write("E=\$(mktemp /data/local/tmp/duospace.XXXXXX 2>/dev/null) || E=/dev/null\n")
            input.write("trap '[ \"\$E\" = /dev/null ] || rm -f \"\$E\"' EXIT\n")
            input.flush()
        }

        fun run(script: String, args: Array<out String>): Result {
            val command = buildString {
                append("set --")
                for (arg in args) append(' ').append(quote(arg))
                append("\n( ").append(script).append("\n) </dev/null 2>\"\$E\"; c=\$?; ")
                // print is built into mksh; printf is a separate program on Android (~20 ms per start).
                append("out \"\"; out \"").append(mark).append(" \$c\"; ")
                append("[ \$c = 0 ] || cat \"\$E\" 2>/dev/null; out \"\"; out \"").append(mark).append("\"\n")
            }
            try {
                input.write(command)
                input.flush()
            } catch (e: IOException) {
                throw SessionEndedException()
            }
            val out = StringBuilder()
            var exit: Int
            while (true) {
                val line = output.readLine() ?: throw SessionEndedException()
                if (line.startsWith("$mark ")) {
                    exit = line.substringAfter(' ').trim().toIntOrNull() ?: 1
                    break
                }
                out.append(line).append('\n')
            }
            val err = StringBuilder()
            while (true) {
                val line = output.readLine() ?: throw SessionEndedException()
                if (line == mark) break
                err.append(line).append('\n')
            }
            return Result(exit, out.toString(), err.toString())
        }

        fun close() {
            runCatching { input.close() }
            runCatching { process.destroy() }
        }

        private fun quote(value: String) = "'" + value.replace("'", "'\\''") + "'"
    }

    private fun Result.check(path: String) {
        if (exit != 0) throw IOException(cleanError(err, path))
    }

    private fun start(script: String, vararg args: String): Process {
        val cmd = arrayOf("sh", "-c", script, "duospace", *args)
        processCount++
        try {
            return launcher(cmd)
        } catch (e: InvocationTargetException) {
            throw describeStartFailure(e.targetException ?: e)
        } catch (e: ReflectiveOperationException) {
            throw BackendUnavailableException("Versi Shizuku ini tidak didukung. Perbarui Shizuku.")
        }
    }

    private fun describeStartFailure(t: Throwable): IOException = when {
        t is SecurityException -> BackendUnavailableException(
            "DuoSpace belum diberi izin oleh Shizuku. Buka folder lagi lalu izinkan.",
        )
        t is RemoteException || t.cause is RemoteException || t is IllegalStateException -> BackendUnavailableException(
            "Shizuku tidak berjalan. Buka aplikasi Shizuku lalu tekan Start (perlu diulang setelah HP restart).",
        )
        else -> IOException(t.message ?: t.javaClass.simpleName, t)
    }

    /** Collects a stream on a background thread so a full pipe can never block the process. */
    private class Drain(stream: InputStream) {
        private val buffer = StringBuilder()
        private val worker = thread(isDaemon = true, name = "shellfs-drain") {
            runCatching {
                stream.bufferedReader().use { reader ->
                    val chunk = CharArray(4096)
                    while (true) {
                        val n = reader.read(chunk)
                        if (n < 0) break
                        synchronized(buffer) { if (buffer.length < 16_384) buffer.append(chunk, 0, n) }
                    }
                }
            }
        }

        fun text(waitMs: Long = 2_000): String {
            worker.join(waitMs)
            return synchronized(buffer) { buffer.toString() }
        }
    }

    private fun drain(stream: InputStream) = Drain(stream)

    private fun failureReason(process: Process, stderr: Drain, path: String): String? {
        process.waitFor()
        return stderr.text().takeIf { it.isNotBlank() }?.let { cleanError(it, path) }
    }

    /** Keeps the system's reason ("No space left on device", "Permission denied") for TransferErrors. */
    private fun cleanError(err: String, path: String): String {
        val line = err.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }
            ?: return "Perintah shell gagal untuk $path"
        return line.substringAfterLast(": ", line).let { reason ->
            if (reason.isBlank()) line else "$reason ($path)"
        }
    }

    private fun toEntry(line: String): String? {
        val parts = line.split('|', limit = 4)
        if (parts.size != 4 || parts[3].isEmpty()) return null
        val isDir = parts[0] == "directory"
        return ShellEntryCodec.encode(
            path = parts[3],
            isDirectory = isDir,
            size = parts[1].toLongOrNull() ?: -1,
            lastModified = (parts[2].toLongOrNull() ?: 0) * 1000,
        )
    }

    private companion object {
        const val STAT = "%F|%s|%Y|%n"

        // Files up to this size travel through the shared session instead of their own process.
        const val INLINE_LIMIT = 512 * 1024
    }
}

// Shizuku.newProcess is hidden in API 13 but is the supported transport underneath
// ShizukuRemoteProcess; it runs the command in the Shizuku server (shell uid).
private val newProcess: Method by lazy {
    Shizuku::class.java.getDeclaredMethod(
        "newProcess",
        Array<String>::class.java,
        Array<String>::class.java,
        String::class.java,
    ).apply { isAccessible = true }
}

private fun launchInShizuku(cmd: Array<String>): Process = newProcess.invoke(null, cmd, null, null) as Process
