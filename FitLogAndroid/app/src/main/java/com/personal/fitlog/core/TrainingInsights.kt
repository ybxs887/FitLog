package com.personal.fitlog.core

import com.personal.fitlog.model.*
import java.time.LocalDate
import kotlin.math.round

/**
 * Pure-JVM training analytics & conversion helpers inspired by competitor strengths
 * (openGym Lifts RIR overlay & past-workout-to-routine, 训记 chart tab, Keep Coach evidence summary).
 * Zero Android dependencies so every rule is unit-testable on the JVM.
 */
object TrainingInsights {

    data class LiftPoint(
        val date: String,        // YYYY-MM-DD
        val dateLabel: String,   // MM-dd
        val epochMs: Long,
        val topKg: Double,       // heaviest working weight in that session (0 for pure bodyweight)
        val topReps: Int,        // reps at the heaviest working set
        val maxReps: Int,        // max working reps in that session
        val bestE1rm: Double,    // best estimated 1RM (kg) across working sets
        val volumeKg: Double,    // working tonnage of this exercise
        val avgRir: Double?,     // mean RIR of working sets that recorded RIR (null if none recorded)
        val workingSets: Int
    )

    /** Returns chronological (oldest -> newest) working-set data points for an exercise within [range]. */
    fun exerciseProgressSeries(
        history: List<WorkoutSession>,
        libId: String,
        name: String,
        range: String = "ALL",
        today: LocalDate = LocalDate.now()
    ): List<LiftPoint> {
        val cutoff: LocalDate? = when (range) {
            "1M" -> today.minusDays(30)
            "3M" -> today.minusDays(90)
            "1Y" -> today.minusDays(365)
            else -> null
        }
        val out = mutableListOf<LiftPoint>()
        val sortedSessions = history.sortedWith(compareBy({ it.endEpochMs }, { it.date }))
        for (s in sortedSessions) {
            val d = runCatching { LocalDate.parse(s.date) }.getOrNull() ?: continue
            if (cutoff != null && d.isBefore(cutoff)) continue
            val r = s.records.firstOrNull {
                (libId.isNotBlank() && it.libId == libId) || (name.isNotBlank() && it.name == name)
            } ?: continue
            val working = r.sets.filter { !it.warmup }
            if (working.isEmpty()) continue
            val topKg = working.maxOf { it.kg }
            val topSet = working.filter { it.kg == topKg }.maxByOrNull { it.reps } ?: working.last()
            val bestRm = working.filter { it.kg > 0.0 && it.reps > 0 }
                .maxOfOrNull { Engine.estimate1RM(it.kg, it.reps) } ?: 0.0
            val rirs = working.mapNotNull { it.rir }
            out.add(
                LiftPoint(
                    date = s.date,
                    dateLabel = s.date.takeLast(5),
                    epochMs = s.endEpochMs,
                    topKg = topKg,
                    topReps = topSet.reps,
                    maxReps = working.maxOf { it.reps },
                    bestE1rm = bestRm,
                    volumeKg = working.sumOf { it.kg * it.reps },
                    avgRir = if (rirs.isEmpty()) null else round(rirs.average() * 10.0) / 10.0,
                    workingSets = working.size
                )
            )
        }
        return out
    }

