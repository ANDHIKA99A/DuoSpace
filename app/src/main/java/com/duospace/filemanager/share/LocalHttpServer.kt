package com.duospace.filemanager.share

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Minimal HTTP/1.1 server for the laptop browser: one request per connection
 * ("Connection: close"), bodies only with Content-Length. That is all a browser needs for
 * fetch/XHR uploads and plain downloads, and it keeps the APK free of a server library.
 * No android.* types, so it runs in JVM unit tests.
 */
class LocalHttpServer(
    private val handler: (HttpRequest) -> HttpResponse,
    private val maxConnections: Int = 16,
) {
    private var serverSocket: ServerSocket? = null
    private var pool: ExecutorService? = null
    private val active = AtomicInteger()

    val port: Int get() = serverSocket?.localPort ?: -1
    val isRunning: Boolean get() = serverSocket?.isClosed == false

    /** Binds on all interfaces. Tries [preferredPort] first, then any free port. */
    fun start(preferredPort: Int) {
        check(serverSocket == null) { "already started" }
        val socket = ServerSocket().apply { reuseAddress = true }
        try {
            socket.bind(InetSocketAddress(preferredPort))
        } catch (e: IOException) {
            socket.bind(InetSocketAddress(0))
        }
        serverSocket = socket
        val executor = Executors.newFixedThreadPool(maxConnections) { r -> Thread(r, "duospace-http").apply { isDaemon = true } }
        pool = executor
        Thread({ acceptLoop(socket, executor) }, "duospace-http-accept").apply { isDaemon = true }.start()
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        pool?.shutdownNow()
        serverSocket = null
        pool = null
    }

    private fun acceptLoop(socket: ServerSocket, executor: ExecutorService) {
        while (!socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (e: IOException) {
                break
            }
            if (active.get() >= maxConnections) {
                runCatching { client.close() }
                continue
            }
            active.incrementAndGet()
            try {
                executor.execute {
                    try {
                        serve(client)
                    } finally {
                        active.decrementAndGet()
                    }
                }
            } catch (e: Exception) {
                active.decrementAndGet()
                runCatching { client.close() }
            }
        }
    }

    private fun serve(client: Socket) {
        client.use { s ->
            s.soTimeout = READ_TIMEOUT_MS
            s.tcpNoDelay = true
            val input = BufferedInputStream(s.getInputStream(), 64 * 1024)
            val output = s.getOutputStream().buffered(64 * 1024)
            val request = try {
                parseRequest(input, s.inetAddress?.hostAddress ?: "")
            } catch (e: BadRequest) {
                writeResponse(output, HttpResponse.text(e.status, e.message ?: "Bad request"), headOnly = false)
                return
            } catch (e: IOException) {
                return
            }
            if (request.header("expect")?.equals("100-continue", ignoreCase = true) == true) {
                output.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                output.flush()
            }
            val response = try {
                handler(request)
            } catch (e: Exception) {
                HttpResponse.json(500, """{"error":${Json.str(e.message ?: "Kesalahan di HP")}}""")
            }
            try {
                writeResponse(output, response, headOnly = request.method == "HEAD")
                // A refused upload (full storage, bad name) leaves its body unread. Closing now would
                // reset the connection and the browser might never see the error, so finish sending
                // and read what is left (up to a limit) before closing.
                s.shutdownOutput()
                s.soTimeout = 5_000
                var drained = 0L
                val skip = ByteArray(64 * 1024)
                while (drained < MAX_DRAIN_BYTES) {
                    val n = request.body.read(skip)
                    if (n < 0) break
                    drained += n
                }
            } catch (e: SocketException) {
                // Browser closed the connection (cancelled download); nothing to report.
            } catch (e: IOException) {
            }
        }
    }

    private class BadRequest(val status: Int, message: String) : Exception(message)

    private fun parseRequest(input: InputStream, remote: String): HttpRequest {
        val head = readHead(input)
        val lines = head.split("\r\n")
        val parts = lines.first().split(' ')
        if (parts.size != 3 || !parts[2].startsWith("HTTP/1.")) throw BadRequest(400, "Bad request line")
        val method = parts[0].uppercase()
        val target = parts[1]
        val headers = LinkedHashMap<String, String>()
        for (line in lines.drop(1)) {
            if (line.isEmpty()) continue
            val colon = line.indexOf(':')
            if (colon <= 0) throw BadRequest(400, "Bad header")
            headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
        }
        if (headers.size > MAX_HEADERS) throw BadRequest(431, "Too many headers")
        if (headers["transfer-encoding"] != null) throw BadRequest(411, "Content-Length required")
        val length = headers["content-length"]?.let {
            it.toLongOrNull()?.takeIf { n -> n >= 0 } ?: throw BadRequest(400, "Bad Content-Length")
        } ?: 0L
        val path = decode(target.substringBefore('?'))
        val query = target.substringAfter('?', "").split('&').filter { it.isNotEmpty() }.associate {
            decode(it.substringBefore('=')) to decode(it.substringAfter('=', ""))
        }
        return HttpRequest(method, path, query, headers, LimitedInputStream(input, length), length, remote)
    }

    private fun readHead(input: InputStream): String {
        val buf = ByteArrayOutputStream(1024)
        var matched = 0
        while (true) {
            val b = input.read()
            if (b < 0) throw IOException("connection closed")
            buf.write(b)
            if (buf.size() > MAX_HEAD_BYTES) throw BadRequest(431, "Request head too large")
            matched = when {
                (matched == 0 || matched == 2) && b == '\r'.code -> matched + 1
                (matched == 1 || matched == 3) && b == '\n'.code -> matched + 1
                b == '\r'.code -> 1
                else -> 0
            }
            if (matched == 4) return String(buf.toByteArray(), 0, buf.size() - 4, Charsets.ISO_8859_1)
        }
    }

    private fun decode(s: String): String = try {
        URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")
    } catch (e: IllegalArgumentException) {
        throw BadRequest(400, "Bad URL encoding")
    }

    private fun writeResponse(out: OutputStream, response: HttpResponse, headOnly: Boolean) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(response.status).append(' ').append(reason(response.status)).append("\r\n")
        val headers = LinkedHashMap<String, String>()
        headers["Connection"] = "close"
        headers["Cache-Control"] = "no-store"
        headers["X-Content-Type-Options"] = "nosniff"
        headers["Referrer-Policy"] = "no-referrer"
        headers["Content-Type"] = response.contentType
        response.body.length?.let { headers["Content-Length"] = it.toString() }
        headers.putAll(response.headers)
        for ((k, v) in headers) sb.append(k).append(": ").append(v).append("\r\n")
        sb.append("\r\n")
        // Header values are ASCII by construction (non-ASCII file names go in filename*=UTF-8'').
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        if (!headOnly) response.body.writeTo(out)
        out.flush()
    }

    private fun reason(status: Int) = when (status) {
        100 -> "Continue"; 200 -> "OK"; 201 -> "Created"; 204 -> "No Content"
        400 -> "Bad Request"; 401 -> "Unauthorized"; 403 -> "Forbidden"; 404 -> "Not Found"
        405 -> "Method Not Allowed"; 409 -> "Conflict"; 411 -> "Length Required"; 413 -> "Payload Too Large"
        429 -> "Too Many Requests"; 431 -> "Request Header Fields Too Large"
        500 -> "Internal Server Error"; 507 -> "Insufficient Storage"
        else -> "Status"
    }

    companion object {
        private const val MAX_HEAD_BYTES = 16 * 1024
        private const val MAX_HEADERS = 100
        private const val READ_TIMEOUT_MS = 60_000
        private const val MAX_DRAIN_BYTES = 8L * 1024 * 1024
    }
}

