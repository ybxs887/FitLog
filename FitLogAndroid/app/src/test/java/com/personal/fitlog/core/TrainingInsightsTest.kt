package com.personal.fitlog.core

import com.personal.fitlog.model.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TrainingInsightsTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun rirSerialization_backwardCompatibleWithOldRecordsWithoutRir() {
        val oldRecordJson = """{"kg":50.0,"reps":10,"warmup":false,"distanceKm":0.0,"minutes":0.0}"""
        val rec = json.decodeFromString(SetRecord.serializer(), oldRecordJson)
        assertNull(rec.rir)
        assertEquals(50.0, rec.kg, 0.001)
        assertFalse(Engine.formatRecordSet("weight_reps", false, rec).contains("RIR"))

        val withRir = rec.copy(rir = 2)
        val encoded = json.encodeToString(SetRecord.serializer(), withRir)
        val decoded = json.decodeFromString(SetRecord.serializer(), encoded)
        assertEquals(2, decoded.rir)
        assertTrue(Engine.formatRecordSet("weight_reps", false, decoded).contains("RIR2"))

        // Warmup and cardio never display RIR clutter
        assertFalse(Engine.formatRecordSet("weight_reps", false, withRir.copy(warmup = true)).contains("RIR"))
        assertFalse(Engine.formatRecordSet("cardio_dist_time", false, withRir).contains("RIR"))
    }

    @Test
    fun progressSeries_excludesWarmupAndFiltersByRangeChronologically() {
        val today = LocalDate.parse("2026-12-30")
        fun sess(id: String, date: String, epoch: Long, sets: List<SetRecord>) = WorkoutSession(
            id = id, date = date, startEpochMs = epoch, endEpochMs = epoch, durationSec = 3600, planName = "A",
            records = listOf(ExerciseRecord(name = "杠铃卧推", libId = "0662", pattern = "push", sets = sets))
        )
        val history = listOf(
            sess("s3", "2026-12-25", 300, listOf(SetRecord(20.0, 10, warmup = true), SetRecord(70.0, 8, rir = 2), SetRecord(70.0, 7, rir = 1))),
            sess("s1", "2026-10-01", 100, listOf(SetRecord(50.0, 12))),
            sess("s2", "2026-12-10", 200, listOf(SetRecord(60.0, 10), SetRecord(60.0, 9)))
        )
        val all = TrainingInsights.exerciseProgressSeries(history, "0662", "杠铃卧推", "ALL", today)
        assertEquals(3, all.size)
        assertEquals("2026-10-01", all[0].date)
        assertEquals("2026-12-25", all[2].date)
        // Warmup 20kg must never be topKg
        assertEquals(70.0, all[2].topKg, 0.001)
        assertEquals(1.5, all[2].avgRir!!, 0.01) // (2 + 1)/2 = 1.5
        assertNull(all[1].avgRir) // old session without RIR -> null, never fabricated

        val m1 = TrainingInsights.exerciseProgressSeries(history, "0662", "杠铃卧推", "1M", today)
        assertEquals(2, m1.size)
        assertTrue(m1.none { it.date == "2026-10-01" })
    }

    @Test
    fun sameWeightInsight_comparesTotalCapacityNotJustLowerRir() {
        fun sess(id: String, date: String, epoch: Long, reps: Int, rir: Int) = WorkoutSession(
            id = id, date = date, startEpochMs = epoch, endEpochMs = epoch, durationSec = 3000, planName = "A",
            records = listOf(ExerciseRecord(name = "深蹲", libId = "squat", sets = listOf(SetRecord(100.0, reps, rir = rir))))
        )
        // Case A: fatigue (same 100x8, RIR drops 3 -> 1) must NOT be claimed as progress
        val fatigue = listOf(sess("a1", "2026-12-01", 1, 8, 3), sess("a2", "2026-12-10", 2, 8, 1))
        assertNull(TrainingInsights.sameWeightRirInsight(fatigue, "squat", "深蹲"))

        // Case B: real same-weight progress (100kg x 8 RIR3 -> 100kg x 10 RIR2: cap 11 -> 12)
        val real = listOf(sess("b1", "2026-12-01", 1, 8, 3), sess("b2", "2026-12-10", 2, 10, 2))
        val msg = TrainingInsights.sameWeightRirInsight(real, "squat", "深蹲")
        assertNotNull(msg)
        assertTrue(msg!!.contains("100") && msg.contains("11") && msg.contains("12"))
    }

    @Test
    fun sessionToTemplate_usesWorkingDoseAndExcludesStretch() {
        val s = WorkoutSession(
            id = "ws1", date = "2026-12-20", startEpochMs = 1, endEpochMs = 2, durationSec = 3600, planName = "胸背超级组",
            records = listOf(
                ExerciseRecord("杠铃卧推", libId = "bench", pattern = "push", sets = listOf(
                    SetRecord(20.0, 15, warmup = true), SetRecord(60.0, 10), SetRecord(60.0, 9), SetRecord(60.0, 8)
                )),
                ExerciseRecord("坐姿腘绳肌拉伸", pattern = "stretch", isDuration = true, sets = listOf(SetRecord(0.0, 30)))
            )
        )
        val plan = TrainingInsights.sessionToPlanTemplate(s, "我的胸背课", nowMs = 999L)
        assertEquals("我的胸背课", plan.name)
        assertTrue(plan.isCustom)
        assertEquals("CUSTOM", plan.phase)
        assertEquals(1, plan.exercises.size) // stretch excluded
        val pe = plan.exercises[0]
        assertEquals(3, pe.sets) // 3 working sets, warmup excluded
        assertEquals(60.0, pe.weightKg, 0.001)
        assertEquals(8, pe.minReps)
        assertEquals(10, pe.maxReps)
    }

    @Test
    fun coachEvidence_countsBaselineImportedHistoryAndComputesRealStats() {
        val emptyState = AppState()
        val evEmpty = TrainingInsights.buildCoachEvidence(emptyState, LocalDate.parse("2026-12-30"))
        assertFalse(evEmpty.hasData)
        assertEquals(0, evEmpty.sessions28d)
        assertNull(evEmpty.protein7dAvgG)
        assertNull(evEmpty.weightLatestKg)

        val seedOnly = AppState(
            history = listOf(WorkoutSession(id = "seed1", date = "2026-12-29", startEpochMs = 1, endEpochMs = 2, durationSec = 100, planName = "演示", fromSeed = true))
        )
        val evSeed = TrainingInsights.buildCoachEvidence(seedOnly, LocalDate.parse("2026-12-30"))
        // V2.19.x: baseline-imported history counts (consistent with the visible history list and weekly summary)
        assertTrue(evSeed.hasData)
        assertEquals(1, evSeed.sessions28d)
    }

    @Test
    fun rirAdviceSuffix_onlySpeaksWhenOutOfOptimalZone() {
        val highRir = listOf(SetRecord(20.0, 12, rir = 4), SetRecord(20.0, 12, rir = 5))
        assertTrue(Engine.rirAdviceSuffix(highRir).contains("余力偏多"))
        val zeroRir = listOf(SetRecord(20.0, 12, rir = 0), SetRecord(20.0, 11, rir = 1))
        assertTrue(Engine.rirAdviceSuffix(zeroRir).contains("接近力竭"))
        val midRir = listOf(SetRecord(20.0, 12, rir = 2), SetRecord(20.0, 12, rir = 2))
        assertEquals("", Engine.rirAdviceSuffix(midRir))
        val noRir = listOf(SetRecord(20.0, 12), SetRecord(20.0, 12))
        assertEquals("", Engine.rirAdviceSuffix(noRir))
    }

    @Test
    fun progressionAdvice_compactsSameWeightRepsWithoutRedundantList() {
        val ex = PlanExercise(id = "x", name = "坐姿器械推胸", libId = "l1", sets = 3, minReps = 12, maxReps = 15, weightKg = 10.0, stepKg = 2.5)
        val histSame = listOf(WorkoutSession(
            id = "s", date = "2026-12-29", startEpochMs = 1, endEpochMs = 2, durationSec = 600, planName = "A",
            records = listOf(ExerciseRecord("坐姿器械推胸", libId = "l1", sets = List(3) { SetRecord(10.0, 12) }))
        ))
        val a1 = Engine.progressionAdvice(ex, histSame)
        assertTrue(a1, a1.contains("10kg×12（3组）") && a1.contains("目标 3×12–15次"))
        assertFalse(a1.contains("12、12"))

        val histVar = listOf(histSame.first().copy(records = listOf(ExerciseRecord("坐姿器械推胸", libId = "l1", sets = listOf(SetRecord(10.0, 12), SetRecord(10.0, 11), SetRecord(10.0, 9))))))
        assertTrue(Engine.progressionAdvice(ex, histVar).contains("10kg×12/11/9"))
    }

    @Test
    fun restNextSetHint_andGramConverter_andSourceHintBehaveCorrectly() {
        val ex = DraftExercise(
            planExId = "p", name = "杠铃卧推", targetSets = 3, minReps = 10, maxReps = 12, stepKg = 2.5, restSec = 90,
            sets = listOf(SetEntry(10.0, 12, done = true), SetEntry(20.0, 12, warmup = true, done = false), SetEntry(40.0, 10, done = false))
        )
        assertEquals("下组W 20kg×12", Engine.restNextSetHint(ex))
        val ex2 = ex.copy(sets = ex.sets.map { it.copy(done = true) })
        assertEquals("本动作已勾完", Engine.restNextSetHint(ex2))

        assertEquals(174, Engine.kcalFromPer100g(116.0, 150.0))
        assertEquals(195, Engine.kcalFromPer100g(130.0, 150.0))
        assertEquals(0, Engine.kcalFromPer100g(0.0, 150.0))
        assertEquals(0, Engine.kcalFromPer100g(Double.NaN, 150.0))
        assertEquals(0, Engine.kcalFromPer100g(116.0, -10.0))

        val hints = listOf("manual", "health", "sensor_steps", "default").map { Engine.nutritionTargetSourceHint(it) }
        assertTrue(hints.all { it.isNotBlank() } && hints.toSet().size == 4)
    }
}
