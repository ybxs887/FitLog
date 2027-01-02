package com.personal.fitlog.core

import com.personal.fitlog.core.ai.ProactiveInsightEngine
import com.personal.fitlog.core.coach.FitCommandBus
import com.personal.fitlog.model.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ProactiveInsightEngineTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val today = LocalDate.of(2027, 1, 6) // Wednesday

    private fun baseProfile() = UserProfile(
        gender = "male", heightCm = 175.0, age = 28,
        goalTypes = listOf("减脂", "增肌"), goalType = "减脂、增肌",
        trainingLevel = "新手", weeklyDays = 4, trainingPlace = "健身房",
        injuryNote = "无", dietPreference = "无", eveningSnack = "水果",
        dailyActivity = "久坐办公", sleepQuality = "一般", dietContext = "外卖为主",
        mealCount = 2, assessmentDone = true
    )

    private fun session(id: String, date: String, volume: Double = 1500.0, sets: Int = 8) = WorkoutSession(
        id = id, date = date, startEpochMs = 0L, endEpochMs = 0L, durationSec = 3600,
        planName = "推拉腿 · A 推", totalSets = sets, volumeKg = volume,
        records = listOf(ExerciseRecord(name = "坐姿器械推胸", libId = "0577", pattern = "push", sets = List(sets) { SetRecord(kg = 40.0, reps = 10) }))
    )

    private fun mealDay(date: String, kcal: Double, protein: Double, meals: Int = 2): DayNutrition =
        DayNutrition(date = date, meals = List(meals) { i ->
            MealItem(id = "${date}_$i", slotId = if (i == 0) "lunch" else "dinner", name = "餐${i + 1}", kcal = kcal / meals, proteinG = protein / meals)
        })

    @Test
    fun everyPage_returnsAtMostOneCard_withEvidenceAndOfflineLabel_orNullWhenDisabled() {
        val empty = AppState(userProfile = baseProfile())
        listOf(
            ProactiveInsightEngine.PAGE_HOME,
            ProactiveInsightEngine.PAGE_TRAIN,
            ProactiveInsightEngine.PAGE_DIET,
            ProactiveInsightEngine.PAGE_REVIEW
        ).forEach { page ->
            val card = ProactiveInsightEngine.buildForPage(empty, page, today)
            assertNotNull("page $page should have a guidance card even with empty data", card)
            assertTrue("page $page evidence empty", card!!.evidence.isNotEmpty())
            assertTrue("page $page label should be offline local", card.modelLabel.contains("本地规则") && card.modelLabel.contains("离线"))
            assertEquals(page, card.page)
        }
        val disabled = AppState(userProfile = baseProfile(), settings = AppSettings(aiProactiveCardsEnabled = false))
        listOf(
            ProactiveInsightEngine.PAGE_HOME, ProactiveInsightEngine.PAGE_TRAIN,
            ProactiveInsightEngine.PAGE_DIET, ProactiveInsightEngine.PAGE_REVIEW
        ).forEach { page ->
            assertNull("disabled setting must hide card on $page", ProactiveInsightEngine.buildForPage(disabled, page, today))
        }
    }

    @Test
    fun dietCard_unloggedMeals_isGuidance_notLowIntakeConclusion() {
        val st = AppState(userProfile = baseProfile()) // no meals today
        val card = ProactiveInsightEngine.buildForPage(st, ProactiveInsightEngine.PAGE_DIET, today)!!
        assertTrue(card.title.contains("还没有记餐"))
        assertTrue(card.evidence.any { it.contains("0 摄入") })
        assertFalse("must not claim protein gap when nothing logged: ${card.title}", card.title.contains("蛋白还差"))
        assertEquals(ProactiveInsightEngine.ACTION_LOG_FIRST_MEAL, card.actionType)
    }

    @Test
    fun dietCard_loggedLowProtein_showsGapWithLoggedDayEvidenceOnly() {
        val st = AppState(
            userProfile = baseProfile(),
            nutritionDays = mapOf(today.toString() to mealDay(today.toString(), 900.0, 20.0, meals = 1))
        )
        val card = ProactiveInsightEngine.buildForPage(st, ProactiveInsightEngine.PAGE_DIET, today)!!
        assertTrue(card.title.contains("蛋白还差"))
        assertTrue(card.evidence.any { it.contains("已记录 1 餐") })
        assertTrue(card.evidence.any { it.contains("未记录") || it.contains("可能更高") || it.contains("已记录餐次") })
        assertEquals(ProactiveInsightEngine.ACTION_LOG_MEAL, card.actionType)
    }

    @Test
    fun dietCard_usesOnlyTodayLogs_previousDaysDoNotTriggerLowIntakeToday() {
        val st = AppState(
            userProfile = baseProfile(),
            nutritionDays = mapOf(
                today.minusDays(1).toString() to mealDay(today.minusDays(1).toString(), 700.0, 20.0, meals = 1),
                today.minusDays(2).toString() to mealDay(today.minusDays(2).toString(), 800.0, 25.0, meals = 1)
            )
        )
        val card = ProactiveInsightEngine.buildForPage(st, ProactiveInsightEngine.PAGE_DIET, today)!!
        assertTrue("today has no meals -> guidance, got ${card.title}", card.title.contains("还没有记餐"))
    }

    @Test
    fun trainCard_draftProgress_showsCompletedAndRemainingSets() {
        val plan = WorkoutPlan(
            id = "p1", name = "A 推", exercises = listOf(
                PlanExercise(id = "e1", name = "坐姿器械推胸", libId = "0577", sets = 3, minReps = 8, maxReps = 12, weightKg = 40.0),
                PlanExercise(id = "e2", name = "上斜哑铃卧推", libId = "0664", sets = 3, minReps = 8, maxReps = 12, weightKg = 15.0)
            )
        )
        val rawDraft = FitCommandBus.draftForPlan(plan)
        val draft = rawDraft.copy(exercises = rawDraft.exercises.mapIndexed { ei, ex ->
            if (ei == 0) ex.copy(sets = ex.sets.mapIndexed { si, st -> if (si == 0) st.copy(done = true) else st }) else ex
        })
        val st = AppState(userProfile = baseProfile(), plans = listOf(plan), draft = draft, selectedPlanId = "p1")
        val card = ProactiveInsightEngine.buildForPage(st, ProactiveInsightEngine.PAGE_TRAIN, today)!!
        assertTrue(card.title.contains("已完成 1/6 组"))
        assertTrue(card.body.contains("还剩 5 组"))
        assertTrue(card.evidence.any { it.contains("已勾正式组 1 / 总计 6 组") })
    }

    @Test
    fun reviewCard_weeklySummary_comparesThisWeekAndAllowsCoachDeepDive() {
        val st = AppState(
            userProfile = baseProfile(),
            history = listOf(
                session("w1", "2026-12-29", volume = 1000.0), // last week
                session("t1", "2027-01-04", volume = 1200.0),
                session("t2", "2027-01-05", volume = 1300.0)
            )
        )
        val card = ProactiveInsightEngine.buildForPage(st, ProactiveInsightEngine.PAGE_REVIEW, today)!!
        assertTrue(card.title.contains("本周已训练 2 次"))
        assertTrue(card.title.contains("2500"))
        assertTrue(card.body.contains("提升"))
        assertTrue(card.evidence.any { it.contains("上周训练 1 次") })
        assertEquals(ProactiveInsightEngine.ACTION_COACH, card.actionType)
        assertTrue(card.actionTarget.isNotBlank())
    }

    @Test
    fun homeCard_mealGapAndTrainingSuggestion_areDeterministic() {
        val lowProtein = AppState(
            userProfile = baseProfile(),
            nutritionDays = mapOf(today.toString() to mealDay(today.toString(), 900.0, 20.0, meals = 1))
        )
        val c1 = ProactiveInsightEngine.buildForPage(lowProtein, ProactiveInsightEngine.PAGE_HOME, today)!!
        assertEquals("meal_gap", c1.type)
        assertTrue(c1.title.contains("蛋白还差"))
        assertEquals(ProactiveInsightEngine.ACTION_DIET, c1.actionType)

        val training = AppState(
            userProfile = baseProfile(),
            history = listOf(session("t0", "2027-01-05")),
            plans = listOf(WorkoutPlan(id = "p1", name = "B 拉", exercises = listOf(
                PlanExercise(id = "e1", name = "高位下拉", libId = "0238", sets = 3, minReps = 10, maxReps = 12, weightKg = 25.0)
            )))
        )
        val c2 = ProactiveInsightEngine.buildForPage(training, ProactiveInsightEngine.PAGE_HOME, today)!!
        assertNotEquals("meal_gap", c2.type)
        assertTrue(c2.evidence.isNotEmpty())
        assertTrue(c2.evidence.any { it.contains("上次训练") || it.contains("近 14 天") })
    }

    @Test
    fun aiBlocks_insightToBlocksAndFactoryTypes_areSerializableAndPreviewOnly() {
        val card = ProactiveInsightEngine.buildForPage(AppState(userProfile = baseProfile()), ProactiveInsightEngine.PAGE_REVIEW, today)!!
        val blocks = card.toBlocks()
        assertEquals(2, blocks.size)
        assertEquals(AiBlock.TYPE_INSIGHT_CARD, blocks[0].type)
        assertEquals(AiBlock.TYPE_EVIDENCE, blocks[1].type)
        assertTrue(blocks.all { it.type in AiBlock.ALLOWED_TYPES })
        assertEquals(AiBlock.TYPE_PLAN_DIFF, AiBlock.planDiff("方案预览", listOf("+1 套课表")).type)
        assertEquals(AiBlock.TYPE_MEAL_DRAFT, AiBlock.mealDraft("餐食草稿", listOf("鸡胸饭 600 kcal")).type)
        assertTrue(AiBlock.planDiff("x", emptyList()).modelLabel.contains("预览"))
        assertTrue(AiBlock.mealDraft("x", emptyList()).modelLabel.contains("草稿"))
        val ls = kotlinx.serialization.builtins.ListSerializer(AiBlock.serializer())
        val back = json.decodeFromString(ls, json.encodeToString(ls, blocks))
        assertEquals(blocks, back)
    }
}
