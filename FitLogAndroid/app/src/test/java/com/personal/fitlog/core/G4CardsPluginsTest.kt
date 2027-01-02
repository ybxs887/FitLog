package com.personal.fitlog.core

import com.personal.fitlog.core.plugin.BuiltinMarket
import com.personal.fitlog.core.plugin.PluginCardsEngine
import com.personal.fitlog.core.plugin.PluginLifecycle
import com.personal.fitlog.core.plugin.PluginReviewPolicy
import com.personal.fitlog.core.plugin.PluginValidator
import com.personal.fitlog.model.AppSettings
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.BodyScan
import com.personal.fitlog.model.CycleTrackerData
import com.personal.fitlog.model.DayNutrition
import com.personal.fitlog.model.HabitItem
import com.personal.fitlog.model.HabitLog
import com.personal.fitlog.model.HabitTrackerData
import com.personal.fitlog.model.HealthDailyCache
import com.personal.fitlog.model.MealItem
import com.personal.fitlog.model.PluginCardSpec
import com.personal.fitlog.model.PluginPackage
import com.personal.fitlog.model.WorkoutSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** V2.15.0 (G4.2): official Tier-1 home_card & report_block validation, read-only aggregation, caps and review checks. */
class G4CardsPluginsTest {
    private val today = LocalDate.of(2027, 1, 10)
    private val homePlugin: PluginPackage get() = BuiltinMarket.all.first { it.id == "home_card" }
    private val reportPlugin: PluginPackage get() = BuiltinMarket.all.first { it.id == "report_block" }
    private val cyclePlugin: PluginPackage get() = BuiltinMarket.all.first { it.id == "cycle_tracker" }

    private fun session(id: String, date: LocalDate, sets: Int) = WorkoutSession(
        id = id, date = date.toString(), startEpochMs = 0L, endEpochMs = 0L, durationSec = 1800, planName = "A 推", totalSets = sets
    )

    private fun richState(): AppState {
        val t = today.toString()
        val d1 = today.minusDays(1).toString()
        val d2 = today.minusDays(2).toString()
        return AppState(
            settings = AppSettings(
                waterTargetMl = 2500, trainDayProteinG = 110, restDayProteinG = 100,
                trainDayTargetKcal = 2100, restDayTargetKcal = 1850,
                enabledPlugins = mapOf("home_card" to true, "report_block" to true, "cycle_tracker" to true)
            ),
            nutritionDays = mapOf(
                t to DayNutrition(date = t, waterMl = 1500, meals = listOf(
                    MealItem("m1", "lunch", "午餐", kcal = 700.0, proteinG = 45.0, carbG = 70.0, fatG = 20.0),
                    MealItem("m2", "dinner", "晚餐", kcal = 500.0, proteinG = 35.0, carbG = 50.0, fatG = 15.0)
                )),
                d1 to DayNutrition(date = d1, meals = listOf(MealItem("m3", "lunch", "高蛋白", kcal = 1800.0, proteinG = 115.0))),
                d2 to DayNutrition(date = d2, meals = listOf(MealItem("m4", "lunch", "清淡", kcal = 1500.0, proteinG = 105.0)))
            ),
            healthDaily = mapOf(t to HealthDailyCache(date = t, steps = 6200)),
            history = listOf(session("s0", today, 9), session("s1", today.minusDays(1), 12), session("sOld", today.minusDays(9), 30)),
            bodyScans = listOf(
                BodyScan(id = "b1", date = today.minusDays(20).toString(), weightKg = 70.0),
                BodyScan(id = "b2", date = t, weightKg = 69.0, bodyFatPct = 18.5)
            ),
            habitTracker = HabitTrackerData(
                habits = listOf(HabitItem("h1", "喝水", "杯", 8, 1L), HabitItem("h2", "拉伸", "分钟", 2, 2L)),
                logs = listOf(HabitLog("h1", t, 8), HabitLog("h2", t, 1), HabitLog("h1", d1, 8))
            ),
            cycleTracker = CycleTrackerData(lastPeriodStart = today.minusDays(13).toString(), periodLengthDays = 5, cycleLengthDays = 28, sharePhaseWithAi = false),
            installedPlugins = listOf(homePlugin, reportPlugin, cyclePlugin)
        )
    }

