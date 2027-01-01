package com.personal.fitlog.data.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.personal.fitlog.MainActivity
import com.personal.fitlog.R

/**
 * V2.9.0: foreground service that keeps the in-app APK download alive when the user switches to another app
 * or turns the screen off. Android otherwise freezes background apps and pauses/throttles their network,
 * which previously forced UpdateManager to wait for onResume before resuming the download.
 *
 * No download logic lives here: UpdateManager owns the OkHttp Range download + hash/signature verification,
 * this service only holds a foreground notification + partial wake lock while that job is active.
 */
class UpdateDownloadService : Service() {

    companion object {
        const val CHANNEL_PROGRESS = "fitlog_update_progress"
        const val CHANNEL_READY = "fitlog_update_ready"
        const val NOTIF_ID = 2001
        const val READY_NOTIF_ID = 2002

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, UpdateDownloadService::class.java).setAction("start"))
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, UpdateDownloadService::class.java)) }
        }

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val progress = NotificationChannel(CHANNEL_PROGRESS, "应用更新下载", NotificationManager.IMPORTANCE_LOW).apply {
                description = "显示应用内更新包下载进度（切到其他应用也会继续）"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            val ready = NotificationChannel(CHANNEL_READY, "应用更新完成", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "更新包下载并校验完成后提醒安装"
            }
            runCatching { nm.createNotificationChannel(progress); nm.createNotificationChannel(ready) }
        }

        private fun contentIntent(context: Context): PendingIntent {
            val i = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            return PendingIntent.getActivity(context, 2001, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        private fun progressNotification(context: Context, title: String, text: String, percent: Int): android.app.Notification {
            val b = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                .setSmallIcon(R.drawable.ic_dumbbell)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(contentIntent(context))
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setPriority(NotificationCompat.PRIORITY_LOW)
            if (percent in 0..100) {
                b.setProgress(100, percent.coerceIn(0, 100), false)
            } else {
                b.setProgress(0, 0, true)
            }
            return b.build()
        }

        fun updateProgress(context: Context, percent: Int, versionName: String = "") {
            ensureChannels(context)
            val title = if (versionName.isNotBlank()) "正在下载 FitLog v$versionName" else "正在下载 FitLog 更新"
            val text = if (percent >= 100) "下载完成，正在校验安装包…" else "已完成 $percent% · 可切到其他应用，下载会继续"
            runCatching {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIF_ID, progressNotification(context, title, text, if (percent >= 100) 100 else percent))
            }
        }

        fun notifyReady(context: Context, versionName: String) {
            ensureChannels(context)
            runCatching {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(NOTIF_ID)
                val notif = NotificationCompat.Builder(context, CHANNEL_READY)
                    .setSmallIcon(R.drawable.ic_dumbbell)
                    .setContentTitle("FitLog v$versionName 更新包已就绪")
                    .setContentText("已通过 SHA-256 与官方签名校验，点此打开应用并安装（数据会保留）")
                    .setContentIntent(contentIntent(context))
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .build()
                nm.notify(READY_NOTIF_ID, notif)
            }
            stop(context)
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notif = progressNotification(this, "正在准备下载更新", "保持网络畅通，可切到其他应用", 0)
        try {
            ServiceCompat.startForeground(
                this, NOTIF_ID, notif,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
            )
        } catch (_: Exception) {
            runCatching { startForeground(NOTIF_ID, notif) }
        }
        acquireWakeLock()
        return START_NOT_STICKY
    }

    private fun acquireWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FitLog:update-download").apply {
                setReferenceCounted(false)
                acquire(15 * 60 * 1000L)
            }
        }
    }

    override fun onDestroy() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
