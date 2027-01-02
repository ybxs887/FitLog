package com.personal.fitlog.core

import com.personal.fitlog.core.coach.AiTargetAdvisor
import com.personal.fitlog.core.knowledge.KnowledgePack
import com.personal.fitlog.core.knowledge.KnowledgeSearch
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.MealSlot
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * V2.19.0: professional, personalized diet recommendation engine (pure JVM, offline, deterministic).
 * Combines profile goals, body scans, training/rest day, meal rhythm, diet preferences/allergens, meal context,
 * recent intake history and knowledge-pack RAG evidence. Used by AI Coach context/prompt + Diet page card + offline Q&A.
 */
object DietCoachEngine {

    data class MealSuggestion(
        val slotId: String,
        val slotLabel: String,
        val targetKcal: Int,
        val targetProteinG: Int,
        val items: List<String>,
        val tip: String = ""
    )

    data class DietAdvice(
        val goalLabel: String,
        val isTrainingDay: Boolean,
        val targetKcal: Int,
        val targetProteinG: Int,
        val targetCarbG: Int,
        val targetFatG: Int,
        val bmr: Double,
        val tdee: Double,
        val weightKg: Double,
        val mealCount: Int,
        val headline: String,
        val summary: String,
        val mealPlan: List<MealSuggestion>,
        val hydrationMl: Int,
        val fiberNote: String,
        val snackTip: String,
        val cautions: List<String>,
        val basis: List<String>,
        val ragIds: List<String>,
        val profileComplete: Boolean = true
    )

    private val DIET_QUERY = Regex("吃|饮食|餐|蛋白|热量|碳水|脂肪|食谱|外卖|食堂|减脂|增肌|补剂|肌酸|营养|饿|早餐|午餐|晚餐|加餐|夜宵|主食|蔬菜|水果|喝|水")

    fun isDietQuestion(question: String): Boolean = question.isNotBlank() && DIET_QUERY.containsMatchIn(question)

    fun isTrainingDay(state: AppState, today: LocalDate): Boolean {
        val ds = today.toString()
        val day = state.nutritionDays[ds]
        if (day?.mode == "train") return true
        if (day?.mode == "rest") return false
        return state.history.any { it.date == ds }
    }

    private fun containsAny(text: String, vararg keys: String): Boolean = keys.any { text.contains(it, ignoreCase = true) }

    private fun proteinSources(
        vegetarian: Boolean,
        vegan: Boolean,
        lactoseFree: Boolean,
        noEgg: Boolean,
        noSoy: Boolean,
        noSeafood: Boolean,
        noBeef: Boolean,
        noPork: Boolean,
        lactoseIntolerant: Boolean
    ): List<Pair<String, Pair<Int, Int>>> {
        // name to (protein per serving, kcal per serving)
        val out = mutableListOf<Pair<String, Pair<Int, Int>>>()
        if (!vegan && !vegetarian && !noBeef) out += "瘦牛肉 100g" to (22 to 150)
        if (!vegan && !vegetarian && !noPork) out += "鸡胸肉 120g" to (27 to 150)
        if (!vegan && !vegetarian && !noSeafood) out += "鱼虾 120g" to (24 to 130)
        if (!vegan && !vegetarian && !noSeafood) out += "虾仁 120g" to (22 to 110)
        if (!vegan && !noEgg) out += "鸡蛋 2 个" to (13 to 150)
        if (!noSoy) out += "北豆腐 180g" to (16 to 150)
        if (!noSoy) out += "卤豆干 80g" to (12 to 120)
        if (!noSoy) out += "毛豆仁 80g" to (10 to 100)
        if (vegan && !noSoy) out += "北豆腐 200g + 毛豆 60g" to (24 to 230)
        if (vegan && !noSoy) out += "天贝/豆干 120g" to (22 to 210)
        if (!vegan && !lactoseFree && !lactoseIntolerant) out += "无糖希腊酸奶 150g" to (15 to 120)
        if (!vegan && !lactoseFree && !lactoseIntolerant) out += "低脂牛奶 300ml" to (10 to 150)
        if (!vegan && !lactoseFree && !lactoseIntolerant) out += "乳清蛋白 1 勺（约 25g 蛋白）" to (25 to 120)
        if (vegan) out += "植物蛋白粉 1 勺（豌豆/大米蛋白，约 24g 蛋白）" to (24 to 115)
        else if (lactoseFree || lactoseIntolerant) {
            if (lactoseIntolerant) out += "植物蛋白粉 1 勺（豌豆/大米蛋白，约 24g 蛋白）" to (24 to 115)
            else out += "分离乳清 1 勺（约 24g 蛋白，几乎不含乳糖）" to (24 to 115)
        }
        if (!noSoy && (lactoseFree || lactoseIntolerant)) out += "无糖豆浆 400ml" to (12 to 130)
        if (!noEgg && !vegan) out += "鸡蛋白/蛋白块（按需）" to (10 to 60)
        return out.ifEmpty {
            if (noSoy) listOf("豌豆蛋白粉 1 勺（约 24g 蛋白）" to (24 to 115), "鹰嘴豆 150g（熟）" to (12 to 190))
            else listOf("北豆腐 200g" to (16 to 170), "毛豆仁 100g" to (12 to 120))
        }
    }

