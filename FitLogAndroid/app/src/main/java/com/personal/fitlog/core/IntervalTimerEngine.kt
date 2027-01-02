package com.personal.fitlog.core

/**
 * V2.15.0 (G4.2): official Tier-1 interval_timer plugin pure-JVM logic.
 * Deterministic state-at-elapsed calculation so UI/pause/resume/rotate stay in sync without drift.
 */
enum class IntervalPhase { PREP, WORK, REST, DONE }

data class IntervalConfig(
    val workSec: Int = 40,
    val restSec: Int = 20,
    val rounds: Int = 8,
    val prepSec: Int = 10
)

data class IntervalSnapshot(
    val phase: IntervalPhase,
    val round: Int,
    val totalRounds: Int,
    val remainingSec: Int,
    val elapsedSec: Int,
    val totalSec: Int,
    val progress: Float // 0..1
)

object IntervalTimerEngine {
    fun sanitize(c: IntervalConfig): IntervalConfig = c.copy(
        prepSec = c.prepSec.coerceIn(0, 60),
        workSec = c.workSec.coerceIn(5, 300),
        restSec = c.restSec.coerceIn(0, 300),
        rounds = c.rounds.coerceIn(1, 50)
    )

    fun totalSec(input: IntervalConfig): Int {
        val c = sanitize(input)
        return c.prepSec + c.rounds * c.workSec + (c.rounds - 1).coerceAtLeast(0) * c.restSec
    }

    fun snapshot(input: IntervalConfig, elapsedSec: Int): IntervalSnapshot {
        val c = sanitize(input)
        val total = totalSec(c)
        val t = elapsedSec.coerceIn(0, total)
        if (t >= total) {
            return IntervalSnapshot(IntervalPhase.DONE, c.rounds, c.rounds, 0, total, total, 1f)
        }
        val progress = if (total > 0) t.toFloat() / total.toFloat() else 1f
        if (t < c.prepSec) {
            return IntervalSnapshot(IntervalPhase.PREP, 0, c.rounds, c.prepSec - t, t, total, progress)
        }
        var left = t - c.prepSec
        val cycle = c.workSec + c.restSec
        if (cycle <= 0) return IntervalSnapshot(IntervalPhase.DONE, c.rounds, c.rounds, 0, total, total, 1f)
        val roundIdx = (left / cycle).coerceIn(0, c.rounds - 1)
        val inRound = left - roundIdx * cycle
        val roundNo = roundIdx + 1
        if (inRound < c.workSec) {
            return IntervalSnapshot(IntervalPhase.WORK, roundNo, c.rounds, c.workSec - inRound, t, total, progress)
        }
        val restPos = inRound - c.workSec
        // Last round has no trailing rest (total excludes it)
        if (roundNo >= c.rounds) {
            return IntervalSnapshot(IntervalPhase.DONE, c.rounds, c.rounds, 0, total, total, 1f)
        }
        return IntervalSnapshot(IntervalPhase.REST, roundNo, c.rounds, (c.restSec - restPos).coerceAtLeast(1), t, total, progress)
    }

    fun phaseLabel(phase: IntervalPhase): String = when (phase) {
        IntervalPhase.PREP -> "准备"
        IntervalPhase.WORK -> "训练"
        IntervalPhase.REST -> "休息"
        IntervalPhase.DONE -> "完成"
    }
}
