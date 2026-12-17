package com.duospace.filemanager.operations

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.duospace.filemanager.DuoSpaceApp
import com.duospace.filemanager.MainActivity
import com.duospace.filemanager.R
import com.duospace.filemanager.domain.model.OperationPhase
import com.duospace.filemanager.domain.model.OperationProgress
import com.duospace.filemanager.domain.model.OperationResult
import com.duospace.filemanager.domain.model.OperationState
import com.duospace.filemanager.domain.model.OperationStatus
import com.duospace.filemanager.domain.model.TransferMode
import com.duospace.filemanager.util.Formatters
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps the process alive while a COPY/MOVE runs, even if the user
 * leaves or closes the app, and shows progress with a Cancel action in a notification.
 * The work itself runs in [OperationController]; this service only observes it.
 */
class FileOperationService : LifecycleService() {

    private val controller: OperationController
        get() = (application as DuoSpaceApp).container.operationController

    private var observing = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_CANCEL) {
            controller.cancel()
            return START_NOT_STICKY
        }
        ensureChannel(this)
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildProgressNotification(controller.progress.value, waiting = false),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } catch (e: Exception) {
            // Foreground start not allowed right now; the operation still runs while the app is open.
            stopSelf()
            return START_NOT_STICKY
        }
        if (!observing) {
            observing = true
            observe()
        }
        return START_NOT_STICKY
    }

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun observe() {
        lifecycleScope.launch {
            combine(controller.progress, controller.pendingConflict) { progress, conflict -> progress to (conflict != null) }
                .sample(500)
                .collect { (progress, waiting) ->
                    if (controller.state.value == OperationState.Running) {
                        notify(buildProgressNotification(progress, waiting))
                    }
                }
        }
        lifecycleScope.launch {
            controller.state.collect { state ->
                if (state is OperationState.Finished || state == OperationState.Idle) {
                    ServiceCompat.stopForeground(this@FileOperationService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    if (state is OperationState.Finished) notify(buildResultNotification(state.result), RESULT_NOTIFICATION_ID)
                    stopSelf()
                }
            }
        }
    }

    // Android 15+: dataSync services have a daily time budget. Stop cleanly when it runs out.
    override fun onTimeout(startId: Int, fgsType: Int) {
        controller.cancel()
        stopSelf()
    }

    override fun onBind(intent: Intent): IBinder? {
        super.onBind(intent)
        return null
    }

    private fun notify(notification: Notification, id: Int = NOTIFICATION_ID) {
        val manager = NotificationManagerCompat.from(this)
        if (manager.areNotificationsEnabled()) {
            try {
                manager.notify(id, notification)
            } catch (e: SecurityException) {
                // POST_NOTIFICATIONS not granted; progress stays visible in the app.
            }
        }
    }

    private fun contentIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun buildProgressNotification(progress: OperationProgress, waiting: Boolean): Notification {
        val verb = if (progress.mode == TransferMode.MOVE) "Memindahkan" else "Menyalin"
        val title = "$verb ke ${progress.destinationName}".trim()
        val text = when {
            waiting -> "Menunggu keputusan Anda: item dengan nama sama sudah ada"
            progress.phase == OperationPhase.SCANNING || progress.phase == OperationPhase.PREPARING -> "Menghitung item…"
            progress.totalFiles >= 0 -> "${progress.processedFiles}/${progress.totalFiles} file • ${progress.currentName}"
            else -> progress.currentName
        }
        val cancelIntent = PendingIntent.getService(
            this, 1,
            Intent(this, FileOperationService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val fraction = progress.fraction
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_duospace)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(contentIntent())
            .setProgress(100, ((fraction ?: 0f) * 100).toInt(), fraction == null)
            .addAction(0, "Batalkan", cancelIntent)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun buildResultNotification(result: OperationResult): Notification {
        val verb = if (result.mode == TransferMode.MOVE) "Pemindahan" else "Penyalinan"
        val title = when (result.status) {
            OperationStatus.SUCCESS -> "$verb selesai"
            OperationStatus.PARTIAL -> "$verb selesai dengan ${result.errors.size} masalah"
            OperationStatus.CANCELLED -> "$verb dibatalkan"
            OperationStatus.FAILED -> "$verb gagal"
        }
        val text = result.message
            ?: "${result.filesTransferred} file • ${Formatters.size(result.bytesTransferred)} ke ${result.destinationName}"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_duospace)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(contentIntent())
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "file_operations"
        private const val NOTIFICATION_ID = 1001
        private const val RESULT_NOTIFICATION_ID = 1002
        private const val ACTION_CANCEL = "com.duospace.filemanager.action.CANCEL"

        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, FileOperationService::class.java))
            } catch (e: Exception) {
                // e.g. ForegroundServiceStartNotAllowedException; the operation continues in-app.
            }
        }

        fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Operasi file", NotificationManager.IMPORTANCE_LOW).apply {
                        description = "Progres salin dan pindah yang sedang berjalan"
                    },
                )
            }
        }
    }
}