    @Test
    fun officialCards_validateNormalizeInstall_andDoNotTouchOtherState() {
        listOf(homePlugin, reportPlugin).forEach { p ->
            PluginValidator.validate(p, appVersionCode = 32)
            val clean = PluginValidator.normalizeForKind(p)
            PluginValidator.validate(clean, appVersionCode = 32)
            val st = PluginLifecycle.install(AppState(), p, appVersionCode = 32)
            assertTrue(st.installedPlugins.any { it.id == p.id })
            assertEquals(0, st.mealPresets.size)
            assertTrue(st.plans.isEmpty() && st.history.isEmpty() && st.nutritionDays.isEmpty())
        }
        assertEquals(5, homePlugin.homeCards.size)
        assertEquals(5, reportPlugin.reportBlocks.size)
        homePlugin.homeCards.forEach { assertEquals(emptyList<String>(), PluginCardsEngine.validateCard(it, report = false)) }
        reportPlugin.reportBlocks.forEach { assertEquals(emptyList<String>(), PluginCardsEngine.validateCard(it, report = true)) }
        // normalize strips cross-kind payloads
        val smuggledHome = homePlugin.copy(reportBlocks = reportPlugin.reportBlocks, recipes = BuiltinMarket.all.first { it.id == "recipe_pack" }.recipes, recoveryFlows = BuiltinMarket.all.first { it.id == "recovery_pack" }.recoveryFlows, sduiScreen = BuiltinMarket.all.first { it.id == "sdui_precheck" }.sduiScreen)
        val cleanHome = PluginValidator.normalizeForKind(smuggledHome)
        assertTrue(cleanHome.reportBlocks.isEmpty() && cleanHome.recipes.isEmpty() && cleanHome.recoveryFlows.isEmpty() && cleanHome.sduiScreen == null)
        assertEquals(homePlugin.homeCards.size, cleanHome.homeCards.size)
        val smuggledReport = reportPlugin.copy(homeCards = homePlugin.homeCards)
        val cleanReport = PluginValidator.normalizeForKind(smuggledReport)
        assertTrue(cleanReport.homeCards.isEmpty())
        assertEquals(reportPlugin.reportBlocks.size, cleanReport.reportBlocks.size)
        // disabled plugin contributes no cards
        val disabled = richState().copy(installedPlugins = richState().installedPlugins.map { if (it.id == "home_card" || it.id == "report_block") it.copy(enabled = false) else it })
        assertTrue(PluginCardsEngine.homeCards(disabled, today).isEmpty())
        assertTrue(PluginCardsEngine.reportBlocks(disabled, today).isEmpty())
    }

