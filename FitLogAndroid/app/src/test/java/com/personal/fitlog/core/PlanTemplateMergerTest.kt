package com.personal.fitlog.core

import com.personal.fitlog.model.DraftExercise
import com.personal.fitlog.model.PlanExercise
import com.personal.fitlog.model.SetEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PlanTemplateMergerTest {

    private fun planEx(
        id: String,
        name: String,
        libId: String = "",
        sets: Int = 3,
        weight: Double = 20.0
    ) = PlanExercise(
        id = id,
        name = name,
        libId = libId,
        sets = sets,
        minReps = 8,
        maxReps = 12,
        weightKg = weight
    )

    private fun draftEx(
        planExId: String,
        name: String,
        libId: String = "",
        targetSets: Int = 4,
        kg: Double = 32.0
    ) = DraftExercise(
        planExId = planExId,
        name = name,
        libId = libId,
        targetSets = targetSets,
        minReps = 8,
        maxReps = 12,
        stepKg = 2.5,
        restSec = 90,
        sets = listOf(
            SetEntry(kg = kg, reps = 10, warmup = true, done = true),
            SetEntry(kg = kg, reps = 10, warmup = false, done = true),
            SetEntry(kg = kg, reps = 9, warmup = false, done = true)
        )
    )

    @Test
    fun merge_appendsOnlyMissingByLibId_andDoesNotOverwriteExisting() {
        val existing = listOf(
            planEx("pe1", "高位下拉", "lib_pulldown", sets = 3, weight = 40.0)
        )
        val draft = listOf(
            draftEx("d1", "高位下拉（宽握）", "lib_pulldown", targetSets = 5, kg = 55.0),
            draftEx("d2", "反手高位下拉", "lib_supinated", targetSets = 3, kg = 35.0)
        )

        val merged = PlanTemplateMerger.mergeDraftExercises(existing, draft, nowEpochMs = 123L)

        assertEquals(2, merged.size)
        assertEquals("pe1", merged[0].id)
        assertEquals(3, merged[0].sets)
        assertEquals(40.0, merged[0].weightKg, 0.001)
        assertEquals("反手高位下拉", merged[1].name)
        assertEquals("lib_supinated", merged[1].libId)
        assertEquals(3, merged[1].sets)
        // 新模板动作取第一组正式组重量，而不是热身组。
        assertEquals(35.0, merged[1].weightKg, 0.001)
    }

    @Test
    fun merge_matchesBlankLibIdByNormalizedName() {
        val existing = listOf(planEx("pe1", " 杠铃 腕弯举 ", libId = ""))
        val draft = listOf(draftEx("d1", "杠铃腕弯举", libId = ""))

        val missing = PlanTemplateMerger.missingDraftExercises(existing, draft)
        assertEquals(0, missing.size)
        assertSame(existing, PlanTemplateMerger.mergeDraftExercises(existing, draft))
    }

    @Test
    fun merge_deduplicatesRepeatedDraftExercisesAndGeneratesUniqueIds() {
        val existing = listOf(planEx("pe1", "深蹲", "lib_squat"))
        val draft = listOf(
            draftEx("new1", "小臂拉伸", "lib_forearm_stretch"),
            draftEx("new2", "小臂拉伸（再次添加）", "lib_forearm_stretch")
        )

        val merged = PlanTemplateMerger.mergeDraftExercises(existing, draft, nowEpochMs = 999L)

        assertEquals(2, merged.size)
        assertEquals(listOf("pe1", "new1"), merged.map { it.id })
        assertEquals(1, merged.count { it.libId == "lib_forearm_stretch" })
    }

    @Test
    fun mergePlanExercise_doesNotAppendSameIdentity() {
        val existing = listOf(planEx("pe1", "反手高位下拉", "lib_supinated"))
        val addition = planEx("temp1", "反手下拉", "lib_supinated")

        val merged = PlanTemplateMerger.mergePlanExercise(existing, addition)
        assertSame(existing, merged)
    }

    @Test
    fun normalizeName_ignoresSpacesPunctuationAndCase() {
        assertEquals("杠铃腕弯举", PlanTemplateMerger.normalizeName(" 杠铃 腕弯举！"))
        assertEquals("wristcurl", PlanTemplateMerger.normalizeName("Wrist-Curl "))
    }
}
