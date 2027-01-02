package com.personal.fitlog.core

import com.personal.fitlog.core.coach.AiCoachEngine
import com.personal.fitlog.core.coach.AiTargetAdvisor
import com.personal.fitlog.core.coach.FitCommandBus
import com.personal.fitlog.model.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class V2140FeatureTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun samplePlan(id: String = "p_ai_1", name: String = "AI 推日") = WorkoutPlan(
        id = id, name = name, phase = "CUSTOM", code = "A", isCustom = true,
        exercises = listOf(
            PlanExercise(id = "e1", name = "坐姿器械推胸", libId = "0577", sets = 3, minReps = 8, maxReps = 12, weightKg = 20.0, restSec = 90)
        )
    )

    private fun baseState(): AppState {
        val p = WorkoutPlan(
            id = "p0", name = "原有推日", phase = "P1", code = "A",
            exercises = listOf(PlanExercise(id = "e0", name = "俯卧撑", libId = "0662", sets = 3, minReps = 8, maxReps = 15))
        )
        return AppState(
            activePhase = "P1", selectedPlanId = "p0", plans = listOf(p),
            draft = FitCommandBus.draftForPlan(p)
        )
    }

    private fun addChange() = AiCoachEngine.CoachChange(
        type = "add_plans", title = "AI 推日方案", why = "按你的目标与场地安排",
        plans = listOf(samplePlan())
    )

    @Test
    fun addPlans_isNotAutoApplied_andRequiresExplicitBusApply_withPersistentUndo() {
        val s0 = baseState()
        // Before any apply: no changes to plans (UI must not auto-write)
        assertEquals(1, s0.plans.size)
        assertNull(s0.lastAiUndo)

        val res = FitCommandBus.apply(s0, listOf(addChange()), applyKey = "msg1:0:add", label = "AI 推日方案", nowMs = 1000L)
        assertTrue(res.applied)
        assertEquals(2, res.newState.plans.size)
        assertTrue(res.newState.plans.any { it.name.contains("AI 推日") })
        assertEquals(1, res.addedPlanIds.size)
        assertEquals(1, res.addedPlanRefs.size)
        assertNotNull(res.newState.lastAiUndo)
        // Input state must not be mutated
        assertEquals(1, s0.plans.size)

        // Same applyKey is idempotent
        val dup = FitCommandBus.apply(res.newState, listOf(addChange()), applyKey = "msg1:0:add", nowMs = 2000L)
        assertFalse(dup.applied)
        assertTrue(dup.alreadyApplied)
        assertEquals(2, dup.newState.plans.size)

        // Undo record survives JSON round-trip (app restart)
        val raw = json.encodeToString(AppState.serializer(), res.newState)
        val restored = json.decodeFromString(AppState.serializer(), raw)
        assertEquals("msg1:0:add", restored.lastAiUndo?.applyKey)
        val undone = FitCommandBus.undo(restored)!!
        assertEquals(1, undone.plans.size)
        assertEquals("p0", undone.plans.first().id)
        assertEquals("P1", undone.activePhase)
        assertNull(undone.lastAiUndo)
    }

    @Test
    fun updatePlans_preservesCheckedDraft_andUndoRestoresBothPlanAndDraft() {
        val s0 = baseState()
        val draft = s0.draft!!.copy(exercises = s0.draft.exercises.map { ex -> ex.copy(sets = ex.sets.mapIndexed { i, st -> if (i == 0) st.copy(done = true, reps = 12) else st }) })
        val withChecked = s0.copy(draft = draft)
        val newP = samplePlan(id = "p0", name = "改后推日")
        val ch = AiCoachEngine.CoachChange(type = "update_plans", title = "修改推日", why = "调整动作", plans = listOf(newP), targetPlanId = "p0")
        val res = FitCommandBus.apply(withChecked, listOf(ch), applyKey = "msg2:0:update", nowMs = 3000L)
        assertTrue(res.applied)
        assertEquals("改后推日", res.newState.plans.first().name)
        // checked draft must be preserved untouched
        assertTrue(res.newState.draft!!.exercises.first().sets.first().done)
        val undone = FitCommandBus.undo(res.newState)!!
        assertEquals("原有推日", undone.plans.first().name)
        assertTrue(undone.draft!!.exercises.first().sets.first().done)
    }

    @Test
    fun parseCoachOptions_andOfflineOptions_areClickableReplyChoicesOnly() {
        val raw = """{"summary":"今天给你几个方向","analysis":"请选择","changes":[],"nutritionTips":[],"options":[{"label":"推日","prompt":"帮我制定推日计划","kind":"reply"},{"label":"恢复","prompt":"今天做恢复拉伸"},{"label":""}]}"""
        val out = AiCoachEngine.parseAndValidate(raw, emptyList())
        assertTrue(out.ok)
        val opts = out.proposal!!.options
        assertEquals(2, opts.size)
        assertEquals("推日", opts[0].label)
        assertEquals("帮我制定推日计划", opts[0].prompt)
        assertEquals("恢复", opts[1].label)
        assertEquals("今天做恢复拉伸", opts[1].prompt)
        assertTrue(AiCoachEngine.buildSystemPrompt("SKILL").contains("AI 可点选项规则"))

        val off = AiCoachEngine.offlineProposal(AppState(), emptyList(), "今天练什么", 1000L)
        assertTrue(off.options.isNotEmpty())
        assertTrue(off.options.any { it.label.contains("推日") })
        assertTrue(off.options.all { it.kind == "reply" })
    }

    @Test
    fun applyKey_isIdempotentWhileApplied_andReopensAfterExplicitUndo() {
        val s0 = baseState()
        val r1 = FitCommandBus.apply(s0, listOf(addChange()), applyKey = "k1", nowMs = 100L)
        assertTrue(r1.applied)
        assertTrue(r1.newState.appliedAiKeys.contains("k1"))
        // duplicate tap / duplicate confirmation while still applied must be rejected even after JSON round-trip
        val restored = json.decodeFromString(AppState.serializer(), json.encodeToString(AppState.serializer(), r1.newState))
        val dup = FitCommandBus.apply(restored, listOf(addChange()), applyKey = "k1", nowMs = 150L)
        assertFalse(dup.applied)
        assertTrue(dup.alreadyApplied)
        assertEquals(2, dup.newState.plans.size)

        // explicit undo restores before-state and reopens the card for re-apply
        val undone = FitCommandBus.undo(r1.newState)!!
        assertEquals(1, undone.plans.size)
        assertFalse(undone.appliedAiKeys.contains("k1"))
        assertNull(undone.lastAiUndo)
        val reapply = FitCommandBus.apply(undone, listOf(addChange()), applyKey = "k1", nowMs = 200L)
        assertTrue(reapply.applied)
        assertEquals(2, reapply.newState.plans.size)

        // manual edit after apply (simulated by clearing lastAiUndo but keeping applied keys) still blocks stale re-apply
        val afterManual = reapply.newState.copy(lastAiUndo = null)
        val stale = FitCommandBus.apply(afterManual, listOf(addChange()), applyKey = "k1", nowMs = 300L)
        assertFalse(stale.applied)
        assertTrue(stale.alreadyApplied)
    }

    @Test
    fun reconcileAfterUpdate_clearsStaleUndoOnManualPlanOrDraftEdit_only() {
        val s0 = baseState()
        val applied = FitCommandBus.apply(s0, listOf(addChange()), applyKey = "k2", nowMs = 400L).newState
        // unrelated update (e.g. logging a meal / settings) keeps the undo slot
        val mealOnly = applied.copy(settings = applied.settings.copy(aiTrialRemainingFen = 0.42))
        val kept = FitCommandBus.reconcileAfterUpdate(applied, mealOnly)
        assertNotNull(kept.lastAiUndo)
        // manual plan edit after apply clears undo so old snapshot cannot overwrite it
        val manualPlans = applied.copy(plans = applied.plans.dropLast(1))
        assertNull(FitCommandBus.reconcileAfterUpdate(applied, manualPlans).lastAiUndo)
        // starting a workout (draft change: a set marked done) clears undo too
        val progressed = applied.copy(draft = applied.draft?.copy(exercises = applied.draft.exercises.map { ex ->
            ex.copy(sets = ex.sets.mapIndexed { i, st -> if (i == 0) st.copy(done = true) else st })
        }))
        assertNull(FitCommandBus.reconcileAfterUpdate(applied, progressed).lastAiUndo)
        // restore strips undo
        assertNull(FitCommandBus.stripUndoForRestore(applied).lastAiUndo)
    }

    @Test
    fun ownApiUsageMath_estimatesCostOnlyWhenPricesSet_andFormatsTokens() {
        assertEquals(0.0, com.personal.fitlog.ai.AiUsageMath.costYuan(1_000_000, 1_000_000, 0.0, 0.0), 0.0001)
        // 2 元/百万输入 + 8 元/百万输出：50 万输入 + 10 万输出 = 1.0 + 0.8 = 1.8 元
        assertEquals(1.8, com.personal.fitlog.ai.AiUsageMath.costYuan(500_000, 100_000, 2.0, 8.0), 0.0001)
        assertEquals("0.0123", com.personal.fitlog.ai.AiUsageMath.formatYuan(0.01234))
        assertEquals("12.30", com.personal.fitlog.ai.AiUsageMath.formatYuan(12.3))
        assertEquals("12.3k", com.personal.fitlog.ai.AiUsageMath.formatTokens(12_345))
        assertEquals("1.50M", com.personal.fitlog.ai.AiUsageMath.formatTokens(1_500_000))
        val s = AppSettings(aiUsageCalls = 2, aiUsagePromptTokens = 500_000, aiUsageCompletionTokens = 100_000, aiPriceInputYuanPerM = 2.0, aiPriceOutputYuanPerM = 8.0)
        assertTrue(com.personal.fitlog.ai.AiUsageMath.shortSummary(s).contains("¥1.80"))
        val raw = json.encodeToString(AppSettings.serializer(), s)
        val back = json.decodeFromString(AppSettings.serializer(), raw)
        assertEquals(500_000L, back.aiUsagePromptTokens)
        assertEquals(1.8, com.personal.fitlog.ai.AiUsageMath.costYuan(back.aiUsagePromptTokens, back.aiUsageCompletionTokens, back.aiPriceInputYuanPerM, back.aiPriceOutputYuanPerM), 0.0001)
    }

    @Test
    fun targetAdvisor_missingInputs_blocksSuggestionUntilAssessmentComplete() {
        val empty = AppState()
        val miss0 = AiTargetAdvisor.missingInputs(empty)
        assertTrue(miss0.any { it.contains("主要目标") })
        assertTrue(miss0.any { it.contains("训练经验") })
        assertTrue(miss0.any { it.contains("伤病") })
        assertTrue(miss0.any { it.contains("饮食偏好") })
        assertTrue(miss0.any { it.contains("日常活动量") })
        assertTrue(miss0.any { it.contains("体重") })

        val complete = UserProfile(
            gender = "male", heightCm = 175.0, age = 26, goalTypes = listOf("减脂", "增肌"),
            trainingLevel = "新手", weeklyDays = 3, trainingPlace = "居家哑铃",
            injuryNote = "无", dietPreference = "无", eveningSnack = "水果",
            dailyActivity = "久坐办公", sleepQuality = "一般", dietContext = "外卖为主",
            assessmentDone = true
        )
        val st = AppState(userProfile = complete, bodyScans = listOf(BodyScan(id = "s", date = "2027-01-01", weightKg = 70.0)))
        assertTrue(AiTargetAdvisor.missingInputs(st).isEmpty())
    }
}
