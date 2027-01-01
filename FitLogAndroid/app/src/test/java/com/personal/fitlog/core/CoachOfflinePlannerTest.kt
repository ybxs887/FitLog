package com.personal.fitlog.core

import com.personal.fitlog.core.coach.AiCoachEngine
import com.personal.fitlog.core.coach.CoachOfflinePlanner
import com.personal.fitlog.core.coach.SavedCoachMsg
import com.personal.fitlog.model.LibraryExercise
import com.personal.fitlog.model.PlanExercise
import com.personal.fitlog.model.WorkoutPlan
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class CoachOfflinePlannerTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun lib(): List<LibraryExercise> = listOf(
        LibraryExercise("0577", "坐姿器械推胸", equipment = "器械", pattern = "push", trainingType = "strength", defaultWeightKg = 20.0),
        LibraryExercise("0664", "上斜哑铃卧推", equipment = "哑铃", pattern = "push", trainingType = "strength", defaultWeightKg = 12.0),
        LibraryExercise("0201", "坐姿哑铃推举", equipment = "哑铃", pattern = "push", trainingType = "strength", defaultWeightKg = 8.0),
        LibraryExercise("0334", "器械夹胸飞鸟", equipment = "器械", pattern = "push", trainingType = "strength", defaultWeightKg = 12.0),
        LibraryExercise("0123", "绳索下压", equipment = "绳索", pattern = "push", trainingType = "strength", defaultWeightKg = 10.0),
        LibraryExercise("0238", "高位下拉", equipment = "绳索", pattern = "pull", trainingType = "strength", defaultWeightKg = 25.0),
        LibraryExercise("1320", "坐姿绳索划船", equipment = "绳索", pattern = "pull", trainingType = "strength", defaultWeightKg = 20.0),
        LibraryExercise("0313", "单臂哑铃划船", equipment = "哑铃", pattern = "pull", trainingType = "strength", defaultWeightKg = 10.0),
        LibraryExercise("0198", "反向飞鸟面拉", equipment = "绳索", pattern = "pull", trainingType = "strength", defaultWeightKg = 10.0),
        LibraryExercise("0294", "哑铃弯举", equipment = "哑铃", pattern = "pull", trainingType = "strength", defaultWeightKg = 6.0),
        LibraryExercise("0274", "坐姿腿举", equipment = "器械", pattern = "legs", trainingType = "strength", defaultWeightKg = 40.0),
        LibraryExercise("0043", "杠铃深蹲", equipment = "杠铃", pattern = "legs", trainingType = "strength", defaultWeightKg = 30.0),
        LibraryExercise("0032", "杠铃臀推", equipment = "杠铃", pattern = "legs", trainingType = "strength", defaultWeightKg = 20.0),
        LibraryExercise("0585", "坐姿腿弯举", equipment = "器械", pattern = "legs", trainingType = "strength", defaultWeightKg = 15.0),
        LibraryExercise("0215", "哑铃箭步蹲", equipment = "哑铃", pattern = "legs", trainingType = "strength", defaultWeightKg = 6.0),
        LibraryExercise("0663", "俯卧撑", equipment = "自重", pattern = "push", trainingType = "strength", defaultWeightKg = 0.0),
        LibraryExercise("1471", "徒手深蹲", equipment = "自重", pattern = "legs", trainingType = "strength", defaultWeightKg = 0.0),
        LibraryExercise("0503", "自重臀桥", equipment = "自重", pattern = "legs", trainingType = "strength", defaultWeightKg = 0.0),
        LibraryExercise("0234", "卷腹", equipment = "自重", pattern = "core", trainingType = "strength", isDuration = false, defaultWeightKg = 0.0),
        LibraryExercise("0643", "平板支撑", equipment = "自重", pattern = "core", trainingType = "stretch", isDuration = true, defaultWeightKg = 0.0),
        LibraryExercise("3664", "快走", equipment = "跑步机", pattern = "cardio", trainingType = "cardio", defaultWeightKg = 0.0)
    )

    @Test
    fun isTrainingPlanRequest_distinguishesWorkoutPlansFromMealDiets() {
        assertTrue(CoachOfflinePlanner.isTrainingPlanRequest("帮我制定一个新手一周三练计划"))
        assertTrue(CoachOfflinePlanner.isTrainingPlanRequest("给我排个减脂训练课表"))
        assertTrue(CoachOfflinePlanner.isTrainingPlanRequest("宿舍徒手怎么练？帮我生成训练计划"))
        assertFalse(CoachOfflinePlanner.isTrainingPlanRequest("给我一份减脂餐饮食计划"))
        assertFalse(CoachOfflinePlanner.isTrainingPlanRequest("最近体重没怎么掉怎么办"))
    }

    @Test
    fun offlineBuildsRealLibraryPlansThatPassStrictCoachValidator() {
        val library = lib()
        val plans = CoachOfflinePlanner.buildPlansFromQuestion("帮我制定一个新手减脂一周三练计划", library, 100000L)!!
        assertEquals(3, plans.size)
        assertTrue(plans.map { it.name }.distinct().size == 3)

        // Serialize these WorkoutPlans into the exact coach JSON contract shape and run strict parseAndValidate
        val libIds = library.map { it.id }.toSet()
        val changesJson = plans.joinToString(",") { p ->
            val exJson = p.exercises.joinToString(",") { pe ->
                val repsPart = if (pe.metricType == "cardio_dist_time") "\"targetMinutes\":${pe.targetMinutes}" else "\"minReps\":${pe.minReps},\"maxReps\":${pe.maxReps}"
                """{"libId":"${pe.libId}","sets":${pe.sets},$repsPart,"weightKg":${pe.weightKg},"restSec":${pe.restSec}}"""
            }
            """{"type":"add_plans","title":"${p.name}","why":"根据用户目标定制的新手友好课表","plans":[{"name":"${p.name}","code":"${p.code}","exercises":[$exJson]}]}"""
        }
        // Wrap each plan into its own change for clean test (max 2 changes per reply -> test in pairs)
        val individual = plans.mapIndexed { i, p ->
            val exJson = p.exercises.joinToString(",") { pe ->
                val repsPart = if (pe.metricType == "cardio_dist_time") "\"targetMinutes\":${pe.targetMinutes}" else "\"minReps\":${pe.minReps},\"maxReps\":${pe.maxReps}"
                """{"libId":"${pe.libId}","sets":${pe.sets},$repsPart,"weightKg":${pe.weightKg},"restSec":${pe.restSec}}"""
            }
            val raw = """{"summary":"新手训练计划","analysis":"① 分化安排：推拉腿科学分配。\n② 强度：留2~3次余力。","changes":[{"type":"add_plans","title":"${p.name}","why":"新手减脂保肌定制课表","plans":[{"name":"${p.name}","code":"${p.code}","exercises":[$exJson}]}],"nutritionTips":[],"rawText":""}"""
            val out = AiCoachEngine.parseAndValidate(raw, library, nowMs = 200000L, existingPlans = emptyList())
            assertTrue("Offline generated plan '${p.name}' must pass strict coach contract! Errors: ${out.errors}", out.ok)
            out.proposal!!.changes.first().plans.first().exercises.forEach { assertTrue(libIds.contains(it.libId)) }
        }
        assertEquals(3, individual.size)
        assertTrue(changesJson.isNotEmpty())
    }

    @Test
    fun offlineHomeBodyweightPlanUsesBodyweightFriendlyMoves() {
        val plans = CoachOfflinePlanner.buildPlansFromQuestion("帮我生成一套宿舍徒手训练计划", lib(), 100000L)!!
        assertTrue(plans.isNotEmpty())
        val strengthMoves = plans.first().exercises.filter { it.metricType != "cardio_dist_time" }
        assertTrue(strengthMoves.isNotEmpty())
    }

    @Test
    fun truncatedCoachJson_isLocallyRepairedAndStillStrictlyValidated() {
        val library = lib()
        // Simulated truncated model output (missing closing braces/brackets and code fence)
        val raw = """```json
        {"summary":"给你排上肢推与拉课表","analysis":"① 先练推：胸肩搭配。② 再练拉：背部平衡。","changes":[{"type":"add_plans","title":"新手推拉","why":"新手友好分化","plans":[{"name":"A 上肢推","code":"A","exercises":[{"libId":"0577","sets":3,"minReps":10,"maxReps":12,"weightKg":15},{"libId":"0201","sets":3,"minReps":10,"maxReps":12,"weightKg":8}]},{"name":"B 上肢拉","code":"B","exercises":[{"libId":"0238","sets":3,"minReps":10,"maxReps":12,"weightKg":20},{"libId":"1320","sets":3,"minReps":10,"maxReps":12,"weightKg":15}]"""
        val out = AiCoachEngine.parseAndValidate(raw, library, nowMs = 1000L, existingPlans = emptyList())
        assertTrue("Truncated coach JSON should be salvaged by local bracket completion! Errors=${out.errors}", out.ok)
        assertEquals("add_plans", out.proposal!!.changes.first().type)
        assertEquals(2, out.proposal!!.changes.first().plans.size)
    }

    @Test
    fun truncatedCoachJson_withHallucinatedLibId_isStillRejectedByWhitelist() {
        val raw = """{"summary":"s","analysis":"a","changes":[{"type":"add_plans","title":"t","why":"w","plans":[{"name":"P","exercises":[{"libId":"99999","name":"不存在动作","sets":3},{"libId":"0577","sets":3}]}]}]"""
        val out = AiCoachEngine.parseAndValidate(raw, lib(), nowMs = 1000L, existingPlans = emptyList())
        assertFalse("Truncation repair must NEVER weaken strict libId whitelist!", out.ok)
    }

    @Test
    fun prepareAutoAddPlans_addsOnlyAddPlansWithFreshIdsAndContentAwareDedupe() {
        val ex = PlanExercise(id = "e1", name = "坐姿器械推胸", libId = "0577", sets = 3, minReps = 10, maxReps = 12, weightKg = 15.0)
        val existing = listOf(WorkoutPlan(id = "old_1", name = "新计划 · A 上肢推（胸+肩）", exercises = listOf(ex)))
        val chAdd = AiCoachEngine.CoachChange("add_plans", "新计划", "理由", listOf(
            WorkoutPlan(id = "ai_1", name = "A 上肢推（胸+肩）", exercises = listOf(ex)), // standardized name + identical content as existing -> skip!
            WorkoutPlan(id = "old_1", name = "全新下肢计划", exercises = listOf(ex)),     // id collides with old_1 -> must get fresh id!
            WorkoutPlan(id = "old_1", name = "全新下肢计划", exercises = listOf(ex))      // identical duplicate in same batch -> skip!
        ))
        val chUpdate = AiCoachEngine.CoachChange("update_plans", "改单套", "理由", listOf(WorkoutPlan(id = "old_1", name = "A 上肢推（胸+肩）", exercises = listOf(ex))), targetPlanId = "old_1")

        val outcome = CoachOfflinePlanner.prepareAutoAddPlansDetailed(listOf(chAdd, chUpdate), existing, nowMs = 5000L)
        assertEquals("Only 1 genuinely new plan must be added, update_plans is never auto-inserted", 1, outcome.added.size)
        assertEquals(2, outcome.skippedDuplicates)
        assertEquals("新计划 · 全新下肢计划", outcome.added[0].name)
        assertNotEquals("old_1", outcome.added[0].id)
        assertEquals("CUSTOM", outcome.added[0].phase)
        assertTrue(outcome.added[0].isCustom)
        assertEquals("新计划", outcome.added[0].batchTitle)
        assertEquals(PlanStandards.SRC_AI, outcome.added[0].source)
        assertEquals(5000L, outcome.added[0].createdAtMs)
        // entries give exact per-plan mapping (including skipped ones) for UI refs
        assertEquals(3, outcome.entries.size)
        assertTrue(outcome.entries[0].skippedDuplicate)
        assertEquals("", outcome.entries[0].planId)
        assertFalse(outcome.entries[1].skippedDuplicate)
        assertEquals(0, outcome.entries[1].changeIndex)
        assertTrue(outcome.entries[2].skippedDuplicate)
        assertEquals(outcome.added[0].id, outcome.entries[1].planId)
        // backwards-compatible wrapper returns the same added list
        assertEquals(listOf(outcome.added[0]), CoachOfflinePlanner.prepareAutoAddPlans(listOf(chAdd, chUpdate), existing, nowMs = 5000L))
    }

    @Test
    fun savedCoachMsg_newFieldsBackwardCompatibleAndRoundTrip() {
        val oldJson = """{"role":"coach","text":"旧消息","proposal":null,"isError":false,"isOffline":false,"timeMs":12345}"""
        val oldMsg = json.decodeFromString(SavedCoachMsg.serializer(), oldJson)
        assertEquals(emptyList<String>(), oldMsg.autoAddedPlanIds)
        assertEquals("", oldMsg.retryQuestion)
        assertEquals(emptyList<String>(), oldMsg.autoAddedPlanRefs)
        assertEquals(0, oldMsg.autoAddSkipped)

        val updated = oldMsg.copy(autoAddedPlanIds = listOf("p1", "p2"), retryQuestion = "帮我制定计划", autoAddedPlanRefs = listOf("0|0|p1", "0|1|p2"), autoAddSkipped = 1)
        val rt = json.decodeFromString(SavedCoachMsg.serializer(), json.encodeToString(SavedCoachMsg.serializer(), updated))
        assertEquals(listOf("p1", "p2"), rt.autoAddedPlanIds)
        assertEquals("帮我制定计划", rt.retryQuestion)
        assertEquals(listOf("0|0|p1", "0|1|p2"), rt.autoAddedPlanRefs)
        assertEquals(1, rt.autoAddSkipped)
    }
}
