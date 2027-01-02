package com.personal.fitlog.core.eval

import com.personal.fitlog.core.knowledge.KnowledgeHit
import com.personal.fitlog.core.knowledge.KnowledgePack
import com.personal.fitlog.core.knowledge.KnowledgeSearch

/**
 * V2.14.0: offline RAG evaluation harness (L5 in AI_RELIABILITY_HARNESS_PLAN.md).
 * Pure-JVM, deterministic, no network. Golden cases encode real user questions and the evidence entries
 * that a grounded coach answer must be able to cite. CI/release gate checks Recall@K, MRR and citation integrity.
 */
object RagEvalHarness {

    data class GoldenCase(
        val id: String,
        val query: String,
        val topic: String = "ALL",
        val expectedAnyIds: List<String> = emptyList(),
        val expectedTopic: String = "",
        val k: Int = 5
    )

    data class CaseOutcome(
        val case: GoldenCase,
        val hits: List<KnowledgeHit>,
        val matchedRank: Int?, // 1-based rank of first expected hit; null = missed
        val citationIntegrity: Boolean
    ) {
        val passed: Boolean get() = matchedRank != null && citationIntegrity
    }

    data class Report(
        val total: Int,
        val passed: Int,
        val recallAtK: Double,
        val mrr: Double,
        val citationIntegrityRate: Double,
        val outcomes: List<CaseOutcome>
    ) {
        val passRate: Double get() = if (total == 0) 0.0 else passed.toDouble() / total
        val failures: List<CaseOutcome> get() = outcomes.filter { !it.passed }
    }

    fun evaluate(pack: KnowledgePack, cases: List<GoldenCase>): Report {
        val validIds = pack.entries.map { it.id }.toSet()
        val outcomes = cases.map { c ->
            val hits = if (c.query.isBlank()) emptyList() else KnowledgeSearch.search(pack, c.query, c.topic, limit = c.k)
            val rank = hits.indexOfFirst { h ->
                (c.expectedAnyIds.isNotEmpty() && h.entry.id in c.expectedAnyIds) ||
                    (c.expectedTopic.isNotBlank() && h.entry.topic == c.expectedTopic)
            }.let { if (it >= 0) it + 1 else null }
            // Citation integrity: every hit returned for RAG must point to a real pack entry, with non-blank title/content.
            val integrity = hits.all { h ->
                h.entry.id in validIds && h.entry.title.isNotBlank() && h.entry.content.isNotBlank()
            }
            CaseOutcome(c, hits, rank, integrity)
        }
        val n = outcomes.size.coerceAtLeast(1)
        return Report(
            total = outcomes.size,
            passed = outcomes.count { it.passed },
            recallAtK = outcomes.count { it.matchedRank != null }.toDouble() / n,
            mrr = outcomes.sumOf { if (it.matchedRank != null) 1.0 / it.matchedRank else 0.0 } / n,
            citationIntegrityRate = outcomes.count { it.citationIntegrity }.toDouble() / n,
            outcomes = outcomes
        )
    }

