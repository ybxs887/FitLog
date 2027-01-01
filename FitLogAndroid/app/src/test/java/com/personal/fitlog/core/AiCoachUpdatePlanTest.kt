package com.personal.fitlog.core.coach

import com.personal.fitlog.core.Engine
import com.personal.fitlog.model.*
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class AiCoachUpdatePlanTest {
    private val json = Json { ignoreUnknownKeys = true }
    private fun lib(): List<LibraryExercise> =
        json.decodeFromString(ListSerializer(LibraryExercise.serializer()), File("src/main/assets/exercises.json").readText(Charsets.UTF_8))

    @Test
    fun structureAnalysis_splitsInlineCircledNumbersAndNeverSplitsDecimals() {
        // Reproduce exact inline ①... ②... wall-of-text pattern from user's screenshot
        val userLike = "① 频率：28天共7次，前两周5次/2次、近两周基本空白，是「冲几天再断档」模式；稳定性比总数关键，建议回到每周3~4次可长期执行的节奏。 ② 推拉平衡：推24组 vs 拉8组，约3:1；久坐含胸人群应把推:拉做到1:1或拉略多。 ③ 饮食恢复：蛋白偏低，先把每天蛋白补到目标区间。"
        val lines = AiCoachEngine.structureAnalysisLines(userLike)
        assertEquals(3, lines.size)
        assertTrue(lines[0].startsWith("① 频率："))
        assertTrue(lines[1].startsWith("② 推拉平衡："))
        assertTrue(lines[2].startsWith("③ 饮食恢复："))

        // Decimal safety: 2.5kg, 1.5h, 7.5h must NOT be split
        val dec = "1. 力量进阶：重量按2.5kg逐步加，组间休1.5分钟。\n2. 恢复：睡眠保证7.5小时，每周练3.5小时。".replace("\\n", "\n")
        val dl = AiCoachEngine.structureAnalysisLines(dec)
        assertEquals(2, dl.size)
        assertTrue(dl[0].contains("2.5kg") && dl[0].contains("1.5分钟"))
        assertTrue(dl[1].startsWith("2. 恢复") && dl[1].contains("7.5小时"))

        // Skill v2 format (newline separated) stays intact
        val skillFmt = "1. 训练频率：每周3次。\n2. 推拉平衡：拉偏少。"
        assertEquals(listOf("1. 训练频率：每周3次。", "2. 推拉平衡：拉偏少。"), AiCoachEngine.structureAnalysisLines(skillFmt))
    }

    private fun twoExistingPlans(libItems: List<LibraryExercise>): List<WorkoutPlan> {
        val e0 = libItems[0]; val e1 = libItems[1]; val e2 = libItems[2]
        fun pe(peId: String, le: LibraryExercise, sets: Int = 3, kg: Double = 20.0) = PlanExercise(
            id = peId, name = le.name, libId = le.id, sets = sets, minReps = 8, maxReps = 12, weightKg = kg, stepKg = 2.5, restSec = 90, pattern = le.pattern
        )
        return listOf(
            WorkoutPlan(id = "plan_A_id", name = "A 上肢推", phase = "P1", code = "A", exercises = listOf(pe("pe1", e0), pe("pe2", e1)), isCustom = false),
            WorkoutPlan(id = "plan_B_id", name = "B 上肢拉", phase = "P1", code = "B", exercises = listOf(pe("pe3", e2)), isCustom = false)
        )
    }

    @Test
    fun updatePlan_resolvesTargetByIdAndPreservesIdPhaseCodeAndIsCustomMetadata() {
        val items = lib().filter { it.trainingType == "strength" }.take(4)
        val existing = twoExistingPlans(items)
        val targetLib = items[2]
        val raw = """
            建议把 A 上肢推多做 1 组并加重。
            ```json
            {
              "summary": "只修改 A 上肢推",
              "analysis": "1. 容量：推类偏少，给 A 加一组。",
              "changes": [
                {
                  "type": "update_plans",
                  "targetPlanId": "plan_A_id",
                  "title": "修改 A 上肢推",
                  "why": "推类正式组偏少，补足单套容量",
                  "plans": [
                    { "name": "A 上肢推", "exercises": [
                      {"libId": "${items[0].id}", "sets": 4, "minReps": 8, "maxReps": 12, "weightKg": 22.5, "restSec": 90},
                      {"libId": "${targetLib.id}", "sets": 3, "minReps": 10, "maxReps": 15, "weightKg": 8, "restSec": 60}
                    ] }
                  ]
                }
              ]
            }
            ```
        """.trimIndent()
        val out = AiCoachEngine.parseAndValidate(raw, lib(), nowMs = 123456L, existingPlans = existing)
        assertTrue("errors=${out.errors}", out.ok)
        val ch = out.proposal!!.changes.first()
        assertEquals("update_plans", ch.type)
        assertEquals("plan_A_id", ch.targetPlanId)
        assertEquals(1, ch.plans.size)
        val updated = ch.plans.first()
        assertEquals("plan_A_id", updated.id) // exact ID preserved so replace hits only this one
        assertEquals("P1", updated.phase)     // original phase preserved
        assertEquals("A", updated.code)       // original rotation code preserved
        assertTrue(updated.userModified)
        assertEquals(4, updated.exercises[0].sets)
        assertEquals(22.5, updated.exercises[0].weightKg, 0.001)

        // Context summary now exposes plan IDs for update_plans targeting
        val st = AppState(plans = existing)
        val ctx = JSONObject(AiCoachEngine.buildContextSummary(st, null))
        val cp = ctx.getJSONArray("currentPlans")
        assertEquals("plan_A_id", cp.getJSONObject(0).getString("id"))
        assertTrue(cp.getJSONObject(0).getString("exercisesDetail").isNotBlank())
    }

    @Test
    fun updatePlan_rejectsUnknownTargetMultiPlansAndPromptInjection() {
        val items = lib().filter { it.trainingType == "strength" }.take(3)
        val existing = twoExistingPlans(items)
        val exJson = """{"libId": "${items[0].id}", "sets": 3, "minReps": 8, "maxReps": 12, "weightKg": 15}"""
        fun wrap(type: String, tpId: String, plansJson: String) = """```json
        {"summary":"t","analysis":"a","changes":[{"type":"$type","targetPlanId":"$tpId","title":"t","why":"理由充分","plans":[$plansJson]}]}
        ```""".trimIndent()

        assertFalse(AiCoachEngine.parseAndValidate(wrap("update_plans", "missing_id_xyz", """{"name":"A 上肢推","exercises":[$exJson,$exJson]}"""), lib(), existingPlans = existing).ok)
        // Blank targetPlanId with exact matching name IS allowed (explicit fallback rule)
        assertTrue(AiCoachEngine.parseAndValidate(wrap("update_plans", "", """{"name":"A 上肢推","exercises":[$exJson,$exJson]}"""), lib(), existingPlans = existing).ok)
        assertFalse(AiCoachEngine.parseAndValidate(wrap("update_plans", "plan_A_id", """{"name":"A 上肢推","exercises":[$exJson,$exJson]},{"name":"B 上肢拉","exercises":[$exJson,$exJson]}"""), lib(), existingPlans = existing).ok)
        // Non-whitelisted destructive types still rejected
        assertFalse(AiCoachEngine.parseAndValidate(wrap("delete_history", "", """{"name":"x","exercises":[$exJson,$exJson]}"""), lib(), existingPlans = existing).ok)
    }

    @Test
    fun diffPlanLines_reportsAddRemoveAndDoseChangesClearly() {
        val items = lib().filter { it.trainingType == "strength" }.take(3)
        val old = twoExistingPlans(items).first()
        val extra = PlanExercise(id = "px", name = items[2].name, libId = items[2].id, sets = 3, minReps = 10, maxReps = 12, weightKg = 12.0, pattern = items[2].pattern)
        val adjustedFirst = old.exercises[0].copy(sets = 4, weightKg = 22.5)
        val new = old.copy(exercises = listOf(adjustedFirst, extra)) // removed old[1], kept+changed old[0], added extra
        val diff = AiCoachEngine.diffPlanLines(old, new)
        assertTrue(diff.joinToString("\n"), diff.any { it.contains("− 移除：${old.exercises[1].name}") })
        assertTrue(diff.any { it.contains("+ 新增：${extra.name}") })
        assertTrue(diff.any { it.contains("~ 调整：") && it.contains("22.5") })
    }

    @Test
    fun structureAnalysisLines_splitsCircledDigitsStripsMarkdownAndKeepsDecimalsIntact() {
        val raw = "整体建议：① **减量原因**：肩前束紧张，先把推胸降 2.5kg。② 恢复安排：保持 1.5 倍体重以下的负重，组间休息 90 秒；3、睡眠保证 7.5 小时"
        val lines = AiCoachEngine.structureAnalysisLines(raw)
        assertEquals("Expected 4 structured lines, got $lines", 4, lines.size)
        assertTrue(lines.any { it.startsWith("整体建议：") })
        assertTrue(lines.any { it.startsWith("①") && it.contains("减量原因") && !it.contains("*") })
        assertTrue(lines.any { it.startsWith("②") && it.contains("1.5 倍体重") })
        assertTrue(lines.any { it.startsWith("3、") && it.contains("7.5 小时") })
    }
}
