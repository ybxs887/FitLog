package com.personal.fitlog.core

import com.personal.fitlog.model.*
import kotlinx.serialization.json.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.round
import kotlin.math.roundToInt

data class NutritionSummary(
    val targetKcal: Int,
    val consumedKcal: Int,
    val remainingKcal: Int,
    val kcalPct: Float,
    val proteinG: Double,
    val proteinTargetG: Int,
    val proteinPct: Float,
    val waterMl: Int,
    val waterTargetMl: Int,
    val waterPct: Float,
    val carbG: Double,
    val fatG: Double,
    val activeKcal: Double?,
    val activeSource: String, // "manual", "health", "default"
    val steps: Int?,
    val sleepHours: Double?,
    val usingWatchCalories: Boolean
)

data class MetricMeta(
    val key: String,
    val label: String,
    val unit: String,
    val refMin: Double?,
    val refMax: Double?,
    val goal: String,
    val decimals: Int = 1,
    val isWaist: Boolean = false
)

object Engine {

    val METRICS = listOf(
        MetricMeta("visceralFat", "内脏脂肪", "", 1.0, 5.0, "≤5.0", 1),
        MetricMeta("bodyWaterKg", "身体水分", "kg", 38.2, 44.6, "≥38.2kg", 1),
        MetricMeta("inorganicSaltKg", "无机盐", "kg", 2.9, 3.5, "≥2.9kg", 1),
        MetricMeta("waistCm", "肚脐腰围", "cm", 65.0, 85.0, "<85cm", 1, isWaist = true),
        MetricMeta("skeletalMuscleKg", "骨骼肌", "kg", 19.7, 33.1, "稳步↑增肌", 1),
        MetricMeta("weightKg", "体重", "kg", 57.3, 70.1, "稳态塑形", 1),
        MetricMeta("bodyFatPct", "体脂率", "%", 11.0, 21.0, "13~16%", 1),
        MetricMeta("bodyFatKg", "体脂肪", "kg", 7.01, 13.38, "稳步↓", 2),
        MetricMeta("bmi", "BMI", "", 18.5, 24.0, "18.5~24", 1),
        MetricMeta("muscleMassKg", "肌肉量", "kg", 26.8, 34.4, "↑增肌", 1),
        MetricMeta("fatFreeMassKg", "去脂体重", "kg", null, null, "参考趋势", 1),
        MetricMeta("proteinKg", "蛋白质(身体成分)", "kg", 10.2, 12.7, "参考区间", 1),
        MetricMeta("whr", "腰臀比 WHR", "", 0.8, 0.9, "0.8~0.9", 2),
        MetricMeta("bmrKcal", "基础代谢 BMR", "kcal", null, null, "体测仪实测", 0),
        MetricMeta("healthScore", "健康评估", "分", 80.0, 100.0, "≥80分", 0),
        MetricMeta("physicalAge", "身体年龄", "岁", null, null, "越小越年轻", 0),
        MetricMeta("chestCm", "胸围", "cm", null, null, "胸肌厚度参考", 1),
        MetricMeta("armCm", "手臂围(臂围)", "cm", null, null, "手臂维度参考", 1),
        MetricMeta("hipCm", "臀围", "cm", null, null, "臀腿维度参考", 1)
    )

    val METRIC_MAP: Map<String, MetricMeta> = METRICS.associateBy { it.key }

    fun scanValue(scan: BodyScan, key: String): Double? = when (key) {
        "weightKg" -> scan.weightKg
        "waistCm" -> scan.waistCm
        "bmi" -> scan.bmi
        "bodyFatPct" -> scan.bodyFatPct
        "bodyFatKg" -> scan.bodyFatKg
        "skeletalMuscleKg" -> scan.skeletalMuscleKg
        "muscleMassKg" -> scan.muscleMassKg
        "fatFreeMassKg" -> scan.fatFreeMassKg
        "visceralFat" -> scan.visceralFat
        "bodyWaterKg" -> scan.bodyWaterKg
        "inorganicSaltKg" -> scan.inorganicSaltKg
        "proteinKg" -> scan.proteinKg
        "bmrKcal" -> scan.bmrKcal
        "whr" -> scan.whr
        "healthScore" -> scan.healthScore?.toDouble()
        "physicalAge" -> scan.physicalAge?.toDouble()
        "chestCm" -> scan.chestCm
        "armCm" -> scan.armCm
        "hipCm" -> scan.hipCm
        else -> null
    }

    /** Returns "normal", "low", "high", "warn", or "none" (missing data). */
    fun metricStatus(key: String, value: Double?, personalRanges: Boolean = true, isFemale: Boolean = false): String {
        if (value == null) return "none"
        val meta = METRIC_MAP[key] ?: return "normal"
        if (meta.isWaist) {
            val t1 = if (isFemale) 80.0 else 85.0
            val t2 = if (isFemale) 85.0 else 90.0
            return when {
                value < t1 -> "normal"
                value < t2 -> "warn"
                else -> "high"
            }
        }
        if (!personalRanges) {
            // Universal ranges only (avoid reporting T6100 personal reference intervals to friends of different gender/body size)
            if (key in listOf("bmi", "bodyFatPct", "whr")) {
                val lo = meta.refMin
                val hi = meta.refMax
                return when {
                    lo != null && value < lo -> "low"
                    hi != null && value > hi -> "high"
                    else -> "normal"
                }
            }
            return "normal"
        }
        val lo = meta.refMin
        val hi = meta.refMax
        return when {
            lo != null && value < lo -> "low"
            hi != null && value > hi -> "high"
            else -> "normal"
        }
    }

