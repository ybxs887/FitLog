package com.personal.fitlog.core

import com.personal.fitlog.core.coach.AiCoachEngine
import com.personal.fitlog.core.coach.FitCommandBus
import com.personal.fitlog.core.plugin.BuiltinMarket
import com.personal.fitlog.core.plugin.PluginLifecycle
import com.personal.fitlog.core.plugin.PluginValidator
import com.personal.fitlog.core.plugin.SduiActionBridge
import com.personal.fitlog.core.plugin.SduiComponent
import com.personal.fitlog.model.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class G4PluginActionsTest {
    private val planTargetJson = """{"title":"插件三练","why":"按插件方案安排推拉训练","plans":[{"name":"A 推","code":"A","exercises":[{"id":"e1","name":"坐姿器械推胸","libId":"0577","sets":3,"minReps":8,"maxReps":12,"weightKg":20,"restSec":90},{"id":"e2","name":"高位下拉","libId":"0238","sets":3,"minReps":8,"maxReps":12,"weightKg":25,"restSec":90}]}]}"""
    private val libIds = setOf("0577", "0238")

    private fun baseState(): AppState {
        val p = WorkoutPlan(id = "p0", name = "原有推日", phase = "P1", code = "A", exercises = listOf(
            PlanExercise(id = "e0", name = "坐姿器械推胸", libId = "0577", sets = 3, minReps = 8, maxReps = 12, weightKg = 20.0)
        ))
        return AppState(activePhase = "P1", selectedPlanId = "p0", plans = listOf(p), draft = FitCommandBus.draftForPlan(p))
    }

    @Test
    fun sduiPreviewAddPlans_noWriteUntilConfirm_thenFitCommandBusApplyAndUndo() {
        val st = baseState()
        val comp = SduiComponent(type = "button", id = "b_add", actionType = "preview_add_plans", actionLabel = "预览加入", actionTarget = planTargetJson)
        val pv = SduiActionBridge.preview(comp, "plugin_test", st, libIds, nowMs = 1000L)
        assertTrue(pv.ok)
        assertNotNull(pv.block)
        assertEquals(AiBlock.TYPE_PLAN_DIFF, pv.block!!.type)
        assertTrue(pv.block!!.evidence.any { it.contains("确认前不会写入") })
        assertNotNull(pv.change)
        assertEquals("add_plans", pv.change!!.type)
        assertEquals(1, st.plans.size) // preview never writes

        val res = SduiActionBridge.confirmPlan(st, pv, nowMs = 1000L)
        assertTrue(res.applied)
        assertEquals(2, res.newState.plans.size)
        assertTrue(res.newState.plans.any { it.name.contains("插件三练") })
        assertEquals(pv.applyKey, res.newState.lastAiUndo?.applyKey)
        // repeat confirm idempotent
        val dup = SduiActionBridge.confirmPlan(res.newState, pv, nowMs = 1100L)
        assertFalse(dup.applied)
        assertTrue(dup.alreadyApplied)
        assertEquals(2, dup.newState.plans.size)
        // persistent undo restores before state
        val undone = FitCommandBus.undo(res.newState)!!
        assertEquals(1, undone.plans.size)
        assertEquals("原有推日", undone.plans.first().name)
        assertNull(undone.lastAiUndo)
    }

    @Test
    fun sduiPreview_validationRejectsUnknownLibIdMissingWhyNonPreviewAction() {
        val st = baseState()
        val badLib = planTargetJson.replace("\"0238\"", "\"99999\"")
        val pv1 = SduiActionBridge.preview(SduiComponent(type="button", id="b", actionType="preview_add_plans", actionLabel="x", actionTarget=badLib), "p", st, libIds)
        assertFalse(pv1.ok)
        assertTrue(pv1.error.contains("libId"))

        val noWhy = planTargetJson.replace("按插件方案安排推拉训练", "")
        val pv2 = SduiActionBridge.preview(SduiComponent(type="button", id="b", actionType="preview_add_plans", actionLabel="x", actionTarget=noWhy), "p", st, libIds)
        assertFalse(pv2.ok)
        assertTrue(pv2.error.contains("why"))

        val notPreview = SduiComponent(type="button", id="b", actionType="open_train", actionLabel="x", actionTarget="train")
        val pv3 = SduiActionBridge.preview(notPreview, "p", st, libIds)
        assertFalse(pv3.ok)
        assertTrue(pv3.error.contains("preview_"))
    }

    @Test
    fun sduiPreviewUpdatePlan_requiresExistingTarget() {
        val st = baseState()
        val target = """{"title":"调整推日","why":"减少一个动作并调整组数","targetPlanId":"p0","plans":[{"id":"p0","name":"A 推","code":"A","exercises":[{"id":"e1","name":"坐姿器械推胸","libId":"0577","sets":4,"minReps":8,"maxReps":12,"weightKg":20,"restSec":90},{"id":"e2","name":"高位下拉","libId":"0238","sets":3,"minReps":8,"maxReps":12,"weightKg":25,"restSec":90}]}]}"""
        val pv = SduiActionBridge.preview(SduiComponent(type="button", id="b", actionType="preview_update_plan", actionLabel="预览修改", actionTarget=target), "plugin_test", st, libIds, nowMs = 2000L)
        assertTrue(pv.ok)
        assertEquals("update_plans", pv.change!!.type)
        assertEquals("p0", pv.change!!.targetPlanId)
        val res = SduiActionBridge.confirmPlan(st, pv, 2000L)
        assertTrue(res.applied)
        assertEquals(1, res.newState.plans.size)
        assertEquals("p0", res.newState.plans.first().id)
        assertEquals(4, res.newState.plans.first().exercises.first().sets)

        val missingTarget = target.replace("\"p0\"", "\"missing_id\"").replace("\"id\":\"missing_id\"", "\"id\":\"x_other\"")
        val pv2 = SduiActionBridge.preview(SduiComponent(type="button", id="b", actionType="preview_update_plan", actionLabel="预览修改", actionTarget=missingTarget), "plugin_test", st, libIds)
        assertFalse(pv2.ok)
    }

    @Test
    fun sduiPreviewMeal_requiresConfirmThenWritesAndUndoRestoresNutritionDays() {
        val st = baseState()
        val mealJson = """{"name":"鸡胸肉饭","kcal":600,"proteinG":40,"carbG":70,"fatG":14,"slotId":"lunch"}"""
        val pv = SduiActionBridge.preview(SduiComponent(type="button", id="b_meal", actionType="preview_log_meal", actionLabel="预览记餐", actionTarget=mealJson), "plugin_test", st, libIds, nowMs = 3000L)
        assertTrue(pv.ok)
        assertEquals(AiBlock.TYPE_MEAL_DRAFT, pv.block!!.type)
        assertEquals(0, st.nutritionDays.size) // preview never writes
        val unconfirmed = SduiActionBridge.confirmMeal(st, pv, "2027-01-03", 3000L, userConfirmed = false)
        assertFalse(unconfirmed.applied)
        assertEquals(0, st.nutritionDays.size)
        val res = SduiActionBridge.confirmMeal(st, pv, "2027-01-03", 3000L, userConfirmed = true)
        assertTrue(res.applied)
        val meals = res.newState.nutritionDays["2027-01-03"]!!.meals
        assertEquals(1, meals.size)
        assertEquals("鸡胸肉饭", meals.first().name)
        assertEquals(600.0, meals.first().kcal, 0.01)
        val dup = SduiActionBridge.confirmMeal(res.newState, pv, "2027-01-03", 3100L, userConfirmed = true)
        assertFalse(dup.applied)
        assertTrue(dup.alreadyApplied)
        val undone = FitCommandBus.undo(res.newState)!!
        assertTrue(undone.nutritionDays.isEmpty())
        assertEquals(1, undone.plans.size)

        val badMeal = """{"name":"错配餐","kcal":500,"proteinG":100,"carbG":200,"fatG":80,"slotId":"lunch"}"""
        val badPv = SduiActionBridge.preview(SduiComponent(type="button", id="b_meal", actionType="preview_log_meal", actionLabel="预览记餐", actionTarget=badMeal), "plugin_test", st, libIds)
        assertFalse(badPv.ok)
        assertTrue(badPv.error.contains("差异过大"))
    }

    @Test
    fun cycleTracker_summaryAndHostControlledAggregateOnlyAiContext() {
        val data = CycleTrackerData(lastPeriodStart = "2027-01-03", periodLengthDays = 5, cycleLengthDays = 28, sharePhaseWithAi = true, history = listOf("2027-01-03", "2026-12-06"))
        val day5 = CycleTrackerEngine.summarize(data, LocalDate.of(2027, 1, 7))!!
        assertEquals(5, day5.cycleDay)
        assertEquals("月经期", day5.phase)
        assertEquals("2027-01-31", day5.nextPeriodDate)
        val day13 = CycleTrackerEngine.summarize(data, LocalDate.of(2027, 1, 15))!!
        assertEquals(13, day13.cycleDay)
        assertTrue(day13.phase.contains("排卵"))
        val day25 = CycleTrackerEngine.summarize(data, LocalDate.of(2027, 1, 27))!!
        assertEquals("黄体期", day25.phase)
        val rollover = CycleTrackerEngine.summarize(data, LocalDate.of(2027, 2, 4))!!
        assertEquals(5, rollover.cycleDay)
        assertEquals("2027-02-28", rollover.nextPeriodDate)
        assertNull(CycleTrackerEngine.summarize(data.copy(lastPeriodStart = "2027-02-10"), LocalDate.of(2027, 2, 2)))

        val clean = CycleTrackerEngine.sanitize(CycleTrackerData(lastPeriodStart = "bad", cycleLengthDays = 999, periodLengthDays = 1, history = listOf("2026-12-04", "bad", "2026-12-04")))
        assertTrue(clean.cycleLengthDays in 21..45)
        assertTrue(clean.periodLengthDays in 2..10)
        assertTrue(clean.history.all { CycleTrackerEngine.parseDate(it) != null })

        val profile = UserProfile(gender = "female", heightCm = 165.0, age = 30, assessmentDone = true)
        val plugin = BuiltinMarket.all.first { it.id == "cycle_tracker" }
        PluginValidator.validate(plugin, appVersionCode = 31)
        // 1) plugin not installed -> no cycleContext even if share=true
        val noPlugin = AppState(userProfile = profile, cycleTracker = data)
        assertFalse(AiCoachEngine.buildContextSummary(noPlugin, null, LocalDate.of(2027, 1, 15).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()).contains("cycleContext"))
        // 2) installed but share=false -> no cycleContext
        val installedDisabledShare = AppState(userProfile = profile, cycleTracker = data.copy(sharePhaseWithAi = false), installedPlugins = listOf(plugin))
        assertFalse(AiCoachEngine.buildContextSummary(installedDisabledShare, null, LocalDate.of(2027, 1, 15).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()).contains("cycleContext"))
        // 3) enabled + opt-in -> aggregate only, no raw dates/history
        val installed = AppState(userProfile = profile, cycleTracker = data, installedPlugins = listOf(plugin))
        val nowMs = LocalDate.of(2027, 1, 15).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val ctxStr = AiCoachEngine.buildContextSummary(installed, null, nowMs)
        val ctx = JSONObject(ctxStr)
        val cc = ctx.getJSONObject("cycleContext")
        assertEquals(13, cc.getInt("cycleDay"))
        assertEquals("排卵期（估算）", cc.getString("phase"))
        assertEquals(28, cc.getInt("cycleLengthDays"))
        assertFalse(ctxStr.contains("2026-12-06"))
        assertFalse(ctxStr.contains("2027-01-03"))
        assertFalse(cc.has("history"))
        assertTrue(AiCoachEngine.buildSystemPrompt("SKILL").contains("cycleContext"))

        // install official plugin in state works
        val state2 = PluginLifecycle.install(AppState(), plugin, appVersionCode = 31)
        assertTrue(state2.installedPlugins.any { it.id == "cycle_tracker" })
    }

    @Test
    fun officialSduiPrecheckPlugin_validatesInstalls_andPreviewButtonGoesThroughFitCommandBus() {
        val plugin = BuiltinMarket.all.firstOrNull { it.id == "sdui_precheck" }
        assertNotNull("official sdui_precheck missing", plugin)
        assertEquals("sdui_screen", plugin!!.kind)
        assertTrue(plugin.sduiScreen != null)
        PluginValidator.validate(plugin, appVersionCode = 31)
        val cleaned = PluginValidator.normalizeForKind(plugin)
        assertTrue(cleaned.sduiScreen != null)
        val installed = PluginLifecycle.install(AppState(), plugin, appVersionCode = 31)
        assertTrue(installed.installedPlugins.any { it.id == "sdui_precheck" && it.sduiScreen != null })

        val btn = plugin.sduiScreen!!.components.first { it.actionType == "preview_add_plans" }
        val libIds = setOf("0577", "2291", "1197", "0314", "0861", "0662")
        val st = baseState()
        val pv = SduiActionBridge.preview(btn, plugin.id, st, libIds, nowMs = 9000L)
        assertTrue(pv.error, pv.ok)
        assertEquals(1, st.plans.size) // preview never writes
        val res = SduiActionBridge.confirmPlan(st, pv, 9000L)
        assertTrue(res.message, res.applied)
        assertEquals(3, res.newState.plans.size) // original + 2 plans
        assertTrue(res.newState.plans.any { it.name.contains("新手全身基础两练") })
        val undone = FitCommandBus.undo(res.newState)!!
        assertEquals(1, undone.plans.size)

        // Invalid SDUI package must fail validation
        val bad = plugin.copy(id = "sdui_bad_test", name = "坏SDUI", sduiScreen = plugin.sduiScreen!!.copy(components = plugin.sduiScreen!!.components + SduiComponent(type="button", id="evil", actionType="write_plans", actionLabel="直写", actionTarget="p")))
        assertThrows(IllegalArgumentException::class.java) { PluginValidator.validate(bad, appVersionCode = 31) }
    }
}
