import com.personal.fitlog.core.DietCoachEngine
import com.personal.fitlog.core.coach.AiCoachEngine
import com.personal.fitlog.core.knowledge.KnowledgePack
import com.personal.fitlog.core.knowledge.KnowledgeSearch
import com.personal.fitlog.model.AppSettings
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.BodyScan
import com.personal.fitlog.model.DayNutrition
import com.personal.fitlog.model.MealSlot
import com.personal.fitlog.model.UserProfile
import com.personal.fitlog.model.WorkoutSession
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** V2.19.0: knowledge v8 vector/fuzzy RAG + personalized professional diet engine + AI coach context enrichment. */
class V2190AiUpgradeTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val pack: KnowledgePack = json.decodeFromString(
        KnowledgePack.serializer(),
        File("src/main/assets/knowledge_pack.json").readText(Charsets.UTF_8)
    )
    private val today = LocalDate.of(2027, 1, 3)

    private fun slots() = listOf(
        MealSlot("breakfast", "早餐"), MealSlot("lunch", "午餐"),
        MealSlot("dinner", "晚餐"), MealSlot("pre_workout", "练前加餐"), MealSlot("other", "加餐")
    )

    private fun scan(weight: Double = 62.0) = BodyScan(
        id = "s1", date = today.minusDays(1).toString(), source = "manual", updatedAt = 1L,
        weightKg = weight, bmrKcal = 1380.0
    )

    private fun user(
        pref: String = "乳糖不耐，不吃海鲜",
        place: String = "健身房",
        goals: List<String> = listOf("减脂"),
        mealCount: Int = 2
    ) = UserProfile(
        gender = "female", heightCm = 165.0, age = 28,
        goalType = goals.joinToString("、"), goalTypes = goals,
        trainingLevel = "新手", weeklyDays = 3, trainingPlace = place,
        injuryNote = "无", dietPreference = pref, dietContext = "食堂外卖",
        dailyActivity = "轻度", sleepQuality = "一般", eveningSnack = "水果",
        mealCount = mealCount, assessmentDone = true
    )

    @Test
    fun knowledgeV8_containsPlansAndVectorFuzzySearchWorks() {
        assertTrue(pack.version >= 8)
        assertTrue("训练计划 topic missing", pack.topics.contains("训练计划"))
        assertTrue(pack.entries.count { it.id.startsWith("plan_") } >= 40)
        val ppl = KnowledgeSearch.search(pack, "推啦腿 三分化 一周几练", limit = 6)
        assertTrue("fuzzy PPL miss: " + ppl.map { it.entry.id }, ppl.any { it.entry.id.startsWith("plan_ppl") || it.entry.id == "plan_split_choice_guide" })
        val strong = KnowledgeSearch.search(pack, "stonglifts 5x5 新手", limit = 6)
        assertTrue("typo stronglifts miss: " + strong.map { it.entry.id }, strong.any { it.entry.id == "plan_stronglifts_5x5" || it.entry.id == "plan_beginner_choice_guide" })
        val home = KnowledgeSearch.search(pack, "居家没器械怎么开始练", limit = 6)
        assertTrue("home bodyweight miss: " + home.map { it.entry.id }, home.any { it.entry.id.startsWith("plan_bwf") || it.entry.id.startsWith("plan_hybrid") || it.entry.id == "kb2_home_dumbbell_minimal" })
        val vec = KnowledgeSearch.vectorSearch(pack, "新手想增肌一周三练推拉腿", limit = 6)
        assertTrue("vector search returned no plan/beginner hits", vec.any { it.entry.id.startsWith("plan_") || it.entry.id.startsWith("tr_") || it.entry.id.startsWith("kb2_") })
    }

    @Test
    fun dietCoach_cuttingLactoseSeafoodIntolerant_respectsProfileAndMealCount() {
        val state = AppState(
            userProfile = user(pref = "乳糖不耐，不吃海鲜", mealCount = 2),
            settings = AppSettings(mealSlots = slots()),
            bodyScans = listOf(scan()),
            history = listOf(WorkoutSession(id = "w1", date = today.toString(), startEpochMs = 1, endEpochMs = 2, durationSec = 3600, planId = "p1", planName = "A"))
        )
        val a = DietCoachEngine.recommend(state, today, pack)
        assertTrue(a.isTrainingDay)
        assertEquals(2, a.mealPlan.size)
        assertTrue("goal should be fat loss: ${a.goalLabel}", a.goalLabel.contains("减脂"))
        assertTrue("kcal must not be below BMR", a.targetKcal >= a.bmr)
        assertTrue("protein should be 1.6-2.2 g/kg, got ${a.targetProteinG}", a.targetProteinG in 95..140)
        val items = a.mealPlan.flatMap { it.items }.joinToString(" ")
        assertFalse("lactose intolerant plan must not include milk: $items", items.contains("牛奶") || items.contains("酸奶") || items.contains("希腊"))
        assertFalse("no-seafood plan must not include fish/shrimp: $items", items.contains("鱼") || items.contains("虾"))
        assertTrue("should note lactose avoidance", a.cautions.any { it.contains("乳糖") })
        assertTrue("should cite RAG nutrition evidence", a.ragIds.isNotEmpty())
        val ctx = DietCoachEngine.buildPromptContext(state, today)
        assertTrue(ctx.contains("headline") && ctx.contains("mealPlan"))
    }

    @Test
    fun dietCoach_vegan_noAnimalSources_andRestDayLowerThanTrainingDay() {
        val veganState = AppState(userProfile = user(pref = "纯素，乳糖不耐，不吃海鲜", mealCount = 3), settings = AppSettings(mealSlots = slots()), bodyScans = listOf(scan(weight = 70.0)))
        val a = DietCoachEngine.recommend(veganState, today, pack)
        assertFalse(a.isTrainingDay)
        val items = a.mealPlan.flatMap { it.items }.joinToString(" ")
        listOf("鸡胸", "牛肉", "鱼", "虾", "鸡蛋", "牛奶", "酸奶", "乳清").forEach { forbidden ->
            assertFalse("vegan plan must not include $forbidden: $items", items.contains(forbidden))
        }
        assertTrue("vegan plan should include plant protein: $items", items.contains("豆腐") || items.contains("豆") || items.contains("植物蛋白"))
        assertTrue("vegan caution should mention B12", a.cautions.any { it.contains("B12") })
        val trainState = veganState.copy(history = listOf(WorkoutSession(id = "w2", date = today.toString(), startEpochMs = 1, endEpochMs = 2, durationSec = 3600, planId = "p1", planName = "A")))
        val at = DietCoachEngine.recommend(trainState, today, pack)
        assertTrue(at.isTrainingDay)
        assertTrue("training day kcal should be >= rest day: ${at.targetKcal} vs ${a.targetKcal}", at.targetKcal >= a.targetKcal)
        assertTrue("training day hydration should be higher", at.hydrationMl > a.hydrationMl)
    }

    @Test
    fun aiCoachContext_includesPersonalizedDietPlan_andRagQueryEnrichment() {
        val homeState = AppState(
            userProfile = user(pref = "乳糖不耐，不吃海鲜", place = "居家哑铃", goals = listOf("增肌", "减脂"), mealCount = 2),
            settings = AppSettings(mealSlots = slots()),
            bodyScans = listOf(scan()   )
        )
        val ctx = AiCoachEngine.buildContextSummary(homeState, null, today.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())
        val obj = Json.parseToJsonElement(ctx).jsonObject
        assertTrue("dietCoach block missing", obj.containsKey("dietCoach"))
        val dc = obj["dietCoach"]!!.jsonObject
        assertTrue(dc["mealPlan"].toString().contains("kcal"))
        val ragQ = AiCoachEngine.buildRagQuery(homeState, "我是新手，家里只有哑铃，想增肌减脂，帮我排个一周计划")
        assertTrue("RAG query should carry profile hints: $ragQ", ragQ.contains("居家哑铃") && ragQ.contains("新手") && ragQ.contains("增肌"))
        val out = DietCoachEngine.offlineAnswer(homeState, "我乳糖不耐，减脂期食堂怎么吃", pack, today)
        assertTrue(out.contains("kcal") && out.contains("蛋白") && out.contains("知识库参考"))
    }

    @Test
    fun dietCoach_safetyMatrix_respectsVegetarianVeganSoyEggMilkAndProfileGating() {
        // Lacto-ovo vegetarian: no meat / seafood, eggs & dairy allowed, 4 meals all have protein.
        val veg = AppState(userProfile = user(pref = "蛋奶素", mealCount = 4), settings = AppSettings(mealSlots = slots()), bodyScans = listOf(scan()))
        val av = DietCoachEngine.recommend(veg, today, pack)
        assertEquals(4, av.mealPlan.size)
        val vi = av.mealPlan.flatMap { it.items }.joinToString(" ")
        listOf("鸡胸", "牛肉", "鱼虾", "虾仁", "瘦牛").forEach { assertFalse("vegetarian must not get $it: $vi", vi.contains(it)) }
        assertTrue("every meal needs a protein source: $vi", av.mealPlan.all { m -> m.items.any { it.contains("蛋白") || it.contains("鸡蛋") || it.contains("牛奶") || it.contains("豆腐") || it.contains("酸奶") } })

        // Vegan without any lactose mention must still exclude all dairy / whey / eggs.
        val veganOnly = AppState(userProfile = user(pref = "纯素", mealCount = 5), settings = AppSettings(mealSlots = slots()), bodyScans = listOf(scan()))
        val avn = DietCoachEngine.recommend(veganOnly, today, pack)
        assertEquals(5, avn.mealPlan.size)
        val vni = avn.mealPlan.flatMap { it.items }.joinToString(" ")
        listOf("鸡胸", "牛肉", "鱼", "虾", "鸡蛋", "牛奶", "酸奶", "希腊", "乳清").forEach { forbidden ->
            assertFalse("vegan (no lactose mention) must not get $forbidden: $vni", vni.contains(forbidden))
        }
        assertTrue("vegan 5-meal plan should include plant protein: $vni", vni.contains("植物蛋白") || vni.contains("豆腐") || vni.contains("豆干"))

        // Soy + egg + milk + seafood allergy/intolerance: must avoid all of them across 6 meals.
        val allergy = AppState(userProfile = user(pref = "乳糖不耐，牛奶过敏，大豆过敏，鸡蛋过敏，不吃海鲜", mealCount = 5), settings = AppSettings(mealSlots = slots()), bodyScans = listOf(scan()))
        val aa = DietCoachEngine.recommend(allergy, today, pack)
        assertEquals(5, aa.mealPlan.size)
        val ai = aa.mealPlan.flatMap { it.items }.joinToString(" ")
        listOf("豆腐", "豆干", "毛豆", "豆浆", "鸡蛋", "牛奶", "酸奶", "乳清", "希腊", "鱼", "虾").forEach { forbidden ->
            assertFalse("allergy plan must not get $forbidden: $ai", ai.contains(forbidden))
        }
        assertTrue("soy/egg/milk/seafood allergy plan must fall back to safe protein: $ai", ai.contains("豌豆") || ai.contains("鹰嘴豆"))

        // Missing profile fields: flagged as reference estimate + first caution discloses missing inputs.
        val incomplete = AppState(userProfile = user(pref = ""), settings = AppSettings(mealSlots = slots()), bodyScans = emptyList())
        val inc = DietCoachEngine.recommend(incomplete, today, pack)
        assertFalse("incomplete profile must be flagged", inc.profileComplete)
        assertTrue("first caution should disclose missing profile: ${inc.cautions.firstOrNull()}", inc.cautions.first().contains("画像还差"))
    }
}
