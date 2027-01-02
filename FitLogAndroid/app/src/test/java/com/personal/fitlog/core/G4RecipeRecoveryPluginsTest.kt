package com.personal.fitlog.core

import com.personal.fitlog.core.plugin.BuiltinMarket
import com.personal.fitlog.core.plugin.PluginLifecycle
import com.personal.fitlog.core.plugin.PluginReviewPolicy
import com.personal.fitlog.core.plugin.PluginValidator
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.PluginPackage
import com.personal.fitlog.model.RecipeIngredient
import com.personal.fitlog.model.RecipeSpec
import com.personal.fitlog.model.RecoveryFlow
import com.personal.fitlog.model.RecoveryStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** V2.15.0 (G4.2): official Tier-1 recipe_pack & recovery_pack validation, normalization, engines and review checks. */
class G4RecipeRecoveryPluginsTest {
    @Test
    fun officialRecipePack_validatesNormalizesInstalls_andFilterScaleSanity() {
        val p = BuiltinMarket.all.firstOrNull { it.id == "recipe_pack" }
        assertNotNull("official recipe_pack missing", p)
        assertEquals("recipe_pack", p!!.kind)
        assertTrue(p.recipes.size >= 5)
        PluginValidator.validate(p, appVersionCode = 32)
        val clean = PluginValidator.normalizeForKind(p)
        assertEquals(p.recipes.size, clean.recipes.size)
        assertTrue(clean.presets.isEmpty() && clean.plans.isEmpty() && clean.sduiScreen == null && clean.recoveryFlows.isEmpty())
        val st = PluginLifecycle.install(AppState(), p, appVersionCode = 32)
        assertTrue(st.installedPlugins.any { it.id == "recipe_pack" && it.recipes.size == p.recipes.size })
        assertEquals(0, st.mealPresets.size) // recipe_pack does not silently import presets; logging is explicit in the recipe screen
        // every bundled recipe passes standalone engine validation and macro sanity
        p.recipes.forEach { r ->
            assertEquals(emptyList<String>(), RecipePackEngine.validateRecipe(r))
            assertTrue(r.ingredients.isNotEmpty() && r.steps.isNotEmpty())
        }
        // filter: tag + query (name/ingredient)
        assertTrue(RecipePackEngine.filter(p.recipes, "", "素食").any { it.id == "tomato_tofu_egg" })
        assertTrue(RecipePackEngine.filter(p.recipes, "", "素食").all { r -> "素食" in r.tags })
        assertEquals(listOf("chicken_bento"), RecipePackEngine.filter(p.recipes, "鸡胸", "全部").map { it.id })
        assertEquals(listOf("oats_yogurt_cup"), RecipePackEngine.filter(p.recipes, "燕麦", "全部").map { it.id })
        assertTrue(RecipePackEngine.filter(p.recipes, "不存在的食物XYZ", "全部").isEmpty())
        // scale 1.5x + ingredient amount scaling + meal note
        val chicken = p.recipes.first { it.id == "chicken_bento" }
        val m = RecipePackEngine.scale(chicken, 1.5)
        assertEquals(825.0, m.kcal, 0.001)
        assertEquals(67.5, m.proteinG, 0.001)
        assertEquals(82.5, m.carbG, 0.001)
        assertEquals(22.5, m.fatG, 0.001)
        assertEquals(2750.0, RecipePackEngine.scale(chicken, 99.0).kcal, 0.001)
        val lines = RecipePackEngine.ingredientLines(chicken, 1.5)
        assertEquals("鸡胸肉 225g", lines.first())
        val note = RecipePackEngine.mealNote(chicken, 1.0)
        assertTrue(note.contains("过敏原提示") && note.contains("大豆") && note.contains("估算"))
        assertTrue(note.length <= 200)
        val q1 = RecipePackEngine.scale(chicken, 0.5)
        assertEquals(275.0, q1.kcal, 0.001)
    }

