package com.personal.fitlog.core

import com.personal.fitlog.model.HabitItem
import com.personal.fitlog.model.HabitLog
import com.personal.fitlog.model.HabitTrackerData
import java.time.LocalDate

/**
 * V2.15.0 (G4.2): official Tier-1 habit_tracker plugin pure-JVM logic.
 * Local-only daily habit definitions + counts (e.g. water cups, caffeine limit, supplements, stretch).
 * No network, no third-party plugin data access; bounded lists/counts ensure safe persistence.
 */
object HabitTrackerEngine {
    const val MAX_HABITS = 20
    const val MAX_LOGS = 4000

    data class Suggestion(val name: String, val unit: String, val target: Int)

    val SUGGESTIONS = listOf(
        Suggestion("喝水", "杯", 8),
        Suggestion("咖啡因（不超过）", "杯", 2),
        Suggestion("补剂/维生素", "次", 1),
        Suggestion("拉伸/放松", "分钟", 10),
        Suggestion("蔬菜", "拳", 3),
        Suggestion("早睡（23:30 前）", "次", 1)
    )

    fun parseDate(raw: String): LocalDate? = runCatching { LocalDate.parse(raw.trim()) }.getOrNull()

    fun sanitize(input: HabitTrackerData): HabitTrackerData {
        val habits = input.habits
            .map { h ->
                h.copy(
                    id = h.id.trim().take(48),
                    name = h.name.trim().replace(Regex("\\s+"), " ").take(24),
                    unit = h.unit.trim().take(8).ifBlank { "次" },
                    targetPerDay = h.targetPerDay.coerceIn(1, 50)
                )
            }
            .filter { it.id.isNotBlank() && it.name.isNotBlank() }
            .distinctBy { it.id }
            .take(MAX_HABITS)
        val habitIds = habits.map { it.id }.toSet()
        val byKey = linkedMapOf<Pair<String, String>, HabitLog>()
        input.logs.forEach { log ->
            val date = parseDate(log.date)?.toString() ?: return@forEach
            if (log.habitId !in habitIds) return@forEach
            val cnt = log.count.coerceIn(0, 500)
            if (cnt <= 0) return@forEach
            val key = log.habitId to date
            val old = byKey[key]
            if (old == null || cnt > old.count) byKey[key] = HabitLog(log.habitId, date, cnt)
        }
        val logs = byKey.values.sortedWith(compareByDescending<HabitLog> { it.date }.thenBy { it.habitId }).take(MAX_LOGS)
        return input.copy(habits = habits, logs = logs)
    }

    fun countFor(data: HabitTrackerData, habitId: String, date: String): Int =
        data.logs.firstOrNull { it.habitId == habitId && it.date == date }?.count ?: 0

    fun setCount(input: HabitTrackerData, habitId: String, date: String, count: Int): HabitTrackerData {
        val cleanDate = parseDate(date)?.toString() ?: return input
        val habit = input.habits.firstOrNull { it.id == habitId } ?: return input
        val c = count.coerceIn(0, habit.targetPerDay * 5)
        val rest = input.logs.filterNot { it.habitId == habitId && it.date == cleanDate }
        val nextLogs = if (c <= 0) rest else rest + HabitLog(habitId, cleanDate, c)
        return sanitize(input.copy(logs = nextLogs))
    }

    fun addHabit(input: HabitTrackerData, name: String, unit: String, target: Int, nowMs: Long = System.currentTimeMillis()): HabitTrackerData {
        val cleanName = name.trim().replace(Regex("\\s+"), " ").take(24)
        if (cleanName.isBlank() || input.habits.size >= MAX_HABITS) return input
        if (input.habits.any { it.name.equals(cleanName, ignoreCase = true) }) return input
        val item = HabitItem(id = "habit_${nowMs}_${(100..999).random()}", name = cleanName, unit = unit.trim().take(8).ifBlank { "次" }, targetPerDay = target.coerceIn(1, 50), createdAtMs = nowMs)
        return sanitize(input.copy(habits = input.habits + item))
    }

    fun removeHabit(input: HabitTrackerData, habitId: String): HabitTrackerData =
        sanitize(input.copy(habits = input.habits.filterNot { it.id == habitId }, logs = input.logs.filterNot { it.habitId == habitId }))

    /** Days in the last [days] (including today) where count >= target. */
    fun hitDays(data: HabitTrackerData, habitId: String, today: LocalDate, days: Int = 7): Int {
        val habit = data.habits.firstOrNull { it.id == habitId } ?: return 0
        return (0 until days.coerceIn(1, 60)).count { back ->
            val d = today.minusDays(back.toLong()).toString()
            countFor(data, habitId, d) >= habit.targetPerDay
        }
    }
}
