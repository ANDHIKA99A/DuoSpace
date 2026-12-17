package com.duospace.filemanager.share

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.duospace.filemanager.R
import com.duospace.filemanager.data.repository.FileBrowserRepository
import com.duospace.filemanager.data.shizuku.ShizukuManager
import com.duospace.filemanager.data.shizuku.ShizukuStatus
import com.duospace.filemanager.domain.repository.DocumentStorage
import com.duospace.filemanager.util.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

data class ShareLogEntry(val time: Long, val text: String, val incoming: Boolean?)

/** A transfer in progress as the phone shows it. [total] is -1 when unknown (ZIP). */
data class TransferStatus(
    val name: String,
    val incoming: Boolean,
    val done: Long,
    val total: Long,
    val bytesPerSecond: Long,
) {
    val fraction: Float? get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null

    /** "120 MB dari 200 MB · 4,4 MB/s · sisa 18 dtk" */
    fun summary(): String = buildString {
        append(Formatters.size(done))
        if (total > 0) append(" dari ").append(Formatters.size(total))
        if (bytesPerSecond > 0) {
            append(" · ").append(Formatters.speed(bytesPerSecond))
            if (total > done) append(" · sisa ").append(Formatters.duration((total - done) * 1000 / bytesPerSecond))
        }
    }
}

data class LaptopShareState(
    val running: Boolean = false,
    val port: Int = 0,
    val addresses: List<ShareAddress> = emptyList(),
    val pin: String = "",
    /** IP addresses of browsers that entered the right PIN. */
    val clients: List<String> = emptyList(),
    val log: List<ShareLogEntry> = emptyList(),
    val transfers: List<TransferStatus> = emptyList(),
    /** Why the last run ended on its own, e.g. the idle timeout. */
    val stopReason: String? = null,
) {
    fun url(address: ShareAddress) = if (port == 80) "http://${address.host}" else "http://${address.host}:$port"
}

/**
 * Runs the local web server that lets a laptop browser open the phone's folders. Shares the
 * same folders as the panels: SAF grants, plus the Shizuku roots while Shizuku is ready.
 * A foreground service keeps it alive while the app is in the background.
 */
