package com.personal.fitlog.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** V2.25: 练前状态自检 (sdui_precheck) scoring and advice levels. */
class V2250PrecheckTest {
    @Test
    fun goodState_scoresTen_andRecommendsPlannedWorkout() {
        val r = PrecheckEngine.evaluate(sleep = 2, soreness = 2, energy = 2)
        assertEquals(PrecheckEngine.LEVEL_GOOD, r.level)
        assertEquals(10, r.score)
        assertTrue(r.title.contains("按计划训练"))
        assertTrue(r.advice.any { it.contains("热身") })
        assertTrue(r.summary.isNotBlank())
    }

    @Test
    fun uiChipIndexMapping_bestFirstChips_scoreTen_andWorstChips_scoreZero() {
        // V2.31.1 regression: UI chips list the best option first (≥7h / 无 / 充足 / 无不适); picking all best must be 10.
        val bestUi = PrecheckEngine.evaluate(PrecheckEngine.fromUiChoice(0), PrecheckEngine.fromUiChoice(0), PrecheckEngine.fromUiChoice(0))
        assertEquals(PrecheckEngine.LEVEL_GOOD, bestUi.level)
        assertEquals(10, bestUi.score)
        val worstUi = PrecheckEngine.evaluate(PrecheckEngine.fromUiChoice(2), PrecheckEngine.fromUiChoice(2), PrecheckEngine.fromUiChoice(2))
        assertEquals(PrecheckEngine.LEVEL_LOW, worstUi.level)
        assertEquals(0, worstUi.score)
        assertEquals(2, PrecheckEngine.fromUiChoice(0))
        assertEquals(1, PrecheckEngine.fromUiChoice(1))
        assertEquals(0, PrecheckEngine.fromUiChoice(2))
    }

    @Test
    fun moderateState_reducesVolume_andMenstrualHeavyBlocksGoodLevel() {
        val r = PrecheckEngine.evaluate(sleep = 1, soreness = 1, energy = 2)
        assertEquals(PrecheckEngine.LEVEL_MODERATE, r.level)
        assertEquals(7, r.score) // raw 4/6 -> 7
        assertTrue(r.title.contains("降量"))
        assertTrue(r.advice.any { it.contains("20%~30%") })

        // all good basics but heavy menstrual symptoms -> moderate, with period-specific advice
        val m = PrecheckEngine.evaluate(sleep = 2, soreness = 2, energy = 2, menstrual = 2)
        assertEquals(PrecheckEngine.LEVEL_MODERATE, m.level)
        assertEquals(7, m.score) // raw 4/6
        assertTrue("menstrual heavy should advise rest/heat: ${m.advice}", m.advice.any { it.contains("热敷") && it.contains("经期") })
    }

    @Test
    fun poorState_recommendsRecovery_andRedFlagStopsTraining() {
        val low = PrecheckEngine.evaluate(sleep = 0, soreness = 0, energy = 0)
        assertEquals(PrecheckEngine.LEVEL_LOW, low.level)
        assertEquals(0, low.score)
        assertTrue(low.advice.any { it.contains("快走") })

        // mild discomfort costs 1 raw point; out-of-range inputs are clamped
        val mild = PrecheckEngine.evaluate(sleep = 2, soreness = 2, energy = 2, discomfort = 1)
        assertEquals(PrecheckEngine.LEVEL_GOOD, mild.level)
        assertEquals(8, mild.score)
        val clamped = PrecheckEngine.evaluate(sleep = 99, soreness = -5, energy = 99)
        assertTrue(clamped.score in 0..10)

        // red flags always stop training and advise medical care regardless of other answers
        val stop = PrecheckEngine.evaluate(sleep = 2, soreness = 2, energy = 2, discomfort = 2)
        assertEquals(PrecheckEngine.LEVEL_STOP, stop.level)
        assertEquals(0, stop.score)
        assertTrue(stop.title.contains("不建议训练"))
        assertTrue(stop.advice.any { it.contains("就医") })
    }
}
