package com.duospace.filemanager.share

import com.duospace.filemanager.domain.model.FileItem
import com.duospace.filemanager.domain.repository.DocumentStorage
import com.duospace.filemanager.util.FileNameUtils
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A folder the laptop may open: one of the panel roots (SAF grant or Shizuku path). */
class ShareRoot(val name: String, val description: String, val item: FileItem)

sealed interface ShareEvent {
    data class Connected(val address: String) : ShareEvent
    data class Received(val name: String, val size: Long, val folder: String, val folderUri: String, val durationMs: Long = 0) : ShareEvent
    data class Sent(val name: String, val size: Long, val durationMs: Long = 0) : ShareEvent
    data class SentZip(val name: String, val files: Int, val size: Long = 0, val durationMs: Long = 0) : ShareEvent
    data class FolderCreated(val name: String, val folder: String, val folderUri: String) : ShareEvent
    data class Deleted(val name: String, val isDirectory: Boolean, val folder: String, val folderUri: String) : ShareEvent
}

/** One upload or download in flight; the phone polls [done] to show progress and speed. */
class TransferProgress(val name: String, val incoming: Boolean, val total: Long, val startedAt: Long) {
    internal val bytes = AtomicLong()
    val done: Long get() = bytes.get()
}

/**
 * The HTTP API the laptop's browser talks to. Access needs the 6-digit PIN shown on the phone;
 * a correct PIN gives the browser a session cookie for this run of the server only.
 *
 * - Folders and files are addressed by opaque handles handed out by listings, never by paths,
 *   so the browser can only reach what is inside the shared roots.
 * - Wrong PINs lock login out for 30 s after 5 tries, doubling each further miss (max 10 min).
 * - POSTs need the X-DuoSpace header (a cross-site form cannot send it) and the Host must be an
 *   IP address, which stops DNS-rebinding pages from reaching the server.
 * - Downloads are served with "CSP: sandbox", so an HTML file from the phone cannot run script
 *   with this page's cookie.
 */
