package com.personal.fitlog.core

import com.personal.fitlog.model.DraftExercise
import com.personal.fitlog.model.SetEntry
import com.personal.fitlog.model.WorkoutDraft
import com.personal.fitlog.model.WorkoutPlan
import com.personal.fitlog.model.WorkoutSession
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * V2.4.1 富卡片二期「再练一次（载入为新草稿）」纯 JVM 构造器：
 * 把一次历史训练的实际完成组（重量/次数/有氧分钟距离）预填为今日草稿，所有组 done=false 待用户重新勾选；
 * 若历史场次能匹配到现有训练日模板则沿用其 planId/phase/code，否则作为独立历史草稿载入，不修改任何模板。
 */
object HistoryDraftBuilder {
    fun build(
        session: WorkoutSession,
        plans: List<WorkoutPlan>,
        nowMs: Long = System.currentTimeMillis(),
        today: LocalDate = LocalDate.now()
    ): WorkoutDraft {
        val plan = plans.firstOrNull { session.planId.isNotBlank() && it.id == session.planId }
            ?: plans.firstOrNull { it.name == session.planName }
        val usedIds = mutableSetOf<String>()
        val exercises = session.records.mapIndexedNotNull { idx, r ->
            val working = r.sets.filter { !it.warmup }.ifEmpty { r.sets }
            if (working.isEmpty()) return@mapIndexedNotNull null
            val mt = Engine.metricTypeOf(r)
            val isCardio = mt == "cardio_dist_time"
            val isDuration = r.isDuration && !isCardio
            val repsList = working.map { it.reps }.filter { it > 0 }
            val minR = (repsList.minOrNull() ?: if (isDuration) 30 else 12).coerceAtLeast(1)
            val maxR = (repsList.maxOrNull() ?: minR).coerceAtLeast(minR)
            val kg = working.groupingBy { it.kg }.eachCount().maxByOrNull { it.value }?.key ?: 0.0
            val step = if (kg in 1.0..17.5) 1.0 else 2.5
            val avgMin = working.map { it.minutes }.filter { it > 0 }.let { if (it.isEmpty()) 0.0 else it.average() }
            val avgKm = working.map { it.distanceKm }.filter { it > 0 }.let { if (it.isEmpty()) 0.0 else it.average() }
            val baseId = r.libId.ifBlank { "hist_${session.id}_$idx" }
            var exId = baseId
            var n = 1
            while (!usedIds.add(exId)) { exId = "${baseId}_${n++}" }
            DraftExercise(
                planExId = exId,
                name = r.name,
                libId = r.libId,
                pattern = r.pattern,
                targetSets = working.size.coerceIn(1, 12),
                minReps = if (isCardio) (avgMin.takeIf { it > 0 }?.roundToInt() ?: 20) else minR,
                maxReps = if (isCardio) (avgMin.takeIf { it > 0 }?.roundToInt() ?: 20) else maxR,
                stepKg = step,
                restSec = 90,
                isDuration = r.isDuration,
                isBodyweight = mt == "bodyweight_reps",
                notes = "来自 ${session.date} 训练记录",
                sets = working.take(12).map { s ->
                    SetEntry(
                        kg = if (mt == "bodyweight_reps") 0.0 else s.kg,
                        reps = s.reps,
                        warmup = false,
                        done = false,
                        distanceKm = s.distanceKm,
                        minutes = s.minutes,
                        rir = null
                    )
                },
                perSide = false,
                metricType = mt,
                targetMinutes = if (isCardio) (avgMin.takeIf { it > 0 }?.roundToInt() ?: 20) else 0,
                targetDistanceKm = if (isCardio && avgKm > 0) (avgKm * 10.0).roundToInt() / 10.0 else 0.0
            )
        }
        return WorkoutDraft(
            planId = plan?.id ?: "",
            planName = session.planName.ifBlank { plan?.name ?: "历史训练" },
            phase = plan?.phase ?: session.phase.ifBlank { "CUSTOM" },
            code = plan?.code ?: session.code,
            date = today.toString(),
            startEpochMs = nowMs,
            startedAtMs = null,
            exercises = exercises,
            cardioNote = session.cardioNote,
            notes = ""
        )
    }
}
