package com.personal.fitlog.core

import com.personal.fitlog.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class InsightEngineTest {
    private val today = LocalDate.parse("2027-01-02")

    private fun pe(id: String, pattern: String, name: String = "") = PlanExercise(
        id = id, name = name.ifBlank { "动作$id" }, libId = "", sets = 3, pattern = pattern
    )

    private fun plan(id: String, name: String, vararg patterns: String) = WorkoutPlan(
        id = id, name = name, exercises = patterns.mapIndexed { i, p -> pe("${id}_$i", p) }
    )

    private fun rec(name: String, pattern: String, sets: Int, kg: Double = 20.0, reps: Int = 10) = ExerciseRecord(
        name = name, pattern = pattern,
        sets = List(sets) { SetRecord(kg = kg, reps = reps) }
    )

    private fun session(
        id: String,
        date: String,
        planId: String = "p_push",
        planName: String = "A 推（胸+肩+三头）",
        volumeKg: Double = 1000.0,
        records: List<ExerciseRecord> = listOf(rec("卧推", "push", 4)),
        fromSeed: Boolean = false
    ) = WorkoutSession(
        id = id, date = date, startEpochMs = 0L, endEpochMs = 0L, durationSec = 3600,
        planId = planId, planName = planName, phase = "P1", code = "A",
        volumeKg = volumeKg, totalSets = records.sumOf { it.sets.size }, records = records, fromSeed = fromSeed
    )

    private fun baseState(
        history: List<WorkoutSession> = emptyList(),
        plans: List<WorkoutPlan> = listOf(plan("p_push", "A 推", "push"), plan("p_pull", "B 拉", "pull", "pull")),
        nutrition: Map<String, DayNutrition> = emptyMap(),
        scans: List<BodyScan> = emptyList()
    ) = AppState(
        plans = plans, history = history, nutritionDays = nutrition, bodyScans = scans,
        settings = AppSettings(trainDayProteinG = 110, restDayProteinG = 100),
        selectedPlanId = plans.firstOrNull()?.id ?: "p_push"
    )

    @Test fun emptyOrSingleSession_showsGuidanceInsteadOfGenericFixes() {
        val empty = InsightEngine.build(baseState(), today)
        assertFalse(empty.hasEnoughData)
        assertTrue(empty.insights.isEmpty())
        assertTrue(empty.guidance.contains("2 次"))

        val one = InsightEngine.build(baseState(history = listOf(session("s1", "2027-01-01"))), today)
        assertFalse(one.hasEnoughData)
        assertTrue(one.guidance.contains("再记录 1 次训练"))
    }

    @Test fun baselineImportedHistoryCountsAsReal() {
        // V2.19.x: "基线导入" records are imported real history shown under 全部记录 and must count everywhere.
        val seeded = listOf(
            session("s1", "2027-01-01", fromSeed = true),
            session("s2", "2026-12-31", fromSeed = true)
        )
        val r = InsightEngine.build(baseState(history = seeded), today)
        assertTrue(r.hasEnoughData)
        assertEquals(2, r.sessionsConsidered)
    }

    @Test fun pushPullImbalance_isDetectedWithPullPlanDeepLink() {
        val hist = listOf(
            session("s1", "2026-12-30", records = listOf(rec("卧推", "push", 8))),
            session("s2", "2026-12-31", records = listOf(rec("卧推", "push", 8))),
            session("s3", "2027-01-01", planId = "p_pull", planName = "B 拉", records = listOf(rec("划船", "pull", 4)))
        )
        val r = InsightEngine.build(baseState(history = hist), today)
        assertTrue(r.hasEnoughData)
        val pp = r.insights.firstOrNull { it.kind == InsightEngine.KIND_PUSH_PULL }
        assertNotNull(pp)
        assertTrue(pp!!.title.contains("推 16 组 vs 拉 4 组"))
        assertTrue(pp.title.contains("约 4 : 1"))
        assertEquals(InsightEngine.ACTION_PLANS, pp.actionType)
        assertEquals("p_pull", pp.actionTarget)
        assertTrue(pp.suggestion.contains("B 拉"))
        assertTrue(r.insights.size in 3..5)
    }

    @Test fun balancedPushPull_isReportedPositive() {
        val hist = listOf(
            session("s1", "2026-12-31", records = listOf(rec("卧推", "push", 8))),
            session("s2", "2027-01-01", planId = "p_pull", planName = "B 拉", records = listOf(rec("划船", "pull", 8)))
        )
        val pp = InsightEngine.build(baseState(history = hist), today).insights.first { it.kind == InsightEngine.KIND_PUSH_PULL }
        assertEquals("push_pull_balanced", pp.id)
        assertTrue(pp.title.contains("推 8 / 拉 8"))
    }

    @Test fun proteinLow_isDetectedAndLinksToDiet() {
        val hist = listOf(session("s1", "2027-01-01"), session("s2", "2026-12-31"))
        val nut = mapOf(
            today.toString() to DayNutrition(
                date = today.toString(),
                meals = listOf(MealItem(id = "m1", slotId = "lunch", name = "午餐", proteinG = 50.0))
            )
        )
        val r = InsightEngine.build(baseState(history = hist, nutrition = nut), today)
        val p = r.insights.first { it.kind == InsightEngine.KIND_PROTEIN }
        assertEquals("protein_low", p.id)
        assertTrue(p.title.contains("日均 50g"))
        assertTrue(p.title.contains("低于目标 110g"))
        assertEquals(InsightEngine.ACTION_DIET, p.actionType)
        assertTrue(p.evidence.contains("缺口约 60g"))
    }

    @Test fun proteinAdequate_isReportedAsOk() {
        val hist = listOf(session("s1", "2027-01-01"), session("s2", "2026-12-31"))
        val nut = mapOf(
            today.toString() to DayNutrition(
                date = today.toString(),
                meals = listOf(MealItem(id = "m1", slotId = "lunch", name = "高蛋白餐", proteinG = 120.0))
            )
        )
        val p = InsightEngine.build(baseState(history = hist, nutrition = nut), today).insights.first { it.kind == InsightEngine.KIND_PROTEIN }
        assertEquals("protein_ok", p.id)
        assertTrue(p.title.contains("达到目标 110g"))
    }

    @Test fun proteinNoData_showsDietHint() {
        val hist = listOf(session("s1", "2027-01-01"), session("s2", "2026-12-31"))
        val p = InsightEngine.build(baseState(history = hist), today).insights.first { it.kind == InsightEngine.KIND_PROTEIN }
        assertEquals("protein_nodata", p.id)
        assertEquals(InsightEngine.ACTION_DIET, p.actionType)
    }

    @Test fun volumeTrendDrop_comparesRecentThreeVsPreviousThree() {
        val dates = listOf("2026-12-08", "2026-12-11", "2026-12-14", "2026-12-20", "2026-12-24", "2026-12-28")
        val vols = listOf(1000.0, 1000.0, 1000.0, 880.0, 880.0, 880.0)
        val hist = dates.mapIndexed { i, d -> session("s$i", d, volumeKg = vols[i]) }
        val r = InsightEngine.build(baseState(history = hist), today)
        val v = r.insights.firstOrNull { it.kind == InsightEngine.KIND_VOLUME }
        assertNotNull(v)
        assertEquals("volume_down", v!!.id)
        assertTrue(v.title.contains("下降 12%"))
        assertTrue(v.evidence.contains("前 3 次均量 1000 kg"))
        assertTrue(v.evidence.contains("最近 3 次 880 kg"))
        assertEquals(InsightEngine.ACTION_COACH, v.actionType)
        assertTrue(v.actionTarget.contains("容量下降"))
    }

    @Test fun volumeTrendUp_isDetected() {
        val dates = listOf("2026-12-08", "2026-12-11", "2026-12-14", "2026-12-20", "2026-12-24", "2026-12-28")
        val vols = listOf(1000.0, 1000.0, 1000.0, 1150.0, 1150.0, 1150.0)
        val hist = dates.mapIndexed { i, d -> session("s$i", d, volumeKg = vols[i]) }
        val v = InsightEngine.build(baseState(history = hist), today).insights.first { it.kind == InsightEngine.KIND_VOLUME }
        assertEquals("volume_up", v.id)
        assertTrue(v.title.contains("提升 15%"))
    }

    @Test fun legsGap_isDetectedWhenOnlyUpperBodyTrained() {
        val hist = listOf(
            session("s1", "2026-12-30", records = listOf(rec("卧推", "push", 6))),
            session("s2", "2027-01-01", planId = "p_pull", planName = "B 拉", records = listOf(rec("划船", "pull", 6)))
        )
        val plans = listOf(plan("p_push", "A 推", "push"), plan("p_pull", "B 拉", "pull", "pull"), plan("p_legs", "C 腿", "legs"))
        val r = InsightEngine.build(baseState(history = hist, plans = plans), today)
        val gap = r.insights.firstOrNull { it.kind == InsightEngine.KIND_MUSCLE_GAP }
        assertNotNull(gap)
        assertTrue(gap!!.title.contains("腿臀 0 组"))
        assertEquals("p_legs", gap.actionTarget)
    }

    @Test fun strengthAndWeightTrends_areIncludedWhenDataAvailable() {
        val hist = listOf(
            session("s1", "2026-12-20", records = listOf(rec("杠铃卧推", "push", 4, kg = 60.0, reps = 5), rec("深蹲", "legs", 3, kg = 80.0, reps = 5))),
            session("s2", "2026-12-31", records = listOf(rec("杠铃卧推", "push", 4, kg = 70.0, reps = 5), rec("深蹲", "legs", 3, kg = 90.0, reps = 5)))
        )
        val scans = listOf(
            BodyScan(id = "b1", date = "2026-12-05", weightKg = 80.0),
            BodyScan(id = "b2", date = "2027-01-01", weightKg = 78.5)
        )
        val r = InsightEngine.build(baseState(history = hist, scans = scans), today)
        val st = r.insights.firstOrNull { it.kind == InsightEngine.KIND_STRENGTH }
        val wt = r.insights.firstOrNull { it.kind == InsightEngine.KIND_WEIGHT }
        assertNotNull(st)
        assertTrue(st!!.title.contains("估算 1RM 提升"))
        assertNotNull(wt)
        assertTrue(wt!!.title.contains("下降 1.5 kg"))
        assertTrue(wt.evidence.contains("80 kg") && wt.evidence.contains("78.5 kg"))
    }

    @Test fun atMostFiveInsights_inPriorityOrderAndNoDuplicates() {
        val hist = listOf(
            session("s1", "2026-12-08", volumeKg = 1000.0, records = listOf(rec("卧推", "push", 4, 60.0, 5))),
            session("s2", "2026-12-11", volumeKg = 1000.0, records = listOf(rec("卧推", "push", 4, 61.0, 5))),
            session("s3", "2026-12-14", volumeKg = 1000.0, records = listOf(rec("卧推", "push", 4, 62.0, 5))),
            session("s4", "2026-12-20", volumeKg = 800.0, records = listOf(rec("卧推", "push", 4, 63.0, 5))),
            session("s5", "2026-12-24", volumeKg = 800.0, records = listOf(rec("卧推", "push", 4, 64.0, 5))),
            session("s6", "2026-12-28", volumeKg = 800.0, records = listOf(rec("卧推", "push", 4, 65.0, 5))),
            session("s7", "2026-12-31", volumeKg = 800.0, records = listOf(rec("卧推", "push", 4, 66.0, 5)))
        )
        val nut = mapOf(today.toString() to DayNutrition(date = today.toString(), meals = listOf(MealItem(id = "m", slotId = "lunch", name = "x", proteinG = 40.0))))
        val scans = listOf(BodyScan(id = "b1", date = "2026-12-01", weightKg = 80.0), BodyScan(id = "b2", date = "2027-01-01", weightKg = 79.0))
        val r = InsightEngine.build(baseState(history = hist, nutrition = nut, scans = scans), today)
        assertEquals(5, r.insights.size)
        assertEquals(5, r.insights.map { it.kind }.distinct().size)
        assertEquals(
            listOf("push_pull", "protein", "frequency", "volume_trend", "muscle_gap"),
            r.insights.map { it.kind }
        )
        assertTrue(r.insights.all { it.evidence.isNotBlank() && it.suggestion.isNotBlank() && it.title.isNotBlank() })
        assertTrue(r.guidance.contains("7 次真实训练") && !r.guidance.contains("WorkoutSession"))
    }
}