    fun statusText(status: String): String = when (status) {
        "normal" -> "正常"
        "low" -> "偏低"
        "high" -> "超标/偏高"
        "warn" -> "警戒"
        else -> "—"
    }

    fun formatNum(v: Double?, decimals: Int = 1): String {
        if (v == null || !v.isFinite()) return "—"
        val dec = decimals.coerceIn(0, 6)
        val factor = Math.pow(10.0, dec.toDouble())
        val r = if (v > 1e12 || v < -1e12) v else round(v * factor) / factor
        return if (dec == 0) r.toLong().toString() else {
            val s = String.format(java.util.Locale.US, "%.${dec}f", r)
            s.trimEnd('0').trimEnd('.').let { if (it.isEmpty() || it == "-0") "0" else it }
        }
    }

    fun formatKg(v: Double): String = formatNum(v, 1)

    fun formatReps(reps: Int, isDuration: Boolean): String = if (isDuration) "${reps}秒" else "${reps}次"

    fun latestBmr(scans: List<BodyScan>): Double {
        val sorted = scans.sortedWith(compareBy({ it.date }, { it.updatedAt }))
        return sorted.lastOrNull { it.bmrKcal != null && it.bmrKcal > 800 }?.bmrKcal ?: 0.0
    }

    fun computeNutrition(
        day: DayNutrition,
        health: HealthDailyCache?,
        bmr: Double,
        settings: AppSettings,
        hasWorkoutToday: Boolean
    ): NutritionSummary {
        val consumedKcal = day.meals.sumOf { it.kcal }
        val protein = day.meals.sumOf { it.proteinG }
        val carb = day.meals.sumOf { it.carbG }
        val fat = day.meals.sumOf { it.fatG }

        val effMode = if (day.mode == "auto") (if (hasWorkoutToday) "train" else "rest") else day.mode
        val isTrain = effMode == "train"
        val defaultTarget = (if (isTrain) settings.trainDayTargetKcal else settings.restDayTargetKcal).coerceIn(1200, 3500)
        val proteinTarget = (if (isTrain) settings.trainDayProteinG else settings.restDayProteinG).coerceIn(40, 300)
        val deficit = settings.dailyDeficitKcal.coerceIn(0, 500)

        // Intake floor: never below BMR or gender safe minimum
        val safeFloor = maxOf(bmr.roundToInt(), 1200).coerceIn(1200, 3000)

        // Watch activity: never use partial-day cumulative active calories to collapse daily target.
        // Only apply a modest positive bonus when logged active burn clearly exceeds normal baseline (350kcal), capped at +200 kcal.
        val manualAct = day.manualActiveKcal
        val hcAct = health?.activeKcal
        val (target, actVal, src) = when {
            manualAct != null && manualAct > 0.0 -> {
                // Manual entry treated as full-day active burn estimate (user enters intentionally)
                val computed = (bmr + manualAct.coerceAtMost(1500.0) - deficit).roundToInt()
                Triple(maxOf(safeFloor, computed).coerceAtMost(3800), manualAct, "manual")
            }
            hcAct != null && hcAct > 0.0 -> {
                val bonus = (hcAct - 350.0).coerceIn(0.0, 200.0).roundToInt()
                Triple(maxOf(safeFloor, defaultTarget + bonus), hcAct, "health")
            }
            day.sensorSteps != null && day.sensorSteps > 0 -> {
                // Hardware pedometer fallback (all brands, no GMS/HC needed): modest positive bonus above baseline walk
                val approxAct = (day.sensorSteps * 0.045).coerceIn(0.0, 900.0)
                val bonus = ((approxAct - 200.0) * 0.5).coerceIn(0.0, 150.0).roundToInt()
                Triple(maxOf(safeFloor, defaultTarget + bonus), approxAct, "sensor_steps")
            }
            else -> Triple(maxOf(safeFloor, defaultTarget), null, "default")
        }

        val waterTarget = if (settings.moduleSupplements && day.creatine) settings.waterCreatineTargetMl else settings.waterTargetMl

        return NutritionSummary(
            targetKcal = target,
            consumedKcal = round(consumedKcal).toInt(),
            remainingKcal = target - round(consumedKcal).toInt(),
            kcalPct = (consumedKcal / target.toDouble()).coerceIn(0.0, 1.0).toFloat(),
            proteinG = round(protein * 10) / 10.0,
            proteinTargetG = proteinTarget,
            proteinPct = (protein / proteinTarget.toDouble()).coerceIn(0.0, 1.0).toFloat(),
            waterMl = day.waterMl,
            waterTargetMl = waterTarget,
            waterPct = (day.waterMl / waterTarget.toDouble()).coerceIn(0.0, 1.0).toFloat(),
            carbG = round(carb * 10) / 10.0,
            fatG = round(fat * 10) / 10.0,
            activeKcal = actVal,
            activeSource = src,
            steps = day.manualSteps ?: health?.steps ?: day.sensorSteps,
            sleepHours = day.manualSleepHours ?: health?.sleepHours,
            usingWatchCalories = src != "default"
        )
    }

