package com.personal.fitlog.core

import com.personal.fitlog.model.ExerciseRecord
import com.personal.fitlog.model.LibraryExercise
import com.personal.fitlog.model.SetRecord
import com.personal.fitlog.model.WorkoutSession
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class V2270RecoveryEngineTest {
    private val now = LocalDateTime.of(2027, 1, 2, 12, 0)

    private fun session(
        id: String,
        hoursAgo: Long,
        records: List<ExerciseRecord>,
        fromSeed: Boolean = false
    ): WorkoutSession {
        val end = now.minusHours(hoursAgo).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return WorkoutSession(
            id = id, date = now.minusHours(hoursAgo).toLocalDate().toString(),
            startEpochMs = end - 3_600_000, endEpochMs = end, durationSec = 3600,
            planName = "测试训练", totalSets = records.sumOf { it.sets.size }, records = records, fromSeed = fromSeed
        )
    }

    private fun rec(name: String, libId: String = "") = ExerciseRecord(
        name = name, libId = libId, sets = listOf(SetRecord(kg = 40.0, reps = 10))
    )

    @Test
    fun recentPushSession_marksChestAndTricepsRecovering_withExpectedRemainingHours() {
        val lib = mapOf(
            "bench" to LibraryExercise(id = "bench", name = "杠铃卧推", muscles = listOf("胸大肌", "三头肌", "三角肌前束"))
        )
        val groups = RecoveryEngine.evaluate(
            sessions = listOf(session("s1", 10, listOf(rec("杠铃卧推", "bench")), fromSeed = false)),
            libById = lib, now = now
        ).associateBy { it.id }

        val chest = groups.getValue("chest")
        assertEquals("recovering", chest.status)
        assertEquals(38, chest.remainingH) // 48h window - 10h elapsed
        assertEquals("2027-01-02", chest.lastTrainedDate) // 12:00 minus 10h = 02:00 same day
        assertTrue(chest.hoursSince!! in 9.9..10.1)

        val tri = groups.getValue("triceps")
        assertEquals("recovering", tri.status)
        assertEquals(14, tri.remainingH) // 24h window - 10h elapsed

        val shoulders = groups.getValue("shoulders")
        assertEquals("recovering", shoulders.status) // 三角肌前束 matched
        assertEquals(14, shoulders.remainingH)

        // untouched groups stay unknown, never fabricated
        assertEquals("unknown", groups.getValue("back").status)
        assertNull(groups.getValue("back").lastTrainedAt)
        assertEquals("近期未练", RecoveryEngine.statusShort(groups.getValue("back")))
    }

    @Test
    fun sessionPastLowerWindow_isReady_evenIfWithinUpperWindow() {
        val lib = mapOf("pull" to LibraryExercise(id = "pull", name = "引体向上", muscles = listOf("背阔肌", "二头肌")))
        val groups = RecoveryEngine.evaluate(
            sessions = listOf(session("s1", 60, listOf(rec("引体向上", "pull")))),
            libById = lib, now = now
        ).associateBy { it.id }
        assertEquals("ready", groups.getValue("back").status) // 60h > 48h lower bound
        assertEquals(0, groups.getValue("back").remainingH)
        assertEquals("ready", groups.getValue("biceps").status)
        assertEquals("已恢复 · 可训练", RecoveryEngine.statusShort(groups.getValue("back")))
        assertEquals(now.minusHours(60).plusHours(48), RecoveryEngine.readyAt(groups.getValue("back")))
    }

    @Test
    fun seededDemoSessions_areIgnoredUnlessExplicitlyIncluded() {
        val lib = mapOf("sq" to LibraryExercise(id = "sq", name = "深蹲", muscles = listOf("股四头肌", "臀大肌")))
        val seeded = listOf(session("seed1", 5, listOf(rec("深蹲", "sq")), fromSeed = true))
        val excluded = RecoveryEngine.evaluate(seeded, lib, now).associateBy { it.id }
        assertEquals("unknown", excluded.getValue("quads").status)
        assertEquals("unknown", excluded.getValue("glutes").status)

        val included = RecoveryEngine.evaluate(seeded, lib, now, includeSeed = true).associateBy { it.id }
        assertEquals("recovering", included.getValue("quads").status)
        assertEquals("recovering", included.getValue("glutes").status)
    }

    @Test
    fun unknownLibraryEntry_fallsBackToExerciseNameKeywords() {
        val groups = RecoveryEngine.evaluate(
            sessions = listOf(session("s1", 3, listOf(rec("哑铃箭步蹲"), rec("卷腹")))),
            libById = emptyMap(), now = now
        ).associateBy { it.id }
        assertEquals("recovering", groups.getValue("quads").status)
        assertEquals("recovering", groups.getValue("core").status)
        assertEquals("unknown", groups.getValue("chest").status)
    }

    @Test
    fun latestSessionWins_andFutureOrCardioOnlySessionsDoNotCount() {
        val lib = mapOf(
            "bench" to LibraryExercise(id = "bench", name = "卧推", muscles = listOf("胸大肌")),
            "run" to LibraryExercise(id = "run", name = "跑步", muscles = listOf("心肺"))
        )
        val sessions = listOf(
            session("old", 100, listOf(rec("卧推", "bench"))),
            session("new", 20, listOf(rec("卧推", "bench"))),
            session("run", 2, listOf(rec("跑步", "run")))
        )
        val chest = RecoveryEngine.evaluate(sessions, lib, now).first { it.id == "chest" }
        assertEquals(28, chest.remainingH) // newest session is 20h ago, not the 100h one
        val all = RecoveryEngine.evaluate(sessions, lib, now)
        assertTrue(all.none { it.id == "cardio" })
    }
}
