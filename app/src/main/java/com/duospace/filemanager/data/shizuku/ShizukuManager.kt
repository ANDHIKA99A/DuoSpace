package com.duospace.filemanager.data.shizuku

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import com.duospace.filemanager.operations.BackendUnavailableException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

enum class ShizukuStatus { NOT_INSTALLED, NOT_RUNNING, UNSUPPORTED, NO_PERMISSION, READY }

/** Tracks Shizuku availability and permission, and hands out [ShellFs] once access is granted. */
class ShizukuManager(private val context: Context) {

    private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val shellFs = ShellFs()

    init {
        Shizuku.addBinderReceivedListenerSticky { refresh() }
        Shizuku.addBinderDeadListener { refresh() }
        Shizuku.addRequestPermissionResultListener { _, _ -> refresh() }
        refresh()
    }

    fun refresh() {
        _status.value = compute()
    }

    private fun compute(): ShizukuStatus = try {
        when {
            !Shizuku.pingBinder() -> if (isInstalled()) ShizukuStatus.NOT_RUNNING else ShizukuStatus.NOT_INSTALLED
            Shizuku.isPreV11() -> ShizukuStatus.UNSUPPORTED
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> ShizukuStatus.NO_PERMISSION
            else -> ShizukuStatus.READY
        }
    } catch (e: Exception) {
        ShizukuStatus.NOT_RUNNING
    }

    fun isInstalled(): Boolean = try {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    fun launchIntent(): Intent? = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)

    fun requestPermission() {
        try {
            if (Shizuku.pingBinder() && !Shizuku.isPreV11()) Shizuku.requestPermission(REQUEST_CODE)
        } catch (e: Exception) {
            refresh()
        }
    }

    /**
     * Returns shell file access once Shizuku runs and has granted DuoSpace. Blocking (it may wait
     * briefly for the Shizuku binder after app start): never call on the main thread.
     */
    /** Shell command counters since the last call, for the performance log. */
    fun takeShellPerf(): String = shellFs.takePerfSummary()

    fun requireFs(): ShellFs {
        check(Looper.myLooper() != Looper.getMainLooper()) { "requireFs on main thread" }

        // Right after app start the Shizuku binder may still be on its way.
        var waited = 0
        while (!Shizuku.pingBinder() && waited < 2_000) {
            Thread.sleep(100)
            waited += 100
        }
        refresh()
        when (_status.value) {
            ShizukuStatus.NOT_INSTALLED -> throw BackendUnavailableException(
                "Shizuku belum terpasang. Pasang Shizuku untuk membuka Android/data dan Android/obb.",
            )
            ShizukuStatus.NOT_RUNNING -> throw BackendUnavailableException(
                "Shizuku belum berjalan. Buka aplikasi Shizuku lalu tekan Start (perlu diulang setelah HP restart).",
            )
            ShizukuStatus.UNSUPPORTED -> throw BackendUnavailableException("Versi Shizuku terlalu lama. Perbarui Shizuku.")
            ShizukuStatus.NO_PERMISSION -> throw BackendUnavailableException(
                "DuoSpace belum diberi izin oleh Shizuku. Buka folder Android/data lagi lalu izinkan.",
            )
            ShizukuStatus.READY -> Unit
        }
        return shellFs
    }

    fun onServiceLost() {
        refresh()
    }

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val REQUEST_CODE = 4107
    }
}
