package com.personal.fitlog.core

import com.personal.fitlog.model.ExerciseRecord
import com.personal.fitlog.model.SetRecord
import com.personal.fitlog.model.WorkoutSession

/**
 * V2.4.1 训练记录富卡片二期（纯 JVM，可测）：
 * - 基于该用户此前真实历史（排除基线导入 and 当前场次）检测每个动作的重量 / 1RM / 容量 / 次数 / 时长 / 距离 PR；
 * - 把一场训练的动作按发力模式汇总为肌群分布（用于历史列表 mini bar）。
 * 首次出现的动作不算 PR（没有对照基线），避免新用户满屏 PR。
 */
object WorkoutPrDetector {
    data class RecordPr(val labels: List<String>) {
        val badge: String?
            get() = when {
                labels.isEmpty() -> null
                labels.size == 1 -> "PR · ${labels[0]}"
                else -> "PR · ${labels[0]} +${labels.size - 1}"
            }
    }

    data class PatternSlice(val pattern: String, val label: String, val sets: Int)

    private val PATTERN_ORDER = listOf("push", "pull", "legs", "core", "cardio", "mobility")
    private val PATTERN_LABELS = mapOf(
        "push" to "推", "pull" to "拉", "legs" to "腿臀", "core" to "核心",
        "cardio" to "有氧", "mobility" to "拉伸"
    )

    private fun keyOf(r: ExerciseRecord): String =
        if (r.libId.isNotBlank()) "L:${r.libId}" else "N:${r.name.trim().lowercase()}"

    private fun workingSets(r: ExerciseRecord): List<SetRecord> =
        r.sets.filter { !it.warmup }.ifEmpty { r.sets }

    private fun estE1rm(sets: List<SetRecord>): Double {
        val valid = sets.filter { it.kg > 0.0 && it.reps > 0 }
        return valid.maxOfOrNull { Engine.estimate1RM(it.kg, it.reps) } ?: 0.0
    }

    private fun vol(sets: List<SetRecord>): Double = sets.sumOf { it.kg * it.reps }

    private fun durationValue(sets: List<SetRecord>): Double =
        sets.maxOfOrNull { if (it.reps > 0) it.reps.toDouble() else it.minutes } ?: 0.0

    private fun isPrior(candidate: WorkoutSession, session: WorkoutSession): Boolean {
        if (candidate.id == session.id || candidate.fromSeed) return false
        if (candidate.date < session.date) return true
        if (candidate.date > session.date) return false
        // same day: only sessions that ended earlier count as prior
        return candidate.endEpochMs < session.endEpochMs
    }

    fun detectRecordPrs(session: WorkoutSession, history: List<WorkoutSession>): List<RecordPr> {
        val priorRecords: Map<String, List<ExerciseRecord>> = history
            .filter { isPrior(it, session) }
            .flatMap { it.records }
            .groupBy { keyOf(it) }
        return session.records.map { r ->
            val prior = priorRecords[keyOf(r)].orEmpty().filter { workingSets(it).isNotEmpty() }
            if (prior.isEmpty()) return@map RecordPr(emptyList())
            val working = workingSets(r)
            if (working.isEmpty()) return@map RecordPr(emptyList())
            val mt = Engine.metricTypeOf(r)
            val labels = mutableListOf<String>()
            val priorSets = prior.flatMap { workingSets(it) }
            when (mt) {
                "weight_reps" -> {
                    val topKg = working.maxOf { it.kg }
                    val prevKg = priorSets.maxOf { it.kg }
                    if (topKg > prevKg + 1e-6) labels.add("重量")
                    val e1 = estE1rm(working)
                    val prevE1 = estE1rm(priorSets)
                    if (e1 > prevE1 * 1.001 && e1 > 0.0 && prevE1 > 0.0) labels.add("1RM")
                    val v = vol(working)
                    val prevV = vol(priorSets)
                    if (v > prevV + 1e-6 && prevV > 0.0) labels.add("容量")
                }
                "bodyweight_reps" -> {
                    val reps = working.maxOf { it.reps }
                    val prevReps = priorSets.maxOf { it.reps }
                    if (reps > prevReps) labels.add("次数")
                    if (working.any { it.kg > 0.0 }) {
                        val topKg = working.maxOf { it.kg }
                        val prevKg = priorSets.maxOf { it.kg }
                        if (topKg > prevKg + 1e-6) labels.add("重量")
                    }
                }
                "duration_sec", "stretch" -> {
                    val cur = durationValue(working)
                    val prev = durationValue(priorSets)
                    if (cur > prev + 1e-6) labels.add("时长")
                }
                "cardio_dist_time" -> {
                    val dist = working.maxOf { it.distanceKm }
                    val prevDist = priorSets.maxOf { it.distanceKm }
                    if (dist > prevDist + 1e-6 && dist > 0.0) labels.add("距离")
                    val mins = working.maxOf { it.minutes }
                    val prevMins = priorSets.maxOf { it.minutes }
                    if (mins > prevMins + 1e-6) labels.add("时长")
                }
                else -> {
                    // assist_reps etc.: lower assistance is better, skip automatic PR labels
                }
            }
            RecordPr(labels)
        }
    }

    /** Working-set distribution by pattern, in fixed order, zero slices omitted. */
    fun patternBreakdown(records: List<ExerciseRecord>): List<PatternSlice> {
        val counts = linkedMapOf<String, Int>()
        PATTERN_ORDER.forEach { counts[it] = 0 }
        for (r in records) {
            val c = r.sets.count { !it.warmup }
            if (c <= 0) continue
            val key = if (r.pattern in counts) r.pattern else "cardio"
            counts[key] = (counts[key] ?: 0) + c
        }
        return PATTERN_ORDER.mapNotNull { p ->
            val c = counts[p] ?: 0
            if (c <= 0) null else PatternSlice(p, PATTERN_LABELS[p] ?: p, c)
        }
    }
}
