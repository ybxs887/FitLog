package com.personal.fitlog.core

import com.personal.fitlog.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class HistoryDraftBuilderTest {
    private val today = LocalDate.parse("2027-01-02")
    private val plan = WorkoutPlan(
        id = "plan_pull", name = "B 拉（背+后束+二头）", phase = "P1", code = "B",
        exercises = listOf(PlanExercise(id = "pe1", name = "高位下拉", pattern = "pull"))
    )

    private fun baseSession(records: List<ExerciseRecord> = listOf(
        ExerciseRecord(
            name = "高位下拉", libId = "2291", pattern = "pull", metricType = "weight_reps",
            sets = listOf(
                SetRecord(kg = 25.0, reps = 12),
                SetRecord(kg = 25.0, reps = 12, warmup = true),
                SetRecord(kg = 27.5, reps = 10),
                SetRecord(kg = 27.5, reps = 9)
            )
        ),
        ExerciseRecord(
            name = "爬坡快走", libId = "", pattern = "cardio", isDuration = true, metricType = "cardio_dist_time",
            sets = listOf(SetRecord(minutes = 20.0, distanceKm = 1.8))
        )
    )) = WorkoutSession(
        id = "ws_hist", date = "2027-01-01", startEpochMs = 0L, endEpochMs = 1000L, durationSec = 3600,
        planId = "plan_pull", planName = "B 拉（背+后束+二头）", phase = "P1", code = "B",
        records = records, cardioNote = "爬坡 20 分钟", notes = "旧备注"
    )

    @Test fun buildDraft_prefillsWorkingSetsAsUncheckedFromHistory() {
        val s = baseSession()
        val draft = HistoryDraftBuilder.build(s, listOf(plan), nowMs = 777L, today = today)
        assertEquals("2027-01-02", draft.date)
        assertEquals(777L, draft.startEpochMs)
        assertNull(draft.startedAtMs)
        assertEquals("plan_pull", draft.planId)
        assertEquals("B 拉（背+后束+二头）", draft.planName)
        assertEquals("P1", draft.phase)
        assertEquals("B", draft.code)
        assertEquals("爬坡 20 分钟", draft.cardioNote)
        assertEquals(2, draft.exercises.size)

        val ex = draft.exercises[0]
        assertEquals("高位下拉", ex.name)
        assertEquals(3, ex.targetSets) // warmup excluded
        assertEquals(9, ex.minReps)
        assertEquals(12, ex.maxReps)
        assertEquals(3, ex.sets.size)
        assertTrue(ex.sets.none { it.done })
        assertEquals(25.0, ex.sets[0].kg, 0.001)
        assertEquals(27.5, ex.sets[1].kg, 0.001)
        assertTrue(ex.sets.all { !it.warmup })
        assertEquals("来自 2027-01-01 训练记录", ex.notes)

        val cardio = draft.exercises[1]
        assertEquals("cardio_dist_time", cardio.metricType)
        assertEquals(20, cardio.targetMinutes)
        assertEquals(1.8, cardio.targetDistanceKm, 0.001)
        assertEquals(20.0, cardio.sets[0].minutes, 0.001)
        assertEquals(1.8, cardio.sets[0].distanceKm, 0.001)
        assertTrue(cardio.isDuration)
    }

    @Test fun unmatchedPlan_stillLoadsAsStandaloneDraftWithoutTouchingPlans() {
        val s = baseSession().copy(planId = "gone_plan", planName = "旧训练日", phase = "CUSTOM", code = "X")
        val plansBefore = listOf(plan)
        val draft = HistoryDraftBuilder.build(s, plansBefore, nowMs = 1L, today = today)
        assertEquals("", draft.planId)
        assertEquals("旧训练日", draft.planName)
        assertEquals("CUSTOM", draft.phase)
        assertEquals("X", draft.code)
        assertEquals(1, plansBefore.size)
        assertEquals("plan_pull", plansBefore[0].id)
    }

    @Test fun emptySetsRecordIsSkipped_andMatchesPlanByNameFallback() {
        val s = baseSession(records = listOf(
            ExerciseRecord(name = "空动作", libId = "", pattern = "push", sets = emptyList())
        )).copy(planId = "", planName = "B 拉（背+后束+二头）")
        val draft = HistoryDraftBuilder.build(s, listOf(plan), nowMs = 5L, today = today)
        assertTrue(draft.exercises.isEmpty())
        assertEquals("plan_pull", draft.planId)
    }
}
