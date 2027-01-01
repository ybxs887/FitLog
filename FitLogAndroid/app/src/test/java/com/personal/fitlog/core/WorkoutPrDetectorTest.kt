package com.personal.fitlog.core

import com.personal.fitlog.model.*
import org.junit.Assert.*
import org.junit.Test

class WorkoutPrDetectorTest {
    private fun sess(id: String, date: String, records: List<ExerciseRecord>, planId: String = "p1", end: Long = 1000L, fromSeed: Boolean = false) =
        WorkoutSession(id = id, date = date, startEpochMs = 0L, endEpochMs = end, durationSec = 3600, planId = planId, planName = "A 推", records = records, fromSeed = fromSeed)

    private fun rec(name: String, pattern: String, sets: List<SetRecord>, libId: String = "L1", isDuration: Boolean = false) =
        ExerciseRecord(name = name, libId = libId, pattern = pattern, isDuration = isDuration, sets = sets, metricType = Engine.inferMetricType(name, pattern, isDuration, false))

    @Test fun firstOccurrenceHasNoPr_secondHeavierMarksWeightAnd1Rm() {
        val s1 = sess("s1", "2027-01-01", listOf(rec("卧推", "push", listOf(SetRecord(kg = 60.0, reps = 8)))))
        val s2 = sess("s2", "2027-01-03", listOf(rec("卧推", "push", listOf(SetRecord(kg = 65.0, reps = 8)))))
        val hist = listOf(s1, s2)
        assertTrue(WorkoutPrDetector.detectRecordPrs(s1, hist).first().labels.isEmpty())
        val pr = WorkoutPrDetector.detectRecordPrs(s2, hist).first()
        assertTrue(pr.labels.contains("重量"))
        assertTrue(pr.labels.contains("1RM"))
        assertTrue(pr.badge!!.startsWith("PR · 重量"))
    }

    @Test fun noPrWhenPerformanceDropsOrSame() {
        val s1 = sess("s1", "2027-01-01", listOf(rec("卧推", "push", listOf(SetRecord(kg = 70.0, reps = 8)))))
        val s2 = sess("s2", "2027-01-03", listOf(rec("卧推", "push", listOf(SetRecord(kg = 65.0, reps = 8)))))
        val pr = WorkoutPrDetector.detectRecordPrs(s2, listOf(s1, s2)).first()
        assertTrue(pr.labels.isEmpty())
        assertNull(pr.badge)
        val s3 = sess("s3", "2027-01-04", listOf(rec("卧推", "push", listOf(SetRecord(kg = 70.0, reps = 8)))))
        assertTrue(WorkoutPrDetector.detectRecordPrs(s3, listOf(s1, s3)).first().labels.isEmpty())
    }

    @Test fun bodyweightRepsAndDurationAndCardioPrs() {
        val s1 = sess("s1", "2027-01-01", listOf(
            rec("引体向上", "pull", listOf(SetRecord(kg = 0.0, reps = 8)), "L2"),
            rec("平板支撑", "core", listOf(SetRecord(kg = 0.0, reps = 45)), "L3", isDuration = true),
            rec("爬坡快走", "cardio", listOf(SetRecord(minutes = 20.0, distanceKm = 1.5)), "L4")
        ))
        val s2 = sess("s2", "2027-01-03", listOf(
            rec("引体向上", "pull", listOf(SetRecord(kg = 0.0, reps = 10)), "L2"),
            rec("平板支撑", "core", listOf(SetRecord(kg = 0.0, reps = 60)), "L3", isDuration = true),
            rec("爬坡快走", "cardio", listOf(SetRecord(minutes = 22.0, distanceKm = 2.0)), "L4")
        ))
        val prs = WorkoutPrDetector.detectRecordPrs(s2, listOf(s1, s2))
        assertTrue(prs[0].labels.contains("次数"))
        assertTrue(prs[1].labels.contains("时长"))
        assertTrue(prs[2].labels.contains("距离"))
        assertTrue(prs[2].labels.contains("时长"))
    }

    @Test fun sameDayLaterSessionCountsAsPrior_butLaterDateDoesNot_leapSeedExcluded() {
        val s1 = sess("s1", "2027-01-03", listOf(rec("卧推", "push", listOf(SetRecord(kg = 60.0, reps = 8)))), end = 1000L)
        val s2 = sess("s2", "2027-01-03", listOf(rec("卧推", "push", listOf(SetRecord(kg = 62.5, reps = 8)))), end = 2000L)
        val pr = WorkoutPrDetector.detectRecordPrs(s2, listOf(s1, s2)).first()
        assertTrue(pr.labels.contains("重量"))
        // s1 should not see the later same-day s2 as prior
        assertTrue(WorkoutPrDetector.detectRecordPrs(s1, listOf(s1, s2)).first().labels.isEmpty())
        // seed sessions never act as baseline
        val seed = sess("seed", "2027-01-01", listOf(rec("卧推", "push", listOf(SetRecord(kg = 120.0, reps = 5)))), fromSeed = true)
        assertTrue(WorkoutPrDetector.detectRecordPrs(s2, listOf(seed, s2)).first().labels.isEmpty())
    }

    @Test fun patternBreakdown_countsWorkingSetsInFixedOrder() {
        val records = listOf(
            ExerciseRecord(name = "卧推", pattern = "push", sets = listOf(SetRecord(kg = 20.0, reps = 10), SetRecord(kg = 40.0, reps = 10), SetRecord(kg = 40.0, reps = 8, warmup = true))),
            ExerciseRecord(name = "划船", pattern = "pull", sets = listOf(SetRecord(kg = 30.0, reps = 12), SetRecord(kg = 30.0, reps = 12))),
            ExerciseRecord(name = "拉伸", pattern = "mobility", sets = listOf(SetRecord(kg = 0.0, reps = 30)))
        )
        val slices = WorkoutPrDetector.patternBreakdown(records)
        assertEquals(listOf("push", "pull", "mobility"), slices.map { it.pattern })
        assertEquals(listOf(2, 2, 1), slices.map { it.sets })
        assertEquals(listOf("推", "拉", "拉伸"), slices.map { it.label })
        assertTrue(WorkoutPrDetector.patternBreakdown(emptyList()).isEmpty())
    }
}
