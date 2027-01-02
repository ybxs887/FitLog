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
        GoldenCase("beginner_first_month", "新手第一个月怎么安排训练", expectedAnyIds = listOf("tr_beginner_first_month"), k = 5)
    )
}
