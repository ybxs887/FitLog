package com.personal.fitlog.core

import com.personal.fitlog.model.CycleTrackerData
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * V2.15.0 (G4): official Tier-1 plugin cycle_tracker pure-JVM logic.
 * Host-controlled sensitive data: stored locally in AppState.cycleTracker, never exposed to third-party plugin packages.
 * AI context is opt-in (sharePhaseWithAi) and aggregate-only (cycle day + phase + cycle length), never raw dates/history/notes.
 * Estimates only — not for diagnosis, contraception or medical decisions.
 *
 * V2.20.x accuracy upgrade: when the user has recorded 2+ period start dates, the average cycle length and
 * variability are derived from their own history instead of only the manually selected length; irregular cycles
 * are flagged explicitly and ovulation/fertile window is always labelled as an estimate (never a "safe period").
 */
data class CycleSummary(
    val cycleDay: Int,
    val phase: String,
    val cycleLengthDays: Int,
    val periodLengthDays: Int,
    val nextPeriodDate: String,
    val isEstimate: Boolean = true,
    val note: String = "周期阶段为按最近一次经期开始日与平均周期长度估算，仅供参考；异常出血、停经或持续疼痛请就医。",
    val predictedFromHistory: Boolean = false,
    val cyclesUsed: Int = 0,
    val cycleVariabilityDays: Int = 0,
    val isIrregular: Boolean = false
)

object CycleTrackerEngine {
    fun parseDate(raw: String): LocalDate? = runCatching { LocalDate.parse(raw.trim()) }.getOrNull()

    fun sanitize(input: CycleTrackerData): CycleTrackerData {
        val cycleLen = input.cycleLengthDays.coerceIn(21, 45)
        val periodLen = input.periodLengthDays.coerceIn(2, 10)
        val validHistory = (input.history + input.lastPeriodStart)
            .mapNotNull { parseDate(it)?.toString() }
            .distinct()
            .sortedDescending()
            .take(24)
        val last = parseDate(input.lastPeriodStart)?.toString() ?: validHistory.firstOrNull().orEmpty()
        return input.copy(
            lastPeriodStart = last,
            cycleLengthDays = cycleLen,
            periodLengthDays = periodLen,
            history = validHistory
        )
    }

    /** Sorted intervals (days) between consecutive recorded period start dates, ignoring implausible gaps. */
    fun cycleIntervals(data: CycleTrackerData): List<Int> {
        val starts = (data.history + data.lastPeriodStart)
            .mapNotNull { parseDate(it) }
            .distinct()
            .sorted()
        if (starts.size < 2) return emptyList()
        return starts.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toInt() }
            .filter { it in 15..60 }
    }

    fun summarize(data: CycleTrackerData, today: LocalDate = LocalDate.now()): CycleSummary? {
        val start = parseDate(data.lastPeriodStart) ?: return null
        if (start.isAfter(today)) return null
        val intervals = cycleIntervals(data)
        val manualLen = data.cycleLengthDays.coerceIn(21, 45)
        val predictedFromHistory = intervals.isNotEmpty()
        val cycleLen = if (predictedFromHistory) intervals.average().roundToInt().coerceIn(21, 45) else manualLen
        val variability = if (intervals.size >= 2) (intervals.max() - intervals.min()) else 0
        // A range of >= 9 days between cycles (or any interval outside 21..45) is commonly treated as irregular;
        // in that case we still show the average estimate but flag lower reliability and advise medical advice if persistent.
        val irregular = intervals.size >= 2 && (variability >= 9 || intervals.any { it !in 21..45 })
        val periodLen = data.periodLengthDays.coerceIn(2, 10)
        val diff = ChronoUnit.DAYS.between(start, today).toInt()
        val cyclesPassed = diff / cycleLen
        val cycleStart = start.plusDays((cyclesPassed * cycleLen).toLong())
        val day = diff % cycleLen + 1
        val next = cycleStart.plusDays(cycleLen.toLong()).toString()
        val ovDay = (cycleLen - 14).coerceIn(8, cycleLen - 6)
        val phase = when {
            day <= periodLen -> "月经期"
            day in (ovDay - 1)..(ovDay + 1) -> "排卵期（估算）"
            day < ovDay - 1 -> "卵泡期"
            else -> "黄体期"
        }
        val note = when {
            irregular -> "你最近 ${intervals.size} 个周期的长度在 ${intervals.min()}~${intervals.max()} 天之间（波动约 $variability 天），属于偏不规律：这里仅按平均 $cycleLen 天粗略估计，可靠性较低，不建议用于避孕或重要安排；若持续不规律、经期过长或明显不适，建议咨询妇科医生。"
            predictedFromHistory && intervals.size >= 2 -> "按你最近 ${intervals.size} 个周期的平均长度 $cycleLen 天估算（波动约 $variability 天）；排卵期与易孕期均为估算，不用于避孕或诊断。"
            predictedFromHistory -> "按你记录的 1 个周期间隔（$cycleLen 天）估算；连续记录 2~3 个周期后会自动改用你的平均周期与波动范围。排卵期与易孕期均为估算，不用于避孕或诊断。"
            else -> "还没有更多历史周期可参考：当前按你设置的 $cycleLen 天周期估算；连续记录 2~3 个周期的开始日后会自动改用你的平均周期。排卵期与易孕期均为估算，不用于避孕或诊断。"
        }
        return CycleSummary(
            cycleDay = day, phase = phase, cycleLengthDays = cycleLen, periodLengthDays = periodLen,
            nextPeriodDate = next, note = note, predictedFromHistory = predictedFromHistory,
            cyclesUsed = intervals.size, cycleVariabilityDays = variability, isIrregular = irregular
        )
    }

    /** Aggregate summary line for UI / optional AI context; contains no raw dates besides next period estimate. */
    fun uiSummary(data: CycleTrackerData, today: LocalDate = LocalDate.now()): String {
        val s = summarize(data, today) ?: return "尚未记录经期开始日；填写后显示周期第几天与阶段估算"
        val basis = when {
            s.isIrregular -> "按历史平均 ${s.cycleLengthDays} 天估算，周期波动约 ${s.cycleVariabilityDays} 天，偏不规律仅供参考"
            s.predictedFromHistory -> "按近 ${s.cyclesUsed} 个周期平均 ${s.cycleLengthDays} 天估算"
            else -> "按设置 ${s.cycleLengthDays} 天估算"
        }
        return "周期第 ${s.cycleDay} 天 · ${s.phase} · 预计下次经期 ${s.nextPeriodDate}（$basis）"
    }
}