    @Test
    fun recipePack_invalidRecipesAndCrossKindSmugglingRejected() {
        val p = BuiltinMarket.all.first { it.id == "recipe_pack" }
        // macro mismatch
        val badMacro = p.copy(id = "recipe_bad_macro", name = "坏食谱", recipes = listOf(p.recipes.first().copy(id = "badmacro", kcal = 1500.0)))
        // unknown slot
        val badSlot = p.copy(id = "recipe_bad_slot", name = "坏食谱2", recipes = listOf(p.recipes.first().copy(id = "badslot", slotId = "midnight")))
        // no ingredients / duplicate ids
        val badIng = p.copy(id = "recipe_bad_ing", name = "坏食谱3", recipes = listOf(p.recipes.first().copy(id = "bading", ingredients = emptyList())))
        val dup = p.copy(id = "recipe_dup", name = "坏食谱4", recipes = listOf(p.recipes.first(), p.recipes.first()))
        // empty recipe list
        val empty = p.copy(id = "recipe_empty", name = "空食谱", recipes = emptyList())
        listOf(badMacro, badSlot, badIng, dup, empty).forEach { bad ->
            assertThrows(IllegalArgumentException::class.java) { PluginValidator.validate(bad, appVersionCode = 32) }
        }
        // official ID spoofing rejected (trimmed/case variations normalized to the same official id? copy name differs)
        assertThrows(IllegalArgumentException::class.java) { PluginValidator.validate(p.copy(name = "篡改食谱包"), appVersionCode = 32) }
        // calculator carrying recipes/recoveryFlows/SDUI must be normalized clean (no cross-kind smuggling)
        val smuggled = PluginPackage(
            id = "calc_smuggle_recipe", name = "夹带计算器", kind = "calculator",
            inputs = listOf(com.personal.fitlog.model.ToolFieldSpec("x", "x", "1", 0.0, 10.0)),
            results = listOf(com.personal.fitlog.model.ToolResultSpec("r", "x * 2")),
            recipes = p.recipes, recoveryFlows = BuiltinMarket.all.first { it.id == "recovery_pack" }.recoveryFlows,
            sduiScreen = BuiltinMarket.all.first { it.id == "sdui_precheck" }.sduiScreen
        )
        val clean = PluginValidator.normalizeForKind(smuggled)
        assertTrue(clean.recipes.isEmpty() && clean.recoveryFlows.isEmpty() && clean.sduiScreen == null)
        PluginValidator.validate(clean, appVersionCode = 32)
    }

    @Test
    fun officialRecoveryPack_validatesInstalls_andSnapshotStateMachineWorks() {
        val p = BuiltinMarket.all.firstOrNull { it.id == "recovery_pack" }
        assertNotNull("official recovery_pack missing", p)
        assertEquals("recovery_pack", p!!.kind)
        assertTrue(p.recoveryFlows.size >= 5)
        PluginValidator.validate(p, appVersionCode = 32)
        val clean = PluginValidator.normalizeForKind(p)
        assertEquals(p.recoveryFlows.size, clean.recoveryFlows.size)
        assertTrue(clean.recipes.isEmpty() && clean.presets.isEmpty() && clean.plans.isEmpty())
        val st = PluginLifecycle.install(AppState(), p, appVersionCode = 32)
        assertTrue(st.installedPlugins.any { it.id == "recovery_pack" })
        p.recoveryFlows.forEach { f ->
            assertEquals(emptyList<String>(), RecoveryPackEngine.validateFlow(f))
            assertTrue(f.redFlags.isNotEmpty())
            assertTrue(f.redFlags.any { it.contains("就医") || it.contains("医生") })
        }
        val flow = p.recoveryFlows.first { it.id == "post_workout_full" }
        assertEquals(330, RecoveryPackEngine.totalSec(flow))
        assertEquals(6, RecoveryPackEngine.estimatedMinutes(flow))
        val s0 = RecoveryPackEngine.snapshot(flow, 0)
        assertEquals(0, s0.stepIndex); assertEquals(60, s0.remainingSec); assertFalse(s0.done)
        val s59 = RecoveryPackEngine.snapshot(flow, 59)
        assertEquals(0, s59.stepIndex); assertEquals(1, s59.remainingSec)
        val s60 = RecoveryPackEngine.snapshot(flow, 60)
        assertEquals(1, s60.stepIndex); assertEquals(60, s60.remainingSec)
        val s240 = RecoveryPackEngine.snapshot(flow, 240)
        assertEquals(4, s240.stepIndex); assertEquals(90, s240.remainingSec)
        val s329 = RecoveryPackEngine.snapshot(flow, 329)
        assertEquals(4, s329.stepIndex); assertEquals(1, s329.remainingSec); assertFalse(s329.done)
        val done = RecoveryPackEngine.snapshot(flow, 330)
        assertTrue(done.done); assertEquals(0, done.remainingSec); assertEquals(1f, done.progress, 0.0001f)
        assertTrue(RecoveryPackEngine.snapshot(flow, 99999).done)
        // filter by target / query
        assertEquals(2, RecoveryPackEngine.filter(p.recoveryFlows, "", "训练后").size)
        assertTrue(RecoveryPackEngine.filter(p.recoveryFlows, "肩颈", "全部").any { it.id == "desk_neck_shoulder" })
        assertTrue(RecoveryPackEngine.filter(p.recoveryFlows, "泡沫轴", "全部").any { it.id == "runner_calf" })
    }

