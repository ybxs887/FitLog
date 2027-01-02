package com.personal.fitlog.core

import com.personal.fitlog.core.ai.MultimodalDraftGuard
import com.personal.fitlog.core.ai.MealDraft
import com.personal.fitlog.core.ai.BodyScanDraft
import com.personal.fitlog.core.coach.AiCoachEngine
import com.personal.fitlog.core.coach.SavedCoachMsg
import com.personal.fitlog.core.knowledge.KnowledgePack
import com.personal.fitlog.core.knowledge.KnowledgeSearch
import com.personal.fitlog.core.coach.CoachOfflinePlanner
import com.personal.fitlog.model.*
import kotlinx.serialization.json.Json
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class V2150Ai3FeatureTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun aiMemories_enterContextAllowlistCapped_andPromptHasRule() {
        val memories = (1..15).map { i -> AiMemoryItem(id = "m$i", text = "偏好$i：乳糖不耐，牛奶换无糖酸奶" + "x".repeat(120), tag = "饮食", createdAtMs = i.toLong()) }
        val st = AppState(
            userProfile = UserProfile(nickname = "私有昵称ABC", heightCm = 175.0),
            aiMemories = memories,
            settings = AppSettings(aiKey = "sk-secret-should-not-leak")
        )
        val ctx = JSONObject(AiCoachEngine.buildContextSummary(st, null, 1000L))
        val arr = ctx.getJSONArray("aiMemories")
        assertEquals(12, arr.length()) // allowlist cap per request
        assertTrue(arr.getJSONObject(0).getString("text").length <= 100)
        assertEquals("饮食", arr.getJSONObject(0).getString("tag"))
        assertFalse(ctx.toString().contains("私有昵称ABC"))
        assertFalse(ctx.toString().contains("sk-secret-should-not-leak"))
        val prompt = AiCoachEngine.buildSystemPrompt("SKILL")
        assertTrue(prompt.contains("aiMemories"))
        assertTrue(prompt.contains("长期偏好"))
        assertTrue(prompt.contains("敏感信息"))
    }

    @Test
    fun sanitizeFinite_trimsFiltersAndCapsMemories() {
        val many = (1..40).map { i -> AiMemoryItem(id = "id$i", text = "  备注$i " + "x".repeat(150), tag = "训练") } +
            AiMemoryItem(id = "blank", text = "   ", tag = "饮食") +
            AiMemoryItem(id = "", text = "no id", tag = "饮食")
        val s = AppState(aiMemories = many)
        val clean = LogicV2.sanitizeFinite(s)
        assertEquals(30, clean.aiMemories.size)
        assertTrue(clean.aiMemories.all { it.id.isNotBlank() && it.text.isNotBlank() && it.text.length <= 100 })
        assertTrue(clean.aiMemories[0].text.startsWith("备注1"))
    }

    @Test
    fun coachMessage_blocksAndFeedback_surviveSerialization() {
        val m = SavedCoachMsg(
            role = "coach", text = "示例回答", timeMs = 1234L,
            blocks = listOf(
                AiBlock.evidence(listOf("[kb2_recomp] 减脂+增肌同时进行 · 专家共识/综述"), title = "知识库引用（离线 RAG）", modelLabel = "离线 RAG · 公共额度 AI"),
                AiBlock.mealDraft("餐食草稿", listOf("鸡胸饭 600 kcal"))
            ),
            feedback = -1, feedbackAtMs = 5678L
        )
        val raw = json.encodeToString(SavedCoachMsg.serializer(), m)
        val back = json.decodeFromString(SavedCoachMsg.serializer(), raw)
        assertEquals(m, back)
        assertEquals(-1, back.feedback)
        assertEquals(2, back.blocks.size)
        // old history JSON without new fields still decodes with safe defaults
        val legacy = """{"role":"coach","text":"旧消息","timeMs":1}"""
        val old = json.decodeFromString(SavedCoachMsg.serializer(), legacy)
        assertTrue(old.blocks.isEmpty())
        assertEquals(0, old.feedback)
    }

    @Test
    fun ragAnswer_linesCarryValidChunkIds() {
        // uses the bundled pack loaded by KnowledgePackTest too; here decode directly to keep test self-contained
        val pack = json.decodeFromString(KnowledgePack.serializer(), java.io.File("src/main/assets/knowledge_pack.json").readText(Charsets.UTF_8))
        val ans = KnowledgeSearch.ragAnswer(pack, "减脂和增肌能同时进行吗 身体重组", limit = 5)
        assertTrue(ans.summaryLines.isNotEmpty())
        val ids = ans.hits.map { it.entry.id }.toSet()
        ans.summaryLines.forEach { line ->
            val m = Regex("\\[([^\\]]+)]").find(line)
            assertNotNull("citation missing in $line", m)
            assertTrue("citation ${m!!.groupValues[1]} not in hits $ids", m.groupValues[1] in ids)
        }
    }

    @Test
    fun multimodalDraft_requiresEditableValidDraftAndExplicitConfirm() {
        val valid = MealDraft(name = "鸡胸肉饭", kcal = 600.0, proteinG = 40.0, carbG = 70.0, fatG = 14.0, slotId = "lunch")
        assertTrue(MultimodalDraftGuard.validateMealDraft(valid).isEmpty())
        assertFalse("draft must not write before confirm", MultimodalDraftGuard.canWriteMeal(valid, userConfirmed = false))
        assertTrue(MultimodalDraftGuard.canWriteMeal(valid, userConfirmed = true))

        val macroMismatch = valid.copy(proteinG = 100.0, carbG = 200.0, fatG = 80.0) // macro kcal far above 600
        assertTrue(MultimodalDraftGuard.validateMealDraft(macroMismatch).any { it.contains("差异过大") })
        assertFalse(MultimodalDraftGuard.canWriteMeal(macroMismatch, userConfirmed = true))

        val bad = valid.copy(name = "   ", kcal = -10.0, proteinG = -1.0)
        assertTrue(MultimodalDraftGuard.validateMealDraft(bad).size >= 2)
        val clamped = MultimodalDraftGuard.sanitizeMealDraft(MealDraft("  x  ", 99999.0, 9999.0, 9999.0, -5.0))
        assertEquals("x", clamped.name)
        assertEquals(5000.0, clamped.kcal, 0.001)
        assertEquals(500.0, clamped.proteinG, 0.001)
        assertEquals(0.0, clamped.fatG, 0.001)

        val block = MultimodalDraftGuard.mealDraftBlock(valid, slotLabel = "午餐")
        assertEquals(AiBlock.TYPE_MEAL_DRAFT, block.type)
        assertTrue(block.modelLabel.contains("草稿"))
        assertTrue(block.evidence.any { it.contains("确认前不会写入") })
        assertTrue(block.evidence.any { it.contains("600 kcal") })

        val body = BodyScanDraft(date = "2027-01-06", weightKg = 70.0, bodyFatPct = 18.0, skeletalMuscleKg = 32.0)
        assertTrue(MultimodalDraftGuard.validateBodyScanDraft(body).isEmpty())
        assertFalse(MultimodalDraftGuard.canWriteBodyScan(body, userConfirmed = false))
        assertTrue(MultimodalDraftGuard.canWriteBodyScan(body, userConfirmed = true))
        assertTrue(MultimodalDraftGuard.validateBodyScanDraft(body.copy(date = "2027/01/06", weightKg = 500.0)).size >= 2)
        assertTrue(MultimodalDraftGuard.validateBodyScanDraft(BodyScanDraft(date = "2027-01-06")).isNotEmpty())
        val bblock = MultimodalDraftGuard.bodyDraftBlock(body)
        assertTrue(bblock.evidence.any { it.contains("确认前不会写入") })
    }
}
