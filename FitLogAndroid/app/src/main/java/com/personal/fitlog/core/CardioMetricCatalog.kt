package com.personal.fitlog.core

import com.personal.fitlog.model.LibraryExercise
import com.personal.fitlog.model.PlanExercise
import kotlin.math.roundToInt

/**
 * V2.14.0: cardio modality / unit catalog.
 * The editor and runtime logging must ask for the metrics that make sense for the exercise + equipment:
 * - Treadmill: duration + speed (km/h) + incline (%) -> distance derived (speed × time)
 * - Outdoor walk/run: duration + distance -> pace derived
 * - Elliptical / bike / rower / stair climber: duration + resistance level + cadence (rpm/spm/steps/min), rower also distance
 * - Jump rope: duration + cadence (jumps/min)
 * Pure JVM, deterministic, covered by CardioMetricCatalogTest.
 */
enum class CardioModality {
    TREADMILL,
    OUTDOOR_WALK_RUN,
    ELLIPTICAL,
    BIKE,
    ROWER,
    STAIR,
    JUMP_ROPE,
    GENERIC
}

data class CardioProfile(
    val modality: CardioModality,
    val label: String,
    val usesSpeed: Boolean = false,
    val usesIncline: Boolean = false,
    val usesDistance: Boolean = false,
    val distanceDerivedFromSpeed: Boolean = false,
    val usesResistance: Boolean = false,
    val usesCadence: Boolean = false,
    val resistanceLabel: String = "阻力档位",
    val cadenceLabel: String = "踏频 rpm",
    val defaultMinutes: Int = 20,
    val defaultSpeedKmh: Double = 0.0,
    val defaultInclinePct: Double = 0.0,
    val defaultDistanceKm: Double = 0.0,
    val defaultResistance: Int = 0,
    val defaultCadence: Int = 0,
    val hint: String = ""
) {
    /** Cardio plan rows never use the strength "sets × rest" or stepKg fields. */
    val usesSetsRest: Boolean get() = false
}

object CardioMetricCatalog {

    private fun hasAny(s: String, vararg keys: String): Boolean = keys.any { s.contains(it, ignoreCase = true) }

