package com.duospace.filemanager.share

import com.duospace.filemanager.fakes.FakeDocumentStorage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

class ShareApiTest {
    private lateinit var fs: FakeDocumentStorage
    private lateinit var server: LocalHttpServer
    private lateinit var api: ShareApi
    private var now = 1_000_000L
    private var uploads = true
    private val events = mutableListOf<ShareEvent>()

    @Before
    fun setUp() {
        fs = FakeDocumentStorage()
        fs.file("Download/catatan.txt", "halo laptop")
        fs.file("Download/Foto/a.jpg", "AAAA")
        fs.file("Download/Foto/b.jpg", "BB")
        fs.dir("Download/Kosong")
        api = newApi()
        server = LocalHttpServer(api::handle)
        server.start(0)
    }

    @After
    fun tearDown() = server.stop()

    private fun newApi() = ShareApi(
        storage = fs,
        pin = PIN,
        deviceName = "HP Uji",
        roots = { listOf(ShareRoot("Download", "Penyimpanan internal / Download", fs.dir("Download"))) },
        allowUpload = { uploads },
        asset = { name -> if (name == "index.html") "<html>ok</html>".toByteArray() else null },
        onEvent = { events += it },
        clock = { now },
    )

    // ------------------------------------------------------------ HTTP helpers

    private class Res(val status: Int, val body: ByteArray, val headers: Map<String, List<String>>) {
        val text get() = String(body)
        fun header(name: String) = headers.entries.firstOrNull { it.key?.equals(name, true) == true }?.value?.firstOrNull()
    }

    private fun call(method: String, path: String, body: ByteArray? = null, cookie: String? = null, csrf: Boolean = true): Res {
        val conn = URL("http://127.0.0.1:${server.port}$path").openConnection() as HttpURLConnection
        conn.requestMethod = method
        if (csrf) conn.setRequestProperty("X-DuoSpace", "1")
        cookie?.let { conn.setRequestProperty("Cookie", it) }
        if (body != null) {
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(body.size)
            conn.outputStream.use { it.write(body) }
        }
        val status = conn.responseCode
        val stream = if (status >= 400) conn.errorStream else conn.inputStream
        val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
        return Res(status, bytes, conn.headerFields)
    }

    private fun login(): String {
        val res = call("POST", "/api/login", PIN.toByteArray())
        assertEquals(200, res.status)
        return res.header("Set-Cookie")!!.substringBefore(';')
    }