    fun estimate1RM(kg: Double, reps: Int): Double {
        if (kg <= 0.0 || reps <= 0) return 0.0
        if (reps == 1) return kg
        val r = reps.coerceAtMost(30)
        return round(kg * (1.0 + r / 30.0) * 10.0) / 10.0
    }

    fun calcVolume(sets: List<SetRecord>): Double =
        sets.filter { !it.warmup }.sumOf { it.kg * it.reps }

    fun findLastExerciseRecord(history: List<WorkoutSession>, libId: String, name: String): ExerciseRecord? {
        val sorted = history.sortedByDescending { it.endEpochMs }
        for (s in sorted) {
            val rec = s.records.firstOrNull {
                (libId.isNotBlank() && it.libId == libId) || (it.name == name)
            }
            if (rec != null) return rec
        }
        return null
    }

    fun lastTopSet(history: List<WorkoutSession>, libId: String, name: String): SetRecord? {
        val rec = findLastExerciseRecord(history, libId, name) ?: return null
        return rec.sets.filter { !it.warmup }.maxByOrNull { it.kg } ?: rec.sets.firstOrNull()
    }

    /** Double progression advice like openGym / 训记. */
    fun progressionAdvice(ex: PlanExercise, history: List<WorkoutSession>): String {
        val targetDesc = if (ex.isDuration) "${ex.sets}×${ex.minReps}秒" else "${ex.sets}×${if (ex.minReps == ex.maxReps) "${ex.minReps}" else "${ex.minReps}–${ex.maxReps}"}次"
        val last = findLastExerciseRecord(history, ex.libId, ex.name)
        if (last == null || last.sets.isEmpty()) return "目标 $targetDesc · RIR 2~3（保留2~3次余力）"
        val working = last.sets.filter { !it.warmup }.ifEmpty { last.sets }
        val byWeight = working.groupBy { it.kg }
        val w = formatKg(working.maxOf { it.kg })
        val detailStr = if (byWeight.size == 1) {
            val kgTxt = formatKg(working.first().kg)
            val unit = if (ex.isDuration) "秒" else ""
            if (working.size >= 2 && working.all { it.reps == working.first().reps }) {
                "${kgTxt}kg×${working.first().reps}${unit}（${working.size}组）"
            } else {
                "${kgTxt}kg×" + working.joinToString("/") { "${it.reps}${unit}" }
            }
        } else {
            working.joinToString("/") { "${formatKg(it.kg)}kg×${it.reps}" } + (if (ex.isDuration) "s" else "")
        }
        val allHitTop = !ex.isDuration && working.size >= ex.sets && working.all { it.reps >= ex.maxReps } && ex.weightKg > 0
        val base = if (allHitTop) {
            val nextW = formatKg((working.maxOf { it.kg } + ex.stepKg).let { Math.round(it * 100) / 100.0 })
            "🔥 上次做满：$detailStr ｜ 建议试 ${nextW}kg（+${formatKg(ex.stepKg)}kg）回 ${ex.minReps} 次"
        } else {
            "上次 $detailStr ｜ 目标 $targetDesc"
        }
        return base + rirAdviceSuffix(working)
    }

    /** V2.10.1: one-line compact last-session hint for exercise cards (avoid dumping every historical set inline). */
    fun compactProgressionHint(ex: PlanExercise, history: List<WorkoutSession>): String {
        val targetDesc = if (ex.isDuration) "${ex.sets}×${ex.minReps}秒" else "${ex.sets}×${if (ex.minReps == ex.maxReps) "${ex.minReps}" else "${ex.minReps}–${ex.maxReps}"}次"
        val last = findLastExerciseRecord(history, ex.libId, ex.name)
        if (last == null || last.sets.isEmpty()) return "目标 $targetDesc · RIR 2~3"
        val working = last.sets.filter { !it.warmup }.ifEmpty { last.sets }
        val best = working.maxByOrNull { it.kg * it.reps } ?: working.first()
        val dose = when {
            ex.isDuration -> "${formatKg(best.kg)}kg×${best.reps}秒"
            best.kg <= 0.0 -> "自重×${best.reps}次"
            else -> "${formatKg(best.kg)}kg×${best.reps}次"
        }
        val allHitTop = !ex.isDuration && working.size >= ex.sets && working.all { it.reps >= ex.maxReps } && ex.weightKg > 0
        val nextHint = if (allHitTop) {
            val nextW = formatKg((working.maxOf { it.kg } + ex.stepKg).let { Math.round(it * 100) / 100.0 })
            " · 可试 ${nextW}kg"
        } else ""
        return "上次 $dose · ${working.size}组｜目标 $targetDesc$nextHint"
    }

