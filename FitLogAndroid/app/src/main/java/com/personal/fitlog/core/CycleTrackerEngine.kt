package com.personal.fitlog.core

import com.personal.fitlog.model.CycleTrackerData
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * V2.15.0 (G4): official Tier-1 plugin cycle_tracker pure-JVM logic.
 * Host-controlled sensitive data: stored locally in AppState.cycleTracker, never exposed to third-party plugin packages.
 * AI context is opt-in (sharePhaseWithAi) and aggregate-only (cycle day + phase + cycle length), never raw dates/history/notes.
 * Estimates only — not for diagnosis, contraception or medical decisions.
 */
data class CycleSummary(
    val cycleDay: Int,
    val phase: String,
    val cycleLengthDays: Int,
    val periodLengthDays: Int,
    val nextPeriodDate: String,
    val isEstimate: Boolean = true,
    val note: String = "周期阶段为按最近一次经期开始日与平均周期长度估算，仅供参考；异常出血、停经或持续疼痛请就医。"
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

    fun summarize(data: CycleTrackerData, today: LocalDate = LocalDate.now()): CycleSummary? {
        val start = parseDate(data.lastPeriodStart) ?: return null
        if (start.isAfter(today)) return null
        val cycleLen = data.cycleLengthDays.coerceIn(21, 45)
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
        return CycleSummary(cycleDay = day, phase = phase, cycleLengthDays = cycleLen, periodLengthDays = periodLen, nextPeriodDate = next)
    }

    /** Aggregate summary line for UI / optional AI context; contains no raw dates besides next period estimate. */
    fun uiSummary(data: CycleTrackerData, today: LocalDate = LocalDate.now()): String {
        val s = summarize(data, today) ?: return "尚未记录经期开始日；填写后显示周期第几天与阶段估算"
        return "周期第 ${s.cycleDay} 天 · ${s.phase} · 预计下次经期 ${s.nextPeriodDate}（按 ${s.cycleLengthDays} 天周期估算）"
    }
}
