package com.personal.fitlog.core

import com.personal.fitlog.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class EngineTest {

    @Test
    fun metricStatus_t6100BaselineFlagsCorrectly() {
        assertEquals("high", Engine.metricStatus("visceralFat", 5.5))
        assertEquals("normal", Engine.metricStatus("visceralFat", 4.2))
        assertEquals("low", Engine.metricStatus("bodyWaterKg", 36.2))
        assertEquals("normal", Engine.metricStatus("bodyWaterKg", 39.0))
        assertEquals("low", Engine.metricStatus("inorganicSaltKg", 2.7))
        assertEquals("normal", Engine.metricStatus("bodyFatPct", 18.0))
        assertEquals("normal", Engine.metricStatus("waistCm", 82.0))
        assertEquals("warn", Engine.metricStatus("waistCm", 86.5))
        assertEquals("high", Engine.metricStatus("waistCm", 91.0))
        assertEquals("none", Engine.metricStatus("waistCm", null))
    }

    @Test
    fun nutritionFormula_matchesSpecs() {
        val settings = SeedData.defaultSettings()
        val day = DayNutrition(
            date = "2026-12-30", mode = "train", waterMl = 1500, creatine = true,
            meals = listOf(
                MealItem("1", "lunch", "午餐", 680.0, 44.0),
                MealItem("2", "pre", "加餐", 220.0, 25.0)
            )
        )
        // Fallback default train day (no watch active kcal)
        val s1 = Engine.computeNutrition(day, null, 1530.0, settings, hasWorkoutToday = true)
        assertEquals(2100, s1.targetKcal)
        assertEquals(1200, s1.remainingKcal)
        assertEquals(69.0, s1.proteinG, 0.01)
        assertEquals(2800, s1.waterTargetMl) // creatine increases water target

        // With Watch 7 / Health Connect partial-day active kcal: never collapse daily target (bonus capped +200)
        val hc = HealthDailyCache(date = "2026-12-30", activeKcal = 650.0, steps = 8000, sleepHours = 7.2)
        val s2 = Engine.computeNutrition(day, hc, 1530.0, settings, hasWorkoutToday = true)
        assertEquals(2300, s2.targetKcal) // default 2100 + bonus 200
        assertEquals("health", s2.activeSource)
        assertEquals(8000, s2.steps)
        assertEquals(7.2, s2.sleepHours!!, 0.01)

        // Noon partial-day low activity must NOT drop target below default 2100
        val noonHc = HealthDailyCache(date = "2026-12-30", activeKcal = 80.0)
        assertEquals(2100, Engine.computeNutrition(day, noonHc, 1530.0, settings, hasWorkoutToday = true).targetKcal)

        // Manual full-day active burn entry uses explicit BMR + active - deficit (with BMR floor)
        val manualDay = day.copy(manualActiveKcal = 650.0)
        val s3 = Engine.computeNutrition(manualDay, null, 1530.0, settings, hasWorkoutToday = true)
        assertEquals(1930, s3.targetKcal)
        assertEquals("manual", s3.activeSource)
    }

    @Test
    fun doubleProgression_suggestsWeightIncreaseWhenMaxHit() {
        val ex = PlanExercise(id = "x", name = "高位下拉", libId = "2291", sets = 4, minReps = 15, maxReps = 20, weightKg = 20.0, stepKg = 2.5)
        val hitAll = WorkoutSession(
            id = "s1", date = "2026-12-26", startEpochMs = 1, endEpochMs = 2, durationSec = 3600,
            planName = "A", records = listOf(ExerciseRecord("高位下拉", libId = "2291", pattern = "pull", sets = List(4) { SetRecord(20.0, 20) }))
        )
        val advice = Engine.progressionAdvice(ex, listOf(hitAll))
        assertTrue("actual advice = [$advice]", advice.contains("建议") && advice.contains("22.5"))

        val notFull = hitAll.copy(records = listOf(ExerciseRecord("高位下拉", sets = listOf(SetRecord(20.0, 20), SetRecord(20.0, 18), SetRecord(20.0, 17), SetRecord(20.0, 16)))))
        assertFalse(Engine.progressionAdvice(ex, listOf(notFull)).contains("建议"))
    }

    @Test
    fun rotation_advancesABCDAndWraps() {
        var state = AppState(plans = SeedData.defaultPlans(), activePhase = "P1", history = emptyList())
        assertEquals("A", Engine.nextRotationPlan(state)?.code)

        // 脱敏后不再依赖作者私有 seedHistory，用自包含的最小会话验证 C->D、D->A 轮换
        fun sess(code: String) = com.personal.fitlog.model.WorkoutSession(
            id = "t_$code", date = "2026-12-29",
            startEpochMs = 1798000000000L, endEpochMs = 1798003600000L, durationSec = 3600,
            planId = "t", planName = code, phase = "P1", code = code,
            volumeKg = 0.0, totalSets = 0, records = emptyList(), cardioNote = "", notes = ""
        )
        state = state.copy(history = listOf(sess("C")))
        assertEquals("C", state.history.first().code)
        assertEquals("D", Engine.nextRotationPlan(state)?.code)

        // Last session D -> wraps to A
        state = state.copy(history = listOf(sess("D")))
        assertEquals("A", Engine.nextRotationPlan(state)?.code)
    }

    @Test
    fun simpleHtmlJsonPlanFormat_parsesCorrectly() {
        val jsonText = """
            {"name":"自定义上肢强化","note":"热身5min｜爬坡20min","exs":[{"n":"哑铃平板卧推","sets":4,"reps":12,"w":12,"step":2},{"n":"高位下拉","sets":4,"reps":12,"w":25,"step":2.5}]}
        """.trimIndent()
        val plans = Engine.parsePlansFromJson(jsonText)
        assertEquals(1, plans.size)
        assertEquals("自定义上肢强化", plans[0].name)
        assertEquals(2, plans[0].exercises.size)
        assertEquals(12.0, plans[0].exercises[0].weightKg, 0.01)
        assertEquals("pull", plans[0].exercises[1].pattern)
    }

    @Test
    fun strongCsv_roundTripAndHevySupport() {
        val p1 = SeedData.defaultPlans().filter { it.phase == "P1" }
        val csv = Engine.exportStrongCsv(p1)
        val parsed = Engine.parseCsvToPlans(csv)
        assertEquals(4, parsed.size)
        assertEquals(p1[0].exercises[0].sets, parsed[0].exercises[0].sets)

        val hevyCsv = "title,start_time,end_time,description,exercise_title,superset_id,exercise_notes,set_index,set_type,weight_kg,reps,distance_km,duration_seconds,rpe\n" +
            "\"推胸日\",\"2026-12-29 17:30\",\"2026-12-29 18:30\",\"\",\"哑铃卧推\",\"\",\"\",\"1\",\"normal\",12,12,0,0,8\n" +
            "\"推胸日\",\"2026-12-29 17:30\",\"2026-12-29 18:30\",\"\",\"哑铃卧推\",\"\",\"\",\"2\",\"normal\",12,12,0,0,8\n"
        val hPlans = Engine.parseCsvToPlans(hevyCsv)
        assertEquals(1, hPlans.size)
        assertEquals(2, hPlans[0].exercises[0].sets)
        assertEquals(12.0, hPlans[0].exercises[0].weightKg, 0.01)
    }

    @Test
    fun bodyScanJsonHtmlFormat_parsesAliases() {
        val txt = """{"date":"2026-12-30","weight":64.8,"waist":83.5,"visceral":5.1,"muscle":28.9,"water":37.0,"salt":2.8,"bf":17.4}"""
        val m = Engine.parseBodyScanJson(txt)
        assertEquals(64.8, m["weightKg"]!!, 0.01)
        assertEquals(83.5, m["waistCm"]!!, 0.01)
        assertEquals(5.1, m["visceralFat"]!!, 0.01)
        assertEquals(37.0, m["bodyWaterKg"]!!, 0.01)
    }

    @Test
    fun oneRmAndPlates() {
        assertEquals(26.7, Engine.estimate1RM(20.0, 10), 0.01)
        assertEquals(0.0, Engine.estimate1RM(0.0, 10), 0.01)
        val plates = Engine.computePlateLoading(60.0, 20.0) // 60kg total -> 20kg per side
        assertTrue(plates.contains("20kg × 1"))
        assertEquals(1600.0, Engine.latestBmr(listOf(SeedData.initialBodyScan())), 0.01)
    }
}