    /**
     * openGym Lifts insight (verified against screenshot caption & progression.ts DUP_RIR formula):
     * Its line plots WEIGHT only. Doing MORE reps at the SAME weight (lower RIR as a result of pushing deeper)
     * raises total reps-to-failure capacity (reps + rir) while the weight line stays flat.
     * Note: at equal weight AND equal reps, lower RIR is fatigue, NOT progress — so we compare (reps + rir).
     */
    fun sameWeightRirInsight(history: List<WorkoutSession>, libId: String, name: String): String? {
        data class DayEffort(val epoch: Long, val date: String, val reps: Int, val rir: Int, val cap: Int)
        val byKg = sortedMapOf<Double, MutableList<DayEffort>>()
        val sorted = history.sortedWith(compareBy({ it.endEpochMs }, { it.date }))
        for (s in sorted) {
            val r = s.records.firstOrNull {
                (libId.isNotBlank() && it.libId == libId) || (name.isNotBlank() && it.name == name)
            } ?: continue
            val withRir = r.sets.filter { !it.warmup && it.kg > 0.0 && it.rir != null && it.reps > 0 }
            for ((kg, group) in withRir.groupBy { it.kg }) {
                val top = group.maxByOrNull { it.reps } ?: continue
                val rir = top.rir ?: continue
                val list = byKg.getOrPut(kg) { mutableListOf() }
                list.removeAll { it.date == s.date }
                list.add(DayEffort(s.endEpochMs, s.date, top.reps, rir, top.reps + rir))
            }
        }
        var bestMsg: String? = null
        var bestGain = 0
        var bestKg = 0.0
        for ((kg, entriesRaw) in byKg) {
            val entries = entriesRaw.sortedBy { it.epoch }
            if (entries.size < 2) continue
            val f = entries.first()
            val l = entries.last()
            val gain = l.cap - f.cap
            if (gain >= 1 && (gain > bestGain || (gain == bestGain && kg > bestKg))) {
                bestGain = gain
                bestKg = kg
                bestMsg = "同重量进阶：${Engine.formatKg(kg)}kg 从「${f.reps}次·RIR${f.rir}」到「${l.reps}次·RIR${l.rir}」（${f.date.takeLast(5)} → ${l.date.takeLast(5)}），估算力竭总次数从 ${f.cap} 提升到 ${l.cap}。重量没变却推得更多了，这正是纯重量折线看不出的进步。"
            }
        }
        return bestMsg
    }

    /**
     * openGym "Routine from a past workout": converts an archived session into a reusable custom template.
     * Uses working sets only for dose; excludes stretch-only movements so strength templates stay focused.
     */
    fun sessionToPlanTemplate(session: WorkoutSession, customName: String? = null, nowMs: Long = System.currentTimeMillis()): WorkoutPlan {
        val cleanCustom = customName?.trim()?.take(40).orEmpty()
        val name = if (cleanCustom.isNotBlank()) cleanCustom else "${session.planName.take(24)}·${session.date.takeLast(5)}"
        val pes = mutableListOf<PlanExercise>()
        for ((idx, r) in session.records.withIndex()) {
            val mt = Engine.metricTypeOf(r)
            if (mt == "stretch" || Engine.isStretchExercise(r.name, r.pattern)) continue
            val working = r.sets.filter { !it.warmup }.ifEmpty { r.sets }
            if (working.isEmpty()) continue
            val repsList = working.map { it.reps }.filter { it > 0 }
            val minR = (repsList.minOrNull() ?: 12).coerceAtLeast(1)
            val maxR = (repsList.maxOrNull() ?: minR).coerceAtLeast(minR)
            val kg = working.groupingBy { it.kg }.eachCount().maxByOrNull { it.value }?.key ?: 0.0
            val step = if (kg in 1.0..17.5) 1.0 else 2.5
            val avgMin = working.map { it.minutes }.filter { it > 0 }.let { if (it.isEmpty()) 0.0 else it.average() }
            val avgKm = working.map { it.distanceKm }.filter { it > 0 }.let { if (it.isEmpty()) 0.0 else it.average() }
            pes.add(
                PlanExercise(
                    id = "pe_hist_${nowMs}_$idx",
                    name = r.name,
                    libId = r.libId,
                    sets = working.size.coerceIn(1, 12),
                    minReps = minR,
                    maxReps = maxR,
                    weightKg = kg.coerceAtLeast(0.0),
                    stepKg = step,
                    restSec = 90,
                    isDuration = r.isDuration && mt != "cardio_dist_time",
                    isBodyweight = mt == "bodyweight_reps",
                    pattern = r.pattern,
                    metricType = mt,
                    targetMinutes = if (mt == "cardio_dist_time") (if (avgMin > 0) avgMin.roundToIntSafe() else 20) else 0,
                    targetDistanceKm = if (mt == "cardio_dist_time" && avgKm > 0) round(avgKm * 10.0) / 10.0 else 0.0
                )
            )
        }
        return WorkoutPlan(
            id = "plan_from_hist_$nowMs",
            name = name.ifBlank { "历史训练日模板" },
            phase = "CUSTOM",
            code = "自定义",
            note = "由 ${session.date} 训练记录「${session.planName}」一键生成（按当日完成组数与重量）",
            exercises = pes,
            isCustom = true,
            source = "manual",
            batchTitle = "历史训练",
            createdAtMs = nowMs
        )
    }