    /** Concise next-undone-set dose hint for rest timer label & watch notification, e.g. "下组 10kg×12". */
    fun restNextSetHint(ex: DraftExercise): String {
        val next = ex.sets.firstOrNull { !it.done } ?: return "本动作已勾完"
        val mt = metricTypeOf(ex)
        val dose = when (mt) {
            "cardio_dist_time" -> "${formatNum(next.minutes, 1)}分" + (if (next.distanceKm > 0) "/${formatNum(next.distanceKm, 1)}km" else "")
            "duration_sec" -> "${next.reps}秒"
            "bodyweight_reps" -> if (next.kg > 0) "+${formatKg(next.kg)}kg×${next.reps}" else "${next.reps}次"
            "assist_reps" -> "辅${formatKg(next.kg)}kg×${next.reps}"
            else -> if (next.kg > 0) "${formatKg(next.kg)}kg×${next.reps}" else "${next.reps}次"
        }
        return "下组" + (if (next.warmup) "W " else " ") + dose
    }

    /** Pure gram-weight calorie converter: kcal = per100g * grams / 100 (rounded to nearest int; 0 on invalid input). */
    fun kcalFromPer100g(per100gKcal: Double, grams: Double): Int {
        if (!per100gKcal.isFinite() || !grams.isFinite() || per100gKcal <= 0.0 || grams <= 0.0) return 0
        return Math.round(per100gKcal * grams / 100.0).toInt().coerceIn(0, 8000)
    }

    /** One-line plain-language explanation of how today's calorie target was derived (matches activeSource). */
    fun nutritionTargetSourceHint(activeSource: String): String = when (activeSource) {
        "manual" -> "目标口径：按你手动填的活动消耗「BMR + 活动 − 缺口」计算，不低于基础代谢保底"
        "health" -> "目标口径：健康服务同步的活动量只给 0~200 kcal 有限加成，避免把全天活动直接叠成目标"
        "sensor_steps" -> "目标口径：手机计步传感器按步数给 0~150 kcal 小幅正加成（不依赖谷歌服务）"
        else -> "目标口径：按当前训练日/休息日预设目标执行（未叠加额外运动消耗，保底不低于 BMR）"
    }

    /** Appends an RIR-aware note ONLY when the user actually logged RIR on last session's working sets. */
    fun rirAdviceSuffix(working: List<SetRecord>): String {
        val rirs = working.mapNotNull { it.rir }
        if (rirs.size < 2) return ""
        val avg = rirs.average()
        return when {
            avg <= 0.6 -> "｜上次 RIR ${formatNum(avg, 1)} 接近力竭，本次先稳动作"
            avg >= 3.5 -> "｜上次 RIR ${formatNum(avg, 1)} 余力偏多，可多做 1~2 次"
            else -> "" // 适中时保持静默，不占视觉空间
        }
    }

    /** A→B→C→D rotation: next routine after the most recent workout of current phase (or with matching code). */
    fun nextRotationPlan(state: AppState): WorkoutPlan? {
        val phasePlans = state.plans.filter { it.phase == state.activePhase }.sortedBy { it.code }
        if (phasePlans.isEmpty()) return state.plans.firstOrNull()
        val sortedHist = state.history.sortedByDescending { it.endEpochMs }
        val last = sortedHist.firstOrNull { it.phase == state.activePhase && it.code.isNotBlank() }
            ?: sortedHist.firstOrNull { it.code.isNotBlank() && phasePlans.any { p -> p.code == it.code } }
        if (last == null) return phasePlans.first()
        val idx = phasePlans.indexOfFirst { it.code == last.code || it.id == last.planId }
        return if (idx >= 0) phasePlans[(idx + 1) % phasePlans.size] else phasePlans.first()
    }

    fun muscleBalance(history: List<WorkoutSession>, days: Int, today: LocalDate): Map<String, Int> {
        val cutoff = today.minusDays(days.toLong())
        val result = linkedMapOf("推(胸/肩/三头)" to 0, "拉(背/后束/二头)" to 0, "腿臀" to 0, "核心" to 0, "有氧/HIIT" to 0, "拉伸/灵活" to 0)
        for (s in history) {
            val d = runCatching { LocalDate.parse(s.date) }.getOrNull() ?: continue
            if (d.isBefore(cutoff)) continue
            for (r in s.records) {
                val count = r.sets.count { !it.warmup }
                if (count == 0) continue
                val key = when (r.pattern) {
                    "push" -> "推(胸/肩/三头)"
                    "pull" -> "拉(背/后束/二头)"
                    "legs" -> "腿臀"
                    "core" -> "核心"
                    "mobility" -> "拉伸/灵活"
                    else -> "有氧/HIIT"
                }
                result[key] = (result[key] ?: 0) + count
            }
        }
        return result
    }

    fun daysBetween(dateStr: String, today: LocalDate): Long? {
        val d = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: return null
        return ChronoUnit.DAYS.between(d, today)
    }

    fun daysSinceLastWorkout(history: List<WorkoutSession>, today: LocalDate): Long? {
        val last = history.maxByOrNull { it.endEpochMs } ?: return null
        return daysBetween(last.date, today)
    }

