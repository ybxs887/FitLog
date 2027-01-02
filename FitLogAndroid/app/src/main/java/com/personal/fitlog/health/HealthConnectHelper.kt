package com.personal.fitlog.health

import android.content.Context
import android.content.Intent
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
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

/**
 * V2.4.3 健康/手表数据读取（经 Health Connect，兼容三星健康、Galaxy Watch、Garmin、小米等）：
 * 读：活动消耗/总消耗/步数/距离/睡眠/心率(均/最低/最高)/静息心率/HRV/血氧/体重/体脂/运动时长；
 * 写：完成的训练（ExerciseSessionRecord）。
 * 所有权限均按“用户逐项授权”处理：未授予的项返回空值，不影响已授权项。
 */
class HealthConnectHelper(private val context: Context) {

    val readPermissions: Set<String> = setOf(
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(RestingHeartRateRecord::class),
        HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class),
        HealthPermission.getReadPermission(OxygenSaturationRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class),
        HealthPermission.getReadPermission(BodyFatRecord::class),
        HealthPermission.getReadPermission(ExerciseSessionRecord::class)
    )

    val writePermissions: Set<String> = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class)
    )

    private val heartRatePermission: String = HealthPermission.getReadPermission(HeartRateRecord::class)

    val allPermissions: Set<String> = readPermissions + writePermissions

    fun sdkStatus(): Int = HealthConnectClient.getSdkStatus(context)

    fun isAvailable(): Boolean = sdkStatus() == HealthConnectClient.SDK_AVAILABLE

    private fun clientOrNull(): HealthConnectClient? =
        if (isAvailable()) HealthConnectClient.getOrCreate(context) else null

    suspend fun grantedPermissions(): Set<String> {
        val c = clientOrNull() ?: return emptySet()
        return runCatching { c.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
    }

    fun settingsIntent(): Intent? {
        val candidates = settingsIntents()
        return candidates.firstOrNull { it.resolveActivity(context.packageManager) != null } ?: candidates.firstOrNull()
    }

    /** V2.4.5: robust Health Connect settings opener for Android 14+/One UI 9 (do not trust resolveActivity under package visibility). */
    fun openHealthConnectSettings(): Boolean {
        for (raw in settingsIntents()) {
            val intent = raw.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val ok = runCatching { context.startActivity(intent); true }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    private fun settingsIntents(): List<Intent> {
        val list = mutableListOf<Intent>()
        if (isAvailable()) runCatching { list.add(HealthConnectClient.getHealthConnectManageDataIntent(context)) }
        list.add(Intent("androidx.health.ACTION_HEALTH_CONNECT_SETTINGS"))
        list.add(Intent("android.settings.HEALTH_CONNECT_SETTINGS"))
        // One UI 9: 健康连接入口也可能在 三星健康 App → 设置；没有独立设置页时回退到三星健康/系统设置
        runCatching {
            val launch = context.packageManager.getLaunchIntentForPackage("com.sec.android.app.shealth")
            if (launch != null) list.add(launch)
        }
        list.add(Intent(android.provider.Settings.ACTION_SETTINGS))
        return list
    }

    data class PermissionStatus(
        val grantedLabels: List<String>,
        val missingLabels: List<String>
    )

    /** Human-readable permission overview for the 手表与健康数据 dialog. */
    suspend fun permissionStatus(): PermissionStatus {
        val granted = grantedPermissions()
        val labels = listOf(
            HealthPermission.getReadPermission(StepsRecord::class) to "步数",
            HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class) to "活动消耗",
            HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class) to "总消耗",
            HealthPermission.getReadPermission(DistanceRecord::class) to "距离",
            HealthPermission.getReadPermission(ExerciseSessionRecord::class) to "运动记录",
            HealthPermission.getReadPermission(HeartRateRecord::class) to "心率",
            HealthPermission.getReadPermission(RestingHeartRateRecord::class) to "静息心率",
            HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class) to "HRV",
            HealthPermission.getReadPermission(OxygenSaturationRecord::class) to "血氧",
            HealthPermission.getReadPermission(SleepSessionRecord::class) to "睡眠",
            HealthPermission.getReadPermission(WeightRecord::class) to "体重",
            HealthPermission.getReadPermission(BodyFatRecord::class) to "体脂",
            HealthPermission.getWritePermission(ExerciseSessionRecord::class) to "写入训练记录"
        )
        val ok = labels.filter { granted.contains(it.first) }.map { it.second }
        val miss = labels.filter { !granted.contains(it.first) }.map { it.second }
        return PermissionStatus(ok, miss)
    }

    /** Reads today's comprehensive health/watch metrics. Unauthorized types are skipped safely. */
    suspend fun readDailySummary(dateStr: String): Result<HealthDailyCache> {
        val c = clientOrNull() ?: return Result.failure(IllegalStateException("当前设备未安装或未启用 Health Connect"))
        val granted = grantedPermissions()
        if (granted.none { it in readPermissions }) {
            return Result.failure(SecurityException("尚未授予健康读取权限（步数、心率、睡眠等任意一项即可读取对应数据）"))
        }
        return runCatching {
            val date = LocalDate.parse(dateStr)
            val zone = ZoneId.systemDefault()
            val start = date.atStartOfDay(zone).toInstant()
            val end = minOf(date.plusDays(1).atStartOfDay(zone).toInstant(), Instant.now())
            val range = TimeRangeFilter.between(start, end)
            val now = Instant.now()

            var activeKcal: Double? = null
            if (granted.contains(HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class))) runCatching {
                val res = c.aggregate(AggregateRequest(metrics = setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL), timeRangeFilter = range))
                activeKcal = res[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories
            }

            var totalKcal: Double? = null
            if (granted.contains(HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class))) runCatching {
                val res = c.aggregate(AggregateRequest(metrics = setOf(TotalCaloriesBurnedRecord.ENERGY_TOTAL), timeRangeFilter = range))
                totalKcal = res[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories
            }

            var steps: Long? = null
            if (granted.contains(HealthPermission.getReadPermission(StepsRecord::class))) runCatching {
                val res = c.aggregate(AggregateRequest(metrics = setOf(StepsRecord.COUNT_TOTAL), timeRangeFilter = range))
                steps = res[StepsRecord.COUNT_TOTAL]
            }

            var distanceKm: Double? = null
            if (granted.contains(HealthPermission.getReadPermission(DistanceRecord::class))) runCatching {
                val res = c.aggregate(AggregateRequest(metrics = setOf(DistanceRecord.DISTANCE_TOTAL), timeRangeFilter = range))
                distanceKm = res[DistanceRecord.DISTANCE_TOTAL]?.inKilometers
            }

            var exerciseMin: Int? = null
            if (granted.contains(HealthPermission.getReadPermission(ExerciseSessionRecord::class))) runCatching {
                val res = c.aggregate(AggregateRequest(metrics = setOf(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL), timeRangeFilter = range))
                val dur = res[ExerciseSessionRecord.EXERCISE_DURATION_TOTAL]
                if (dur != null && dur.toMinutes() > 0) exerciseMin = dur.toMinutes().toInt()
            }

            var sleepHours: Double? = null
            if (granted.contains(HealthPermission.getReadPermission(SleepSessionRecord::class))) runCatching {
                val sStart = date.minusDays(1).atTime(18, 0).atZone(zone).toInstant()
                val sEnd = date.atTime(14, 0).atZone(zone).toInstant().let { if (it.isAfter(Instant.now())) Instant.now() else it }
                if (sEnd.isAfter(sStart)) {
                    val sRange = TimeRangeFilter.between(sStart, sEnd)
                    var pageToken: String? = null
                    // V2.22: Samsung Health / watch+phone often write overlapping or duplicate sleep sessions (stages + source copies).
                    // Merge clipped intervals first so duplicated records are never double-counted.
                    val intervals = ArrayList<Pair<Instant, Instant>>()
                    do {
                        val resp = c.readRecords(ReadRecordsRequest(recordType = SleepSessionRecord::class, timeRangeFilter = sRange, pageSize = 500, pageToken = pageToken))
                        for (r in resp.records) {
                            val s = if (r.startTime.isAfter(sStart)) r.startTime else sStart
                            val e = if (r.endTime.isBefore(sEnd)) r.endTime else sEnd
                            if (e.isAfter(s)) intervals.add(s to e)
                        }
                        pageToken = resp.pageToken
                    } while (!pageToken.isNullOrBlank())
                    intervals.sortBy { it.first }
                    var totalSec = 0L
                    var curS: Instant? = null
                    var curE: Instant? = null
                    for ((s, e) in intervals) {
                        val cs = curS; val ce = curE
                        if (cs == null || ce == null) { curS = s; curE = e }
                        else if (!s.isAfter(ce)) { if (e.isAfter(ce)) curE = e }
                        else { totalSec += Duration.between(cs, ce).seconds; curS = s; curE = e }
                    }
                    if (curS != null && curE != null) totalSec += Duration.between(curS, curE).seconds
                    if (totalSec > 0) sleepHours = round(totalSec / 360.0) / 10.0
                }
            }

            // 心率：当天所有样本的时间加权平均（每个样本按持续时间加权）/ 最低 / 最高
            var hrAvg: Int? = null; var hrMin: Int? = null; var hrMax: Int? = null
            if (granted.contains(heartRatePermission)) runCatching {
                var pageToken: String? = null
                var weightedSum = 0.0; var totalWeight = 0.0; var mn = 999; var mx = 0; var pages = 0
                do {
                    val resp = c.readRecords(ReadRecordsRequest(recordType = HeartRateRecord::class, timeRangeFilter = range, pageSize = 500, pageToken = pageToken))
                    for (rec in resp.records) {
                        val samples = rec.samples.sortedBy { it.time }
                        for ((idx, s) in samples.withIndex()) {
                            val bpm = s.beatsPerMinute
                            if (bpm !in 25..240) continue
                            // Last sample of a record is held for 1 "unit" (or until record end, whichever is larger), earlier ones until the next sample.
                            val weight = if (idx + 1 < samples.size) {
                                Duration.between(s.time, samples[idx + 1].time).seconds.coerceIn(1L, 3600L).toDouble()
                            } else {
                                Duration.between(s.time, rec.endTime).seconds.coerceIn(1L, 3600L).toDouble()
                            }
                            weightedSum += bpm * weight; totalWeight += weight
                            if (bpm < mn) mn = bpm.toInt(); if (bpm > mx) mx = bpm.toInt()
                        }
                    }
                    pageToken = resp.pageToken; pages++
                } while (!pageToken.isNullOrBlank() && pages < 12)
                if (totalWeight > 0.0) { hrAvg = (weightedSum / totalWeight).toInt(); hrMin = mn; hrMax = mx }
            }

            var restingHr: Int? = null
            if (granted.contains(HealthPermission.getReadPermission(RestingHeartRateRecord::class))) runCatching {
                val resp = c.readRecords(ReadRecordsRequest(recordType = RestingHeartRateRecord::class, timeRangeFilter = TimeRangeFilter.between(date.minusDays(1).atStartOfDay(zone).toInstant(), now), pageSize = 5, ascendingOrder = false))
                val v = resp.records.firstOrNull()?.beatsPerMinute
                if (v != null && v in 25..220) restingHr = v.toInt()
            }

            var hrv: Double? = null
            if (granted.contains(HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class))) runCatching {
                val resp = c.readRecords(ReadRecordsRequest(recordType = HeartRateVariabilityRmssdRecord::class, timeRangeFilter = TimeRangeFilter.between(date.minusDays(1).atStartOfDay(zone).toInstant(), now), pageSize = 5, ascendingOrder = false))
                val v = resp.records.firstOrNull()?.heartRateVariabilityMillis
                if (v != null && v in 1.0..400.0) hrv = round(v * 10.0) / 10.0
            }

            var spo2: Double? = null
            if (granted.contains(HealthPermission.getReadPermission(OxygenSaturationRecord::class))) runCatching {
                val resp = c.readRecords(ReadRecordsRequest(recordType = OxygenSaturationRecord::class, timeRangeFilter = TimeRangeFilter.between(date.minusDays(1).atStartOfDay(zone).toInstant(), now), pageSize = 5, ascendingOrder = false))
                val v = resp.records.firstOrNull()?.percentage?.value
                if (v != null && v in 70.0..100.0) spo2 = round(v * 10.0) / 10.0
            }

            var weightKg: Double? = null
            if (granted.contains(HealthPermission.getReadPermission(WeightRecord::class))) runCatching {
                val resp = c.readRecords(ReadRecordsRequest(recordType = WeightRecord::class, timeRangeFilter = TimeRangeFilter.between(date.minusDays(7).atStartOfDay(zone).toInstant(), now), pageSize = 20, ascendingOrder = false))
                weightKg = resp.records.firstOrNull()?.weight?.inKilograms?.let { round(it * 100) / 100.0 }
            }

            var bodyFatPct: Double? = null
            if (granted.contains(HealthPermission.getReadPermission(BodyFatRecord::class))) runCatching {
                val resp = c.readRecords(ReadRecordsRequest(recordType = BodyFatRecord::class, timeRangeFilter = TimeRangeFilter.between(date.minusDays(7).atStartOfDay(zone).toInstant(), now), pageSize = 20, ascendingOrder = false))
                val v = resp.records.firstOrNull()?.percentage?.value
                if (v != null && v in 2.0..70.0) bodyFatPct = round(v * 10.0) / 10.0
            }

            HealthDailyCache(
                date = dateStr,
                activeKcal = activeKcal?.let { round(it) },
                steps = steps?.toInt(),
                sleepHours = sleepHours,
                weightKg = weightKg,
                syncedAtMs = System.currentTimeMillis(),
                totalKcal = totalKcal?.let { round(it) },
                distanceKm = distanceKm?.let { round(it * 100) / 100.0 },
                exerciseMin = exerciseMin,
                heartRateAvg = hrAvg,
                heartRateMin = hrMin,
                heartRateMax = hrMax,
                restingHeartRate = restingHr,
                hrvRmssd = hrv,
                spo2Avg = spo2,
                bodyFatPct = bodyFatPct,
                source = "health_connect"
            )
        }
    }

    /** Reads average heart rate (bpm) during [startMs, endMs] from Health Connect (for archived workout). */
    suspend fun readAverageHeartRate(startMs: Long, endMs: Long): Int? {
        val c = clientOrNull() ?: return null
        if (endMs <= startMs) return null
        return runCatching {
            val granted = c.permissionController.getGrantedPermissions()
            if (heartRatePermission !in granted) return@runCatching null
            val range = TimeRangeFilter.between(Instant.ofEpochMilli(startMs), Instant.ofEpochMilli(endMs))
            var pageToken: String? = null
            var sumBpm = 0.0; var count = 0; var pages = 0
            do {
                val resp = c.readRecords(ReadRecordsRequest(recordType = HeartRateRecord::class, timeRangeFilter = range, pageSize = 500, pageToken = pageToken))
                for (rec in resp.records) for (s in rec.samples) {
                    if (s.beatsPerMinute in 25..240) { sumBpm += s.beatsPerMinute; count++ }
                }
                pageToken = resp.pageToken; pages++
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
