package com.zeebrowser.app.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.zeebrowser.app.MainActivity
import com.zeebrowser.app.ZeeBrowserApp
import com.zeebrowser.app.browser.UrlUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class DownloadForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var monitorJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCleanly()
            return START_NOT_STICKY
        }

        val initialNotification = buildNotification("Preparing parallel download...", 0, true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, initialNotification)
        }

        if (monitorJob == null) {
            monitorJob = serviceScope.launch {
                val orchestrator = (application as ZeeBrowserApp).downloadOrchestrator
                val nm = getSystemService(NotificationManager::class.java)
                while (true) {
                    val active = orchestrator.downloads.value.filter { it.status.isActive }
                    if (active.isEmpty()) {
                        stopCleanly()
                        break
                    }
                    val primary = active.first()
                    val progressPct = when {
                        primary.totalBytes > 0L -> ((primary.downloadedBytes * 100L) / primary.totalBytes).toInt().coerceIn(0, 100)
                        primary.hlsTotalSegments > 0 -> ((primary.hlsDoneSegments * 100) / primary.hlsTotalSegments).coerceIn(0, 100)
                        else -> 0
                    }
                    val indeterminate = primary.totalBytes <= 0L && primary.hlsTotalSegments <= 0
                    val text = "${active.size} active • ${UrlUtils.formatSpeed(primary.speedBytesPerSec)} • ${primary.fileName}"
                    nm.notify(NOTIFICATION_ID, buildNotification(text, progressPct, indeterminate))
                    delay(800L)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun stopCleanly() {
        monitorJob?.cancel()
        monitorJob = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "ZeeBrowser Downloads",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Shows active multi-segment download progress only while downloading"
                    }
                )
            }
        }
    }

    private fun buildNotification(text: String, progress: Int, indeterminate: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                putExtra(EXTRA_OPEN_DOWNLOADS, true)
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("ZeeBrowser Downloader")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, indeterminate)
            .setContentIntent(openIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "zeebrowser_downloads"
        private const val NOTIFICATION_ID = 7001
        private const val ACTION_STOP = "com.zeebrowser.app.ACTION_STOP_DOWNLOAD_SERVICE"
        const val EXTRA_OPEN_DOWNLOADS = "open_downloads"

        fun start(context: Context) {
            val intent = Intent(context, DownloadForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, DownloadForegroundService::class.java))
            }
        }
    }
}