    // ==================== Plan JSON Import (native + HTML simple format + AI output) ====================

    fun parsePlansFromJson(jsonStr: String, defaultPhase: String = "CUSTOM"): List<WorkoutPlan> {
        val clean = jsonStr.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val root = Json.parseToJsonElement(clean)
        val planElements = mutableListOf<JsonObject>()
        when (root) {
            is JsonArray -> root.forEach { (it as? JsonObject)?.let { o -> planElements.add(o) } }
            is JsonObject -> {
                val nested = root["plans"] as? JsonArray
                if (nested != null) nested.forEach { (it as? JsonObject)?.let { o -> planElements.add(o) } }
                else planElements.add(root)
            }
            else -> throw IllegalArgumentException("JSON 需为对象或数组")
        }
        if (planElements.isEmpty()) throw IllegalArgumentException("未找到任何计划")

        val ts = System.currentTimeMillis()
        return planElements.mapIndexed { idx, obj ->
            val name = obj.str("name") ?: obj.str("title") ?: "导入计划${idx + 1}"
            val note = obj.str("note") ?: obj.str("notes") ?: obj.str("description") ?: ""
            val phaseRaw = obj.str("phase")?.uppercase() ?: defaultPhase
            val phase = when (phaseRaw) {
                "P1", "PHASE1", "1" -> "P1"
                "P2", "PHASE2", "2" -> "P2"
                else -> "CUSTOM"
            }
            val code = obj.str("code") ?: name.firstOrNull { it.isLetter() }?.toString() ?: "C$idx"
            val exArray = obj["exercises"] as? JsonArray ?: obj["exs"] as? JsonArray ?: obj["items"] as? JsonArray
                ?: throw IllegalArgumentException("计划「$name」缺少 exercises/exs 动作数组")
            val exercises = exArray.mapIndexed { eIdx, eEl ->
                val e = eEl as JsonObject
                val en = e.str("name") ?: e.str("n") ?: e.str("exercise") ?: e.str("title")
                    ?: throw IllegalArgumentException("第${eIdx + 1}个动作缺少名称 n/name")
                val sets = e.int("sets") ?: e.int("s") ?: 3
                val repsSingle = e.int("reps") ?: e.int("r")
                val minReps = e.int("minReps") ?: repsSingle ?: 12
                val maxReps = e.int("maxReps") ?: (if (repsSingle != null) maxOf(minReps, repsSingle) else 15)
                val kg = e.dbl("weightKg") ?: e.dbl("w") ?: e.dbl("weight") ?: 0.0
                val step = e.dbl("step") ?: e.dbl("stepKg") ?: 2.5
                val rest = e.int("restSec") ?: e.int("rest") ?: if (sets >= 3 && minReps >= 15) 60 else 90
                val isDur = e.bool("isDuration") ?: (e["seconds"] != null)
                val secVal = e.int("seconds") ?: repsSingle ?: if (isDur) 45 else minReps
                PlanExercise(
                    id = "ex_${ts}_${idx}_${eIdx}",
                    name = en,
                    libId = e.str("libId") ?: "",
                    sets = sets.coerceIn(1, 20),
                    minReps = if (isDur) secVal else minReps.coerceIn(1, 200),
                    maxReps = if (isDur) secVal else maxReps.coerceIn(minReps.coerceIn(1, 200), 300),
                    weightKg = kg.coerceAtLeast(0.0),
                    stepKg = step.coerceAtLeast(0.0),
                    restSec = rest.coerceIn(0, 600),
                    isDuration = isDur,
                    isBodyweight = e.bool("isBodyweight") ?: (kg == 0.0),
                    pattern = e.str("pattern") ?: guessPattern(en),
                    notes = e.str("notes") ?: e.str("tip") ?: "",
                    optional = e.bool("optional") ?: false
                )
            }
            WorkoutPlan(
                id = "custom_${ts}_${idx}_${(1000..9999).random()}",
                name = name,
                phase = phase,
                code = code,
                note = note,
                exercises = exercises,
                isCustom = phase == "CUSTOM"
            )
        }
    }

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    private fun JsonObject.int(k: String): Int? = (this[k] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.takeIf { it.isFinite() }?.toInt()
    private fun JsonObject.dbl(k: String): Double? = (this[k] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.takeIf { it.isFinite() }
    private fun JsonObject.bool(k: String): Boolean? = (this[k] as? JsonPrimitive)?.contentOrNull?.let {
        when (it.lowercase()) { "true", "1", "yes" -> true; "false", "0", "no" -> false; else -> null }
    }

    val METRIC_TYPES = setOf("weight_reps", "bodyweight_reps", "assist_reps", "duration_sec", "cardio_dist_time")

    fun inferMetricType(name: String, pattern: String, isDuration: Boolean, isBodyweight: Boolean): String {
        // HIIT bodyweight drills (jumping jacks / burpees / high knees / mountain climbers / squat jumps) are sets of work + rest,
        // never "cardio minutes + km". Old plans without metricType stay consistent with the HIIT editor card.
        if (Regex("开合跳|波比|高抬腿|登山跑|深蹲跳").containsMatchIn(name)) {
            return if (isDuration) "duration_sec" else "bodyweight_reps"
        }
        val cardioHit = Regex("跑步机|跑步|快走|慢跑|爬坡|单车|椭圆|划船机|爬楼机|登山踏步机|踏步机|滑雪机|爬楼梯|楼梯台阶").containsMatchIn(name)
        if (isDuration) {
            if (pattern == "cardio" || cardioHit) return "cardio_dist_time"
            return "duration_sec"
        }
        if (pattern == "cardio" || cardioHit) return "cardio_dist_time"
        if (name.contains("辅助") && (name.contains("引体") || name.contains("臂屈伸") || name.contains("双杠"))) return "assist_reps"
        if (isBodyweight || ((name.contains("徒手") || name.contains("自重") || name.contains("俯卧撑") || name.contains("引体向上")) && !name.contains("负重"))) return "bodyweight_reps"
        return "weight_reps"
    }

    fun metricTypeOf(pe: PlanExercise): String = if (pe.metricType in METRIC_TYPES) pe.metricType else inferMetricType(pe.name, pe.pattern, pe.isDuration, pe.isBodyweight)
    fun metricTypeOf(de: DraftExercise): String = if (de.metricType in METRIC_TYPES) de.metricType else inferMetricType(de.name, de.pattern, de.isDuration, de.isBodyweight)
    fun metricTypeOf(r: ExerciseRecord): String = if (r.metricType in METRIC_TYPES) r.metricType else inferMetricType(r.name, r.pattern, r.isDuration, false)

    fun isStretchExercise(name: String, pattern: String = ""): Boolean =
        pattern == "stretch" || name.contains("拉伸") || name.contains("伸展") || name.contains("泡沫轴")

    fun formatRecordSet(mt: String, isDuration: Boolean, s: SetRecord): String {
        val base = when (mt) {
            "cardio_dist_time" -> "${formatNum(s.minutes, 1)}分${if (s.distanceKm > 0) "/${formatNum(s.distanceKm, 2)}km" else ""}"
            "duration_sec", "stretch" -> "${s.reps}秒"
            "assist_reps" -> "辅${formatKg(s.kg)}kg×${s.reps}"
            "bodyweight_reps" -> if (s.kg > 0) "+${formatKg(s.kg)}kg×${s.reps}" else "${s.reps}次"
            else -> if (isDuration) "${s.reps}秒" else "${if (s.kg > 0) "${formatKg(s.kg)}kg×" else ""}${s.reps}"
        }
        return if (s.rir != null && !s.warmup && mt != "cardio_dist_time" && !isDuration && mt != "duration_sec" && mt != "stretch") {
            "$base·RIR${if (s.rir >= 5) "5+" else s.rir}"
        } else base
    }

    fun guessPattern(name: String): String {
        val n = name.lowercase()
        return when {
            listOf("拉", "下拉", "划船", "引体", "面拉", "飞鸟后", "反向飞鸟", "弯举", "后束", "pulldown", "row", "pull", "curl", "face pull").any { n.contains(it) } -> "pull"
            listOf("腿", "深蹲", "硬拉", "臀", "髋", "提踵", "弓步", "分腿", "squat", "leg", "hip", "lunge", "deadlift", "calf").any { n.contains(it) } -> "legs"
            listOf("平板", "卷腹", "核心", "死虫", "举腿", "plank", "crunch", "core", "ab ").any { n.contains(it) } -> "core"
            listOf("有氧", "爬坡", "跑步", "椭圆", "单车", "开合跳", "波比", "hiit", "treadmill", "elliptical", "jump").any { n.contains(it) } -> "cardio"
            else -> "push"
        }
    }

    // ==================== CSV Export / Import (Strong & Hevy compatible) ====================

    fun exportStrongCsv(plans: List<WorkoutPlan>): String {
        val header = listOf("Date", "Workout Name", "Duration", "Exercise Name", "Set Order", "Weight", "Reps", "Distance", "Seconds", "Notes", "Workout Notes", "RPE")
        val rows = mutableListOf(header)
        val baseDates = listOf("2027-01-04 17:30:00", "2027-01-05 17:30:00", "2027-01-07 17:30:00", "2027-01-09 17:30:00")
        plans.forEachIndexed { pIdx, p ->
            p.exercises.forEach { ex ->
                for (s in 1..ex.sets) {
                    rows.add(
                        listOf(
                            baseDates[pIdx % baseDates.size],
                            "${p.name}",
                            "50m",
                            ex.name,
                            s.toString(),
                            ex.weightKg.toString(),
                            if (ex.isDuration) "0" else ex.minReps.toString(),
                            "0",
                            if (ex.isDuration) ex.minReps.toString() else "0",
                            ex.notes,
                            p.note,
                            ""
                        )
                    )
                }
            }
        }
        return rows.joinToString("\n") { r -> r.joinToString(",") { v -> "\"${v.replace("\"", "\"\"")}\"" } }
    }