    private fun carbsFor(trainingDay: Boolean, vegetarian: Boolean): String = if (trainingDay) {
        if (vegetarian) "杂粮饭/糙米饭 1 拳 + 红薯/玉米 1 小份" else "杂粮饭/糙米饭 1~1.5 拳 + 红薯/玉米 1 小份"
    } else {
        "杂粮饭/糙米饭 0.5~1 拳或红薯 1 个"
    }

    fun recommend(state: AppState, today: LocalDate = LocalDate.now(), pack: KnowledgePack? = null): DietAdvice {
        val p = state.userProfile
        val s = state.settings
        val scanW = state.bodyScans.sortedWith(compareBy({ it.date }, { it.updatedAt })).lastOrNull()?.weightKg?.takeIf { it in 30.0..300.0 }
        val target = AiTargetAdvisor.suggest(state)
        val missingInputs = AiTargetAdvisor.missingInputs(state)
        val profileComplete = missingInputs.isEmpty()
        val training = isTrainingDay(state, today)
        // V2.21.x accuracy: the AI meal card must speak the SAME target numbers as the diet page budget ring
        // (settings current train/rest targets). AiTargetAdvisor.suggest is only a fallback when settings are invalid.
        val settingKcal = (if (training) s.trainDayTargetKcal else s.restDayTargetKcal).takeIf { it in 800..6000 }
        val settingProtein = (if (training) s.trainDayProteinG else s.restDayProteinG).takeIf { it in 20..400 }
        val targetKcalSource = if (settingKcal != null) "当前目标（与饮食页预算一致）" else "AI 参考目标（尚未应用你的目标设置）"
        val targetKcal = settingKcal ?: if (training) target.trainKcal else target.restKcal
        val targetProtein = settingProtein ?: if (training) target.trainProteinG else target.restProteinG
        val weight = target.weightKg
        val fatG = ((weight * 0.8).coerceAtLeast((targetKcal * 0.20 / 9.0))).roundToInt().coerceAtLeast(35)
        val carbG = (((targetKcal - targetProtein * 4.0 - fatG * 9.0) / 4.0).coerceAtLeast(80.0)).roundToInt()

        // preference / allergy flags
        val prefText = listOf(p.dietPreference, p.dietContext, p.mealRhythmNote).joinToString(" ").lowercase()
        val memText = state.aiMemories.joinToString(" ") { it.text }.lowercase()
        val all = "$prefText $memText"
        val allergenMentions = listOf("花生", "坚果", "牛奶", "乳制品", "鸡蛋", "大豆", "豆制品", "小麦", "麸质", "鱼", "虾", "蟹", "海鲜", "芝麻", "芒果")
            .filter { containsAny(all, it) }
        val lactose = containsAny(all, "乳糖", "牛奶", "乳制品", "奶") && !containsAny(all, "喜欢牛奶", "每天喝奶")
        val lactoseAllergy = allergenMentions.any { containsAny(it, "奶", "乳") }
        // true milk-protein allergy (not lactose intolerance) must also avoid whey isolate
        val milkAllergy = lactoseAllergy || containsAny(all, "牛奶过敏", "乳制品过敏", "奶过敏", "milk allergy", "酪蛋白")
        val lactoseFree = lactose || lactoseAllergy
        val vegetarian = containsAny(all, "素食", "吃素", "不吃肉", "蛋奶素", "奶蛋素", "植物性饮食", "vegetarian", "lacto")
        val vegan = containsAny(all, "纯素", "vegan", "全素", "蛋奶也不吃")
        val noEgg = vegan || allergenMentions.any { containsAny(it, "蛋") }
        val noSoy = allergenMentions.any { containsAny(it, "豆") }
        val noSeafood = allergenMentions.any { containsAny(it, "海鲜", "鱼", "虾", "蟹") } || containsAny(all, "不吃海鲜", "海鲜过敏", "不吃鱼")
        val noBeef = containsAny(all, "不吃牛肉", "不吃牛")
        val noPork = containsAny(all, "不吃猪", "清真", "muslim", "halal")
        val takeout = containsAny(all, "外卖", "食堂", "外食", "点餐")
        val budget = containsAny(all, "预算", "省钱", "宿舍", "学生", "便宜", "省钱")
        val sources = proteinSources(vegetarian, vegan, lactoseFree, noEgg, noSoy, noSeafood, noBeef, noPork, milkAllergy)

        // choose meal slots honoring mealCount & actual rhythm
        val slots: List<MealSlot> = s.mealSlots.ifEmpty {
            listOf(
                MealSlot("breakfast", "早餐"), MealSlot("lunch", "午餐"),
                MealSlot("dinner", "晚餐"), MealSlot("other", "加餐")
            )
        }
        val mainSlots = slots.filter { it.id in listOf("breakfast", "lunch", "dinner") }
            .sortedBy { listOf("breakfast", "lunch", "dinner").indexOf(it.id) }
        val mealCount = p.mealCount.coerceIn(1, 6)
        val chosen: List<MealSlot> = when {
            mainSlots.isEmpty() -> slots.take(mealCount)
            mealCount <= 1 -> listOf(mainSlots.last())
            mealCount == 2 -> if (mainSlots.size >= 3) listOf(mainSlots[1], mainSlots[2]) else mainSlots.take(2)
            mealCount == 3 -> mainSlots.take(3)
            else -> (mainSlots + slots.filter { it.id !in listOf("breakfast", "lunch", "dinner") }).take(mealCount)
        }.ifEmpty { mainSlots }
        val weights = chosen.map { sl ->
            when {
                sl.id == "breakfast" -> 0.25
                sl.id == "lunch" -> 0.34
                sl.id == "dinner" -> 0.30
                else -> 0.15
            }
        }
        val sumW = weights.sum().coerceAtLeast(0.01)
        var proteinCursor = 0
        val plan = chosen.mapIndexed { idx, sl ->
            val share = weights[idx] / sumW
            val k = (targetKcal * share).roundToInt()
            val pro = (targetProtein * share).coerceAtLeast(10.0).roundToInt()
            val picked = mutableListOf<Pair<String, Pair<Int, Int>>>()
            var accPro = 0
            while (accPro < (pro * 0.82).roundToInt() && picked.size < 4) {
                val src = sources[proteinCursor % sources.size]; proteinCursor++
                picked += src; accPro += src.second.first
            }
            val proteinText = picked.joinToString(" + ") { "${it.first}（约 ${it.second.first}g 蛋白）" }
            val veg = when {
                vegetarian && idx == 0 -> "深绿叶菜 150g + 番茄/菌菇"
                vegetarian -> "西兰花/青菜 200g + 凉拌番茄"
                else -> listOf("西兰花/青菜 200g", "番茄/黄瓜/菌菇 150g", "菠菜/油麦菜 200g")[idx % 3]
            }
            val items = buildList {
                add(proteinText)
                add(carbsFor(training, vegetarian))
                add(veg)
                if (idx == 0 || idx == chosen.lastIndex) add("水果 1 份（约 150~200g）")
                if (!vegetarian && !vegan && idx == chosen.lastIndex) add("坚果 10g 或橄榄油 5g 调味")
            }
            val tip = when {
                takeout && idx < chosen.size -> "食堂/外卖：优先蒸煮炖，主食减 1/3~1/2，酱汁另放，避开油炸与甜饮"
                budget && idx == 0 -> when {
                    vegan -> "预算友好：豆腐/豆干/毛豆 + 时令蔬菜 + 杂粮饭，性价比高"
                    vegetarian -> "预算友好：鸡蛋/豆腐/豆干 + 时令蔬菜 + 杂粮饭，性价比高"
                    else -> "预算友好：鸡蛋/豆腐/鸡胸/时令蔬菜 + 杂粮饭，性价比高"
                }
                sl.id == "pre_workout" -> "练前 1~1.5 小时吃易消化碳水 + 少量蛋白"
                else -> ""
            }
            MealSuggestion(sl.id, sl.label, k, pro, items, tip)
        }

        // recent diet data assessment (only logged days)
        val last7 = (0..6).map { today.minusDays(it.toLong()).toString() }
        val loggedDays = last7.mapNotNull { state.nutritionDays[it] }.filter { it.meals.isNotEmpty() }
        // only days with enough meals count as complete days (partial meal days must not trigger "protein low"判断)
        val completeDays = loggedDays.filter { it.meals.size >= maxOf(1, p.mealCount - 1) }
        val avgProtein = if (completeDays.isNotEmpty()) completeDays.sumOf { d -> d.meals.sumOf { it.proteinG } } / completeDays.size else 0.0
        val avgKcal = if (completeDays.isNotEmpty()) completeDays.sumOf { d -> d.meals.sumOf { it.kcal } } / completeDays.size else 0.0
        val recentText = if (completeDays.size >= 3) {
            "近 7 天完整记录 ${completeDays.size} 天，日均约 ${avgKcal.roundToInt()} kcal / 蛋白 ${avgProtein.roundToInt()}g。"
        } else "近 7 天完整饮食记录 ${completeDays.size} 天（不足 3 天，部分餐次不计），暂不判断摄入是否达标，先按目标执行并连续记录完整 3 天以上。"

        val snack = p.eveningSnack.trim()
        val snackTip = when {
            snack.isNotBlank() && !containsAny(snack, "不吃", "无", "不", "没有") ->
                "晚间习惯「${snack.take(12)}」可保留，安排约 100~150 kcal / 10~15g 蛋白（如" + when {
                    vegan -> "水果/无糖豆浆/植物蛋白"
                    lactoseFree -> "水煮蛋/水果/无糖豆浆"
                    else -> "无糖酸奶/水果/水煮蛋"
                } + "），计入全天总量。"
            else -> "练前 1~1.5 小时可吃 1 根香蕉 + 少量蛋白；练后正餐保证 25~35g 蛋白。"
        }

        val hydration = ((weight * 32).roundToInt() + if (training) 500 else 0).coerceIn(1500, 4500)
        val fiberNote = "蔬菜每天约 300~500g、水果 1~2 份、全谷/薯类替代部分精米白面，膳食纤维约 25~30g。"

        val cautions = buildList {
            add("热量目标不低于基础代谢 BMR；任何减脂/增肌速度以每周 0.25%~0.75% 体重变化为温和参考。")
            if (lactoseFree) add("已避开乳糖/乳制品：蛋白来源优先豆腐、蛋/鱼禽（如可吃）、分离乳清或植物蛋白；如乳糖不耐请留意钙与维生素 D。")
            if (vegetarian || vegan) add("已按${if (vegan) "纯素" else "素食"}偏好安排，注意 B12、铁、钙、Omega-3 与每餐 25~35g 蛋白；纯素优先补充 B12。")
            if (allergenMentions.isNotEmpty()) add("过敏原提醒（${allergenMentions.joinToString("、")}）：所有推荐食材请再次核对配料/酱料，外食主动说明忌口。")
            if (completeDays.size >= 3 && avgProtein > 0 && avgProtein < targetProtein * 0.85) add("最近完整记录日蛋白约 ${avgProtein.roundToInt()}g，低于目标 ${targetProtein}g：每餐补 1 份蛋白（按你的饮食偏好选豆腐、蛋、鱼禽、奶制品或分离乳清/植物蛋白）。")
            if (!profileComplete) add(0, "画像还差：${missingInputs.take(3).joinToString("、")}${if (missingInputs.size > 3) " 等 ${missingInputs.size} 项" else ""}；当前分餐为按已填资料的参考估算，建议先到「我的 → AI 中心 → AI 个人评估」完善。")
            if (p.dietPreference.isBlank()) add("你还没有填写饮食偏好/过敏/忌口信息：以下为默认搭配；如有乳糖不耐、素食或对某些食物过敏，请先到「我的 → AI 个人评估」补充，避免推荐不适合你的食物。")
            add("以上为一般健身营养参考，不替代医生或营养师诊断；孕产期、慢性病、进食障碍或用药人群请先咨询专业人士。")
        }

        val basis = buildList {
            add("目标口径：$targetKcalSource · ${target.goalLabel}（${target.goalAdjustDesc}）；训练日/休息日分别计算")
            add("BMR ≈ ${target.bmr.roundToInt()} kcal，TDEE ≈ ${target.tdee.roundToInt()} kcal，体重 ${String.format(java.util.Locale.US, "%.1f", weight)}kg")
            add(if (training) "今天是训练日：用训练日热量/蛋白目标" else "今天是休息日：用休息日热量/蛋白目标")
            add("分 ${chosen.size} 餐（按你的 ${p.mealCount} 餐节律）：每餐蛋白约 ${(targetProtein.toDouble() / chosen.size).roundToInt()}g")
            if (p.dietPreference.isNotBlank()) add("饮食偏好：${p.dietPreference.take(24)}")
            if (p.dietContext.isNotBlank()) add("饮食场景：${p.dietContext.take(24)}")
            add(recentText)
        }

        val ragIds = if (pack != null) {
            val q = buildString {
                append(target.goalLabel).append(' ')
                if (lactoseFree) append("乳糖不耐 补钙 蛋白 ")
                if (vegetarian || vegan) append("素食 植物蛋白 B12 ")
                if (takeout) append("外卖 食堂 点餐 ")
                if (p.mealCount <= 2) append("两餐制 蛋白分配 ")
                append(if (training) "训练日 碳水 蛋白 时机 " else "休息日 热量 蛋白 ")
                append("蛋白质 分布 纤维 饮水")
            }
            KnowledgeSearch.search(pack, q, limit = 5).map { it.entry.id }
        } else emptyList()

        val headline = "${if (training) "训练日" else "休息日"} · ${target.goalLabel} · 目标约 ${targetKcal} kcal / 蛋白 ${targetProtein}g"
        val summary = "$headline；分 ${chosen.size} 餐，每餐约 ${(targetProtein.toDouble() / chosen.size).roundToInt()}g 蛋白；饮水约 ${hydration}ml；$recentText"
        return DietAdvice(
            goalLabel = target.goalLabel, isTrainingDay = training,
            targetKcal = targetKcal, targetProteinG = targetProtein,
            targetCarbG = carbG, targetFatG = fatG, bmr = target.bmr, tdee = target.tdee,
            weightKg = weight, mealCount = chosen.size,
            headline = headline, summary = summary, mealPlan = plan,
            hydrationMl = hydration, fiberNote = fiberNote, snackTip = snackTip,
            cautions = cautions, basis = basis, ragIds = ragIds, profileComplete = profileComplete
        )
    }

