package com.duospace.filemanager.share

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.duospace.filemanager.DuoSpaceApp
import com.duospace.filemanager.MainActivity
import com.duospace.filemanager.R
import kotlinx.coroutines.launch

/**
 * Keeps the laptop web server alive while DuoSpace is in the background or the screen is off,
 * with a notification that shows the address and PIN and a Stop action. Holds a WiFi lock and a
 * partial wake lock only while the server runs; the controller stops it after 15 idle minutes.
 */
class LaptopShareService : LifecycleService() {

    private val controller: LaptopShareController
        get() = (application as DuoSpaceApp).container.laptopShare

    private var wifiLock: WifiManager.WifiLock? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var observing = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            controller.stop()
            return START_NOT_STICKY
        }
        val state = controller.state.value
        if (!state.running) {
            stopSelf()
            return START_NOT_STICKY
        }
        ensureChannel(this)
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(state), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (e: Exception) {
            // Not allowed to go foreground now; the server still runs while the app is open.
            stopSelf()
            return START_NOT_STICKY
        }
        acquireLocks()
        if (!observing) {
            observing = true
            lifecycleScope.launch {
                controller.state.collect { s ->
                    if (!s.running) {
                        ServiceCompat.stopForeground(this@LaptopShareService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        notify(buildNotification(s))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        if (wifiLock == null) {
            val wifi = applicationContext.getSystemService(WifiManager::class.java)
            wifiLock = wifi?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "DuoSpace:laptop")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
        if (wakeLock == null) {
            val power = getSystemService(PowerManager::class.java)
            wakeLock = power?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DuoSpace:laptop")?.apply {
                setReferenceCounted(false)
                acquire(4 * 60 * 60 * 1000L)
            }
        }
    }

    override fun onDestroy() {
        runCatching { wifiLock?.release() }
        runCatching { wakeLock?.release() }
        wifiLock = null
        wakeLock = null
        super.onDestroy()
    }

    // Android 15+: dataSync services have a daily time budget.
    override fun onTimeout(startId: Int, fgsType: Int) {
        controller.stop("Dihentikan oleh Android (batas waktu layanan latar belakang).")
        stopSelf()
    }

    override fun onBind(intent: Intent): IBinder? {
        super.onBind(intent)
        return null
    }

    private fun notify(notification: Notification) {
        val manager = NotificationManagerCompat.from(this)
        if (!manager.areNotificationsEnabled()) return
        try {
            manager.notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
        }
    }

    private fun buildNotification(state: LaptopShareState): Notification {
        val url = state.addresses.firstOrNull()?.let { state.url(it) } ?: ""
        val text = "Buka $url di browser laptop · PIN ${state.pin}"
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_OPEN_LAPTOP, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 2,
            Intent(this, LaptopShareService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val transfer = state.transfers.firstOrNull()
        val title = when {
            transfer != null -> (if (transfer.incoming) "Menerima dari laptop: " else "Mengirim ke laptop: ") + transfer.name
            state.clients.isEmpty() -> "Menunggu laptop"
            else -> "Laptop tersambung"
        }
        val body = when {
            transfer == null -> text
            state.transfers.size > 1 -> transfer.summary() + " · +${state.transfers.size - 1} lainnya"
            else -> transfer.summary()
        }
        // On the lock screen the PIN stays hidden.
        val public = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_duospace)
            .setContentTitle("DuoSpace terbuka untuk laptop")
            .build()
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setSmallIcon(R.drawable.ic_stat_duospace)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .apply {
                if (transfer != null) {
                    val fraction = transfer.fraction
                    setProgress(1000, ((fraction ?: 0f) * 1000).toInt(), fraction == null)
                }
            }
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, "Berhenti", stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "laptop_share"
        private const val NOTIFICATION_ID = 2001
        private const val ACTION_STOP = "com.duospace.filemanager.action.STOP_LAPTOP"

        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, LaptopShareService::class.java))
            } catch (e: Exception) {
                // e.g. ForegroundServiceStartNotAllowedException; the server runs while the app is open.
            }
        }

        fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Sambung ke laptop", NotificationManager.IMPORTANCE_LOW).apply {
                        description = "Alamat dan PIN saat laptop bisa membuka file HP"
                    },
                )
            }
        }
    }
}