    private fun idOf(json: String, name: String): String =
        Regex(""""id":"([^"]+)","name":"${Regex.escape(name)}"""").find(json)?.groupValues?.get(1) ?: error("$name not in $json")

    private fun rootId(cookie: String) = idOf(call("GET", "/api/roots", cookie = cookie).text, "Download")

    // ------------------------------------------------------------ tests

    @Test
    fun pageIsPublicButApiNeedsPin() {
        assertEquals(200, call("GET", "/").status)
        assertEquals(401, call("GET", "/api/roots").status)
        assertEquals(401, call("GET", "/api/roots", cookie = "${ShareApi.COOKIE}=made-up").status)
    }

    @Test
    fun wrongPinsLockLoginEvenForTheRightPin() {
        repeat(4) { assertEquals(401, call("POST", "/api/login", "000000".toByteArray()).status) }
        val fifth = call("POST", "/api/login", "000000".toByteArray())
        assertEquals(429, fifth.status)
        assertEquals("30", fifth.header("Retry-After"))
        assertEquals(429, call("POST", "/api/login", PIN.toByteArray()).status)
        now += 31_000
        assertEquals(200, call("POST", "/api/login", PIN.toByteArray()).status)
    }

    @Test
    fun lockoutDoublesAfterEachFurtherMiss() {
        repeat(5) { call("POST", "/api/login", "000000".toByteArray()) }
        now += 31_000
        val again = call("POST", "/api/login", "111111".toByteArray())
        assertEquals(429, again.status)
        assertEquals("60", again.header("Retry-After"))
    }

    @Test
    fun browsesAndDownloads() {
        val cookie = login()
        assertTrue(events.first() is ShareEvent.Connected)
        val list = call("GET", "/api/list?id=${rootId(cookie)}", cookie = cookie).text
        // Folders first, then files.
        assertTrue(list.indexOf("\"Foto\"") < list.indexOf("\"catatan.txt\""))
        val res = call("GET", "/api/download?id=${idOf(list, "catatan.txt")}", cookie = cookie)
        assertEquals(200, res.status)
        assertEquals("halo laptop", res.text)
        assertEquals("sandbox", res.header("Content-Security-Policy"))
        assertTrue(res.header("Content-Disposition")!!.startsWith("attachment"))
        assertEquals(ShareEvent.Sent("catatan.txt", 11), events.last())
    }

    @Test
    fun unknownHandleIsNotFound() {
        val cookie = login()
        assertEquals(404, call("GET", "/api/download?id=h999", cookie = cookie).status)
    }

    @Test
    fun uploadKeepsExistingFileAndCleansUp() {
        val cookie = login()
        val root = rootId(cookie)
        val first = call("POST", "/api/upload?dir=$root&name=catatan.txt", "versi laptop".toByteArray(), cookie)
        assertEquals(201, first.status)
        assertTrue(first.text.contains("catatan (1).txt"))
        assertEquals("halo laptop", fs.text("Download/catatan.txt"))
        assertEquals("versi laptop", fs.text("Download/catatan (1).txt"))
        assertFalse(fs.names("Download").any { it.endsWith(".duospace-tmp") })
        assertTrue(events.last() is ShareEvent.Received)

        val unicode = call("POST", "/api/upload?dir=$root&name=${java.net.URLEncoder.encode("Foto liburan 🌴.png", "UTF-8").replace("+", "%20")}", ByteArray(0), cookie)
        assertEquals(201, unicode.status)
        assertTrue(fs.exists("Download/Foto liburan 🌴.png"))
        // "+" is a literal plus (the page encodes with encodeURIComponent), not a space.
        assertEquals(201, call("POST", "/api/upload?dir=$root&name=a+b.txt", "x".toByteArray(), cookie).status)
        assertTrue(fs.exists("Download/a+b.txt"))
    }

    @Test
    fun uploadRejectsBadNamesAndCanBeTurnedOff() {
        val cookie = login()
        val root = rootId(cookie)
        assertEquals(400, call("POST", "/api/upload?dir=$root&name=..%2Fx.txt", "x".toByteArray(), cookie).status)
        uploads = false
        assertEquals(403, call("POST", "/api/upload?dir=$root&name=x.txt", "x".toByteArray(), cookie).status)
        assertFalse(fs.exists("Download/x.txt"))
    }

    @Test
    fun postWithoutHeaderIsRejected() {
        val cookie = login()
        val res = call("POST", "/api/upload?dir=${rootId(cookie)}&name=x.txt", "x".toByteArray(), cookie, csrf = false)
        assertEquals(403, res.status)
        assertEquals(403, call("POST", "/api/login", PIN.toByteArray(), csrf = false).status)
    }

    @Test
    fun interruptedUploadLeavesNothingBehind() {
        val cookie = login()
        val root = rootId(cookie)
        // Content-Length promises 100 bytes but only 5 arrive.
        val request = HttpRequest(
            method = "POST", path = "/api/upload", query = mapOf("dir" to root, "name" to "putus.bin"),
            headers = mapOf("host" to "192.168.1.5:8686", "x-duospace" to "1", "cookie" to cookie),
            body = ByteArrayInputStream(ByteArray(5)), contentLength = 100, remoteAddress = "192.168.1.7",
        )
        val res = api.handle(request)
        assertEquals(500, res.status)
        assertEquals(listOf("Foto", "Kosong", "catatan.txt"), fs.names("Download"))
    }

    @Test
    fun uploadThatDoesNotFitIsRefusedUpFront() {
        fs.capacity = fs.usedBytes() + 10
        val cookie = login()
        val res = call("POST", "/api/upload?dir=${rootId(cookie)}&name=besar.bin", ByteArray(50), cookie)
        assertEquals(507, res.status)
        assertFalse(fs.exists("Download/besar.bin"))
    }

    @Test
    fun hostMustBeAnIpAddress() {
        val cookie = login()
        fun get(host: String) = api.handle(
            HttpRequest("GET", "/api/roots", emptyMap(), mapOf("host" to host, "cookie" to cookie), ByteArrayInputStream(ByteArray(0)), 0, "1.2.3.4"),
        ).status
        assertEquals(403, get("evil.example:8686"))
        assertEquals(200, get("192.168.43.1:8686"))
    }

    @Test
    fun mkdirAndConflict() {
        val cookie = login()
        val root = rootId(cookie)
        assertEquals(201, call("POST", "/api/mkdir?dir=$root&name=Dari%20Laptop", null, cookie).status)
        assertTrue(fs.exists("Download/Dari Laptop"))
        assertEquals(409, call("POST", "/api/mkdir?dir=$root&name=foto", null, cookie).status)
    }

    @Test
    fun folderDownloadsAsZip() {
        val cookie = login()
        val res = call("GET", "/api/zip?id=${rootId(cookie)}", cookie = cookie)
        assertEquals(200, res.status)
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(res.body)).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val out = ByteArrayOutputStream()
                zip.copyTo(out)
                entries[e.name] = out.toString()
            }
        }
        assertEquals(
            mapOf(
                "Download/Foto/a.jpg" to "AAAA",
                "Download/Foto/b.jpg" to "BB",
                "Download/Kosong/" to "",
                "Download/catatan.txt" to "halo laptop",
            ),
            entries,
        )
        // The reported size is what actually went over the wire.
        assertEquals(ShareEvent.SentZip("Download", 3, res.body.size.toLong(), 0), events.last())
    }

    @Test
    fun logoutEndsTheSession() {
        val cookie = login()
        assertEquals(200, call("POST", "/api/logout", cookie = cookie).status)
        assertEquals(401, call("GET", "/api/roots", cookie = cookie).status)
    }

    @Test
    fun jsonEscapesNamesSafely() {
        assertEquals("\"a\\\"b\\\\c\\n\\u003c/script>\"", Json.str("a\"b\\c\n</script>"))
    }

    @Test
    fun interfaceNamesAreClassified() {
        assertEquals("WiFi", NetworkAddresses.classify("wlan0").second)
        assertEquals("Hotspot HP", NetworkAddresses.classify("ap0").second)
        assertEquals("Hotspot HP", NetworkAddresses.classify("swlan0").second)
        assertEquals("USB tethering", NetworkAddresses.classify("rndis0").second)
    }

    @Test
    fun deleteRemovesListedFileAndFolder() {
        val cookie = login()
        val list = call("GET", "/api/list?id=${rootId(cookie)}", cookie = cookie).text
        assertTrue(list.contains(""""deletable":true"""))
        assertEquals(200, call("POST", "/api/delete?id=${idOf(list, "catatan.txt")}", cookie = cookie).status)
        assertFalse(fs.exists("Download/catatan.txt"))
        assertEquals(200, call("POST", "/api/delete?id=${idOf(list, "Foto")}", cookie = cookie).status)
        assertFalse(fs.exists("Download/Foto/a.jpg"))
        assertFalse(fs.exists("Download/Foto"))
        val event = events.last() as ShareEvent.Deleted
        assertEquals("Foto", event.name)
        assertTrue(event.isDirectory)
        assertEquals("Download", event.folder)
        // The handle is gone with the file.
        assertEquals(404, call("POST", "/api/delete?id=${idOf(list, "Foto")}", cookie = cookie).status)
    }

    @Test
    fun deleteRefusesRootsSwitchOffAndMissingHeader() {
        val cookie = login()
        val root = rootId(cookie)
        assertEquals(403, call("POST", "/api/delete?id=$root", cookie = cookie).status)
        assertTrue(fs.exists("Download"))
        val list = call("GET", "/api/list?id=$root", cookie = cookie).text
        val note = idOf(list, "catatan.txt")
        assertEquals(403, call("POST", "/api/delete?id=$note", cookie = cookie, csrf = false).status)
        assertEquals(405, call("GET", "/api/delete?id=$note", cookie = cookie).status)
        uploads = false
        assertEquals(403, call("POST", "/api/delete?id=$note", cookie = cookie).status)
        assertTrue(call("GET", "/api/list?id=$root", cookie = cookie).text.contains(""""deletable":false"""))
        assertTrue(fs.exists("Download/catatan.txt"))
        assertEquals(401, call("POST", "/api/delete?id=$note").status)
    }

    @Test
    fun transfersAreTrackedWhileRunningAndTimed() {
        val cookie = login()
        val list = call("GET", "/api/list?id=${rootId(cookie)}", cookie = cookie).text
        assertTrue(api.transfers().isEmpty())
        call("GET", "/api/download?id=${idOf(list, "catatan.txt")}", cookie = cookie)
        assertTrue(api.transfers().isEmpty())
        assertEquals(ShareEvent.Sent("catatan.txt", 11, 0), events.last())
        val body = ByteArray(300_000) { (it % 251).toByte() }
        assertEquals(201, call("POST", "/api/upload?dir=${rootId(cookie)}&name=besar.bin", body, cookie).status)
        val received = events.last() as ShareEvent.Received
        assertEquals(300_000L, received.size)
        assertTrue(api.transfers().isEmpty())
    }

    @Test
    fun transferSummaryShowsSpeedAndTimeLeft() {
        val half = TransferStatus("video.mp4", incoming = true, done = 100L * 1024 * 1024, total = 200L * 1024 * 1024, bytesPerSecond = 4L * 1024 * 1024)
        assertEquals("100 MB dari 200 MB · 4,0 MB/s · sisa 25 dtk", half.summary())
        assertEquals(0.5f, half.fraction!!, 0.001f)
        val zip = TransferStatus("Foto.zip", incoming = false, done = 5L * 1024 * 1024, total = -1, bytesPerSecond = 0)
        assertEquals("5,0 MB", zip.summary())
        assertEquals(null, zip.fraction)
    }

    private companion object {
        const val PIN = "482913"
    }
}
