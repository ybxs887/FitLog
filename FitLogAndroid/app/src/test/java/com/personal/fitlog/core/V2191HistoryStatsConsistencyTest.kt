package com.personal.fitlog.core

import com.personal.fitlog.core.ai.ProactiveInsightEngine
import com.personal.fitlog.model.AppSettings
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.WorkoutSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * V2.19.x regression: the user saw 4 sessions this week in 训练记录 (2 baseline-imported + 2 normal) but the
 * weekly insight card said "本周已训练 2 次". All weekly/insight/coach-evidence stats must count every session
 * visible under 全部记录 (including legacy baseline imports marked fromSeed=true).
 */
class V2191HistoryStatsConsistencyTest {
    private val today = LocalDate.of(2027, 1, 2) // Saturday; week starts Monday 2026-12-28
    private val weekStart = LocalDate.of(2026, 12, 28)

    private fun s(id: String, date: String, volume: Double, sets: Int, fromSeed: Boolean = false) = WorkoutSession(
        id = id, date = date, startEpochMs = 1, endEpochMs = 2, durationSec = 3600,
        planId = "p_$id", planName = "训练 $id", volumeKg = volume, totalSets = sets, fromSeed = fromSeed
    )

    private val history = listOf(
        s("base1", "2026-12-28", 180.0, 8, fromSeed = true),
        s("base2", "2026-12-29", 2100.0, 12, fromSeed = true),
        s("new1", "2027-01-01", 4025.0, 16),
        s("new2", "2027-01-02", 1800.0, 20)
    )
    private val state = AppState(history = history, settings = AppSettings(aiProactiveCardsEnabled = true))

    @Test
    fun weeklyReview_countsAllFourSessions_andIncludesBaselineVolume() {
        val ins = ProactiveInsightEngine.buildForPage(state, ProactiveInsightEngine.PAGE_REVIEW, today)
        assertNotNull("weekly review insight missing", ins)
        val title = ins!!.title
        assertTrue("title should count 4 sessions, got: $title", title.contains("本周已训练 4 次"))
        assertTrue("title volume should include baseline imports (8105 kg), got: $title", title.contains("8105"))
        assertTrue("evidence must explain baseline imports are included: ${ins.evidence}", ins.evidence.any { it.contains("含基线导入") })
        assertTrue("evidence should still show 4 sessions: ${ins.evidence}", ins.evidence.any { it.contains("训练 4 次") })
    }

    @Test
    fun weeklySummary_insightEngine_andCoachEvidence_allAgreeOnFourSessions() {
        val summary = LogicV2.weeklySummary(state, weekStart)
        assertEquals(4, summary.workoutCount)
        assertEquals(8105, summary.totalVolumeKg)

        val report = InsightEngine.build(state, today)
        assertTrue(report.hasEnoughData)
        assertEquals(4, report.sessionsConsidered)

        val evidence = TrainingInsights.buildCoachEvidence(state, today)
        assertTrue(evidence.hasData)
        assertEquals(4, evidence.sessions28d)
    }

    @Test
    fun previousWeekSessionsStayOutOfThisWeekCount() {
        val withLastWeek = state.copy(history = history + s("prev", "2026-12-27", 999.0, 5))
        val ins = ProactiveInsightEngine.buildForPage(withLastWeek, ProactiveInsightEngine.PAGE_REVIEW, today)!!
        assertTrue(ins.title.contains("本周已训练 4 次"))
        assertTrue("last week 1 session should be reported: ${ins.evidence}", ins.evidence.any { it.contains("上周训练 1 次") })
    }
}