    private fun Double.roundToIntSafe(): Int = kotlin.math.round(this).toInt()

    data class CoachEvidence(
        val hasData: Boolean,
        val sessions28d: Int,
        val workingSets28d: Int,
        val protein7dAvgG: Int?,       // null when no meals logged in past 7 days
        val proteinTargetRange: String,
        val weightLatestKg: Double?,
        val weightDeltaKg: Double?,    // vs ~28d ago (or earliest available scan >= 7 days older)
        val weightCompareLabel: String,
        val liftName: String?,          // representative strength lift with >=2 sessions
        val liftE1rmNow: Double?,
        val liftE1rmDeltaPct: Double?,
        val pushSets14d: Int,
        val pullSets14d: Int,
        val legsSets14d: Int,
        val coreSets14d: Int,
        val insightLine: String
    )

    /** Local, honest, non-network evidence board for AI Coach (openGym Coach / Keep 卡卡 inspired). */
    fun buildCoachEvidence(state: AppState, today: LocalDate = LocalDate.now()): CoachEvidence {
        val cutoff28 = today.minusDays(27)
        // V2.19.x: include baseline-imported (fromSeed) history so coach evidence matches the visible history list.
        val realHistory = state.history
        val h28 = realHistory.filter { s ->
            val d = runCatching { LocalDate.parse(s.date) }.getOrNull()
            d != null && !d.isBefore(cutoff28) && !d.isAfter(today)
        }
        val workingSets28 = h28.sumOf { s -> s.records.filter { !Engine.isStretchExercise(it.name, it.pattern) }.sumOf { r -> r.sets.count { !it.warmup } } }

        val cutoff7 = today.minusDays(6)
        val proteinDays = state.nutritionDays.values.filter { dn ->
            val d = runCatching { LocalDate.parse(dn.date) }.getOrNull()
            dn.meals.isNotEmpty() && d != null && !d.isBefore(cutoff7) && !d.isAfter(today)
        }.map { dn -> dn.meals.sumOf { it.proteinG } }
        val proteinAvg = if (proteinDays.isEmpty()) null else proteinDays.average().toInt()
        val proteinRange = "${state.settings.restDayProteinG}~${state.settings.trainDayProteinG}g"

        val scans = state.bodyScans.filter { it.weightKg != null && it.weightKg > 0 }
            .sortedBy { runCatching { LocalDate.parse(it.date) }.getOrNull() ?: LocalDate.MIN }
        val latestScan = scans.lastOrNull()
        val weightNow = latestScan?.weightKg
        var weightDelta: Double? = null
        var weightLabel = "体重"
        if (latestScan != null) {
            val latestDate = runCatching { LocalDate.parse(latestScan.date) }.getOrNull() ?: today
            val older = scans.dropLast(1).filter {
                val sd = runCatching { LocalDate.parse(it.date) }.getOrNull()
                sd != null && !sd.isAfter(latestDate.minusDays(7))
            }
            val ref = older.lastOrNull { !LocalDate.parse(it.date).isAfter(latestDate.minusDays(20)) } ?: older.lastOrNull()
            if (ref != null) {
                weightDelta = round((latestScan.weightKg!! - ref.weightKg!!) * 10.0) / 10.0
                weightLabel = "较 ${ref.date.takeLast(5)}"
            }
        }

        // Pick a representative compound/weight lift with the most logged sessions (kg > 0)
        val liftStats = mutableMapOf<String, MutableList<Pair<String, Double>>>() // key name/libId -> list of (date, bestE1rm)
        val sorted = realHistory.sortedWith(compareBy({ it.endEpochMs }, { it.date }))
        for (s in sorted) {
            for (r in s.records) {
                val mt = Engine.metricTypeOf(r)
                if (mt != "weight_reps") continue
                val working = r.sets.filter { !it.warmup && it.kg > 0.0 && it.reps in 1..20 }
                if (working.isEmpty()) continue
                val rm = working.maxOf { Engine.estimate1RM(it.kg, it.reps) }
                val list = liftStats.getOrPut(r.libId.ifBlank { "N:${r.name}" }) { mutableListOf() }
                // one point per day
                val idx = list.indexOfFirst { it.first == s.date }
                if (idx >= 0) list[idx] = Pair(s.date, maxOf(list[idx].second, rm)) else list.add(Pair(s.date, rm))
            }
        }
        val topEntry = liftStats.entries.filter { it.value.size >= 2 }
            .maxWithOrNull(compareBy({ it.value.size }, { it.value.last().second }))
        var liftName: String? = null
        var liftE1rmNow: Double? = null
        var liftDeltaPct: Double? = null
        if (topEntry != null) {
            val pts = topEntry.value
            val lastRm = pts.last().second
            val firstRm = pts.first().second
            // find display name from latest matching session record
            val lastDate = pts.last().first
            val rec = realHistory.filter { it.date == lastDate }.flatMap { it.records }
                .firstOrNull { Engine.metricTypeOf(it) == "weight_reps" && (it.libId.ifBlank { "N:${it.name}" } == topEntry.key) }
            liftName = rec?.name?.take(8)
            liftE1rmNow = round(lastRm * 10.0) / 10.0
            if (firstRm > 0) liftDeltaPct = round(((lastRm - firstRm) / firstRm * 100.0) * 10.0) / 10.0
        }

        val bal = Engine.muscleBalance(realHistory, 14, today)
        val push = bal["推(胸/肩/三头)"] ?: 0
        val pull = bal["拉(背/后束/二头)"] ?: 0
        val legs = bal["腿臀"] ?: 0
        val core = bal["核心"] ?: 0

        val insight = when {
            realHistory.isEmpty() -> "本机还没有训练记录。完成 1 次训练后，这里会生成只属于你的训练证据面板（基线导入的历史记录同样计入）。"
            push + pull + legs + core == 0 -> "近 14 天正式组数为 0，注意保持训练节奏；下面是近 28 天累计数据。"
            push > 0 && pull < push * 0.8 -> "近 14 天推（$push 组）明显多于拉（$pull 组），下次优先安排划船/下拉等背部动作平衡体态。"
            pull >= push * 0.8 && legs >= 6 -> "近 14 天推（$push）、拉（$pull）、腿臀（$legs）比例较均衡，继续保持渐进超负荷。"
            else -> "近 14 天完成推 $push / 拉 $pull / 腿 $legs / 核心 $core 个正式组，可优先补足训练较少的部位。"
        }

        return CoachEvidence(
            hasData = realHistory.isNotEmpty(),
            sessions28d = h28.size,
            workingSets28d = workingSets28,
            protein7dAvgG = proteinAvg,
            proteinTargetRange = proteinRange,
            weightLatestKg = weightNow?.let { round(it * 10.0) / 10.0 },
            weightDeltaKg = weightDelta,
            weightCompareLabel = weightLabel,
            liftName = liftName,
            liftE1rmNow = liftE1rmNow,
            liftE1rmDeltaPct = liftDeltaPct,
            pushSets14d = push,
            pullSets14d = pull,
            legsSets14d = legs,
            coreSets14d = core,
            insightLine = insight
        )
    }
}