    private fun missingInputsSummary(state: AppState): String {
        val list = AiTargetAdvisor.missingInputs(state)
        return if (list.isEmpty()) "" else list.take(3).joinToString("、") + if (list.size > 3) " 等 ${list.size} 项" else ""
    }

    /** Compact block injected into AI Coach user context so models ground diet answers in real profile/history. */
    fun buildPromptContext(state: AppState, today: LocalDate = LocalDate.now()): String {
        val a = recommend(state, today)
        return buildString {
            appendLine("dietCoach 建议（本地计算，供参考，可结合知识库调整）：")
            appendLine("  headline: ${a.headline}")
            appendLine("  macros: 蛋白 ${a.targetProteinG}g / 碳水 ${a.targetCarbG}g / 脂肪 ${a.targetFatG}g；饮水 ${a.hydrationMl}ml")
            appendLine("  mealPlan: " + a.mealPlan.joinToString("；") { m -> "${m.slotLabel}(${m.targetKcal}kcal/${m.targetProteinG}g蛋白): ${m.items.joinToString(" + ")}" })
            appendLine("  snackTip: ${a.snackTip}")
            appendLine("  fiber: ${a.fiberNote}")
            a.cautions.take(3).forEach { appendLine("  caution: $it") }
            if (a.ragIds.isNotEmpty()) appendLine("  ragHint: " + a.ragIds.joinToString(","))
        }.trim()
    }

    /** Offline answer helper for diet questions; grounded in local profile + RAG knowledge. */
    fun offlineAnswer(state: AppState, question: String, pack: KnowledgePack? = null, today: LocalDate = LocalDate.now()): String {
        val a = recommend(state, today, pack)
        val extra = if (pack != null) {
            val rag = KnowledgeSearch.ragAnswer(pack, question + " " + a.goalLabel, limit = 3)
            rag.hits.take(3).joinToString("") { "【${it.entry.title}】${it.entry.summary.take(70)} " }
        } else ""
        return "${a.summary}\n建议餐次：" + a.mealPlan.joinToString("；") { "${it.slotLabel}（${it.targetKcal} kcal / ${it.targetProteinG}g 蛋白）：${it.items.joinToString(" + ")}" } +
            "\n提示：${a.snackTip} ${a.fiberNote}" +
            (if (extra.isNotBlank()) "\n知识库参考：$extra" else "")
    }
}
