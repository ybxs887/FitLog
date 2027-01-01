package com.personal.fitlog.timer

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

data class TimerUiState(
    val running: Boolean = false,
    val endAtMs: Long = 0L,
    val totalSec: Int = 90,
    val label: String = "组间休息",
    val finishedTick: Long = 0L
)

object RestTimerHub {
    val state = MutableStateFlow(TimerUiState())
}

/** Shared completion alert (sound + vibration + high-priority notification) and persistent end-time mirror for exact alarms. */
object TimerAlerts {
    private const val PREFS = "fitlog_rest_timer_prefs"
    private const val CHANNEL_TIMER = "fitlog_rest_timer"
    private const val CHANNEL_DONE = "fitlog_rest_done"
    private const val NOTIF_ID = 1001
    private const val DONE_NOTIF_ID = 1002
    private val lock = Any()
    @Volatile private var lastAlertedEndAt = 0L

    fun saveEndTime(context: Context, endAtMs: Long, label: String, totalSec: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("endAtMs", endAtMs)
            .putString("label", label)
            .putInt("totalSec", totalSec)
            .apply()
    }

    fun readEndTime(context: Context): Pair<Long, String> {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Pair(p.getLong("endAtMs", 0L), p.getString("label", "组间休息") ?: "组间休息")
    }

    fun clearEndTime(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    fun cancelScheduledAlarm(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = alarmPendingIntent(context, 0L, "", cancelOnly = true)
        runCatching { am.cancel(pi) }
        runCatching { pi.cancel() }
    }

    private fun alarmPendingIntent(context: Context, endAtMs: Long, label: String, cancelOnly: Boolean = false): PendingIntent {
        val i = Intent(context, TimerAlarmReceiver::class.java).apply {
            action = "com.personal.fitlog.timer.ALARM_FIRE"
            putExtra("endAtMs", endAtMs)
            putExtra("label", label)
        }
        return PendingIntent.getBroadcast(
            context, 7788, i,
            (if (cancelOnly) PendingIntent.FLAG_NO_CREATE else PendingIntent.FLAG_UPDATE_CURRENT) or PendingIntent.FLAG_IMMUTABLE
        ) ?: PendingIntent.getBroadcast(context, 7788, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun scheduleAlarm(context: Context, endAtMs: Long, label: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = alarmPendingIntent(context, endAtMs, label)
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAtMs, pi)
        }
    }

    /** Fire completion alert exactly once for a given endAtMs (deduped across coroutine loop and AlarmManager). */
    fun fireDoneOnce(context: Context, expectedEndAtMs: Long, label: String): Boolean {
        synchronized(lock) {
            if (expectedEndAtMs > 0L && lastAlertedEndAt == expectedEndAtMs) return false
            if (expectedEndAtMs > 0L) lastAlertedEndAt = expectedEndAtMs
        }
        cancelScheduledAlarm(context)
        clearEndTime(context)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // Channels
        val chTimer = NotificationChannel(CHANNEL_TIMER, "组间休息倒计时", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }
        val chDone = NotificationChannel(CHANNEL_DONE, "组间休息结束提醒", NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 180, 400, 180, 400)
            enableLights(true)
            lightColor = Color.GREEN
        }
        runCatching { nm.createNotificationChannel(chTimer); nm.createNotificationChannel(chDone) }

        val prefsSettings = runCatching { (context.applicationContext as? com.personal.fitlog.FitApplication)?.repo?.state?.value?.settings }.getOrNull()
        val soundOn = prefsSettings?.soundFeedback ?: true
        val hapticOn = prefsSettings?.hapticFeedback ?: true
        // Sound (released via system Handler so service scope cancellation never leaks ToneGenerator)
        if (soundOn) runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
            tg.startTone(ToneGenerator.TONE_PROP_ACK, 450)
            Handler(Looper.getMainLooper()).postDelayed({ runCatching { tg.release() } }, 1600L)
        }
        // Vibration
        if (hapticOn) runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 350, 150, 350, 150, 350), -1))
        }

        val doneIntent = Intent(context, com.personal.fitlog.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(context, 10, doneIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val doneNotif = NotificationCompat.Builder(context, if (soundOn) CHANNEL_DONE else CHANNEL_TIMER)
            .setSmallIcon(com.personal.fitlog.R.drawable.ic_dumbbell)
            .setContentTitle("组间休息结束！💪")
            .setContentText("「$label」休息完成，开始下一组吧！")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { nm.cancel(NOTIF_ID) }
        runCatching { nm.notify(DONE_NOTIF_ID, doneNotif) }

        RestTimerHub.state.value = TimerUiState(running = false, endAtMs = 0L, totalSec = 90, label = label, finishedTick = System.currentTimeMillis())
        return true
    }
}