    @Test
    fun homeCards_computeReadOnlyAggregates_hideWhenNoData_andRespectCap() {
        val st = richState()
        val cards = PluginCardsEngine.homeCards(st, today)
        assertTrue(cards.isNotEmpty())
        assertTrue("home cards must be capped", cards.size <= PluginCardsEngine.MAX_HOME_CARDS)
        val byId = cards.associateBy { it.spec.id }
        val steps = byId.getValue("home_steps").value
        assertEquals("6200 步", steps.valueText)
        assertTrue(steps.detail.contains("目标 8000 步") && steps.detail.contains("78%"))
        assertEquals(0.775f, steps.progress!!, 0.001f)
        val water = byId.getValue("home_water").value
        assertEquals("1500 ml", water.valueText)
        assertEquals(0.6f, water.progress!!, 0.001f)
        val workout = byId.getValue("home_workout").value
        assertEquals("已练 9 组", workout.valueText)
        assertTrue(workout.detail.contains("1 次训练"))
        val habit = byId.getValue("home_habit").value
        assertEquals("1 / 2 个达标", habit.valueText)
        assertEquals(0.5f, habit.progress!!, 0.001f)
        // 5th card (cycle) is hidden by the 4-card cap in this rich state; removing habit data lets cycle surface
        assertFalse(byId.containsKey("home_cycle"))
        val noHabits = st.copy(habitTracker = HabitTrackerData())
        val cards2 = PluginCardsEngine.homeCards(noHabits, today)
        val byId2 = cards2.associateBy { it.spec.id }
        assertFalse(byId2.containsKey("home_habit"))
        val cycle = byId2.getValue("home_cycle").value
        assertEquals("周期第 14 天", cycle.valueText)
        assertTrue(cycle.detail.contains("排卵期") && cycle.detail.contains("估算"))
        assertFalse("cycle card must not expose raw dates", cycle.valueText.contains("2026") || cycle.detail.contains("2026") || cycle.detail.contains("2027"))
        // without cycle_tracker plugin installed, cycle card is hidden (but habit comes back)
        val noCycle = noHabits.copy(installedPlugins = listOf(homePlugin))
        assertNull(PluginCardsEngine.computeCard(homePlugin.homeCards.first { it.id == "home_cycle" }, noCycle, today))
        // sparse state hides absent metrics gracefully
        val sparse = AppState(installedPlugins = listOf(homePlugin))
        val sparseCards = PluginCardsEngine.homeCards(sparse, today)
        assertTrue(sparseCards.none { it.spec.id == "home_steps" || it.spec.id == "home_habit" || it.spec.id == "home_cycle" })
        assertTrue(sparseCards.any { it.spec.id == "home_water" && it.value.valueText == "0 ml" })
        assertTrue(sparseCards.any { it.spec.id == "home_workout" && it.value.valueText == "今天还没练" })
        // extra metric calculations (not in builtin home order, used for coverage)
        val protein = PluginCardsEngine.computeCard(PluginCardSpec(id = "c_p", title = "蛋白", metric = "protein_today"), st, today)!!
        assertEquals("80 / 110 g", protein.valueText)
        assertEquals(0.727f, protein.progress!!, 0.001f)
        val kcal = PluginCardsEngine.computeCard(PluginCardSpec(id = "c_k", title = "热量", metric = "calories_today"), st, today)!!
        assertEquals("1200 / 2100 kcal", kcal.valueText)
        val weight = PluginCardsEngine.computeCard(PluginCardSpec(id = "c_w", title = "体重", metric = "weight"), st, today)!!
        assertEquals("69 kg", weight.valueText)
        assertTrue(weight.detail.contains("最近体测"))
        val bf = PluginCardsEngine.computeCard(PluginCardSpec(id = "c_bf", title = "体脂", metric = "bodyfat"), st, today)!!
        assertEquals("18.5%", bf.valueText)
    }

    @Test
    fun reportBlocks_computeWeeklyAggregates_hideEmpty_andRespectCap() {
        val st = richState()
        val blocks = PluginCardsEngine.reportBlocks(st, today)
        assertTrue(blocks.size in 1..PluginCardsEngine.MAX_REPORT_BLOCKS)
        val byId = blocks.associateBy { it.spec.id }
        assertEquals(5, blocks.size)
        assertEquals("21 组", byId.getValue("report_sets").value.valueText) // 9 + 12, old 30 sets excluded
        assertTrue(byId.getValue("report_sets").value.detail.contains("2 次训练"))
        assertEquals("2 次", byId.getValue("report_workouts").value.valueText)
        // protein days: today 80<110 no, yesterday 115>=110 yes, day-2 105>=100 yes => 2/7
        assertEquals("2 / 7 天", byId.getValue("report_protein_days").value.valueText)
        assertEquals(2f / 7f, byId.getValue("report_protein_days").value.progress!!, 0.001f)
        val wt = byId.getValue("report_weight_trend").value
        assertEquals("69 kg", wt.valueText)
        assertTrue(wt.detail.contains("-1 kg") && wt.detail.contains("较 "))
        // habit_week: habits 2 x 7 = 14 cells; h1 today+yesterday = 2 hits, h2 today 1<2 no => 2/14 = 14%
        val hw = byId.getValue("report_habit_week").value
        assertEquals("14%", hw.valueText)
        assertEquals(2f / 14f, hw.progress!!, 0.001f)
        // no habits & no body scans -> those blocks hidden without error
        val sparse = AppState(installedPlugins = listOf(reportPlugin))
        val sparseBlocks = PluginCardsEngine.reportBlocks(sparse, today)
        assertTrue(sparseBlocks.none { it.spec.id == "report_habit_week" || it.spec.id == "report_weight_trend" })
        assertTrue(sparseBlocks.any { it.spec.id == "report_sets" && it.value.valueText == "0 组" })
        // cap: custom plugin with 8 blocks gets truncated to MAX_REPORT_BLOCKS
        val extra = reportPlugin.copy(id = "report_many", name = "多块", reportBlocks = (1..8).map { PluginCardSpec(id = "rep_$it", title = "块$it", metric = "weekly_sets") })
        val capped = PluginCardsEngine.reportBlocks(sparse.copy(installedPlugins = listOf(extra)), today)
        assertEquals(PluginCardsEngine.MAX_REPORT_BLOCKS, capped.size)
    }

