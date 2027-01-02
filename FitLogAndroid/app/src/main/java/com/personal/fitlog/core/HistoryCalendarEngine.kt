package com.personal.fitlog.core

import com.personal.fitlog.model.WorkoutSession
import java.time.LocalDate
import java.time.YearMonth

/** One day cell in the month-calendar history view (learned from 训记 月历容量块 + 练练 多段叠放). */
data class HistoryCalendarDay(
    val date: String,
    val dayOfMonth: Int,
    val volumeKg: Int,
    val sessionCount: Int,
    val totalSets: Int,
    val tags: List<String>,
    val sessionIds: List<String>
)

data class HistoryCalendarMonth(
    val year: Int,
    val month: Int,
    val leadingBlanks: Int, // Monday-based offset (0..6) before day 1
    val days: List<HistoryCalendarDay>
)

object HistoryCalendarEngine {
    /** Short plan tag shown inside a calendar cell, e.g. "A 上肢推（胸+肩）" → "上肢推", "P1-腿" → "腿". */
    fun shortPlanTag(planName: String): String {
        val base = planName.substringBefore("（").substringBefore("(").trim()
        val afterSpace = base.split(Regex("\\s+")).lastOrNull()?.trim().orEmpty()
        val cleaned = afterSpace.ifBlank { base }.trimStart('-', '_', '·')
        val afterDash = cleaned.substringAfterLast('-').substringAfterLast('_').trim()
        return (if (afterDash.isNotBlank()) afterDash else cleaned).take(5).ifBlank { "训练" }
    }

    /** Short volume label for compact cells: 9820 → "9.8k", 12500 → "1.3w", 850 → "850". */
    fun shortVolume(volumeKg: Int): String = when {
        volumeKg >= 10_000 -> String.format(java.util.Locale.US, "%.1fw", volumeKg / 10000.0)
        volumeKg >= 1_000 -> String.format(java.util.Locale.US, "%.1fk", volumeKg / 1000.0)
        else -> volumeKg.toString()
    }

    fun month(history: List<WorkoutSession>, yearMonth: YearMonth, excludeSeed: Boolean = false): HistoryCalendarMonth {
        val first = yearMonth.atDay(1)
        val leading = first.dayOfWeek.value - 1 // Monday=0 .. Sunday=6
        val len = yearMonth.lengthOfMonth()
        val byDate = LinkedHashMap<String, MutableList<WorkoutSession>>()
        for (s in history) {
            if (excludeSeed && s.fromSeed) continue
            val d = runCatching { LocalDate.parse(s.date) }.getOrNull() ?: continue
            if (d.year != yearMonth.year || d.monthValue != yearMonth.monthValue) continue
            byDate.getOrPut(s.date) { mutableListOf() }.add(s)
        }
        val days = (1..len).map { day ->
            val date = yearMonth.atDay(day).toString()
            val sessions = byDate[date].orEmpty()
            val tags = sessions.map { shortPlanTag(it.planName) }.distinct().take(3)
            HistoryCalendarDay(
                date = date,
                dayOfMonth = day,
                volumeKg = sessions.sumOf { it.volumeKg }.toInt(),
                sessionCount = sessions.size,
                totalSets = sessions.sumOf { it.totalSets },
                tags = tags,
                sessionIds = sessions.map { it.id }
            )
        }
        return HistoryCalendarMonth(yearMonth.year, yearMonth.monthValue, leading, days)
    }
}