class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val expected = intent.getLongExtra("endAtMs", 0L)
        val label = intent.getStringExtra("label") ?: "组间休息"
        val (storedEnd, storedLabel) = TimerAlerts.readEndTime(context)
        val now = System.currentTimeMillis()
        if (storedEnd > 0L && (expected == 0L || expected == storedEnd) && now >= storedEnd - 2000L) {
            TimerAlerts.fireDoneOnce(context, storedEnd, storedLabel)
            runCatching { context.stopService(Intent(context, RestTimerService::class.java)) }
        }
    }
}

class RestTimerService : Service() {

    companion object {
        const val ACTION_START = "com.personal.fitlog.timer.START"
        const val ACTION_ADD = "com.personal.fitlog.timer.ADD"
        const val ACTION_SKIP = "com.personal.fitlog.timer.SKIP"
        const val EXTRA_SECONDS = "seconds"
        const val EXTRA_DELTA = "delta"
        const val EXTRA_LABEL = "label"

        private const val NOTIF_ID = 1001

        fun start(context: Context, seconds: Int, label: String = "组间休息") {
            val i = Intent(context, RestTimerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SECONDS, seconds)
                putExtra(EXTRA_LABEL, label)
            }
            ContextCompat.startForegroundService(context, i)
        }

        fun addTime(context: Context, deltaSec: Int) {
            val i = Intent(context, RestTimerService::class.java).apply {
                action = ACTION_ADD
                putExtra(EXTRA_DELTA, deltaSec)
            }
            runCatching { context.startService(i) }
        }

        fun skip(context: Context) {
            val i = Intent(context, RestTimerService::class.java).apply { action = ACTION_SKIP }
            runCatching { context.startService(i) }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var timerJob: Job? = null
    private var endAtMs: Long = 0L
    private var totalSec: Int = 90
    private var label: String = "组间休息"
    private var wakeLock: PowerManager.WakeLock? = null
    @Volatile private var timerActive = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        TimerAlerts.run {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            runCatching {
                nm.createNotificationChannel(NotificationChannel("fitlog_rest_timer", "组间休息倒计时", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
                nm.createNotificationChannel(NotificationChannel("fitlog_rest_done", "组间休息结束提醒", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) })
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_ADD -> {
                val delta = intent.getIntExtra(EXTRA_DELTA, 15)
                val now = System.currentTimeMillis()
                if (timerActive && endAtMs > now - 2000L) {
                    endAtMs += delta * 1000L
                    if (endAtMs <= now) endAtMs = now + 5_000L
                    totalSec = (totalSec + delta).coerceAtLeast(5)
                    startCountdownLoop()
                } else {
                    // Timer not actually running anymore: never leave an idle non-foreground service spinning
                    stopTimer()
                }
            }
            ACTION_SKIP -> {
                stopTimer()
            }
            else -> {
                val secs = intent?.getIntExtra(EXTRA_SECONDS, 90) ?: 90
                label = intent?.getStringExtra(EXTRA_LABEL) ?: "组间休息"
                totalSec = secs.coerceIn(5, 3600)
                endAtMs = System.currentTimeMillis() + totalSec * 1000L
                try {
                    ServiceCompat.startForeground(
                        this, NOTIF_ID, buildTimerNotification(),
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
                    )
                } catch (_: Exception) {
                    runCatching { startForeground(NOTIF_ID, buildTimerNotification()) }
                }
                startCountdownLoop()
            }
        }
        return START_NOT_STICKY
    }

    private fun acquireWakeLock(durationMs: Long) {
        releaseWakeLock()
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FitLog:RestTimer")
            wl.acquire(durationMs.coerceIn(15_000L, 600_000L))
            wakeLock = wl
        }
    }

    private fun releaseWakeLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
    }

