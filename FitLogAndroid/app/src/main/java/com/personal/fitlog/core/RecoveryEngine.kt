package com.personal.fitlog.core

import com.personal.fitlog.model.LibraryExercise
import com.personal.fitlog.model.WorkoutSession
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.ceil

/**
 * V2.27.0: local-only "部位恢复" estimator (learned from 训记 8.00.011 统计页「部位恢复」).
 *
 * This is a training-planning heuristic, NOT a medical or physiological measurement:
 *  - big muscle groups: default recovery window 48~72h
 *  - small muscle groups: 24~48h
 *  - baseline sessions imported by fromSeed are ignored (they are demo content, not real training)
 *  - status flips to "ready" once the lower bound of the window has elapsed; the window is shown as a range
 */
data class RecoveryGroup(
    val id: String,
    val label: String,
    val windowMinH: Int,
    val windowMaxH: Int,
    val lastTrainedAt: LocalDateTime? = null,
    val lastTrainedDate: String? = null,
    val hoursSince: Double? = null,
    val remainingH: Int = 0,
    val status: String = "unknown" // unknown | recovering | ready
) {
    val isRecovering: Boolean get() = status == "recovering"
    val isReady: Boolean get() = status == "ready"
}

object RecoveryEngine {
    data class Spec(val id: String, val label: String, val minH: Int, val maxH: Int, val keywords: List<String>)

    val SPECS: List<Spec> = listOf(
        Spec("chest", "胸部", 48, 72, listOf("胸大肌", "上胸", "胸小肌", "胸")),
        Spec("back", "背部", 48, 72, listOf("背阔肌", "菱形肌", "斜方肌", "下背", "竖脊肌", "大圆肌", "小圆肌", "背")),
        Spec("quads", "腿前侧", 48, 72, listOf("股四头肌", "大腿前", "股直肌", "股外侧肌", "股内侧肌", "深蹲", "箭步", "腿举", "腿屈伸")),
        Spec("hams", "腿后侧", 48, 72, listOf("腘绳肌", "股二头肌", "半腱肌", "半膜肌", "腿弯举", "硬拉")),
        Spec("glutes", "臀部", 48, 72, listOf("臀大肌", "臀中肌", "臀小肌", "臀")),
        Spec("shoulders", "肩部", 24, 48, listOf("三角肌", "肩后束", "肩袖", "冈上肌", "肩推", "推举", "侧平举", "肩")),
        Spec("biceps", "肱二头", 24, 48, listOf("二头肌", "肱二头肌", "肱肌", "弯举")),
        Spec("triceps", "肱三头", 24, 48, listOf("三头肌", "肱三头肌", "臂屈伸", "下压")),
        Spec("calves", "小腿", 24, 48, listOf("小腿", "腓肠肌", "比目鱼肌", "提踵")),
        Spec("core", "核心", 24, 48, listOf("腹直肌", "腹斜肌", "下腹部", "核心", "腹部", "卷腹", "平板支撑"))
    )

    private fun matches(spec: Spec, text: String): Boolean = spec.keywords.any { text.contains(it, ignoreCase = true) }

    /** Map an exercise record to the recovery groups it trained. Prefers library muscles; falls back to the exercise name. */
    fun groupsForExercise(name: String, libMuscles: List<String>): Set<String> {
        val res = mutableSetOf<String>()
        if (libMuscles.isNotEmpty()) {
            for (m in libMuscles) {
                for (s in SPECS) if (matches(s, m)) res.add(s.id)
            }
        }
        if (res.isEmpty()) {
            for (s in SPECS) if (matches(s, name)) res.add(s.id)
        }
        // Explicitly exclude pure cardio markers from strength recovery tracking.
        return res
    }

    private fun sessionTime(s: WorkoutSession): LocalDateTime? {
        if (s.endEpochMs > 0L) {
            return runCatching { LocalDateTime.ofInstant(Instant.ofEpochMilli(s.endEpochMs), ZoneId.systemDefault()) }.getOrNull()
        }
        val d = runCatching { LocalDate.parse(s.date) }.getOrNull() ?: return null
        return d.atTime(20, 0)
    }

    fun evaluate(
        sessions: List<WorkoutSession>,
        libById: Map<String, LibraryExercise> = emptyMap(),
        now: LocalDateTime = LocalDateTime.now(),
        includeSeed: Boolean = false
    ): List<RecoveryGroup> {
        // latest training time per group id
        val latest = mutableMapOf<String, LocalDateTime>()
        for (s in sessions) {
            if (s.fromSeed && !includeSeed) continue
            val t = sessionTime(s) ?: continue
            if (t.isAfter(now)) continue
            for (rec in s.records) {
                val lib = libById[rec.libId]
                val groups = groupsForExercise(rec.name, lib?.muscles.orEmpty())
                for (g in groups) {
                    val cur = latest[g]
                    if (cur == null || t.isAfter(cur)) latest[g] = t
                }
            }
        }
        return SPECS.map { spec ->
            val last = latest[spec.id]
            if (last == null) {
                RecoveryGroup(spec.id, spec.label, spec.minH, spec.maxH)
            } else {
                val hours = (Duration.between(last, now).toMinutes() / 60.0).coerceAtLeast(0.0)
                val recovering = hours < spec.minH
                val remaining = if (recovering) ceil(spec.minH - hours).toInt().coerceAtLeast(1) else 0
                RecoveryGroup(
                    id = spec.id, label = spec.label, windowMinH = spec.minH, windowMaxH = spec.maxH,
                    lastTrainedAt = last, lastTrainedDate = last.toLocalDate().toString(),
                    hoursSince = hours, remainingH = remaining,
                    status = if (recovering) "recovering" else "ready"
                )
            }
        }
    }

    /** Short one-line status for a tile, e.g. "恢复中 · 还需约 18 小时" / "已恢复 · 可训练" / "近期未练". */
    fun statusShort(g: RecoveryGroup): String = when (g.status) {
        "recovering" -> "恢复中 · 还需约 ${g.remainingH} 小时"
        "ready" -> "已恢复 · 可训练"
        else -> "近期未练"
    }

    /** Estimated time when the lower bound of the recovery window is reached. */
    fun readyAt(g: RecoveryGroup): LocalDateTime? = g.lastTrainedAt?.plusHours(g.windowMinH.toLong())
}
