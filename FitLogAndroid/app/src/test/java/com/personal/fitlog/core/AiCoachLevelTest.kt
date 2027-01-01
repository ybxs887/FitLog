package com.personal.fitlog.core.coach

import com.personal.fitlog.model.WorkoutPlan
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class AiCoachLevelTest {
    private fun plan(phase: String = "P1", code: String = "A") = WorkoutPlan(id = "p_$code", name = "计划$code", phase = phase, code = code)

    @Test fun inferLevel_blankFallsBackToPlanCountAndPhases() {
        assertEquals(AiCoachEngine.LEVEL_DAY, AiCoachEngine.inferLevel("", "add_plans", listOf(plan())))
        assertEquals(AiCoachEngine.LEVEL_PROGRAM, AiCoachEngine.inferLevel("", "add_plans", listOf(plan(code = "A"), plan(code = "B"), plan(code = "C"))))
        assertEquals(AiCoachEngine.LEVEL_PHASE, AiCoachEngine.inferLevel("", "add_plans", listOf(plan("P1", "A"), plan("P2", "C"))))
        // update_plans always targets exactly one existing day template
        assertEquals(AiCoachEngine.LEVEL_DAY, AiCoachEngine.inferLevel("阶段计划", "update_plans", listOf(plan("P1", "A"))))
    }

    @Test fun inferLevel_acceptsChineseAndEnglishAliasesAndFallsBackOnUnknown() {
        val two = listOf(plan(code = "A"), plan(code = "B"))
        assertEquals(AiCoachEngine.LEVEL_DAY, AiCoachEngine.inferLevel("单日课表", "add_plans", two))
        assertEquals(AiCoachEngine.LEVEL_PHASE, AiCoachEngine.inferLevel("阶段计划", "add_plans", two))
        assertEquals(AiCoachEngine.LEVEL_PROGRAM, AiCoachEngine.inferLevel("multi_day", "add_plans", listOf(plan())))
        assertEquals(AiCoachEngine.LEVEL_DAY, AiCoachEngine.inferLevel("single_day", "add_plans", two))
        assertEquals(AiCoachEngine.LEVEL_PHASE, AiCoachEngine.inferLevel("phase", "add_plans", listOf(plan())))
        // Unknown / garbage value is ignored and auto-inferred
        assertEquals(AiCoachEngine.LEVEL_PROGRAM, AiCoachEngine.inferLevel("weird_level", "add_plans", two))
    }

    @Test fun levelLabel_mapsToChineseBadge() {
        assertEquals("单日课表", AiCoachEngine.levelLabelFor("", "add_plans", listOf(plan())))
        assertEquals("多日方案", AiCoachEngine.levelLabelFor("", "add_plans", listOf(plan("P1", "A"), plan("P1", "B"))))
        assertEquals("阶段计划", AiCoachEngine.levelLabelFor("", "add_plans", listOf(plan("P1", "A"), plan("P2", "B"))))
        assertEquals("单日课表", AiCoachEngine.levelLabelFor("多日方案", "update_plans", listOf(plan())))
    }

    @Test fun oldCoachChangeJsonWithoutLevel_decodesAndInfers() {
        val old = """{"type":"add_plans","title":"胸背入门","why":"理由","plans":[]}"""
        val ch = Json.decodeFromString(AiCoachEngine.CoachChange.serializer(), old)
        assertEquals("", ch.level)
        assertEquals(AiCoachEngine.LEVEL_DAY, ch.resolvedLevel)
        assertEquals("单日课表", ch.levelLabel)
    }

    @Test fun parsedChange_carriesNormalizedLevel() {
        val two = listOf(plan("P1", "A"), plan("P2", "C"))
        val explicit = AiCoachEngine.CoachChange(type = "add_plans", title = "阶段计划", why = "w", plans = two, level = "阶段计划")
        assertEquals(AiCoachEngine.LEVEL_PHASE, explicit.resolvedLevel)
        assertEquals("阶段计划", explicit.levelLabel)
        val invalid = AiCoachEngine.CoachChange(type = "add_plans", title = "x", why = "w", plans = two, level = "unknown")
        assertEquals(AiCoachEngine.LEVEL_PHASE, invalid.resolvedLevel)
    }
}