    private fun startCountdownLoop() {
        timerJob?.cancel()
        timerActive = true
        TimerAlerts.saveEndTime(this, endAtMs, label, totalSec)
        TimerAlerts.scheduleAlarm(this, endAtMs, label)
        acquireWakeLock((endAtMs - System.currentTimeMillis()) + 60_000L)
        RestTimerHub.state.value = TimerUiState(running = true, endAtMs = endAtMs, totalSec = totalSec, label = label)

        val capturedEnd = endAtMs
        timerJob = scope.launch(Dispatchers.Default) {
            while (isActive) {
                val remainingMs = endAtMs - System.currentTimeMillis()
                if (remainingMs <= 0L || !timerActive) {
                    if (timerActive) {
                        withContext(Dispatchers.Main) { onTimerFinished(capturedEnd) }
                    }
                    break
                }
                withContext(Dispatchers.Main) {
                    runCatching {
                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        nm.notify(NOTIF_ID, buildTimerNotification())
                    }
                }
                delay(minOf(1000L, remainingMs).coerceAtLeast(100L))
            }
        }
    }

    private fun onTimerFinished(expectedEnd: Long) {
        timerActive = false
        timerJob?.cancel()
        TimerAlerts.fireDoneOnce(this, expectedEnd, label)
        releaseWakeLock()
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun stopTimer() {
        timerActive = false
        timerJob?.cancel()
        TimerAlerts.cancelScheduledAlarm(this)
        TimerAlerts.clearEndTime(this)
        releaseWakeLock()
        RestTimerHub.state.value = TimerUiState(running = false)
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun buildTimerNotification(): Notification {
        val mainIntent = Intent(this, com.personal.fitlog.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPi = PendingIntent.getActivity(this, 1, mainIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val add30Pi = PendingIntent.getService(
            this, 4,
            Intent(this, RestTimerService::class.java).apply { action = ACTION_ADD; putExtra(EXTRA_DELTA, 30) },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val addPi = PendingIntent.getService(
            this, 2,
            Intent(this, RestTimerService::class.java).apply { action = ACTION_ADD; putExtra(EXTRA_DELTA, 15) },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val skipPi = PendingIntent.getService(
            this, 3,
            Intent(this, RestTimerService::class.java).apply { action = ACTION_SKIP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val remainSec = ((endAtMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0)
        val timeStr = String.format(Locale.US, "%02d:%02d", remainSec / 60, remainSec % 60)

        return NotificationCompat.Builder(this, "fitlog_rest_timer")
            .setSmallIcon(com.personal.fitlog.R.drawable.ic_dumbbell)
            .setContentTitle("⏱ $label：$timeStr")
            .setContentText("组间休息 · 加减时仅本次有效，不改训练日模板")
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setWhen(endAtMs)
            .setContentIntent(contentPi)
            .addAction(0, "+15s", addPi)
            .addAction(0, "+30s", add30Pi)
            .addAction(0, "跳过", skipPi)
            .extend(
                NotificationCompat.WearableExtender()
                    .setHintScreenTimeout(NotificationCompat.WearableExtender.SCREEN_TIMEOUT_LONG)
            )
            .build()
    }

    override fun onDestroy() {
        timerActive = false
        timerJob?.cancel()
        releaseWakeLock()
        runCatching { TimerAlerts.cancelScheduledAlarm(this) }
        TimerAlerts.clearEndTime(this)
        RestTimerHub.state.value = TimerUiState(running = false)
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        scope.cancel()
        super.onDestroy()
    }
}