    private fun parseCsvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var cur = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        val clean = text.removePrefix("\uFEFF")
        while (i < clean.length) {
            val c = clean[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < clean.length && clean[i + 1] == '"') { sb.append('"'); i++ }
                        else inQuotes = false
                    } else sb.append(c)
                }
                c == '"' -> inQuotes = true
                c == ',' -> { cur.add(sb.toString()); sb.setLength(0) }
                c == '\n' || c == '\r' -> {
                    if (c == '\r' && i + 1 < clean.length && clean[i + 1] == '\n') i++
                    cur.add(sb.toString()); sb.setLength(0)
                    if (cur.any { it.isNotBlank() }) rows.add(cur)
                    cur = mutableListOf()
                }
                else -> sb.append(c)
            }
            i++
        }
        if (sb.isNotEmpty() || cur.isNotEmpty()) {
            cur.add(sb.toString())
            if (cur.any { it.isNotBlank() }) rows.add(cur)
        }
        return rows
    }

    /** Supports Strong CSV and Hevy CSV exports; converts them into custom training templates. */
    fun parseCsvToPlans(csvText: String): List<WorkoutPlan> {
        val rows = parseCsvRows(csvText)
        if (rows.size < 2) throw IllegalArgumentException("CSV 内容为空或缺少数据行")
        val header = rows.first().map { it.trim().lowercase() }

        data class RawRow(val workout: String, val exercise: String, val weight: Double, val reps: Int, val seconds: Int, val note: String, val wnote: String, val setOrder: Int)

        val raw = mutableListOf<RawRow>()
        if ("workout name" in header || "exercise name" in header) {
            val wi = header.indexOf("workout name")
            val ei = header.indexOf("exercise name")
            val wgi = header.indexOf("weight")
            val ri = header.indexOf("reps")
            val si = header.indexOf("seconds")
            val noi = header.indexOf("notes")
            val wnoi = header.indexOf("workout notes")
            val soi = header.indexOf("set order")
            for (r in rows.drop(1)) {
                fun cell(i: Int) = if (i in r.indices) r[i].trim() else ""
                val workout = cell(wi).ifBlank { "导入课表" }
                val ex = cell(ei)
                if (ex.isBlank()) continue
                raw.add(
                    RawRow(
                        workout, ex,
                        cell(wgi).toDoubleOrNull() ?: 0.0,
                        cell(ri).toDoubleOrNull()?.toInt() ?: 0,
                        cell(si).toDoubleOrNull()?.toInt() ?: 0,
                        cell(noi), cell(wnoi),
                        cell(soi).toIntOrNull() ?: (raw.size + 1)
                    )
                )
            }
        } else if ("title" in header || "exercise_title" in header) {
            val wi = header.indexOf("title")
            val ei = header.indexOf("exercise_title")
            val wgi = header.indexOf("weight_kg")
            val ri = header.indexOf("reps")
            val desi = header.indexOf("exercise_notes")
            val wnoi = header.indexOf("notes")
            val soi = header.indexOf("set_index")
            for (r in rows.drop(1)) {
                fun cell(i: Int) = if (i in r.indices) r[i].trim() else ""
                val ex = cell(ei)
                if (ex.isBlank()) continue
                raw.add(
                    RawRow(
                        cell(wi).ifBlank { "导入课表" }, ex,
                        (cell(wgi).toDoubleOrNull() ?: 0.0).let { if (it.isFinite()) it else 0.0 },
                        cell(ri).toIntOrNull() ?: 0,
                        0, cell(desi), cell(wnoi),
                        cell(soi).toIntOrNull() ?: (raw.size + 1)
                    )
                )
            }
        } else {
            throw IllegalArgumentException("不支持的 CSV 表头，请使用 Strong 或 Hevy 导出的 CSV")
        }

        return raw.groupBy { it.workout }.entries.mapIndexed { pIdx, (wName, list) ->
            val wnote = list.firstNotNullOfOrNull { it.wnote.takeIf { t -> t.isNotBlank() } } ?: ""
            val exs = list.groupBy { it.exercise }.entries.mapIndexed { eIdx, (exName, setsList) ->
                val sortedSets = setsList.sortedBy { it.setOrder }
                val reps = sortedSets.firstOrNull { it.reps > 0 }?.reps ?: sortedSets.firstOrNull()?.reps ?: 12
                val sec = sortedSets.firstOrNull { it.seconds > 0 }?.seconds ?: 0
                val isDur = sec > 0 && reps == 0
                val weight = sortedSets.lastOrNull { it.weight > 0 }?.weight ?: sortedSets.firstOrNull()?.weight ?: 0.0
                PlanExercise(
                    id = "csv_${System.currentTimeMillis()}_${pIdx}_$eIdx",
                    name = exName,
                    sets = sortedSets.size.coerceAtLeast(1),
                    minReps = if (isDur) sec else reps,
                    maxReps = if (isDur) sec else reps,
                    weightKg = weight,
                    stepKg = 2.5,
                    restSec = 90,
                    isDuration = isDur,
                    isBodyweight = weight == 0.0,
                    pattern = guessPattern(exName),
                    notes = sortedSets.firstNotNullOfOrNull { it.note.takeIf { t -> t.isNotBlank() } } ?: ""
                )
            }
            WorkoutPlan(
                id = "csvplan_${System.currentTimeMillis()}_$pIdx",
                name = wName,
                phase = "CUSTOM",
                code = ('A' + (pIdx % 26)).toString(),
                note = wnote,
                exercises = exs,
                isCustom = true
            )
        }
    }

    fun plansToExportJson(plans: List<WorkoutPlan>): String {
        val json = Json { prettyPrint = true; encodeDefaults = true }
        return json.encodeToString(kotlinx.serialization.builtins.ListSerializer(WorkoutPlan.serializer()), plans)
    }

    /** T6100 JSON paste import -> maps keys (both camelCase and HTML Chinese prototype keys) to BodyScan */
    fun parseBodyScanJson(text: String): Map<String, Double?> {
        val clean = text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val obj = Json.parseToJsonElement(clean) as? JsonObject ?: throw IllegalArgumentException("不是有效的 JSON 对象")
        val out = mutableMapOf<String, Double?>()
        val keyMap = mapOf(
            "weightKg" to "weightKg", "weight" to "weightKg",
            "waistCm" to "waistCm", "waist" to "waistCm",
            "bmi" to "bmi",
            "bodyFatPct" to "bodyFatPct", "bf" to "bodyFatPct",
            "bodyFatKg" to "bodyFatKg",
            "skeletalMuscleKg" to "skeletalMuscleKg", "muscle" to "skeletalMuscleKg",
            "muscleMassKg" to "muscleMassKg",
            "fatFreeMassKg" to "fatFreeMassKg",
            "visceralFat" to "visceralFat", "visceral" to "visceralFat",
            "bodyWaterKg" to "bodyWaterKg", "water" to "bodyWaterKg",
            "inorganicSaltKg" to "inorganicSaltKg", "salt" to "inorganicSaltKg",
            "proteinKg" to "proteinKg",
            "bmrKcal" to "bmrKcal", "bmr" to "bmrKcal",
            "whr" to "whr",
            "healthScore" to "healthScore",
            "physicalAge" to "physicalAge"
        )
        for ((k, v) in obj) {
            val target = keyMap[k] ?: keyMap[k.lowercase()] ?: continue
            val d = (v as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.takeIf { it.isFinite() }
            if (d != null) out[target] = d
        }
        return out
    }

    data class PlatePlan(
        val barKg: Double,
        val targetKg: Double,
        val perSideTargetKg: Double,
        val platesPerSide: List<Double>,
        val loadedPerSideKg: Double,
        val remainPerSideKg: Double
    )

    /** Single source of truth for BOTH plate visual bars and loading text. Integer-cent arithmetic, bounded output (max ~40 plates total). */
    fun computePlatePlan(targetKg: Double, barKg: Double = 20.0): PlatePlan? {
        if (!targetKg.isFinite() || !barKg.isFinite()) return null
        if (targetKg < barKg || targetKg > 1000.0 || barKg < 0.0 || barKg > 100.0) return null
        val perSide = (targetKg - barKg) / 2.0
        var remainCents = Math.round(perSide * 100.0).toInt().coerceAtLeast(0)
        val denomsCents = listOf(2500, 2000, 1500, 1000, 500, 250, 125)
        val plates = ArrayList<Double>()
        for (dc in denomsCents) {
            val n = (remainCents / dc).coerceIn(0, 40)
            if (n > 0) {
                val d = dc / 100.0
                repeat(n) { plates.add(d) }
                remainCents -= n * dc
            }
        }
        val loaded = plates.sum()
        return PlatePlan(
            barKg = barKg, targetKg = targetKg,
            perSideTargetKg = perSide, platesPerSide = plates,
            loadedPerSideKg = kotlin.math.round(loaded * 100.0) / 100.0,
            remainPerSideKg = remainCents / 100.0
        )
    }

    fun computePlateLoading(targetKg: Double, barKg: Double = 20.0): String {
        val plan = computePlatePlan(targetKg, barKg)
            ?: return "请输入 ${formatKg(barKg)}~1000kg 之间的有效目标重量"
        if (plan.platesPerSide.isEmpty() && plan.remainPerSideKg <= 0.0) {
            return "目标重量 = ${formatKg(barKg)}kg 空杆，每侧无需挂片"
        }
        val grouped = LinkedHashMap<Double, Int>()
        for (p in plan.platesPerSide) grouped[p] = (grouped[p] ?: 0) + 1
        val parts = grouped.entries.map { "${formatKg(it.key)}kg × ${it.value}" }
        val partsTxt = if (parts.isEmpty()) "（空杆不挂片）" else parts.joinToString(" + ")
        val baseTxt = "每侧挂：$partsTxt（每侧 ${formatKg(plan.loadedPerSideKg)}kg · 杆+片实重 ${formatKg(plan.barKg + plan.loadedPerSideKg * 2)}kg）"
        val remTxt = if (plan.remainPerSideKg > 0.001) {
            val lowerTotal = plan.barKg + plan.loadedPerSideKg * 2
            "；差每侧 ${formatKg(plan.remainPerSideKg)}kg 最小片凑不出，最接近可整片装配的是 ${formatKg(lowerTotal)}kg"
        } else ""
        return baseTxt + remTxt
    }
}