    @Test
    fun invalidCardsAndSpoofedOfficialIdsRejected_reviewPolicyCoversBoth() {
        val h = homePlugin
        val r = reportPlugin
        val badPackages = listOf(
            h.copy(id = "home_bad_metric", name = "坏指标", homeCards = listOf(PluginCardSpec(id = "x1", title = "坏", metric = "secret_metric"))),
            h.copy(id = "home_bad_title", name = "坏标题", homeCards = listOf(PluginCardSpec(id = "x2", title = "很".repeat(25), metric = "steps"))),
            h.copy(id = "home_bad_target", name = "坏目标", homeCards = listOf(PluginCardSpec(id = "x3", title = "目标", metric = "steps", target = -5.0))),
            h.copy(id = "home_bad_style", name = "坏样式", homeCards = listOf(PluginCardSpec(id = "x4", title = "样式", metric = "steps", style = "neon"))),
            h.copy(id = "home_dup", name = "重复卡", homeCards = listOf(PluginCardSpec(id = "x5", title = "A", metric = "steps"), PluginCardSpec(id = "x5", title = "B", metric = "steps"))),
            h.copy(id = "home_empty", name = "空卡", homeCards = emptyList()),
            // steps is a home-only metric, rejected on report_block
            r.copy(id = "report_bad_metric", name = "坏汇报", reportBlocks = listOf(PluginCardSpec(id = "y1", title = "步数", metric = "steps"))),
            r.copy(id = "report_dup", name = "重复块", reportBlocks = listOf(PluginCardSpec(id = "y2", title = "A", metric = "weekly_sets"), PluginCardSpec(id = "y2", title = "B", metric = "weekly_sets"))),
            r.copy(id = "report_empty", name = "空汇报", reportBlocks = emptyList())
        )
        badPackages.forEach { bad -> assertThrows(IllegalArgumentException::class.java) { PluginValidator.validate(bad, appVersionCode = 32) } }
        assertThrows(IllegalArgumentException::class.java) { PluginValidator.validate(h.copy(name = "篡改首页卡"), appVersionCode = 32) }
        assertThrows(IllegalArgumentException::class.java) { PluginValidator.validate(r.copy(name = "篡改汇报块"), appVersionCode = 32) }

        val rh = PluginReviewPolicy.assess(h, 32)
        assertEquals("verified", rh.level)
        assertFalse(rh.requiresManualConfirm)
        assertTrue(rh.checks.any { it.contains("只读") && it.contains("不进入 AI") })
        val rr = PluginReviewPolicy.assess(r, 32)
        assertEquals("verified", rr.level)
        assertTrue(rr.checks.any { it.contains("近 7 天") && it.contains("不上传") })
        // community home_card passes validation with unsigned warning + manual confirm
        val communityHome = h.copy(id = "community_home_safe", name = "社区首页卡", author = "third")
        PluginValidator.validate(communityHome, appVersionCode = 32)
        val rc = PluginReviewPolicy.assess(communityHome, 32)
        assertEquals("manual_review", rc.level)
        assertTrue(rc.requiresManualConfirm && rc.warnings.any { it.contains("未签名") })
    }
}
