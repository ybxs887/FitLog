package com.personal.fitlog.core

import com.personal.fitlog.model.CycleTrackerData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** V2.22 cycle tracker 2.0: end date / ongoing, flow & symptoms advice, prediction range, confidence, field sanitize. */
class V2220CycleV2Test {
    @Test
    fun periodEndDateAndOngoing_controlEffectiveBleedingLengthAndPhase() {
        val base = CycleTrackerData(lastPeriodStart = "2027-01-01", periodLengthDays = 5, cycleLengthDays = 28)
        val ended = base.copy(periodEndDate = "2027-01-04")
        val s = CycleTrackerEngine.summarize(ended, LocalDate.of(2027, 1, 8))!!
        assertEquals(4, s.effectivePeriodLengthDays)
        assertFalse(s.periodOngoing)
        assertEquals(8, s.cycleDay)
        assertEquals("卵泡期", s.phase)

        // ongoing flag extends 月经期 beyond the configured 5 days (elapsed 7 days on 1/7)
        val ongoing = base.copy(isOngoing = true)
        val so = CycleTrackerEngine.summarize(ongoing, LocalDate.of(2027, 1, 7))!!
        assertTrue(so.periodOngoing)
        assertEquals("月经期", so.phase)
        assertEquals(7, so.effectivePeriodLengthDays)
        // end date wins over a stale ongoing flag after sanitize
        val clean = CycleTrackerEngine.sanitize(base.copy(isOngoing = true, periodEndDate = "2027-01-03"))
        assertFalse(clean.isOngoing)
        assertEquals("2027-01-03", clean.periodEndDate)
    }

    @Test
    fun prediction_isARangeWithConfidence_andWeakerWhenFewerThanThreeCycles() {
        // 3 regular 28-day intervals -> high confidence, single-date range
        val regular = CycleTrackerData(
            lastPeriodStart = "2026-12-24", periodLengthDays = 5, cycleLengthDays = 28,
            history = listOf("2026-12-24", "2026-11-26", "2026-10-29", "2026-10-01")
        )
        val s = CycleTrackerEngine.summarize(regular, LocalDate.of(2027, 1, 10))!!
        assertEquals("high", s.confidence)
        assertEquals("2027-01-21", s.nextPeriodEarliest)
        assertEquals("2027-01-21", s.nextPeriodLatest)

        // 1 interval -> ±3 day range, low confidence, note explains it is rough
        val one = CycleTrackerData(lastPeriodStart = "2026-12-24", periodLengthDays = 5, cycleLengthDays = 28, history = listOf("2026-12-24", "2026-11-26"))
        val s1 = CycleTrackerEngine.summarize(one, LocalDate.of(2027, 1, 5))!!
        assertEquals("low", s1.confidence)
        assertEquals("2027-01-18", s1.nextPeriodEarliest)
        assertEquals("2027-01-24", s1.nextPeriodLatest)
        assertTrue(s1.note.contains("1 个周期间隔") && s1.note.contains("±3"))

        // no history -> ±4 day range around the configured cycle, low confidence
        val none = CycleTrackerData(lastPeriodStart = "2026-12-24", periodLengthDays = 5, cycleLengthDays = 30)
        val s0 = CycleTrackerEngine.summarize(none, LocalDate.of(2027, 1, 5))!!
        assertEquals("low", s0.confidence)
        assertEquals("2027-01-19", s0.nextPeriodEarliest)
        assertEquals("2027-01-27", s0.nextPeriodLatest)
        assertTrue(s0.note.contains("还没有历史周期") && s0.note.contains("±4"))

        // irregular 24 / 33 / 30 -> range spans observed shortest..longest, low confidence, not for contraception
        val irregular = CycleTrackerData(
            lastPeriodStart = "2026-12-27", periodLengthDays = 5, cycleLengthDays = 28,
            history = listOf("2026-12-27", "2026-11-27", "2026-10-25", "2026-10-01")
        )
        val si = CycleTrackerEngine.summarize(irregular, LocalDate.of(2027, 1, 5))!!
        assertTrue(si.isIrregular)
        assertEquals("low", si.confidence)
        assertEquals("2027-01-20", si.nextPeriodEarliest)
        assertEquals("2027-01-29", si.nextPeriodLatest)
        assertTrue(si.note.contains("避孕"))
    }

    @Test
    fun phaseAdvice_isGentlerWithHeavyFlowOrCramps_andSanitizeDropsInvalidOptionalFields() {
        val data = CycleTrackerData(lastPeriodStart = "2027-01-01", periodLengthDays = 5, cycleLengthDays = 28, flow = "重", symptoms = listOf("痛经"))
        val s = CycleTrackerEngine.summarize(data, LocalDate.of(2027, 1, 2))!!
        val advice = CycleTrackerEngine.phaseAdvice(s, data)
        assertTrue("heavy flow/cramp advice should advise rest + medical care when severe: $advice", advice.contains("热敷") && advice.contains("就医"))
        val mild = data.copy(flow = "中", symptoms = emptyList())
        assertTrue(CycleTrackerEngine.phaseAdvice(s, mild).contains("轻量活动"))

        val cleaned = CycleTrackerEngine.sanitize(
            CycleTrackerData(
                lastPeriodStart = "2027-01-10", periodEndDate = "2027-01-01", flow = "乱写",
                symptoms = listOf("痛经", "不存在", "痛经"), temperatureC = 50.0, medication = "  布洛芬  ".repeat(40), notes = "ok"
            )
        )
        assertEquals("", cleaned.periodEndDate)
        assertEquals("", cleaned.flow)
        assertEquals(listOf("痛经"), cleaned.symptoms)
        assertNull(cleaned.temperatureC)
        assertTrue(cleaned.medication.length <= 80)
        assertTrue(cleaned.notes.length <= 160)
    }
}