    /**
     * @param equipment library equipment text (跑步机/椭圆机/动感单车/划船机/爬楼机/跳绳/徒手...)
     * @param pattern exercise pattern (push/pull/legs/core/cardio/mobility)
     * @return null for non-cardio exercises (strength / stretch / mobility), so callers keep the normal weight/reps UI.
     */
    fun profileFor(name: String, equipment: String = "", pattern: String = ""): CardioProfile? {
        val n = name.trim()
        if (n.isBlank()) return null
        // Exclude non-cardio strength movements whose names merely contain "单车" (e.g. 仰卧空中单车).
        if (n.contains("空中单车")) return null
        val eq = equipment.trim()
        val looksCardio = pattern == "cardio" || eq.contains("有氧") || hasAny(eq, "跑步机", "椭圆机", "动感单车", "健身车", "划船机", "爬楼机", "楼梯机", "踏步机", "跳绳")
        if (!looksCardio && !hasAny(n, "跑步机", "椭圆机", "动感单车", "健身车", "划船机", "划船器", "爬楼机", "楼梯机", "踏步机", "跳绳")) return null

        return when {
            n.contains("跑步机") -> {
                val slow = hasAny(n, "慢走", "热身", "放松", "恢复")
                val inclineWalk = hasAny(n, "爬坡", "快走", "坡度")
                when {
                    slow -> CardioProfile(
                        modality = CardioModality.TREADMILL, label = "跑步机",
                        usesSpeed = true, usesIncline = true, usesDistance = true, distanceDerivedFromSpeed = true,
                        defaultMinutes = 15, defaultSpeedKmh = 4.5, defaultInclinePct = 0.0,
                        hint = "跑步机：填时长、速度(km/h)与坡度(%)；距离按 速度×时间 自动估算。"
                    )
                    inclineWalk -> CardioProfile(
                        modality = CardioModality.TREADMILL, label = "跑步机",
                        usesSpeed = true, usesIncline = true, usesDistance = true, distanceDerivedFromSpeed = true,
                        defaultMinutes = 20, defaultSpeedKmh = 5.5, defaultInclinePct = 8.0,
                        hint = "跑步机爬坡：填时长、速度(km/h)与坡度(%)；距离按 速度×时间 自动估算。"
                    )
                    else -> CardioProfile(
                        modality = CardioModality.TREADMILL, label = "跑步机",
                        usesSpeed = true, usesIncline = true, usesDistance = true, distanceDerivedFromSpeed = true,
                        defaultMinutes = 20, defaultSpeedKmh = 8.0, defaultInclinePct = 0.0,
                        hint = "跑步机：填时长、速度(km/h)与坡度(%)；距离按 速度×时间 自动估算。"
                    )
                }
            }
            n.contains("椭圆") -> CardioProfile(
                modality = CardioModality.ELLIPTICAL, label = "椭圆机",
                usesResistance = true, usesCadence = true, resistanceLabel = "阻力档位", cadenceLabel = "踏频 rpm",
                defaultMinutes = 20, defaultResistance = 5, defaultCadence = 60,
                hint = "椭圆机：填时长、阻力档位与踏频(rpm)；不同机器阻力标度不同，以体感与心率区间为准。"
            )
            hasAny(n, "动感单车", "健身车", "室内单车", "单车") -> CardioProfile(
                modality = CardioModality.BIKE, label = "单车",
                usesResistance = true, usesCadence = true, resistanceLabel = "阻力档位", cadenceLabel = "踏频 rpm",
                defaultMinutes = 20, defaultResistance = 5, defaultCadence = 80,
                hint = "动感单车/健身车：填时长、阻力档位与踏频(rpm)；不需要填速度或公里。"
            )
            hasAny(n, "划船机", "划船器", "测功仪") -> CardioProfile(
                modality = CardioModality.ROWER, label = "划船机",
                usesDistance = true, usesResistance = true, usesCadence = true,
                resistanceLabel = "阻力档位", cadenceLabel = "桨频 spm",
                defaultMinutes = 15, defaultDistanceKm = 2.0, defaultResistance = 5, defaultCadence = 24,
                hint = "划船机：填时长、距离(km)、阻力档位与桨频(spm)；配速按每 500m 自动换算。"
            )
            hasAny(n, "爬楼机", "楼梯机", "踏步机", "登山机") -> CardioProfile(
                modality = CardioModality.STAIR, label = "爬楼机",
                usesResistance = true, usesCadence = true, resistanceLabel = "难度级别", cadenceLabel = "步频 步/分",
                defaultMinutes = 15, defaultResistance = 5, defaultCadence = 60,
                hint = "爬楼机/踏步机：填时长、难度级别与步频(步/分)；不需要填目标公里。"
            )
            hasAny(n, "爬楼梯", "楼梯") && looksCardio -> CardioProfile(
                modality = CardioModality.STAIR, label = "爬楼梯",
                usesCadence = true, cadenceLabel = "步频 步/分",
                defaultMinutes = 15, defaultCadence = 60,
                hint = "爬楼梯有氧：填时长与步频(步/分)即可；不需要填阻力档位或速度。"
            )
            n.contains("跳绳") -> CardioProfile(
                modality = CardioModality.JUMP_ROPE, label = "跳绳",
                usesCadence = true, cadenceLabel = "频率 次/分",
                defaultMinutes = 10, defaultCadence = 100,
                hint = "跳绳：填时长与目标频率(次/分)；不需要填距离或阻力。"
            )
            hasAny(n, "快走", "慢跑", "跑步", "慢走", "户外", "路跑") -> CardioProfile(
                modality = CardioModality.OUTDOOR_WALK_RUN, label = "户外走跑",
                usesDistance = true,
                defaultMinutes = 30, defaultDistanceKm = if (hasAny(n, "跑")) 3.0 else 2.5,
                hint = "户外快走/慢跑：填时长与距离(km)，配速(min/km)与平均速度会自动换算。"
            )
            else -> CardioProfile(
                modality = CardioModality.GENERIC, label = "有氧",
                usesDistance = true, defaultMinutes = 20, defaultDistanceKm = 2.0,
                hint = "通用有氧：按时长与距离记录；若为固定器械，建议在动作名称中写明器械（跑步机/椭圆机/动感单车/划船机/爬楼机/跳绳）以切换专属字段。"
            )
        }
    }

    fun profileFor(ex: PlanExercise, lib: LibraryExercise? = null): CardioProfile? =
        profileFor(ex.name, lib?.equipment.orEmpty(), lib?.pattern?.ifBlank { ex.pattern } ?: ex.pattern)

    fun deriveKm(minutes: Int, speedKmh: Double): Double =
        ((speedKmh.coerceAtLeast(0.0) * minutes.coerceAtLeast(0) / 60.0) * 100.0).roundToInt() / 100.0

    fun effectiveMinutes(ex: PlanExercise, p: CardioProfile): Int =
        ex.targetMinutes.takeIf { it in 1..300 } ?: ex.minReps.takeIf { it in 1..300 } ?: p.defaultMinutes

    fun effectiveSpeed(ex: PlanExercise, p: CardioProfile): Double =
        if (!p.usesSpeed) 0.0 else ex.targetSpeedKmh.takeIf { it > 0.0 } ?: p.defaultSpeedKmh

    fun effectiveIncline(ex: PlanExercise, p: CardioProfile): Double {
        if (!p.usesIncline) return 0.0
        // A legacy/untouched treadmill row has both speed and incline = 0 -> use modality default.
        // If speed was explicitly set (or incline > 0), 0% incline is a valid user choice and is kept.
        return if (ex.targetInclinePct > 0.0 || ex.targetSpeedKmh > 0.0) ex.targetInclinePct else p.defaultInclinePct
    }

