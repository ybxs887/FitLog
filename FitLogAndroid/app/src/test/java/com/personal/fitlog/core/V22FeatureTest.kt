package com.personal.fitlog.core

import com.personal.fitlog.core.coach.AiCoachEngine
import com.personal.fitlog.core.muscle.MovementPoseSpec
import com.personal.fitlog.core.muscle.MovementPoseSpec.classify
import com.personal.fitlog.core.plugin.*
import com.personal.fitlog.model.*
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class V22FeatureTest {
    private val json = Json { ignoreUnknownKeys = true }
    private fun lib(): List<LibraryExercise> =
        json.decodeFromString(ListSerializer(LibraryExercise.serializer()), File("src/main/assets/exercises.json").readText(Charsets.UTF_8))

    @Test
    fun allOfficialPlugins_passStrictValidation_andThemesAndMacroRingWork() {
        assertTrue("Official market should be enriched to >= 38 plugins, got ${BuiltinMarket.all.size}", BuiltinMarket.all.size >= 38)
        for (raw in BuiltinMarket.all) {
            val clean = PluginValidator.normalizeForKind(raw)
            try {
                PluginValidator.validate(clean)
            } catch (e: Exception) {
                fail("Builtin plugin ${raw.id} (${raw.kind}) failed validation: ${e.message}")
            }
            assertEquals("Cross-kind smuggling must be stripped for ${raw.id}", clean.kind == "theme_pack", clean.themeColors.isNotEmpty())
        }
        val themePacks = BuiltinMarket.all.filter { it.kind == "theme_pack" }
        assertEquals(5, themePacks.size)

        val ring = BuiltinMarket.all.first { it.id == "calc_macro_ring" }
        val vars = ring.inputs.associate { it.key to (it.defaultValue.toDoubleOrNull() ?: 0.0) }
        val sumPct = ring.results.take(3).sumOf { SafeExpr.eval(it.formula, vars) }
        assertEquals(100.0, sumPct, 0.5)

        // Low contrast theme rejected
        val bad = themePacks.first().copy(themeColors = themePacks.first().themeColors.mapValues { "#FFFFFF" })
        assertThrows(IllegalArgumentException::class.java) { PluginValidator.validate(bad) }

        // Uninstalling active theme resets skin
        var st = AppState()
        st = PluginLifecycle.install(st, themePacks.first())
        st = st.copy(settings = st.settings.copy(themeSkin = "plugin:" + themePacks.first().id))
        val un = PluginLifecycle.uninstall(st, themePacks.first().id)
        assertEquals("cream", un.settings.themeSkin)

        // normalize removes dangling plugin skin reference
        val norm = LogicV2.normalize(AppState(settings = AppSettings(themeSkin = "plugin:nonexistent_theme")), 4)
        assertEquals("cream", norm.settings.themeSkin)
    }

    @Test
    fun breakfastSlotMigration_nonDestructive_andPresetSeedsOnlyOnce() {
        val legacySlots = listOf(
            MealSlot("lunch", "12:00 午餐", ""),
            MealSlot("pre_workout", "16:00 练前加餐", ""),
            MealSlot("dinner", "19:00 晚餐", "")
        )
        val oldUserState = AppState(
            mealPresets = listOf(MealPreset("u1", "lunch", "老午餐", 500.0, 30.0)),
            settings = AppSettings(mealSlots = legacySlots, breakfastPresetsSeeded = false)
        )
        val n1 = LogicV2.normalize(oldUserState, 4)
        assertEquals("breakfast", n1.settings.mealSlots.first().id)
        assertEquals("lunch", n1.settings.mealSlots[1].id)
        assertTrue(n1.settings.mealSlots.any { it.id == "dinner" })
        assertTrue(n1.mealPresets.any { it.id == "u1" }) // never delete user's existing preset
        assertTrue(n1.mealPresets.count { it.slotId == "breakfast" } >= 3)
        assertTrue(n1.settings.breakfastPresetsSeeded)

        // User deletes all breakfast presets -> must NOT resurrect
        val userDeleted = n1.copy(mealPresets = n1.mealPresets.filter { it.slotId != "breakfast" })
        val n2 = LogicV2.normalize(userDeleted, 4)
        assertEquals("User-deleted breakfast presets must not resurrect", 0, n2.mealPresets.count { it.slotId == "breakfast" })
    }

    @Test
    fun metricTypeClassification_cardioUsesMinutesAndKm_notSecondsOrKg() {
        assertEquals("cardio_dist_time", Engine.inferMetricType("跑步机慢跑", "cardio", true, false))
        assertEquals("cardio_dist_time", Engine.inferMetricType("椭圆机", "cardio", false, true))
        assertEquals("duration_sec", Engine.inferMetricType("平板支撑", "core", true, true))
        assertEquals("duration_sec", Engine.inferMetricType("坐姿腘绳肌拉伸", "mobility", true, true))
        assertEquals("assist_reps", Engine.inferMetricType("辅助引体向上", "pull", false, false))
        assertEquals("weight_reps", Engine.inferMetricType("杠铃平板卧推", "push", false, false))

        val sr = SetRecord(kg = 0.0, reps = 20, distanceKm = 2.35, minutes = 20.0)
        val fmt = Engine.formatRecordSet("cardio_dist_time", false, sr)
        assertTrue("Cardio set must show minutes & km, got: $fmt", fmt.contains("分") && fmt.contains("km"))
        assertFalse(fmt.contains("kg"))
    }

    @Test
    fun aiCoach_strictContractValidator_andPrivacyAllowlist() {
        val exercises = lib()
        val valid = """
          好的，我给你安排如下方案。
          ```json
          {
            "summary": "每周三次全身推拉腿入门",
            "analysis": "你近四周训练偏少，先用固定器械打好基础。",
            "changes": [
              {
                "type": "add_plans",
                "title": "新手推拉入门",
                "why": "近28天训练少于4次，需要规律低门槛起步",
                "plans": [
                  { "name": "全身A", "code": "A", "exercises": [
                    {"libId": "0577", "sets": 3, "minReps": 10, "maxReps": 12, "weightKg": 20, "restSec": 90},
                    {"libId": "0938", "sets": 1, "targetMinutes": 20, "targetDistanceKm": 2.5}
                  ] }
                ]
              }
            ],
            "nutritionTips": ["每天保证1.6g/kg蛋白"]
          }
          ```
        """.trimIndent()
        val ok = AiCoachEngine.parseAndValidate(valid, exercises)
        assertTrue("Expected valid coach proposal to pass, errors=${ok.errors}", ok.ok)
        assertEquals(1, ok.proposal!!.changes.size)
        val exs = ok.proposal!!.changes.first().plans.first().exercises
        assertEquals("0577", exs[0].libId)
        assertEquals("cardio_dist_time", Engine.metricTypeOf(exs[1]))

        // 1) Unknown exercise libId rejected
        assertFalse(AiCoachEngine.parseAndValidate(valid.replace("\"libId\": \"0577\"", "\"libId\": \"99999\""), exercises).ok)
        // 2) Non-whitelisted change type (prompt injection trying to wipe plans) rejected
        assertFalse(AiCoachEngine.parseAndValidate(valid.replace("\"add_plans\"", "\"delete_all_plans\""), exercises).ok)
        assertFalse(AiCoachEngine.parseAndValidate(valid.replace("\"add_plans\"", "\"drop_history\""), exercises).ok)
        // 3) Missing rationale `why` rejected
        assertFalse(AiCoachEngine.parseAndValidate(valid.replace("\"why\": \"近28天训练少于4次，需要规律低门槛起步\"", "\"why\": \"\""), exercises).ok)
        // 4) repair prompt lists concrete errors
        val bad = AiCoachEngine.parseAndValidate(valid.replace("\"libId\": \"0577\"", "\"libId\": \"99999\""), exercises)
        assertTrue(bad.errors.isNotEmpty())
        assertTrue(AiCoachEngine.buildRepairPrompt(bad.errors).contains("错误"))

        // 5) Privacy allowlist: nickname & API keys NEVER in outgoing context JSON
        val privState = AppState(
            userProfile = UserProfile(nickname = "超秘密昵称XYZ", heightCm = 175.0),
            settings = AppSettings(aiKey = "sk-supersecret-key-999", baiduApiKey = "baidu-secret-key")
        )
        val ctxStr = AiCoachEngine.buildContextSummary(privState, null)
        assertFalse("Context must never contain nickname!", ctxStr.contains("超秘密昵称XYZ"))
        assertFalse("Context must never contain DeepSeek API key!", ctxStr.contains("sk-supersecret-key-999"))
        assertFalse("Context must never contain Baidu key!", ctxStr.contains("baidu-secret-key"))

        // Offline fallback works without key
        val off = AiCoachEngine.offlineProposal(privState, exercises)
        assertTrue(off.summary.isNotBlank() && off.analysis.isNotBlank())
    }

    @Test
    fun movementSchematicSpec_mapsAllExercisesAndKeyMovementsCorrectly() {
        val exercises = lib()
        val pairs = exercises.associateWith { classify(it) }
        assertEquals(204, pairs.size)
        pairs.forEach { (e, p) -> assertTrue(p.first.isNotBlank() && p.second.isNotBlank()) }
        assertEquals("bench_press", classify(exercises.first { it.name == "坐姿器械推胸" }).first)
        assertEquals("pulldown", classify(exercises.first { it.name == "固定器械高位下拉" }).first)
        assertEquals("pulldown", classify(exercises.first { it.name == "反手高位下拉" }).first)
        assertEquals("wrist_curl", classify(exercises.first { it.name == "杠铃腕弯举" }).first)
        assertEquals("wrist_extension", classify(exercises.first { it.name == "反向杠铃腕弯举" }).first)
        assertEquals("farmer_walk", classify(exercises.first { it.name == "农夫行走" }).first)
        assertEquals("straight_arm_pulldown", classify(exercises.first { it.name == "直臂下压" }).first)
        assertEquals("stretch_forearm", classify(exercises.first { it.name == "肱桡肌拉伸" }).first)
        assertEquals("stretch_calf", classify(exercises.first { it.name == "台阶小腿拉伸" }).first)
        assertEquals("stretch_biceps", classify(exercises.first { it.name == "肱二头肌拉伸" }).first)
        assertEquals("hiit_jump", classify(exercises.first { it.name == "开合跳" }).first)
        assertEquals("hiit_burpee", classify(exercises.first { it.name == "波比跳" }).first)
        assertEquals("plank", classify(exercises.first { it.name == "平板支撑" }).first)
        assertEquals("skierg_machine", classify(exercises.first { it.name.contains("滑雪机") }).second)
        assertEquals("lat_tower", classify(exercises.first { it.name == "固定器械高位下拉" }).second)
        assertEquals("leg_curl", classify(exercises.first { it.name.contains("腿弯举") && it.trainingType == "strength" }).first)
        assertEquals("front_squat", classify(exercises.first { it.name == "杠铃前蹲" }).first)
        assertEquals("chest_fly", classify(exercises.first { it.name == "哑铃飞鸟" }).first)
        assertEquals("back_extension", classify(exercises.first { it.name.contains("背伸") }).first)

        // Image asset integrity: every referenced img0/img1 must exist on disk, and all entries have either photo or schematic
        val exact = exercises.count { it.imageKind == "exact" }
        val ref = exercises.count { it.imageKind == "ref" }
        val schematic = exercises.count { it.imageKind == "schematic" }
        assertEquals(159, exact)
        assertEquals(30, ref)
        assertEquals(15, schematic)
        assertEquals(exercises.size, exact + ref + schematic)
        for (e in exercises) {
            if (e.img0.isNotBlank()) assertTrue("Missing bundled webp for ${e.name}: ${e.img0}", File("src/main/" + "assets/" + e.img0).exists())
            if (e.img1.isNotBlank()) assertTrue("Missing bundled webp for ${e.name}: ${e.img1}", File("src/main/" + "assets/" + e.img1).exists())
        }
    }

    @Test
    fun mealMathCalibrator_fixesUserScreenshotSaladDiscrepancies() {
        val a = com.personal.fitlog.ai.MealAnalysis(
            name = "蔬菜沙拉（单人份）", kcal = 170.0, proteinG = 4.0, carbG = 9.0, fatG = 12.0,
            score = 55,
            items = listOf(
                com.personal.fitlog.ai.FoodItemEstimate("混合蔬菜（生菜、番茄、黄瓜等）", "约200g", 78),
                com.personal.fitlog.ai.FoodItemEstimate("油醋汁/沙拉汁", "约15g（1勺）", 92)
            ),
            tags = listOf("低热量", "蔬菜充足", "高纤维"),
            warnings = listOf("蛋白质偏低", "蛋白不足以当正餐"),
            advice = "建议加一份优质蛋白和半拳主食"
        )
        val r = com.personal.fitlog.ai.MealMathCalibrator.reconcile(a)
        assertEquals("Item kcal sum must equal stated kcal (170)", 170, r.items.sumOf { it.kcal })
        val macroK = 4.0 * r.proteinG + 4.0 * r.carbG + 9.0 * r.fatG
        assertTrue("Macro energy ($macroK) must closely match kcal (${r.kcal}), got diff=${Math.abs(macroK - r.kcal)}", Math.abs(macroK - r.kcal) <= 12.0)
        assertFalse("High-fiber tag must be removed for a ~9g-carb salad", r.tags.any { it.contains("高纤维") })
        assertEquals("Score preserved honestly (55 is fair for low protein salad)", 55, r.score)
        assertTrue(r.tags.size <= 2)
        assertTrue(r.warnings.all { it.length <= 80 })

        // Backfill kcal when model only returned item list
        val zeroK = a.copy(kcal = 0.0, proteinG = 10.0, carbG = 30.0, fatG = 5.0)
        val r2 = com.personal.fitlog.ai.MealMathCalibrator.reconcile(zeroK)
        assertTrue(r2.kcal > 0.0)
    }

    @Test
    fun visionResolution_supportsMainMultimodalModelLikeDeepseekFlash_withoutDomainKeyLeak() {
        val sMain = AppSettings(aiUrl = "https://api.deepseek.com/v1/chat/completions", aiModel = "deepseek-flash", aiKey = "sk-flash-key", visionChannel = "main", aiVisionKey = "")
        val (u, m, k) = com.personal.fitlog.ai.AiUrls.resolveMealVisionTarget(sMain)
        assertEquals("https://api.deepseek.com/v1/chat/completions", u)
        assertEquals("deepseek-flash", m)
        assertEquals("sk-flash-key", k)

        val sDed = sMain.copy(visionChannel = "dedicated", aiVisionUrl = "https://open.bigmodel.cn/api/paas/v4/chat/completions", aiVisionModel = "glm-4v-flash", aiVisionKey = "glm-key")
        val (_, vm, vk) = com.personal.fitlog.ai.AiUrls.resolveMealVisionTarget(sDed)
        assertEquals("glm-4v-flash", vm)
        assertEquals("glm-key", vk)

        val sNoKey = sMain.copy(aiKey = "")
        assertThrows(IllegalStateException::class.java) { com.personal.fitlog.ai.AiUrls.resolveMealVisionTarget(sNoKey) }
    }

    @Test
    fun multiBrandSensorStepsAndHeartRate_backwardsCompatibleAndSafe() {
        // Old JSON without sensorSteps/avgHeartRate decodes with defaults
        val oldJson = """{"date":"2026-12-30","meals":[]}"""
        val dOld = json.decodeFromString(DayNutrition.serializer(), oldJson)
        assertNull(dOld.sensorSteps)
        val wsOld = json.decodeFromString(WorkoutSession.serializer(), """{"id":"w1","date":"2026-12-30","startEpochMs":1,"endEpochMs":2,"durationSec":60,"planName":"p"}""")
        assertNull(wsOld.avgHeartRate)

        // computeNutrition with sensorSteps boosts target modestly (never collapses below safeFloor) & reports steps
        val settings = SeedData.defaultSettings()
        val dayS = DayNutrition("2026-12-30", sensorSteps = 8000)
        val sum = Engine.computeNutrition(dayS, null, 1500.0, settings, false)
        assertEquals(8000, sum.steps)
        assertEquals("sensor_steps", sum.activeSource)
        assertTrue(sum.targetKcal >= settings.restDayTargetKcal)
        // When Health Connect activeKcal exists, sensorSteps never overrides HC burn priority
        val hc = HealthDailyCache("2026-12-30", activeKcal = 500.0, steps = 9000)
        val sum2 = Engine.computeNutrition(dayS, hc, 1500.0, settings, false)
        assertEquals("health", sum2.activeSource)
        assertEquals(9000, sum2.steps)
        // Manual steps override for display
        val sum3 = Engine.computeNutrition(dayS.copy(manualSteps = 12345), null, 1500.0, settings, false)
        assertEquals(12345, sum3.steps)

        // sanitizeFinite clamps absurd heart rate into safe range & finite JSON encoding works
        val badS = AppState(history = listOf(wsOld.copy(avgHeartRate = 9999)), nutritionDays = mapOf("2026-12-30" to dayS.copy(sensorSteps = -50)))
        val cleanS = LogicV2.sanitizeFinite(badS)
        assertEquals(240, cleanS.history.first().avgHeartRate)
        assertEquals(0, cleanS.nutritionDays["2026-12-30"]!!.sensorSteps)
    }
}
