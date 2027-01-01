package com.personal.fitlog.health

import android.content.Context
import android.content.Intent
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.personal.fitlog.model.HealthDailyCache
import com.personal.fitlog.model.WorkoutSession
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.round

class HealthConnectHelper(private val context: Context) {

    val readPermissions: Set<String> = setOf(
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class)
    )

    val writePermissions: Set<String> = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class)
    )

    private val heartRatePermission: String = HealthPermission.getReadPermission(HeartRateRecord::class)

    // HR included in optional grant request set (readPermissions itself unchanged so partial grants still read steps/calories)
    val allPermissions: Set<String> = readPermissions + writePermissions + setOf(heartRatePermission)

    fun sdkStatus(): Int = HealthConnectClient.getSdkStatus(context)

    fun isAvailable(): Boolean = sdkStatus() == HealthConnectClient.SDK_AVAILABLE

    private fun clientOrNull(): HealthConnectClient? =
        if (isAvailable()) HealthConnectClient.getOrCreate(context) else null

    suspend fun grantedPermissions(): Set<String> {
        val c = clientOrNull() ?: return emptySet()
        return runCatching { c.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
    }

    fun settingsIntent(): Intent? {
        return try {
            val intent = Intent("android.settings.HEALTH_CONNECT_SETTINGS")
            if (intent.resolveActivity(context.packageManager) != null) intent else null
        } catch (_: Exception) { null }
    }

    /** Reads today's active calories & steps and last night's sleep duration. */
    suspend fun readDailySummary(dateStr: String): Result<HealthDailyCache> {
        val c = clientOrNull() ?: return Result.failure(IllegalStateException("当前设备未安装或未启用 Health Connect"))
        val granted = grantedPermissions()
        if (granted.none { it in readPermissions }) {
            return Result.failure(SecurityException("尚未授予健康读取权限（活动消耗、步数、睡眠任意一项即可读取对应数据）"))
        }
        return runCatching {
            val date = LocalDate.parse(dateStr)
            val zone = ZoneId.systemDefault()
            val start = date.atStartOfDay(zone).toInstant()
            val end = minOf(date.plusDays(1).atStartOfDay(zone).toInstant(), Instant.now())
            val range = TimeRangeFilter.between(start, end)

            var activeKcal: Double? = null
            if (granted.contains(HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class))) {
                runCatching {
                    val res = c.aggregate(
                        AggregateRequest(
                            metrics = setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL),
                            timeRangeFilter = range
                        )
                    )
                    activeKcal = res[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories
                }
            }

            var steps: Long? = null
            if (granted.contains(HealthPermission.getReadPermission(StepsRecord::class))) runCatching {
                val res = c.aggregate(
                    AggregateRequest(
                        metrics = setOf(StepsRecord.COUNT_TOTAL),
                        timeRangeFilter = range
                    )
                )
                steps = res[StepsRecord.COUNT_TOTAL]
            }

            var sleepHours: Double? = null
            if (granted.contains(HealthPermission.getReadPermission(SleepSessionRecord::class))) runCatching {
                val sStart = date.minusDays(1).atTime(18, 0).atZone(zone).toInstant()
                val sEnd = date.atTime(14, 0).atZone(zone).toInstant().let { if (it.isAfter(Instant.now())) Instant.now() else it }
                if (sEnd.isAfter(sStart)) {
                    val sRange = TimeRangeFilter.between(sStart, sEnd)
                    var pageToken: String? = null
                    var totalSec = 0L
                    do {
                        val resp = c.readRecords(
                            ReadRecordsRequest(
                                recordType = SleepSessionRecord::class,
                                timeRangeFilter = sRange,
                                pageSize = 500,
                                pageToken = pageToken
                            )
                        )
                        for (r in resp.records) {
                            val d = Duration.between(r.startTime, r.endTime)
                            // Clamp overlap into window so we never double count outside window
                            val s = if (r.startTime.isAfter(sStart)) r.startTime else sStart
                            val e = if (r.endTime.isBefore(sEnd)) r.endTime else sEnd
                            if (e.isAfter(s)) totalSec += Duration.between(s, e).seconds else totalSec += d.seconds.coerceAtLeast(0)
                        }
                        pageToken = resp.pageToken
                    } while (!pageToken.isNullOrBlank())
                    if (totalSec > 0) sleepHours = round(totalSec / 360.0) / 10.0
                }
            }

            var weightKg: Double? = null
            if (granted.contains(HealthPermission.getReadPermission(WeightRecord::class))) runCatching {
                val resp = c.readRecords(
                    ReadRecordsRequest(
                        recordType = WeightRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(date.minusDays(7).atStartOfDay(zone).toInstant(), Instant.now()),
                        pageSize = 20,
                        ascendingOrder = false
                    )
                )
                weightKg = resp.records.firstOrNull()?.weight?.inKilograms?.let { round(it * 100) / 100.0 }
            }

            HealthDailyCache(
                date = dateStr,
                activeKcal = activeKcal?.let { round(it) },
                steps = steps?.toInt(),
                sleepHours = sleepHours,
                weightKg = weightKg,
                syncedAtMs = System.currentTimeMillis()
            )
        }
    }

    /** Reads average heart rate (bpm) during [startMs, endMs] from Health Connect (Garmin/Samsung/Pixel/小米 synced HR). Returns null if unavailable/unauthorized. */
    suspend fun readAverageHeartRate(startMs: Long, endMs: Long): Int? {
        val c = clientOrNull() ?: return null
        if (endMs <= startMs) return null
        return runCatching {
            val granted = c.permissionController.getGrantedPermissions()
            if (heartRatePermission !in granted) return@runCatching null
            val range = TimeRangeFilter.between(Instant.ofEpochMilli(startMs), Instant.ofEpochMilli(endMs))
            var pageToken: String? = null
            var sumBpm = 0.0
            var count = 0
            var pages = 0
            do {
                val resp = c.readRecords(
                    ReadRecordsRequest(
                        recordType = HeartRateRecord::class,
                        timeRangeFilter = range,
                        pageSize = 500,
                        pageToken = pageToken
                    )
                )
                for (rec in resp.records) {
                    for (s in rec.samples) {
                        if (s.beatsPerMinute in 25..240) { sumBpm += s.beatsPerMinute; count++ }
                    }
                }
                pageToken = resp.pageToken
                pages++
            } while (!pageToken.isNullOrBlank() && pages < 10)
            if (count > 0) (sumBpm / count).toInt().coerceIn(30, 240) else null
        }.getOrNull()
    }

    /** Writes a completed workout into Health Connect (syncs onward to any connected brand app). */
    suspend fun writeWorkout(session: WorkoutSession): Result<String> {
        val c = clientOrNull() ?: return Result.failure(IllegalStateException("Health Connect 不可用"))
        val granted = grantedPermissions()
        if (!granted.contains(HealthPermission.getWritePermission(ExerciseSessionRecord::class))) {
            return Result.failure(SecurityException("尚未授予「写入运动记录」权限"))
        }
        return runCatching {
            val zone = ZoneId.systemDefault()
            val startInstant = Instant.ofEpochMilli(session.startEpochMs)
            val endInstant = Instant.ofEpochMilli(session.endEpochMs)
            val summary = session.records.joinToString("；") { r ->
                val w = r.sets.filter { !it.warmup }
                val kg = w.firstOrNull()?.kg ?: 0.0
                "${r.name} ${w.size}组×${w.firstOrNull()?.reps ?: 0}" + if (kg > 0) "@${kg}kg" else ""
            }
            val record = ExerciseSessionRecord(
                startTime = startInstant,
                startZoneOffset = zone.rules.getOffset(startInstant),
                endTime = endInstant,
                endZoneOffset = zone.rules.getOffset(endInstant),
                exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
                title = session.planName,
                notes = (if (session.cardioNote.isNotBlank()) "有氧：${session.cardioNote}。" else "") + "容量 ${session.volumeKg.toInt()}kg | $summary"
            )
            val resp = c.insertRecords(listOf(record))
            resp.recordIdsList.firstOrNull() ?: ""
        }
    }
}