class HttpRequest(
    val method: String,
    val path: String,
    val query: Map<String, String>,
    /** Lower-case names. */
    val headers: Map<String, String>,
    /** Ends after Content-Length bytes. */
    val body: InputStream,
    val contentLength: Long,
    val remoteAddress: String,
) {
    fun header(name: String): String? = headers[name.lowercase()]

    fun cookie(name: String): String? = header("cookie")?.split(';')
        ?.map { it.trim() }
        ?.firstOrNull { it.substringBefore('=') == name }
        ?.substringAfter('=', "")

    fun bodyText(max: Int = 4096): String {
        if (contentLength > max) throw IOException("body too large")
        return String(body.readBytes(), Charsets.UTF_8)
    }
}

sealed class ResponseBody {
    abstract val length: Long?
    abstract fun writeTo(out: OutputStream)

    class Bytes(val bytes: ByteArray) : ResponseBody() {
        override val length: Long get() = bytes.size.toLong()
        override fun writeTo(out: OutputStream) = out.write(bytes)
    }

    /** Unknown length when [length] is null: the body ends when the connection closes. */
    class Stream(override val length: Long?, val write: (OutputStream) -> Unit) : ResponseBody() {
        override fun writeTo(out: OutputStream) = write(out)
    }
}

class HttpResponse(
    val status: Int,
    val contentType: String,
    val body: ResponseBody,
    val headers: Map<String, String> = emptyMap(),
) {
    fun withHeaders(extra: Map<String, String>) = HttpResponse(status, contentType, body, headers + extra)

    companion object {
        fun json(status: Int, json: String) =
            HttpResponse(status, "application/json; charset=utf-8", ResponseBody.Bytes(json.toByteArray()))

        fun text(status: Int, text: String) =
            HttpResponse(status, "text/plain; charset=utf-8", ResponseBody.Bytes(text.toByteArray()))
    }
}

/** Reads at most [limit] bytes; never past the request body into the next bytes on the socket. */
private class LimitedInputStream(input: InputStream, private var remaining: Long) : FilterInputStream(input) {
    override fun read(): Int {
        if (remaining <= 0) return -1
        val b = super.read()
        if (b >= 0) remaining--
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (remaining <= 0) return -1
        val n = super.read(b, off, minOf(len.toLong(), remaining).toInt())
        if (n > 0) remaining -= n
        return n
    }

    override fun skip(n: Long): Long {
        val skipped = super.skip(minOf(n, remaining))
        remaining -= skipped
        return skipped
    }

    override fun available(): Int = minOf(super.available().toLong(), remaining).toInt()
    override fun close() {}
}

/** Tiny JSON writer; the API only sends flat objects and arrays of them. */
object Json {
    fun str(s: String): String {
        val sb = StringBuilder(s.length + 2).append('"')
        for (c in s) {
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c < ' ' || c == ' ' || c == ' ' -> sb.append(String.format("\\u%04x", c.code))
                c == '<' -> sb.append("\\u003c")
                else -> sb.append(c)
            }
        }
        return sb.append('"').toString()
    }

    fun obj(vararg pairs: Pair<String, Any?>): String = pairs.joinToString(",", "{", "}") { (k, v) -> "${str(k)}:${value(v)}" }

    fun arr(items: List<String>): String = items.joinToString(",", "[", "]")

    private fun value(v: Any?): String = when (v) {
        null -> "null"
        is String -> str(v)
        is Boolean, is Int, is Long -> v.toString()
        is RawJson -> v.json
        else -> str(v.toString())
    }
}

@JvmInline
value class RawJson(val json: String)