    /** Golden set v1: covers recomp, two-meal rhythm, late sleep, knee/back/shoulder issues, lactose, takeout, plateau, supplements, exercises. */
    fun goldenV1(): List<GoldenCase> = listOf(
        GoldenCase("recomp", "减脂和增肌能同时进行吗 身体重组", expectedAnyIds = listOf("kb2_recomp"), k = 5),
        GoldenCase("two_meals", "两餐制 晚上水果零食 蛋白质怎么分配", expectedAnyIds = listOf("kb2_two_meals_snack", "kb2_protein_distribution"), k = 5),
        GoldenCase("late_sleep", "凌晨2点睡 11点起 什么时候训练", expectedAnyIds = listOf("kb2_sleep_late_rhythm"), k = 5),
        GoldenCase("knee_pain", "膝盖疼还能练腿吗", expectedAnyIds = listOf("kb2_knee_pain", "academy_l307"), k = 5),
        GoldenCase("shoulder", "圆肩 肩颈紧 怎么练背和拉伸", expectedAnyIds = listOf("kb2_shoulder_posture", "muscle_rear-delts", "tr_push_pull_balance"), k = 5),
        GoldenCase("lactose", "乳糖不耐受 怎么保证蛋白和钙", expectedAnyIds = listOf("kb2_lactose"), k = 5),
        GoldenCase("takeout", "外卖 食堂 怎么点餐 控油盐", expectedAnyIds = listOf("kb2_takeout", "academy_l313"), k = 5),
        GoldenCase("plateau_fat", "减脂平台期 体重不降怎么办", expectedAnyIds = listOf("kb2_plateau"), k = 5),
        GoldenCase("creatine", "肌酸 3~5g 安全吗 怎么吃", expectedAnyIds = listOf("su_creatine", "kb2_supplement_safety", "academy_l10"), k = 5),
        GoldenCase("caffeine", "咖啡因 训练前多久 喝多少", expectedAnyIds = listOf("kb2_caffeine_training"), k = 5),
        GoldenCase("vitamin_d", "维生素D 晒太阳 要不要补充", expectedAnyIds = listOf("kb2_vitamin_d"), k = 5),
        GoldenCase("back_redflag", "下背痛 腿麻 什么情况必须就医", expectedAnyIds = listOf("kb2_low_back_redflags"), k = 5),
        GoldenCase("forearm_stretch", "小臂拉伸 前臂外侧 网球肘", expectedAnyIds = listOf("st_forearm_extensor", "st_forearm_flexor"), k = 5),
        GoldenCase("bench", "卧推 肩胛 怎么练胸", expectedAnyIds = listOf("ex_bench_press"), k = 5),
        GoldenCase("row", "坐姿划船", expectedAnyIds = listOf("ex_row", "lib_2661", "lib_0861"), k = 5),
        GoldenCase("lats", "背阔肌 在哪 怎么练", expectedAnyIds = listOf("muscle_lats"), k = 5),
        GoldenCase("protein_total", "每天蛋白质吃多少 按体重", expectedAnyIds = listOf("kb2_protein_distribution"), k = 5),
        GoldenCase("who_activity", "每周有氧 力量训练 推荐多少分钟", expectedAnyIds = listOf("kb2_who_pa_adults"), k = 5),
        GoldenCase("topic_supp", "肌酸", topic = "补剂", expectedTopic = "补剂", k = 5),
        GoldenCase("beginner_first_month", "新手第一个月怎么安排训练", expectedAnyIds = listOf("tr_beginner_first_month"), k = 5),
        // KB v7 additions (55 curated evidence entries)
        GoldenCase("volume_intensity", "训练容量和强度 组数 次数 怎么平衡", expectedAnyIds = listOf("kb2_training_volume_intensity"), k = 5),
        GoldenCase("rir_rpe", "RIR RPE 还能做几次 怎么判断力竭", expectedAnyIds = listOf("kb2_rir_rpe_guide"), k = 5),
        GoldenCase("deload", "什么时候该减载 deload 平台期 疲劳", expectedAnyIds = listOf("kb2_deload_when"), k = 5),
        GoldenCase("concurrent", "力量训练和有氧同一天先做哪个", expectedAnyIds = listOf("kb2_concurrent_training"), k = 5),
        GoldenCase("women_strength", "女生练力量会不会变壮 女性增肌", expectedAnyIds = listOf("kb2_women_strength"), k = 5),
        GoldenCase("older_adults", "老年人 肌少症 防跌倒 力量训练", expectedAnyIds = listOf("kb2_older_adults_strength"), k = 5),
        GoldenCase("home_dumbbell", "只有一对哑铃 居家怎么练全身", expectedAnyIds = listOf("kb2_home_dumbbell_minimal"), k = 5),
        GoldenCase("warmup_rama", "训练前热身怎么做 RAMP 动态拉伸", expectedAnyIds = listOf("kb2_warmup_rama"), k = 5),
        GoldenCase("sleep_recovery", "睡眠不足 增肌减脂 恢复 要睡多久", expectedAnyIds = listOf("kb2_sleep_recovery"), k = 5),
        GoldenCase("protein_timing", "练后多久喝蛋白粉 蛋白质时机 分餐", expectedAnyIds = listOf("kb2_protein_timing", "kb2_protein_powder"), k = 5),
        GoldenCase("carb_fueling", "训练日主食碳水怎么吃 减脂要断碳吗", expectedAnyIds = listOf("kb2_carb_fueling"), k = 5),
        GoldenCase("fiber", "膳食纤维 每天吃多少 便秘 蔬菜水果", expectedAnyIds = listOf("kb2_fiber_intake"), k = 5),
        GoldenCase("hydration", "运动补水 电解质 喝水 脱水", expectedAnyIds = listOf("kb2_hydration"), k = 5),
        GoldenCase("alcohol", "喝酒 应酬 对增肌减脂的影响", expectedAnyIds = listOf("kb2_alcohol_training"), k = 5),
        GoldenCase("breakfast", "不吃早餐 会伤身吗 两餐制", expectedAnyIds = listOf("kb2_breakfast_myth"), k = 5),
        GoldenCase("sugar_drinks", "奶茶 可乐 含糖饮料 添加糖 减脂", expectedAnyIds = listOf("kb2_sugar_drinks"), k = 5),
        GoldenCase("food_label", "营养标签 配料表 怎么看 钠 糖", expectedAnyIds = listOf("kb2_food_label"), k = 5),
        GoldenCase("vegetarian", "素食 植物蛋白 怎么吃够蛋白", expectedAnyIds = listOf("kb2_vegetarian_protein"), k = 5),
        GoldenCase("iron", "缺铁 贫血 运动性疲劳 铁蛋白", expectedAnyIds = listOf("kb2_iron_health"), k = 5),
        GoldenCase("calcium", "补钙 牛奶 乳糖不耐 骨密度", expectedAnyIds = listOf("kb2_calcium_bone", "kb2_lactose"), k = 5),
        GoldenCase("b12", "纯素食 维生素B12 缺乏 贫血", expectedAnyIds = listOf("kb2_b12_vegan"), k = 5),
        GoldenCase("weight_loss_rate", "每周减多少斤 安全减脂速度", expectedAnyIds = listOf("kb2_safe_weight_loss_rate"), k = 5),
        GoldenCase("recomp_scale", "增肌减脂同时 体重不变 腰围", expectedAnyIds = listOf("kb2_recomp_scale_limits"), k = 5),
        GoldenCase("diet_break", "减脂平台期 饮食休息 refeed 欺骗餐", expectedAnyIds = listOf("kb2_diet_breaks", "kb2_plateau"), k = 5),
        GoldenCase("waist", "腰围怎么量 减脂进度", expectedAnyIds = listOf("kb2_waist_measure"), k = 5),
        GoldenCase("extreme_diet", "极端节食 掉头发 月经紊乱 暴食反弹", expectedAnyIds = listOf("kb2_extreme_diet_risks"), k = 5),
        GoldenCase("emotional_eating", "情绪性进食 压力 暴食 夜宵", expectedAnyIds = listOf("kb2_emotional_eating"), k = 5),
        GoldenCase("night_eating", "晚上睡前吃水果零食会胖吗", expectedAnyIds = listOf("kb2_night_eating"), k = 5),
        GoldenCase("doms", "延迟性肌肉酸痛 DOMS 乳酸 怎么恢复", expectedAnyIds = listOf("kb2_doms"), k = 5),
        GoldenCase("tendinopathy", "肌腱炎 网球肘 髌腱 渐进负荷 康复", expectedAnyIds = listOf("kb2_tendinopathy_load"), k = 5),
        GoldenCase("low_back_active", "下背痛 腰痛 卧床还是活动 核心", expectedAnyIds = listOf("kb2_low_back_stay_active"), k = 5),
        GoldenCase("knee_oa", "膝骨关节炎 还能运动吗 股四头肌", expectedAnyIds = listOf("kb2_knee_oa_exercise"), k = 5),
        GoldenCase("shoulder_impingement", "肩峰下撞击 肩痛 肩袖 外旋 推举", expectedAnyIds = listOf("kb2_shoulder_impingement"), k = 5),
        GoldenCase("ankle_sprain", "踝扭伤 崴脚 康复 回归运动 平衡", expectedAnyIds = listOf("kb2_ankle_sprain_return"), k = 5),
        GoldenCase("rhabdo", "横纹肌溶解 可乐色尿 剧烈运动 急诊", expectedAnyIds = listOf("kb2_rhabdo_warning"), k = 5),
        GoldenCase("youth_strength", "青少年 儿童 力量训练 安全", expectedAnyIds = listOf("kb2_youth_strength"), k = 5),
        GoldenCase("menstrual", "月经周期 经期 训练 怎么调整", expectedAnyIds = listOf("kb2_menstrual_cycle_training"), k = 5),
        GoldenCase("pregnancy", "孕期 怀孕 运动 安全 ACOG", expectedAnyIds = listOf("kb2_pregnancy_exercise"), k = 5),
        GoldenCase("postpartum", "产后 恢复训练 盆底肌 腹直肌分离", expectedAnyIds = listOf("kb2_postpartum_return"), k = 5),
        GoldenCase("menopause", "绝经 骨密度 骨质疏松 力量训练 补钙", expectedAnyIds = listOf("kb2_menopause_bone"), k = 5),
        GoldenCase("reds", "RED-S 相对能量不足 停经 女性运动员", expectedAnyIds = listOf("kb2_reds_female_athlete"), k = 5),
        GoldenCase("protein_powder", "蛋白粉 乳清蛋白 怎么选 乳糖不耐", expectedAnyIds = listOf("kb2_protein_powder"), k = 5),
        GoldenCase("omega3", "鱼油 Omega-3 EPA DHA 抗炎", expectedAnyIds = listOf("kb2_omega3"), k = 5),
        GoldenCase("magnesium", "镁 补剂 抽筋 睡眠 甘氨酸镁", expectedAnyIds = listOf("kb2_magnesium"), k = 5),
        GoldenCase("multivitamin", "复合维生素 需要吃吗 补剂", expectedAnyIds = listOf("kb2_multivitamin"), k = 5),
        GoldenCase("fat_burners", "燃脂补剂 减肥药 泻药 利尿剂 副作用", expectedAnyIds = listOf("kb2_fat_burners_warning"), k = 5),
        GoldenCase("zone2", "Zone 2 二区有氧 心率 燃脂 怎么练", expectedAnyIds = listOf("kb2_zone2_cardio"), k = 5),
        GoldenCase("hiit", "HIIT 间歇训练 每周几次 恢复", expectedAnyIds = listOf("kb2_hiit_frequency"), k = 5),
        GoldenCase("heart_rate", "最大心率 心率区间 220-年龄 手表", expectedAnyIds = listOf("kb2_heart_rate_zones"), k = 5),
        GoldenCase("stretching", "拉伸能防受伤吗 练后静态拉伸", expectedAnyIds = listOf("kb2_stretching_evidence"), k = 5),
        // RAG v2 additional robustness queries (colloquial / mixed / typo-ish)
        GoldenCase("lactose_milk", "乳糖不耐 喝什么奶 补钙", expectedAnyIds = listOf("kb2_lactose", "kb2_calcium_bone"), k = 5),
        GoldenCase("night_fruit", "晚上吃水果 会胖吗 夜宵", expectedAnyIds = listOf("kb2_night_eating", "kb2_two_meals_snack"), k = 5),
        GoldenCase("shoulder_raise", "肩膀痛 推举 怎么办 肩袖", expectedAnyIds = listOf("kb2_shoulder_impingement"), k = 5),
        GoldenCase("ankle_back", "脚踝扭伤 多久能跑 平衡", expectedAnyIds = listOf("kb2_ankle_sprain_return"), k = 5),
        GoldenCase("skip_breakfast", "不吃早饭 可以吗 两餐", expectedAnyIds = listOf("kb2_breakfast_myth"), k = 5),
        GoldenCase("vegan_protein", "只吃素 怎么补蛋白 B12", expectedAnyIds = listOf("kb2_vegetarian_protein", "kb2_b12_vegan"), k = 5),
        GoldenCase("doms_en", "DOMS 延迟性酸痛 乳酸", expectedAnyIds = listOf("kb2_doms"), k = 5),
        GoldenCase("creatine_typo", "creatine 肌酸 安全", expectedAnyIds = listOf("su_creatine", "kb2_supplement_safety"), k = 5),
        // V2.19.0 plan knowledge + newbie fuzzy retrieval
        GoldenCase("plan_5x5", "新手 5x5 计划 怎么练", expectedAnyIds = listOf("plan_stronglifts_5x5", "plan_beginner_choice_guide"), k = 5),
        GoldenCase("plan_ppl", "推拉腿三分化一周几练", expectedAnyIds = listOf("plan_ppl_3day", "plan_ppl_6day", "plan_split_choice_guide"), k = 5),
        GoldenCase("plan_ppl_typo", "推啦腿 三分化 怎么安排", expectedAnyIds = listOf("plan_ppl_3day", "plan_ppl_6day", "plan_split_choice_guide", "plan_beginner_choice_guide"), k = 5),
        GoldenCase("plan_upper_lower", "上下肢四分化计划", expectedAnyIds = listOf("plan_upper_lower_4day", "plan_phul", "plan_jeff_nippard_upper_lower"), k = 5),
        GoldenCase("plan_bro_split", "五分化兄弟分化怎么练", expectedAnyIds = listOf("plan_bro_split", "plan_split_choice_guide"), k = 5),
        GoldenCase("plan_home_dumbbell", "宿舍只有一对哑铃怎么练", expectedAnyIds = listOf("plan_home_dumbbell", "kb2_home_dumbbell_minimal"), k = 5),
        GoldenCase("plan_bodyweight", "居家徒手无器械新手计划", expectedAnyIds = listOf("plan_bwf_recommended", "plan_hybrid_calisthenics"), k = 5),
        GoldenCase("plan_wendler", "5/3/1 Wendler 周期力量计划", expectedAnyIds = listOf("plan_wendler_531", "plan_wendler_bbb"), k = 5),
        GoldenCase("plan_phul_phat", "PHUL PHAT 力量增肌区别", expectedAnyIds = listOf("plan_phul", "plan_phat"), k = 5),
        GoldenCase("plan_tabata", "Tabata 间歇几分钟", expectedAnyIds = listOf("plan_tabata"), k = 5),
        GoldenCase("plan_5k", "零基础跑步 5公里 计划", expectedAnyIds = listOf("plan_couch_to_5k"), k = 5),
        GoldenCase("plan_cut", "减脂期力量和有氧怎么安排", expectedAnyIds = listOf("plan_cut_training_guide"), k = 5),
        GoldenCase("plan_bulk", "增肌期怎么吃怎么练", expectedAnyIds = listOf("plan_bulk_training_guide"), k = 5),
        GoldenCase("plan_choose", "新手每周练三天选什么分化", expectedAnyIds = listOf("plan_beginner_choice_guide", "plan_split_choice_guide", "plan_full_body_3day"), k = 6)
    )
}