class ShareApi(
    private val storage: DocumentStorage,
    private val pin: String,
    private val deviceName: String,
    private val roots: () -> List<ShareRoot>,
    private val allowUpload: () -> Boolean,
    private val asset: (String) -> ByteArray?,
    private val onEvent: (ShareEvent) -> Unit = {},
    private val onActivity: () -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val random = SecureRandom()
    private val sessions = ConcurrentHashMap<String, String>()
    private val byId = ConcurrentHashMap<String, FileItem>()
    private val idByUri = ConcurrentHashMap<String, String>()
    /** Item URI -> the folder it was listed in; delete needs the parent and only allows listed items. */
    private val parentOf = ConcurrentHashMap<String, FileItem>()
    private val nextId = AtomicLong(1)

    /** Uploads/downloads in progress; the idle timer leaves the server alone while > 0. */
    val activeTransfers = AtomicInteger()
    private val inFlight: MutableSet<TransferProgress> = ConcurrentHashMap.newKeySet()

    /** Transfers running right now, oldest first. */
    fun transfers(): List<TransferProgress> = inFlight.sortedBy { it.startedAt }

    private val lock = Any()
    private var failures = 0
    private var lockedUntil = 0L

    fun handle(req: HttpRequest): HttpResponse {
        if (!hostAllowed(req.header("host"))) return error(403, "Buka DuoSpace lewat alamat IP yang tampil di HP.")
        onActivity()
        return when (req.path) {
            "/", "/index.html" -> page()
            "/font/regular.ttf", "/font/medium.ttf", "/font/semibold.ttf", "/font/bold.ttf" -> font(req.path.removePrefix("/font/"))
            "/api/login" -> post(req) { login(req) }
            else -> {
                if (!req.path.startsWith("/api/")) return error(404, "Tidak ditemukan")
                val token = req.cookie(COOKIE)
                if (token == null || !sessions.containsKey(token)) return error(401, "Masukkan PIN dulu.")
                when (req.path) {
                    "/api/session" -> HttpResponse.json(200, Json.obj("device" to deviceName, "upload" to allowUpload()))
                    "/api/logout" -> post(req) { sessions.remove(token); HttpResponse.json(200, "{}").withHeaders(mapOf("Set-Cookie" to "$COOKIE=; Path=/; Max-Age=0")) }
                    "/api/roots" -> get(req) { listRoots() }
                    "/api/list" -> get(req) { list(req) }
                    "/api/download" -> get(req) { download(req) }
                    "/api/zip" -> get(req) { zip(req) }
                    "/api/upload" -> post(req) { upload(req) }
                    "/api/mkdir" -> post(req) { mkdir(req) }
                    "/api/delete" -> post(req) { delete(req) }
                    else -> error(404, "Tidak ditemukan")
                }
            }
        }
    }

    // ------------------------------------------------------------------ auth

    private fun login(req: HttpRequest): HttpResponse {
        val now = clock()
        synchronized(lock) {
            if (now < lockedUntil) return locked(now)
        }
        val given = runCatching { req.bodyText(64) }.getOrDefault("").filter { it.isDigit() }
        val ok = MessageDigest.isEqual(given.toByteArray(), pin.toByteArray())
        synchronized(lock) {
            if (!ok) {
                failures++
                if (failures >= MAX_TRIES) {
                    val extra = (failures - MAX_TRIES).coerceAtMost(5)
                    lockedUntil = now + (LOCK_MS shl extra).coerceAtMost(MAX_LOCK_MS)
                    return locked(now)
                }
                return HttpResponse.json(401, Json.obj("error" to "PIN salah. Lihat kode di HP.", "left" to MAX_TRIES - failures))
            }
            failures = 0
        }
        val token = ByteArray(24).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        sessions[token] = req.remoteAddress
        onEvent(ShareEvent.Connected(req.remoteAddress))
        return HttpResponse.json(200, Json.obj("ok" to true, "device" to deviceName, "upload" to allowUpload()))
            .withHeaders(mapOf("Set-Cookie" to "$COOKIE=$token; Path=/; HttpOnly; SameSite=Strict"))
    }

    private fun locked(now: Long): HttpResponse {
        val seconds = ((lockedUntil - now + 999) / 1000).coerceAtLeast(1)
        return HttpResponse.json(429, Json.obj("error" to "Terlalu banyak PIN salah. Coba lagi dalam $seconds detik.", "retryAfter" to seconds))
            .withHeaders(mapOf("Retry-After" to seconds.toString()))
    }

    private fun hostAllowed(host: String?): Boolean {
        if (host == null) return false
        val name = if (host.startsWith("[")) host.substringBefore(']').removePrefix("[") else host.substringBefore(':')
        return name == "localhost" || IPV4.matches(name) || (host.startsWith("[") && name.contains(':'))
    }

    // ------------------------------------------------------------------ browsing

    private fun listRoots(): HttpResponse {
        val items = roots().map { r ->
            Json.obj("id" to idFor(r.item), "name" to r.name, "description" to r.description, "writable" to (r.item.canWrite && allowUpload()))
        }
        return HttpResponse.json(200, Json.arr(items))
    }

    private fun list(req: HttpRequest): HttpResponse {
        val dir = item(req, "id") ?: return error(404, "Folder tidak ditemukan. Muat ulang halaman.")
        if (!dir.isDirectory) return error(400, "Bukan folder")
        val children = try {
            storage.listChildren(dir)
        } catch (e: Exception) {
            return error(403, "Folder ini tidak bisa dibuka: ${e.message ?: "akses ditolak"}")
        }
        val writable = dir.canWrite && allowUpload()
        children.forEach { parentOf[it.uri] = dir }
        val items = children
            .filter { !it.name.startsWith(".") }
            .sortedWith(compareBy<FileItem>({ !it.isDirectory }, { it.name.lowercase() }))
            .map {
                Json.obj(
                    "id" to idFor(it), "name" to it.name, "dir" to it.isDirectory,
                    "size" to it.size, "modified" to it.lastModified, "mime" to it.mimeType,
                    "deletable" to (writable && it.canDelete),
                )
            }
        return HttpResponse.json(
            200,
            Json.obj("id" to idFor(dir), "name" to dir.name, "writable" to (dir.canWrite && allowUpload()), "items" to RawJson(Json.arr(items))),
        )
    }

    // ------------------------------------------------------------------ phone -> laptop

    private fun download(req: HttpRequest): HttpResponse {
        val file = item(req, "id") ?: return error(404, "File tidak ditemukan. Muat ulang halaman.")
        if (file.isDirectory) return error(400, "Ini folder; unduh sebagai ZIP.")
        val inline = req.query["inline"] == "1" && INLINE.any { file.mimeType.startsWith(it) }
        val input = try {
            storage.openInput(file)
        } catch (e: Exception) {
            return error(403, "File ini tidak bisa dibaca: ${e.message ?: "akses ditolak"}")
        }
        val length = file.size.takeIf { it >= 0 }
        val body = ResponseBody.Stream(length) { out ->
            transfer(file.name, incoming = false, total = length ?: -1) { p ->
                val n = input.use { copy(it, out, p) }
                onEvent(ShareEvent.Sent(file.name, n, clock() - p.startedAt))
            }
        }
        val type = file.mimeType.ifEmpty { "application/octet-stream" }
        return HttpResponse(200, if (inline) type else "application/octet-stream", body, fileHeaders(file.name, inline))
    }

    private fun zip(req: HttpRequest): HttpResponse {
        val dir = item(req, "id") ?: return error(404, "Folder tidak ditemukan. Muat ulang halaman.")
        if (!dir.isDirectory) return error(400, "Bukan folder")
        val body = ResponseBody.Stream(null) { out ->
            transfer("${dir.name}.zip", incoming = false, total = -1) { p ->
                var files = 0
                ZipOutputStream(CountingOutputStream(out, p)).use { zip ->
                    zip.setLevel(Deflater.BEST_SPEED)
                    fun walk(folder: FileItem, prefix: String) {
                        val children = runCatching { storage.listChildren(folder) }.getOrDefault(emptyList())
                        if (children.isEmpty()) {
                            zip.putNextEntry(ZipEntry("$prefix/"))
                            zip.closeEntry()
                        }
                        for (child in children.sortedBy { it.name.lowercase() }) {
                            val path = "$prefix/${child.name}"
                            if (child.isDirectory) {
                                walk(child, path)
                            } else {
                                // A file that cannot be opened is left out; a failure while writing aborts.
                                val input = runCatching { storage.openInput(child) }.getOrNull() ?: continue
                                zip.putNextEntry(ZipEntry(path).apply { if (child.lastModified > 0) time = child.lastModified })
                                input.use { copy(it, zip) }
                                zip.closeEntry()
                                files++
                            }
                        }
                    }
                    walk(dir, dir.name)
                }
                onEvent(ShareEvent.SentZip(dir.name, files, p.done, clock() - p.startedAt))
            }
        }
        return HttpResponse(200, "application/zip", body, fileHeaders("${dir.name}.zip", inline = false))
    }

    // ------------------------------------------------------------------ laptop -> phone

    private fun upload(req: HttpRequest): HttpResponse {
        if (!allowUpload()) return error(403, "Mengubah file dari laptop dimatikan di DuoSpace.")
        val parent = item(req, "dir") ?: return error(404, "Folder tujuan tidak ditemukan. Muat ulang halaman.")
        if (!parent.isDirectory || !parent.canWrite) return error(403, "Folder ini hanya bisa dibaca.")
        val name = req.query["name"]?.trim().orEmpty()
        FileNameUtils.validateNewName(name, emptyList())?.let { return error(400, it) }
        val length = req.contentLength
        storage.availableBytes(parent)?.let { free ->
            if (free < length) return error(507, "Penyimpanan HP tidak cukup untuk \"$name\".")
        }
        return transfer(name, incoming = true, total = length) { p ->
            val existing = storage.listChildren(parent).map { it.name }
            val finalName = FileNameUtils.uniqueName(name, existing, isDirectory = false)
            val tempName = FileNameUtils.uniqueName(".$finalName.duospace-tmp", existing, isDirectory = false)
            var temp: FileItem? = null
            try {
                val created = storage.createFile(parent, tempName)
                temp = created
                val written = storage.openOutput(created, truncate = true).use { copy(req.body, it, p) }
                if (written != length) throw IOException("Kiriman terputus ($written dari $length byte).")
                val check = storage.refresh(created)
                if (check != null && check.size >= 0 && check.size != length) throw IOException("Ukuran file di HP tidak cocok.")
                val done = storage.rename(check ?: created, finalName)
                temp = null
                onEvent(ShareEvent.Received(done.name, length, parent.name, parent.uri, clock() - p.startedAt))
                HttpResponse.json(201, Json.obj("id" to idFor(done), "name" to done.name))
            } catch (e: Exception) {
                temp?.let { t -> runCatching { storage.delete(t) } }
                error(500, "Gagal menyimpan \"$name\": ${e.message ?: "kesalahan tidak dikenal"}")
            }
        }
    }

    private fun mkdir(req: HttpRequest): HttpResponse {
        if (!allowUpload()) return error(403, "Mengubah file dari laptop dimatikan di DuoSpace.")
        val parent = item(req, "dir") ?: return error(404, "Folder tidak ditemukan. Muat ulang halaman.")
        if (!parent.isDirectory || !parent.canWrite) return error(403, "Folder ini hanya bisa dibaca.")
        val name = req.query["name"]?.trim().orEmpty()
        val existing = runCatching { storage.listChildren(parent).map { it.name } }.getOrDefault(emptyList())
        FileNameUtils.validateNewName(name, existing)?.let { return error(if (existing.any { e -> e.equals(name, true) }) 409 else 400, it) }
        return try {
            val created = storage.createDirectory(parent, name)
            onEvent(ShareEvent.FolderCreated(created.name, parent.name, parent.uri))
            HttpResponse.json(201, Json.obj("id" to idFor(created), "name" to created.name))
        } catch (e: Exception) {
            error(500, "Folder tidak bisa dibuat: ${e.message ?: "kesalahan tidak dikenal"}")
        }
    }

    /**
     * Deletes one listed file or folder (with its contents). A shared root itself can never be
     * deleted: for "Penyimpanan internal" via Shizuku that would wipe the whole storage.
     */
    private fun delete(req: HttpRequest): HttpResponse {
        if (!allowUpload()) return error(403, "Mengubah file dari laptop dimatikan di DuoSpace.")
        val target = item(req, "id") ?: return error(404, "Item tidak ditemukan. Muat ulang halaman.")
        if (roots().any { it.item.uri == target.uri }) return error(403, "Folder yang dibagikan tidak bisa dihapus dari laptop.")
        val parent = parentOf[target.uri] ?: return error(404, "Item tidak ditemukan. Muat ulang halaman.")
        if (!target.canDelete || !parent.canWrite) return error(403, "\"${target.name}\" tidak bisa dihapus.")
        return try {
            storage.delete(target)
            parentOf.remove(target.uri)
            idByUri.remove(target.uri)?.let { byId.remove(it) }
            onEvent(ShareEvent.Deleted(target.name, target.isDirectory, parent.name, parent.uri))
            HttpResponse.json(200, Json.obj("name" to target.name))
        } catch (e: Exception) {
            error(500, "Gagal menghapus \"${target.name}\": ${e.message ?: "kesalahan tidak dikenal"}")
        }
    }

    // ------------------------------------------------------------------ helpers

    private fun page(): HttpResponse {
        val html = asset("index.html") ?: return error(500, "Halaman tidak ditemukan")
        return HttpResponse(
            200, "text/html; charset=utf-8", ResponseBody.Bytes(html),
            mapOf(
                "Content-Security-Policy" to "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; " +
                    "img-src 'self' data: blob:; media-src 'self'; font-src 'self'; connect-src 'self'; frame-ancestors 'none'",
                "X-Frame-Options" to "DENY",
            ),
        )
    }

    private fun font(name: String): HttpResponse {
        val bytes = asset("font/$name") ?: return error(404, "Tidak ditemukan")
        return HttpResponse(200, "font/ttf", ResponseBody.Bytes(bytes))
    }

    private fun idFor(item: FileItem): String {
        val id = idByUri.computeIfAbsent(item.uri) { "h" + nextId.getAndIncrement().toString(36) }
        byId[id] = item
        return id
    }

    private fun item(req: HttpRequest, key: String): FileItem? = req.query[key]?.let { byId[it] }

    private inline fun get(req: HttpRequest, block: () -> HttpResponse) =
        if (req.method == "GET") block() else error(405, "Metode tidak didukung")

    private inline fun post(req: HttpRequest, block: () -> HttpResponse) = when {
        req.method != "POST" -> error(405, "Metode tidak didukung")
        req.header("x-duospace") != "1" -> error(403, "Permintaan ditolak")
        else -> block()
    }

    private inline fun <T> transfer(name: String, incoming: Boolean, total: Long, block: (TransferProgress) -> T): T {
        val progress = TransferProgress(name, incoming, total, clock())
        activeTransfers.incrementAndGet()
        inFlight.add(progress)
        try {
            return block(progress)
        } finally {
            inFlight.remove(progress)
            activeTransfers.decrementAndGet()
            onActivity()
        }
    }

    /** Counts what the ZIP writer pushes to the socket, since a ZIP's size is not known up front. */
    private class CountingOutputStream(private val out: OutputStream, private val progress: TransferProgress) : OutputStream() {
        override fun write(b: Int) {
            out.write(b)
            progress.bytes.incrementAndGet()
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
            progress.bytes.addAndGet(len.toLong())
        }

        override fun flush() = out.flush()
        override fun close() = out.close()
    }

    private fun copy(input: InputStream, out: OutputStream, progress: TransferProgress? = null): Long {
        val buf = ByteArray(256 * 1024)
        var total = 0L
        var sinceActivity = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            progress?.bytes?.addAndGet(n.toLong())
            total += n
            sinceActivity += n
            if (sinceActivity >= 4L * 1024 * 1024) {
                sinceActivity = 0
                onActivity()
            }
        }
        return total
    }

    private fun fileHeaders(name: String, inline: Boolean): Map<String, String> {
        val ascii = name.map { if (it.code in 32..126 && it != '"' && it != '\\') it else '_' }.joinToString("")
        val encoded = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
        return mapOf(
            "Content-Disposition" to "${if (inline) "inline" else "attachment"}; filename=\"$ascii\"; filename*=UTF-8''$encoded",
            "Content-Security-Policy" to "sandbox",
        )
    }

    private fun error(status: Int, message: String) = HttpResponse.json(status, Json.obj("error" to message))

    companion object {
        const val COOKIE = "duospace_session"
        private const val MAX_TRIES = 5
        private const val LOCK_MS = 30_000L
        private const val MAX_LOCK_MS = 10 * 60_000L
        private val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")
        private val INLINE = listOf("image/jpeg", "image/png", "image/gif", "image/webp", "image/bmp", "video/", "audio/", "text/plain")

        fun newPin(random: SecureRandom = SecureRandom()): String = "%06d".format(random.nextInt(1_000_000))
    }
}