    @Test
    fun recoveryPack_invalidFlowsAndMissingRedFlagGuidanceRejected() {
        val p = BuiltinMarket.all.first { it.id == "recovery_pack" }
        val base = p.recoveryFlows.first()
        val noRedFlag = p.copy(id = "recovery_noredflag", name = "无红旗", recoveryFlows = listOf(base.copy(id = "nored", redFlags = emptyList())))
        val redFlagNoDoctor = p.copy(id = "recovery_nodoctor", name = "红旗无就医", recoveryFlows = listOf(base.copy(id = "nodoc", redFlags = listOf("注意安全"))))
        val tooShort = p.copy(id = "recovery_short", name = "过短", recoveryFlows = listOf(base.copy(id = "short", steps = listOf(RecoveryStep("拉伸", 10, "轻拉")))))
        val badSide = p.copy(id = "recovery_side", name = "错侧别", recoveryFlows = listOf(base.copy(id = "side", steps = listOf(RecoveryStep("拉伸", 60, "", "倒立"), RecoveryStep("放松", 60, "", "")))))
        val dup = p.copy(id = "recovery_dup", name = "重复", recoveryFlows = listOf(base, base))
        val empty = p.copy(id = "recovery_empty", name = "空", recoveryFlows = emptyList())
        listOf(noRedFlag, redFlagNoDoctor, tooShort, badSide, dup, empty).forEach { bad ->
            assertThrows(IllegalArgumentException::class.java) { PluginValidator.validate(bad, appVersionCode = 32) }
        }
        assertThrows(IllegalArgumentException::class.java) { PluginValidator.validate(p.copy(name = "篡改恢复包"), appVersionCode = 32) }
    }

    @Test
    fun reviewPolicy_recipeAndRecoveryAreVerifiedWithSafetyChecks() {
        val recipe = BuiltinMarket.all.first { it.id == "recipe_pack" }
        val r1 = PluginReviewPolicy.assess(recipe, 32)
        assertEquals("verified", r1.level)
        assertFalse(r1.requiresManualConfirm)
        assertTrue(r1.checks.any { it.contains("食谱") && it.contains("过敏原") })
        val recovery = BuiltinMarket.all.first { it.id == "recovery_pack" }
        val r2 = PluginReviewPolicy.assess(recovery, 32)
        assertEquals("verified", r2.level)
        assertTrue(r2.checks.any { it.contains("红旗") || it.contains("就医") })
        // community recovery_pack requires manual confirm with unsigned warning
        val third = recovery.copy(id = "community_recovery_safe", name = "社区拉伸", author = "third")
        PluginValidator.validate(third, appVersionCode = 32)
        val r3 = PluginReviewPolicy.assess(third, 32)
        assertEquals("manual_review", r3.level)
        assertTrue(r3.requiresManualConfirm && r3.warnings.any { it.contains("未签名") })
        assertTrue(r3.checks.any { it.contains("就医") || it.contains("红旗") })
    }
}
