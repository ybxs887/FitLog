package com.personal.fitlog.core

import com.personal.fitlog.ai.FoodItemEstimate
import com.personal.fitlog.ai.MealAnalysis
import com.personal.fitlog.model.AppSettings
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.DayNutrition
import com.personal.fitlog.model.MealAiDetail
import com.personal.fitlog.model.MealAiItem
import com.personal.fitlog.model.MealItem
import com.personal.fitlog.ui.nutrition.toMealAiDetail
import com.personal.fitlog.ui.nutrition.toMealAnalysis
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MealArchiveAndHydrationTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun mealAiDetail_roundTripsThroughJsonWithAllFields() {
        val detail = MealAiDetail(
            score = 78,
            engineLabel = "主模型 看图分析",
            items = listOf(
                MealAiItem("杂粮饭", "约150g", 180),
                MealAiItem("鸡腿肉", "约90g", 200)
            ),
            tags = listOf("含主食", "含优质蛋白"),
            warnings = listOf("分量为 AI 假设估算"),
            advice = "结构不错，减脂期可以把主食减半。"
        )
        val state = AppState(
            nutritionDays = mapOf(
                "2026-12-31" to DayNutrition(
                    date = "2026-12-31",
                    meals = listOf(
                        MealItem(
                            id = "m1", slotId = "lunch", name = "杂粮饭鸡腿餐",
                            kcal = 380.0, proteinG = 32.0, carbG = 42.0, fatG = 9.0,
                            timeMs = 123L, photoNames = listOf("p1.jpg"), note = "少油",
                            aiDetail = detail
                        )
                    )
                )
            )
        )
        val encoded = json.encodeToString(AppState.serializer(), state)
        val decoded = json.decodeFromString(AppState.serializer(), encoded)
        val meal = decoded.nutritionDays["2026-12-31"]!!.meals.first()
        assertEquals(detail, meal.aiDetail)
        assertEquals(78, meal.aiDetail!!.score)
        assertEquals(2, meal.aiDetail!!.items.size)
        assertEquals("杂粮饭", meal.aiDetail!!.items.first().food)
        assertEquals(listOf("含主食", "含优质蛋白"), meal.aiDetail!!.tags)
        assertEquals(listOf("分量为 AI 假设估算"), meal.aiDetail!!.warnings)
        assertEquals("结构不错，减脂期可以把主食减半。", meal.aiDetail!!.advice)
    }

    @Test
    fun legacyMealJsonWithoutAiDetail_deserializesWithNull() {
        val legacy = """
            {"id":"m_old","slotId":"lunch","name":"鸡腿饭","kcal":620.0,"proteinG":38.0,
             "carbG":72.0,"fatG":16.0,"timeMs":1000,"photoNames":["a.jpg"],"note":"旧记录"}
        """.trimIndent()
        val meal = json.decodeFromString(MealItem.serializer(), legacy)
        assertEquals("鸡腿饭", meal.name)
        assertNull("V2.3.1 及更早存档没有 aiDetail 字段，必须兼容为空", meal.aiDetail)
        assertEquals(listOf("a.jpg"), meal.photoNames)
    }

    @Test
    fun mapping_preservesRecognitionDetailsAndCapsOversizedInput() {
        val analysis = MealAnalysis(
            name = "杂粮饭鸡腿餐",
            kcal = 687.0, proteinG = 37.0, carbG = 74.0, fatG = 22.0, score = 72,
            items = listOf(FoodItemEstimate("黑米饭", "约150g", 180), FoodItemEstimate("鸡腿肉", "约90g", 200)),
            tags = listOf("含主食", "含优质蛋白"),
            warnings = listOf("分量为 AI 假设估算", "酱汁偏咸"),
            advice = "这盘结构不错，注意主食总量。"
        )
        val detail = analysis.toMealAiDetail("主模型 deepseek-chat 看图分析")
        assertEquals(72, detail.score)
        assertEquals("主模型 deepseek-chat 看图分析", detail.engineLabel)
        assertEquals(2, detail.items.size)
        assertEquals("约150g", detail.items.first().portion)
        assertEquals(180, detail.items.first().kcal)
        assertEquals(analysis.tags, detail.tags)
        assertEquals(analysis.warnings, detail.warnings)
        assertEquals(analysis.advice, detail.advice)

        // 还原时总量取账本当前值，分项/评分/建议/标签/警告全部保留
        val restored = detail.toMealAnalysis("杂粮饭鸡腿餐（微调）", 650.0, 35.0, 70.0, 20.0)
        assertEquals("杂粮饭鸡腿餐（微调）", restored.name)
        assertEquals(650.0, restored.kcal, 0.001)
        assertEquals(72, restored.score)
        assertEquals(detail.items.map { FoodItemEstimate(it.food, it.portion, it.kcal) }, restored.items)
        assertEquals(detail.tags, restored.tags)
        assertEquals(detail.warnings, restored.warnings)
        assertEquals(detail.advice, restored.advice)

        // 异常长/超量数据在存档前裁剪，避免胀大状态文件
        val huge = MealAnalysis(
            name = "x", kcal = 1.0, proteinG = 0.0, carbG = 0.0, fatG = 0.0, score = 999,
            items = (1..20).map { FoodItemEstimate("菜$it", "100g", it) },
            tags = (1..15).map { "标签$it" },
            warnings = (1..12).map { "警告$it".repeat(50) },
            advice = "建议".repeat(500)
        )
        val capped = huge.toMealAiDetail("引擎".repeat(100))
        assertEquals(12, capped.items.size)
        assertEquals(10, capped.tags.size)
        assertEquals(8, capped.warnings.size)
        assertTrue(capped.warnings.all { it.length <= 240 })
        assertEquals(800, capped.advice.length)
        assertEquals(120, capped.engineLabel.length)
        assertTrue(capped.score == 999) // 评分在还原卡片时再夹紧到 0..100
        assertEquals(100, capped.toMealAnalysis("n", 1.0, 0.0, 0.0, 0.0).score)
    }

    @Test
    fun mergeStates_keepsIncomingMealAiDetail() {
        val detail = MealAiDetail(score = 85, items = listOf(MealAiItem("鸡蛋", "1个", 72)), tags = listOf("高蛋白"), advice = "不错")
        val current = AppState(
            nutritionDays = mapOf("2026-12-31" to DayNutrition(date = "2026-12-31", meals = listOf(MealItem("m1", "lunch", "本地餐", 500.0, 30.0))))
        )
        val incoming = AppState(
            nutritionDays = mapOf(
                "2026-12-31" to DayNutrition(
                    date = "2026-12-31",
                    meals = listOf(MealItem("m2", "dinner", "导入餐", 420.0, 25.0, aiDetail = detail))
                )
            )
        )
        val merged = LogicV2.mergeStates(current, incoming)
        val meals = merged.nutritionDays["2026-12-31"]!!.meals
        assertEquals(2, meals.size)
        val imported = meals.first { it.id == "m2" }
        assertNotNull(imported.aiDetail)
        assertEquals(detail, imported.aiDetail)
    }

    @Test
    fun creatineToggleRaisesWaterTarget_andWeeklyHitUsesEffectiveTarget() {
        val settings = AppSettings(waterTargetMl = 2500, waterCreatineTargetMl = 2800, moduleSupplements = true)
        val normalDay = DayNutrition(date = "2026-12-28", waterMl = 0, creatine = false)
        val creatineDay = DayNutrition(date = "2026-12-29", waterMl = 0, creatine = true)

        assertEquals(2500, Engine.computeNutrition(normalDay, null, 1500.0, settings, hasWorkoutToday = false).waterTargetMl)
        assertEquals(2800, Engine.computeNutrition(creatineDay, null, 1500.0, settings, hasWorkoutToday = false).waterTargetMl)
        // 关闭「补剂」模块后，即使某天勾过肌酸，目标也回到基础值
        assertEquals(2500, Engine.computeNutrition(creatineDay, null, 1500.0, settings.copy(moduleSupplements = false), hasWorkoutToday = false).waterTargetMl)

        // 同一周：周一普通日 2400ml 达标；周二肌酸日 2450ml（按基础 2500 算达标，但按肌酸日 2800*0.9=2520 不达标）；周三肌酸日 2600ml 达标
        val state = AppState(
            settings = settings,
            nutritionDays = mapOf(
                "2026-12-28" to DayNutrition(date = "2026-12-28", waterMl = 2400, creatine = false),
                "2026-12-29" to DayNutrition(date = "2026-12-29", waterMl = 2450, creatine = true),
                "2026-12-30" to DayNutrition(date = "2026-12-30", waterMl = 2600, creatine = true)
            )
        )
        val week = LocalDate.of(2026, 12, 28)
        val summary = LogicV2.weeklySummary(state, week)
        assertEquals(2, summary.waterHitDays)
        assertEquals(2, summary.creatineDays)

        // 关闭补剂模块后按基础目标统计：三天都达标
        val noSupp = state.copy(settings = settings.copy(moduleSupplements = false))
        assertEquals(3, LogicV2.weeklySummary(noSupp, week).waterHitDays)
    }

    @Test
    fun checkInAiDetail_roundTrips_andLegacyCheckInWithoutFieldStillLoads() {
        val detail = MealAiDetail(
            score = 66,
            engineLabel = "主模型 deepseek-chat 看图分析",
            items = listOf(MealAiItem("牛肉面", "1碗", 520)),
            tags = listOf("高碳水"),
            warnings = listOf("汤底偏咸"),
            advice = "训练日可保留，休息日建议减面。"
        )
        val state = AppState(
            checkIns = listOf(
                com.personal.fitlog.model.CheckInItem(
                    id = "ci_ai", type = "meal", date = "2026-12-31", title = "牛肉面",
                    kcal = 520, proteinG = 22, photoNames = listOf("n.jpg"), aiDetail = detail
                )
            )
        )
        val decoded = json.decodeFromString(AppState.serializer(), json.encodeToString(AppState.serializer(), state))
        assertEquals(detail, decoded.checkIns.first().aiDetail)

        val legacy = """
            {"id":"ci_old","type":"meal","date":"2026-12-30","title":"旧打卡","kcal":300}
        """.trimIndent()
        val old = json.decodeFromString(com.personal.fitlog.model.CheckInItem.serializer(), legacy)
        assertNull(old.aiDetail)
        assertEquals("旧打卡", old.title)
    }
}
