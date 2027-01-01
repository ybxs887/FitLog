package com.personal.fitlog.health

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Brand-agnostic hardware step counter (Sensor.TYPE_STEP_COUNTER).
 * Works on ALL Android phones (Samsung, Xiaomi/HyperOS, Huawei without GMS, OPPO, vivo, Honor, Pixel)
 * as long as the phone has a hardware pedometer — independent of Health Connect and Google services.
 *
 * Tracks intra-day steps robustly across midnight rollover and device reboots via persisted segment anchors.
 */
class SystemStepSensor(private val context: Context) : SensorEventListener {
    private val prefs = context.getSharedPreferences("fitlog_step_sensor", Context.MODE_PRIVATE)
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val sensor: Sensor? = sm?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)

    private val _todaySteps = MutableStateFlow(readPersistedTodaySteps())
    val todaySteps: StateFlow<Int?> = _todaySteps

    @Volatile private var listening = false

    val hasHardwareSensor: Boolean get() = sensor != null

    fun hasPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACTIVITY_RECOGNITION) == android.content.pm.PackageManager.PERMISSION_GRANTED

    fun startIfPermitted(): Boolean {
        if (!hasPermission()) return false
        return start()
    }

    @Synchronized
    fun start(): Boolean {
        val s = sensor ?: return false
        if (listening) return true
        listening = true
        return runCatching { sm?.registerListener(this, s, SensorManager.SENSOR_DELAY_NORMAL) ?: false }.getOrDefault(false)
    }

    @Synchronized
    fun stop() {
        if (!listening) return
        listening = false
        runCatching { sm?.unregisterListener(this) }
    }

    private fun readPersistedTodaySteps(): Int? {
        val today = LocalDate.now().toString()
        if (prefs.getString("day", "") != today) return null
        val v = prefs.getInt("todaySteps", -1)
        return if (v >= 0) v else null
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.sensor.type != Sensor.TYPE_STEP_COUNTER) return
        val c = event.values.firstOrNull() ?: return
        if (!c.isFinite() || c < 0f) return
        val today = LocalDate.now().toString()

        var baseSteps = prefs.getInt("baseSteps", 0)
        var segStart = prefs.getFloat("segStart", c)
        val prevLast = prefs.getFloat("lastCounter", c)
        val prevDay = prefs.getString("day", today)

        if (prevDay != today) {
            baseSteps = 0
            segStart = c
        } else if (c < prevLast - 0.5f) {
            // Device rebooted -> counter reset since boot: carry accumulated segment steps into baseSteps
            val segDone = (prevLast - segStart).coerceAtLeast(0f)
            baseSteps += segDone.roundToInt()
            segStart = c
        }

        val totalToday = (baseSteps + (c - segStart).coerceAtLeast(0f)).roundToInt().coerceIn(0, 200_000)
        prefs.edit()
            .putString("day", today)
            .putInt("baseSteps", baseSteps)
            .putFloat("segStart", segStart)
            .putFloat("lastCounter", c)
            .putInt("todaySteps", totalToday)
            .apply()
        _todaySteps.value = totalToday
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
