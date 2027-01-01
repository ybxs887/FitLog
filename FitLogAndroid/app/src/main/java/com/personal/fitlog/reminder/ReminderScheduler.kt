package com.personal.fitlog.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.personal.fitlog.model.ReminderConfig

object ReminderScheduler {
    private const val CHANNEL_ID = "fitlog_habit_reminders"
    private const val PREFS = "fitlog_reminders"

    private data class Slot(val reqCode: Int, val timeStr: String, val title: String, val body: String, val enabled: Boolean)

    fun isValidHm(s: String): Boolean = Regex("^([01]\\d|2[0-3]):[0-5]\\d$").matches(s.trim())

    /** Mirror lightweight reminder config into SharedPreferences so boot/alarm receivers never parse big JSON on main thread. */
    fun mirrorToPrefs(context: Context, config: ReminderConfig) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", config.enabled)
            .putBoolean("wakeWater", config.wakeWater)
            .putString("wakeWaterTime", config.wakeWaterTime)
            .putBoolean("preWorkoutMeal", config.preWorkoutMeal)
            .putString("preWorkoutMealTime", config.preWorkoutMealTime)
            .putBoolean("eveningProtein", config.eveningProtein)
            .putString("eveningProteinTime", config.eveningProteinTime)
            .apply()
    }

    fun readFromPrefs(context: Context): ReminderConfig {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return ReminderConfig(
            enabled = p.getBoolean("enabled", false),
            wakeWater = p.getBoolean("wakeWater", true),
            wakeWaterTime = p.getString("wakeWaterTime", "11:15") ?: "11:15",
            preWorkoutMeal = p.getBoolean("preWorkoutMeal", true),
            preWorkoutMealTime = p.getString("preWorkoutMealTime", "15:40") ?: "15:40",
            eveningProtein = p.getBoolean("eveningProtein", false),
            eveningProteinTime = p.getString("eveningProteinTime", "20:30") ?: "20:30"
        )
    }

    private fun slotsOf(config: ReminderConfig) = listOf(
        Slot(301, config.wakeWaterTime, "💧 补水提醒", "起来先喝 400~500ml 温水，开启清爽一天！", config.wakeWater),
        Slot(302, config.preWorkoutMealTime, "🍌 练前加餐提醒", "训练前 1~1.5 小时吃点易消化碳水（香蕉/吐司），练得更有劲！", config.preWorkoutMeal),
        Slot(303, config.eveningProteinTime, "🥗 晚间营养提醒", "看看今天蛋白质和饮水目标完成了吗？晚餐记得保留优质蛋白和适量主食。", config.eveningProtein)
    )

    private fun buildPi(context: Context, s: Slot): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = "com.personal.fitlog.reminder.SLOT_${s.reqCode}"
            putExtra("reqCode", s.reqCode)
            putExtra("title", s.title)
            putExtra("body", s.body)
        }
        return PendingIntent.getBroadcast(context, s.reqCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun schedule(context: Context, config: ReminderConfig) {
        mirrorToPrefs(context, config)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val slots = slotsOf(config)
        for (s in slots) {
            runCatching { am.cancel(buildPi(context, s)) }
        }
        if (!config.enabled) return
        for (s in slots.filter { it.enabled }) {
            scheduleSlot(context, am, s)
        }
    }

    fun rescheduleFromPrefs(context: Context) {
        schedule(context, readFromPrefs(context))
    }

    private fun scheduleSlot(context: Context, am: AlarmManager, s: Slot) {
        val clean = s.timeStr.trim()
        val parts = (if (isValidHm(clean)) clean else "11:15").split(":")
        val hh = parts[0].toInt()
        val mm = parts[1].toInt()
        val now = java.time.LocalDateTime.now()
        var next = java.time.LocalDateTime.of(java.time.LocalDate.now(), java.time.LocalTime.of(hh, mm))
        if (!next.isAfter(now)) next = next.plusDays(1)
        val triggerMs = next.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, buildPi(context, s))
    }

    fun createChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(CHANNEL_ID, "习惯与饮食作息提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "喝水、练前加餐和晚间营养提醒（可同步镜像到手表震动）"
        }
        nm.createNotificationChannel(ch)
    }

    fun postNotification(context: Context, title: String, body: String, id: Int) {
        createChannel(context)
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pi = intent?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) }
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(com.personal.fitlog.R.drawable.ic_dumbbell)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(id, notif)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try {
                val cfg = ReminderScheduler.readFromPrefs(context)
                val reqCode = intent.getIntExtra("reqCode", 0)
                val enabled = when (reqCode) {
                    301 -> cfg.enabled && cfg.wakeWater
                    302 -> cfg.enabled && cfg.preWorkoutMeal
                    303 -> cfg.enabled && cfg.eveningProtein
                    else -> cfg.enabled
                }
                if (enabled) {
                    val title = intent.getStringExtra("title") ?: "FitLog 习惯提醒"
                    val body = intent.getStringExtra("body") ?: "该喝水和补充蛋白质啦！"
                    ReminderScheduler.postNotification(context, title, body, reqCode.coerceAtLeast(301))
                }
                // Always reschedule chain from current prefs (cancelled slots won't be re-created)
                ReminderScheduler.rescheduleFromPrefs(context)
            } catch (_: Throwable) {
            } finally {
                pending.finish()
            }
        }.start()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_TIME_CHANGED || action == Intent.ACTION_TIMEZONE_CHANGED) {
            val pending = goAsync()
            Thread {
                try {
                    ReminderScheduler.rescheduleFromPrefs(context)
                } catch (_: Throwable) {
                } finally {
                    pending.finish()
                }
            }.start()
        }
    }
}
