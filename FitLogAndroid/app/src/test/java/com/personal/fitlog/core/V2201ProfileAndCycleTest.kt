package com.personal.fitlog.core

import com.personal.fitlog.ai.SmartFoodAnalyzer
import com.personal.fitlog.core.coach.CoachOfflinePlanner
import com.personal.fitlog.model.AppSettings
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.CycleTrackerData
import com.personal.fitlog.model.LibraryExercise
import com.personal.fitlog.model.MealSlot
import com.personal.fitlog.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** V2.20.x: offline planner obeys profile (weeklyDays / place / goal / injury) and cycle prediction uses history. */
class V2201ProfileAndCycleTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val realLib: List<LibraryExercise> by lazy {
        json.decodeFromString(ListSerializer(LibraryExercise.serializer()), File("src/main/assets/exercises.json").readText(Charsets.UTF_8))
    }

    @Suppress("unused")
    private fun lib(): List<LibraryExercise> = listOf(
        LibraryExercise("0577", "坐姿器械推胸", equipment = "器械", pattern = "push", trainingType = "strength", defaultWeightKg = 20.0),
        LibraryExercise("0664", "上斜哑铃卧推", equipment = "哑铃", pattern = "push", trainingType = "strength", defaultWeightKg = 12.0),
        LibraryExercise("0201", "坐姿哑铃推举", equipment = "哑铃", pattern = "push", trainingType = "strength", defaultWeightKg = 8.0),
        LibraryExercise("0334", "器械夹胸飞鸟", equipment = "器械", pattern = "push", trainingType = "strength", defaultWeightKg = 12.0),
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

    private fun profile(
        days: Int, place: String, goals: List<String>, level: String = "新手", injury: String = "无"
    ) = UserProfile(
        gender = "female", heightCm = 165.0, age = 28,
        goalType = goals.joinToString("、"), goalTypes = goals,
        trainingLevel = level, weeklyDays = days, trainingPlace = place, injuryNote = injury,
        dietPreference = "无", assessmentDone = true
    )

    @Test
    fun offlinePlanner_usesWeeklyDaysPlaceGoalFromProfile_whenQuestionIsGeneric() {
        // 2 days, bodyweight, fat loss, beginner -> 2 full-body home plans with fat-loss goal + cardio
        val p2 = profile(2, "徒手", listOf("减脂"))
        val plans2 = CoachOfflinePlanner.buildPlansFromQuestion("帮我排个训练计划", realLib, 1000L, p2)
        assertNotNull(plans2)
        assertEquals(2, plans2!!.size)
        val title2 = plans2.first().batchTitle
        assertTrue("batch title should include profile goal+place: $title2", title2.contains("减脂") && title2.contains("徒手"))
        val libById = realLib.associateBy { it.id }
        plans2.forEach { p ->
            assertTrue("profile days should be in plan note: ${p.note}", p.note.contains("每周 2 天"))
            p.exercises.filter { it.pattern != "cardio" }.forEach { e ->
                val l = libById[e.libId]
                val homeOk = l != null && (listOf("自重", "徒手", "弹力带", "哑铃").any { l.equipment.contains(it) } ||
                    listOf("俯卧撑", "徒手", "深蹲", "臀桥", "箭步蹲").any { e.name.contains(it) })
                assertTrue("home plan must not use gym machine: ${e.name} (${l?.equipment})", homeOk)
            }
        }

        // 4 days, gym, muscle gain, experienced -> 4-day split
        val p4 = profile(4, "健身房", listOf("增肌"), level = "有基础")
        val plans4 = CoachOfflinePlanner.buildPlansFromQuestion("帮我排个训练计划", realLib, 2000L, p4)
        assertEquals(4, plans4!!.size)
        assertTrue("4-day title: ${plans4.first().batchTitle}", plans4.first().batchTitle.contains("增肌") && plans4.first().batchTitle.contains("四分化"))

        // 6 days -> 4 rotating templates (PPL + full body), note explains rotation
        val p6 = p4.copy(weeklyDays = 6)
        val plans6 = CoachOfflinePlanner.buildPlansFromQuestion("帮我排个训练计划", realLib, 3000L, p6)
        assertEquals(4, plans6!!.size)
        assertTrue("6-day title: ${plans6.first().batchTitle}", plans6.first().batchTitle.contains("轮换"))
        assertTrue("6-day note: ${plans6.first().note}", plans6.first().note.contains("每周可练 6 天") && plans6.first().note.contains("轮换"))
    }

    @Test
    fun offlinePlanner_explicitQuestionWins_andInjuryNoteRestrictsRiskyMovements() {
        // Profile says 5 days, question explicitly says 2 days -> follow the question
        val p5 = profile(5, "健身房", listOf("增肌"), level = "有基础")
        val plans2 = CoachOfflinePlanner.buildPlansFromQuestion("帮我排个一周两练计划", realLib, 4000L, p5)
        assertEquals(2, plans2!!.size)
        assertTrue("explicit split should win: ${plans2.first().batchTitle}", plans2.first().batchTitle.contains("二分化"))

        // Knee injury: no squat / lunge / jumping / leg press, and notes explicitly warn + advise consulting a professional
        val injured = profile(3, "健身房", listOf("增肌"), level = "有基础", injury = "右膝半月板不适")
        val plansInj = CoachOfflinePlanner.buildPlansFromQuestion("帮我排个训练计划", realLib, 5000L, injured)!!
        assertTrue(plansInj.isNotEmpty())
        val allNames = plansInj.flatMap { p -> p.exercises.map { it.name } }
        listOf("深蹲", "箭步", "跳", "波比", "腿举", "哈克").forEach { bad ->
            assertFalse("knee injury plan must avoid $bad: $allNames", allNames.any { it.contains(bad) })
        }
        assertTrue(plansInj.all { it.note.contains("右膝半月板不适") && it.note.contains("咨询") })
        // A non-injured user with the same profile still gets squats/lunges available
        val healthy = injured.copy(injuryNote = "无")
        val plansHealthy = CoachOfflinePlanner.buildPlansFromQuestion("帮我排个训练计划", realLib, 5000L, healthy)!!
        assertFalse(plansHealthy.all { p -> p.exercises.none { it.name.contains("深蹲") || it.name.contains("箭步") || it.name.contains("腿举") } })
        assertTrue(plansHealthy.all { !it.note.contains("咨询") })
    }

    @Test
    fun cycleEngine_usesHistoryAverageAndFlagsIrregularCycles() {
        // 3 regular 28-day cycles; manually stored cycleLengthDays=30 is stale and should be overridden by history
        val regular = CycleTrackerData(
            lastPeriodStart = "2026-12-24", periodLengthDays = 5, cycleLengthDays = 30,
            history = listOf("2026-12-24", "2026-11-26", "2026-10-29", "2026-10-01")
        )
        val s = CycleTrackerEngine.summarize(regular, LocalDate.of(2027, 1, 10))!!
        assertEquals(28, s.cycleLengthDays)
        assertTrue(s.predictedFromHistory)
        assertEquals(3, s.cyclesUsed)
        assertEquals(0, s.cycleVariabilityDays)
        assertFalse(s.isIrregular)
        assertEquals("2027-01-21", s.nextPeriodDate)
        assertTrue("note should explain history average: ${s.note}", s.note.contains("平均长度 28 天"))
        assertFalse(s.note.contains("不规律"))

        // Irregular intervals 24 / 33 / 30 (range 9 days) -> average 29, flagged irregular with explicit warning
        val irregular = CycleTrackerData(
            lastPeriodStart = "2026-12-27", periodLengthDays = 5, cycleLengthDays = 28,
            history = listOf("2026-12-27", "2026-11-27", "2026-10-25", "2026-10-01")
        )
        val si = CycleTrackerEngine.summarize(irregular, LocalDate.of(2027, 1, 5))!!
        assertEquals(29, si.cycleLengthDays)
        assertEquals(3, si.cyclesUsed)
        assertEquals(9, si.cycleVariabilityDays)
        assertTrue(si.isIrregular)
        assertTrue("irregular note must warn + advise medical advice: ${si.note}", si.note.contains("不规律") && si.note.contains("医生"))
        assertTrue("irregular note must say not for contraception: ${si.note}", si.note.contains("避孕"))
        assertTrue(CycleTrackerEngine.uiSummary(irregular, LocalDate.of(2027, 1, 5)).contains("偏不规律"))

        // No history -> fall back to the manual length and say so
        val manual = CycleTrackerData(lastPeriodStart = "2027-01-01", periodLengthDays = 5, cycleLengthDays = 30)
        val sm = CycleTrackerEngine.summarize(manual, LocalDate.of(2027, 1, 8))!!
        assertFalse(sm.predictedFromHistory)
        assertEquals(30, sm.cycleLengthDays)
        assertTrue(sm.note.contains("按你设置的 30 天"))
    }

    @Test
    fun mealSlotLabels_haveNoHardcodedClockTimes_andLegacyDataIsNormalized() {
        val labels = SeedData.defaultMealSlots().map { it.label }
        assertTrue("slot labels must not hardcode clock times: $labels", labels.none { it.contains(":") || it.any { c -> c.isDigit() } })
        assertTrue(labels.contains("早餐") && labels.contains("午餐") && labels.contains("晚餐"))
        // existing users with legacy labels like "08:00 早餐" get plain labels after normalize
        val legacy = AppState(settings = AppSettings(mealSlots = listOf(
            MealSlot("breakfast", "08:00 早餐", ""), MealSlot("lunch", "12:00 午餐", ""), MealSlot("dinner", "19:00 晚餐", "")
        )))
        val norm = LogicV2.normalize(legacy, 38)
        assertEquals(listOf("早餐", "午餐", "晚餐"), norm.settings.mealSlots.map { it.label })
    }

    @Test
    fun mealAnalyzerContext_includesMealSlotAndPriorMealTextAsContextOnly() {
        val ctx = SmartFoodAnalyzer.buildMealContextBlock("早餐", "- 早餐：鸡蛋 2 个（约 150 kcal / 蛋白 13g）")
        assertTrue(ctx.contains("当前这餐所属餐次：早餐"))
        assertTrue(ctx.contains("鸡蛋 2 个（约 150 kcal / 蛋白 13g）"))
        assertTrue("must forbid double counting prior meals: $ctx", ctx.contains("只统计本次识别的这一餐") && ctx.contains("绝不把既往餐食重复计入本餐"))
        assertTrue("must state earlier photos are not resent: $ctx", ctx.contains("不含此前照片"))
        val empty = SmartFoodAnalyzer.buildMealContextBlock("晚餐", "")
        assertTrue(empty.contains("当前这餐所属餐次：晚餐") && empty.contains("不要虚构"))
        // vision/text prompts are built from the system prompt passed by analyze(); helper output must be bounded
        assertTrue(SmartFoodAnalyzer.buildMealContextBlock("午餐", "x".repeat(5000)).length < 2200)
    }

}