    fun effectiveResistance(ex: PlanExercise, p: CardioProfile): Int =
        if (!p.usesResistance) 0 else ex.targetResistanceLevel.takeIf { it > 0 } ?: p.defaultResistance

    fun effectiveCadence(ex: PlanExercise, p: CardioProfile): Int =
        if (!p.usesCadence) 0 else ex.targetCadence.takeIf { it > 0 } ?: p.defaultCadence

    fun effectiveDistanceKm(ex: PlanExercise, p: CardioProfile): Double {
        val mins = effectiveMinutes(ex, p)
        return when {
            p.distanceDerivedFromSpeed -> deriveKm(mins, effectiveSpeed(ex, p))
            ex.targetDistanceKm > 0.0 -> ex.targetDistanceKm
            p.usesDistance -> p.defaultDistanceKm
            else -> 0.0
        }
    }

    /** mm'ss" per km; null when distance/time invalid. */
    fun pacePerKm(minutes: Int, km: Double): String? {
        if (minutes <= 0 || km <= 0.0) return null
        val secPerKm = (minutes * 60.0 / km).roundToInt()
        return "${secPerKm / 60}'${(secPerKm % 60).toString().padStart(2, '0')}\""
    }

    /** mm'ss" per 500m for rowing; null when invalid. */
    fun pacePer500m(minutes: Int, km: Double): String? {
        if (minutes <= 0 || km <= 0.0) return null
        val sec500 = (minutes * 60.0 / (km * 2.0)).roundToInt()
        return "${sec500 / 60}'${(sec500 % 60).toString().padStart(2, '0')}\"/500m"
    }

    fun speedKmh(minutes: Int, km: Double): Double =
        if (minutes > 0 && km > 0.0) (km / (minutes / 60.0)) else 0.0

    /** One-line structured summary for cards/runtime hint. */
    fun summaryLine(ex: PlanExercise, p: CardioProfile): String {
        val mins = effectiveMinutes(ex, p)
        val parts = mutableListOf<String>()
        parts += "$mins 分钟"
        if (p.usesSpeed) parts += "${Engine.formatNum(effectiveSpeed(ex, p), 1)} km/h"
        if (p.usesIncline) parts += "坡度 ${Engine.formatNum(effectiveIncline(ex, p), 1)}%"
        if (p.usesResistance) parts += "${p.resistanceLabel} ${effectiveResistance(ex, p)}"
        if (p.usesCadence) parts += "${p.cadenceLabel} ${effectiveCadence(ex, p)}"
        when (p.modality) {
            CardioModality.TREADMILL -> parts += "≈${Engine.formatNum(effectiveDistanceKm(ex, p), 2)}km"
            CardioModality.OUTDOOR_WALK_RUN -> {
                val km = effectiveDistanceKm(ex, p)
                parts += "${Engine.formatNum(km, 1)} km"
                pacePerKm(mins, km)?.let { parts += "配速 $it/km" }
            }
            CardioModality.ROWER -> {
                val km = effectiveDistanceKm(ex, p)
                parts += "${Engine.formatNum(km, 1)} km"
                pacePer500m(mins, km)?.let { parts += "配速 $it" }
            }
            CardioModality.GENERIC -> if (p.usesDistance) parts += "${Engine.formatNum(effectiveDistanceKm(ex, p), 1)} km"
            else -> Unit
        }
        return parts.joinToString(" · ")
    }

    /**
     * Fills modality-appropriate defaults for legacy rows and keeps stored fields coherent.
     * Non-cardio exercises are returned unchanged. Idempotent.
     */
    fun normalizePlanExercise(ex: PlanExercise, lib: LibraryExercise? = null): PlanExercise {
        val p = profileFor(ex, lib) ?: return ex
        return applyProfile(ex, p)
    }

    fun applyProfile(ex: PlanExercise, p: CardioProfile): PlanExercise {
        val mins = effectiveMinutes(ex, p)
        val speed = effectiveSpeed(ex, p)
        val incline = effectiveIncline(ex, p)
        val resistance = effectiveResistance(ex, p)
        val cadence = effectiveCadence(ex, p)
        val dist = when {
            p.distanceDerivedFromSpeed -> deriveKm(mins, speed)
            p.usesDistance -> ex.targetDistanceKm.takeIf { it > 0.0 } ?: p.defaultDistanceKm
            else -> 0.0
        }
        return ex.copy(
            metricType = "cardio_dist_time",
            sets = 1, minReps = mins, maxReps = mins, targetMinutes = mins,
            targetDistanceKm = dist,
            weightKg = 0.0, stepKg = 0.0, isBodyweight = true, isDuration = false,
            targetSpeedKmh = if (p.usesSpeed) speed else 0.0,
            targetInclinePct = if (p.usesIncline) incline else 0.0,
            targetResistanceLevel = if (p.usesResistance) resistance else 0,
            targetCadence = if (p.usesCadence) cadence else 0
        )
    }
}