class LaptopShareController(
    private val context: Context,
    private val storage: DocumentStorage,
    private val browserRepository: FileBrowserRepository,
    private val shizukuManager: ShizukuManager,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(LaptopShareState())
    val state: StateFlow<LaptopShareState> = _state.asStateFlow()

    /** "Laptop boleh mengubah file di HP" (send, new folder, delete). Off = browse and download only. */
    private val _allowUpload = MutableStateFlow(true)
    val uploadsAllowed: StateFlow<Boolean> = _allowUpload.asStateFlow()

    /** URIs of phone folders the laptop changed, so an open panel can reload. */
    private val _changedFolders = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val changedFolders: SharedFlow<String> = _changedFolders.asSharedFlow()

    private var server: LocalHttpServer? = null
    private var api: ShareApi? = null
    private var idleJob: Job? = null
    private var progressJob: Job? = null
    @Volatile private var lastActivity = 0L
    private val assetCache = HashMap<String, ByteArray>()

    fun setUploadsAllowed(allowed: Boolean) {
        _allowUpload.value = allowed
    }

    suspend fun sharedRoots(): List<ShareRoot> {
        val saf = browserRepository.grantedRoots().filter { it.isAvailable }.mapNotNull { root ->
            runCatching { browserRepository.rootItem(root.treeUri) }.getOrNull()?.let { ShareRoot(root.name, root.description, it) }
        }
        val shell = if (shizukuManager.status.value == ShizukuStatus.READY) {
            browserRepository.shellRoots().mapNotNull { root ->
                runCatching { browserRepository.rootItem(root.treeUri) }.getOrNull()?.let { ShareRoot(root.name, root.description, it) }
            }
        } else emptyList()
        return saf + shell
    }

    /** Starts the server. Returns a message for the user when it cannot start. */
    @Synchronized
    fun start(): String? {
        if (server != null) return null
        val addresses = NetworkAddresses.list()
        if (addresses.isEmpty()) return "HP belum tersambung ke WiFi. Sambungkan HP dan laptop ke WiFi yang sama, atau nyalakan hotspot HP lalu sambungkan laptop ke hotspot itu."
        val pin = ShareApi.newPin()
        val newApi = ShareApi(
            storage = storage,
            pin = pin,
            deviceName = deviceName(),
            roots = { runBlocking { sharedRoots() } },
            allowUpload = { _allowUpload.value },
            asset = ::asset,
            onEvent = ::onEvent,
            onActivity = { lastActivity = System.currentTimeMillis() },
        )
        val newServer = LocalHttpServer(newApi::handle)
        try {
            newServer.start(PREFERRED_PORT)
        } catch (e: Exception) {
            return "Server tidak bisa dimulai: ${e.message ?: "port tidak tersedia"}"
        }
        api = newApi
        server = newServer
        lastActivity = System.currentTimeMillis()
        _state.value = LaptopShareState(running = true, port = newServer.port, addresses = addresses, pin = pin)
        idleJob = scope.launch { watchIdle() }
        progressJob = scope.launch { watchProgress() }
        LaptopShareService.start(context)
        return null
    }

    @Synchronized
    fun stop(reason: String? = null) {
        idleJob?.cancel()
        idleJob = null
        progressJob?.cancel()
        progressJob = null
        server?.stop()
        server = null
        api = null
        _state.value = LaptopShareState(stopReason = reason)
    }

    /** WiFi can change while running (e.g. hotspot switched on); refresh what the phone shows. */
    fun refreshAddresses() {
        if (!_state.value.running) return
        val addresses = NetworkAddresses.list()
        _state.update { it.copy(addresses = addresses) }
    }

    private suspend fun watchIdle() {
        while (scope.isActive) {
            delay(30_000)
            val busy = (api?.activeTransfers?.get() ?: 0) > 0
            if (!busy && System.currentTimeMillis() - lastActivity > IDLE_TIMEOUT_MS) {
                stop("Berhenti otomatis setelah 15 menit tanpa aktivitas.")
                return
            }
        }
    }

    /** Samples the byte counters once a second; speed is smoothed so the number does not jump around. */
    private suspend fun watchProgress() {
        val last = HashMap<TransferProgress, Pair<Long, Long>>() // bytes, time
        val speed = HashMap<TransferProgress, Double>()
        while (scope.isActive) {
            delay(PROGRESS_INTERVAL_MS)
            val running = api?.transfers().orEmpty()
            val now = System.currentTimeMillis()
            val statuses = running.map { p ->
                val done = p.done
                val (prevBytes, prevTime) = last[p] ?: (0L to p.startedAt)
                val dt = (now - prevTime).coerceAtLeast(1)
                val instant = (done - prevBytes) * 1000.0 / dt
                val smoothed = speed[p]?.let { it * 0.6 + instant * 0.4 } ?: instant
                last[p] = done to now
                speed[p] = smoothed
                TransferStatus(p.name, p.incoming, done, p.total, smoothed.toLong())
            }
            last.keys.retainAll(running.toSet())
            speed.keys.retainAll(running.toSet())
            if (statuses.isNotEmpty() || _state.value.transfers.isNotEmpty()) {
                _state.update { if (it.running) it.copy(transfers = statuses) else it }
            }
        }
    }

    private fun onEvent(event: ShareEvent) {
        val entry = when (event) {
            is ShareEvent.Connected -> {
                _state.update { s -> if (event.address in s.clients) s else s.copy(clients = s.clients + event.address) }
                ShareLogEntry(now(), "Laptop tersambung (${event.address})", null)
            }
            is ShareEvent.Received -> {
                _changedFolders.tryEmit(event.folderUri)
                ShareLogEntry(now(), "Diterima ${event.name} (${Formatters.size(event.size)}) ke ${event.folder}${rate(event.size, event.durationMs)}", true)
            }
            is ShareEvent.Sent ->
                ShareLogEntry(now(), "Dikirim ke laptop: ${event.name} (${Formatters.size(event.size)})${rate(event.size, event.durationMs)}", false)
            is ShareEvent.SentZip ->
                ShareLogEntry(now(), "Folder ${event.name} dikirim sebagai ZIP (${event.files} file, ${Formatters.size(event.size)})${rate(event.size, event.durationMs)}", false)
            is ShareEvent.FolderCreated -> {
                _changedFolders.tryEmit(event.folderUri)
                ShareLogEntry(now(), "Folder baru ${event.name} di ${event.folder}", true)
            }
            is ShareEvent.Deleted -> {
                _changedFolders.tryEmit(event.folderUri)
                ShareLogEntry(now(), "Dihapus dari laptop: ${if (event.isDirectory) "folder " else ""}${event.name} di ${event.folder}", true)
            }
        }
        _state.update { it.copy(log = (listOf(entry) + it.log).take(MAX_LOG)) }
    }

    // Font resources are plain .ttf files, so openRawResource reads them (AndroidX's
    // TypefaceCompatUtil.copyToFile does the same); lint only knows it as "expects R.raw".
    @SuppressLint("ResourceType")
    private fun asset(name: String): ByteArray? = synchronized(assetCache) {
        assetCache[name] ?: runCatching {
            when (name) {
                "index.html" -> context.assets.open("web/index.html").use { it.readBytes() }
                "font/regular.ttf" -> context.resources.openRawResource(R.font.jakarta_regular).use { it.readBytes() }
                "font/medium.ttf" -> context.resources.openRawResource(R.font.jakarta_medium).use { it.readBytes() }
                "font/semibold.ttf" -> context.resources.openRawResource(R.font.jakarta_semibold).use { it.readBytes() }
                "font/bold.ttf" -> context.resources.openRawResource(R.font.jakarta_bold).use { it.readBytes() }
                else -> null
            }
        }.getOrNull()?.also { assetCache[name] = it }
    }

    private fun deviceName(): String =
        runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: "${Build.MANUFACTURER} ${Build.MODEL}".trim()

    private fun now() = System.currentTimeMillis()

    /** " · 45 dtk, 4,4 MB/s", left out for transfers too short to measure. */
    private fun rate(bytes: Long, millis: Long): String =
        if (millis < 1000 || bytes <= 0) "" else " · ${Formatters.duration(millis)}, ${Formatters.speed(bytes * 1000 / millis)}"

    private companion object {
        const val PREFERRED_PORT = 8686
        const val IDLE_TIMEOUT_MS = 15 * 60_000L
        const val MAX_LOG = 30
        const val PROGRESS_INTERVAL_MS = 1_000L
    }
}
