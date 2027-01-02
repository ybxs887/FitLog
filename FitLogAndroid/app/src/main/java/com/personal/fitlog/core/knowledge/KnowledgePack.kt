package com.personal.fitlog.core.knowledge

import kotlinx.serialization.Serializable
import java.security.MessageDigest
import kotlin.math.ln
import kotlin.math.min

/**
 * 随包知识库（v8：1395 条 / 11 主题，新增 42 条经典训练计划与新手/饮食指南）与离线 RAG 检索：
 * - 数据：原创/引用科普与课程 + 开源动作库 897 条 + 肌肉百科 + 食物热量（随包 v7 共 1353 条）
 * - 检索：BM25 风格加权 + 中文 2 字滑窗 + 同义词/口语扩展 + 编辑距离模糊匹配 + 离线向量化语义相似度（char n-gram hashing 向量，无需联网/模型）+ 问题句式清洗
 * - 离线 RAG：ragAnswer() 返回 Top 命中与综合要点；在线 AI 提问注入 Top-5 片段，离线也能模糊搜索。
 * 纯 JVM 可测；不联网、不读取用户私有数据。资源：assets/knowledge_pack.json + knowledge_pack.sha256。
 */
@Serializable
data class KnowledgeSource(
    val org: String = "",
    val title: String = "",
    val url: String = "",
    val year: Int? = null,
    val license: String = ""
)

/**
 * V2.13.0 knowledge schema v2 (backwards compatible: old packs omit new fields -> defaults).
 * module/subtopic/evidence/sources/risk/reviewStatus make every entry traceable and auditable for RAG citations.
 */
@Serializable
data class KnowledgeEntry(
    val id: String,
    val topic: String,
    val title: String,
    val keywords: List<String> = emptyList(),
    val summary: String = "",
    val content: String,
    val source: String = "FitLog 原创整理 · 参考公开运动营养与训练共识",
    val module: String = "",
    val subtopic: String = "",
    val keyPoints: List<String> = emptyList(),
    val evidenceLevel: String = "",
    val sources: List<KnowledgeSource> = emptyList(),
    val appliesTo: List<String> = emptyList(),
    val riskLevel: String = "",
    val contraindications: String = "",
    val reviewStatus: String = "",
    val updatedAt: String = ""
)

@Serializable
data class KnowledgePack(
    val packId: String = "fitlog.core.knowledge",
    val version: Int = 1,
    val updatedAt: String = "",
    val topics: List<String> = emptyList(),
    val entries: List<KnowledgeEntry> = emptyList()
)

data class KnowledgeHit(
    val entry: KnowledgeEntry,
    val score: Double,
    val matched: List<String> = emptyList()
)

data class RagAnswer(
    val query: String,
    val hits: List<KnowledgeHit>,
    val summaryLines: List<String>,
    val matchedTerms: List<String>
)

/** V2.4.2 server-hosted knowledge pack manifest (signed with ECDSA P-256). */
@Serializable
data class KnowledgeManifest(
    val schema: String = "fitlog.knowledge/v1",
    val version: Int = 0,
    val updatedAt: String = "",
    val sha256: String = "",
    val sizeBytes: Long = 0L,
    val url: String = "knowledge_pack.json",
    val signature: String = "",
    val notes: String = ""
)

object KnowledgeTrust {
    const val SCHEMA = "fitlog.knowledge/v1"
    const val PUBLIC_KEY_SPKI_B64 = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEUe9U8Dz0tIpcoVmmF4pF7vkugcHKCJbXnI6QZW0rTwiO7GBosATIJjXkX2ZyZrRl27sf9NcGa0+NrmMSVr2tQA=="

    fun signingPayload(version: Int, sha256: String, sizeBytes: Long, url: String): String =
        "fitlog.knowledge/v1\nversion=$version\nsha256=${sha256.trim().lowercase()}\nsize=$sizeBytes\nurl=${url.trim()}"

    fun verifyEcdsaSha256(payload: String, signatureB64: String, publicKeySpkiB64: String = PUBLIC_KEY_SPKI_B64): Boolean {
        return try {
            val pubBytes = java.util.Base64.getDecoder().decode(publicKeySpkiB64)
            val sigBytes = java.util.Base64.getDecoder().decode(signatureB64)
            val kf = java.security.KeyFactory.getInstance("EC")
            val pub = kf.generatePublic(java.security.spec.X509EncodedKeySpec(pubBytes))
            val sig = java.security.Signature.getInstance("SHA256withECDSA")
            sig.initVerify(pub)
            sig.update(payload.toByteArray(Charsets.UTF_8))
            sig.verify(sigBytes)
        } catch (e: Exception) {
            false
        }
    }

    fun verifyManifest(m: KnowledgeManifest, publicKeySpkiB64: String = PUBLIC_KEY_SPKI_B64): Boolean {
        if (m.schema != SCHEMA || m.version <= 0 || m.sha256.length != 64 || m.sizeBytes <= 0L || m.url.isBlank() || m.signature.isBlank()) return false
        return verifyEcdsaSha256(signingPayload(m.version, m.sha256, m.sizeBytes, m.url), m.signature, publicKeySpkiB64)
    }
}

object KnowledgeSearch {
    private val SPLIT = Regex("[\\s,，。.;；:：/、()（）\\-+？?！!、\"“”]+")
    private val STOP_WORDS = listOf(
        "请问", "怎么样", "怎么办", "怎么", "如何", "怎样", "是什么", "什么", "为什么", "为啥",
        "可不可以", "能不能", "可以", "需要", "应该", "多少", "多久", "哪些", "哪个", "吗", "呢", "啊", "吧",
        "要注意", "注意", "一下", "推荐", "建议", "最好", "比较", "有没有", "是不是"
    )
    private val SYNONYMS: Map<String, List<String>> = mapOf(
        "小臂" to listOf("前臂", "腕"), "前臂" to listOf("小臂", "腕"),
        "二头" to listOf("肱二头肌"), "三头" to listOf("肱三头肌"),
        "减脂" to listOf("减重", "减肥", "瘦"), "减肥" to listOf("减脂", "减重"), "减重" to listOf("减脂", "减肥"),
        "增肌" to listOf("肌肉增长", "增重"), "蛋白" to listOf("蛋白质"), "蛋白质" to listOf("蛋白"),
        "热量" to listOf("卡路里", "kcal", "大卡"), "卡路里" to listOf("热量", "kcal"),
        "心率" to listOf("心跳", "bpm"), "睡眠" to listOf("失眠", "熬夜", "睡"), "熬夜" to listOf("睡眠", "恢复"),
        "膝盖" to listOf("膝关节", "髌骨"), "膝关节" to listOf("膝盖"), "腰" to listOf("下背", "腰椎", "核心"),
        "下背" to listOf("腰", "腰椎"), "肩" to listOf("肩膀", "肩部", "肩关节"), "肩膀" to listOf("肩", "肩部"),
        "手腕" to listOf("腕", "腕管"), "胸" to listOf("胸部", "胸肌", "胸大肌"), "背" to listOf("背部", "背阔肌"),
        "腿" to listOf("腿部", "腿臀", "大腿"), "臀" to listOf("臀部", "臀肌", "臀大肌"), "腹" to listOf("核心", "腹部", "腹肌"),
        "拉伸" to listOf("伸展", "牵拉", "放松"), "热身" to listOf("激活", "动态"), "肌酸" to listOf("一水肌酸"),
        "乳清" to listOf("蛋白粉"), "氮泵" to listOf("preworkout", "训练前"),
        "碳水" to listOf("碳水化合物", "主食"), "脂肪" to listOf("油脂"), "体脂" to listOf("体脂率"),
        "有氧" to listOf("跑步", "快走", "单车", "椭圆机"), "跑步" to listOf("慢跑", "快走", "有氧"),
        "卧推" to listOf("推胸", "bench"), "深蹲" to listOf("squat"), "硬拉" to listOf("deadlift"),
        "划船" to listOf("row"), "下拉" to listOf("pulldown"), "引体" to listOf("引体向上"),
        "推举" to listOf("肩推", "press"), "鸡蛋" to listOf("蛋"), "鸡胸" to listOf("鸡胸肉"),
        "米饭" to listOf("大米"), "牛奶" to listOf("奶"), "感冒" to listOf("发烧", "生病"),
        "拉肚子" to listOf("腹泻"), "抽筋" to listOf("痉挛"), "鼠标手" to listOf("腕管", "小臂", "前臂"),
        // V2.19.0: training plans, newbie & diet colloquial query expansion
        "新手" to listOf("入门", "零基础", "小白", "刚开始", "beginner"),
        "入门" to listOf("新手", "零基础", "刚开始"),
        "计划" to listOf("训练计划", "课表", "方案", "模板", "routine", "program"),
        "课表" to listOf("计划", "训练计划", "方案"),
        "推拉腿" to listOf("ppl", "三分化", "push pull legs", "推拉腿分化"),
        "三分化" to listOf("推拉腿", "ppl", "三分化训练"),
        "上下肢" to listOf("upper lower", "四分化", "上下分化"),
        "四分化" to listOf("上下肢", "upper lower"),
        "五分化" to listOf("bro split", "兄弟分化", "单部位", "五分化训练"),
        "bro split" to listOf("五分化", "兄弟分化"),
        "居家" to listOf("家庭", "宿舍", "徒手", "自重", "home"),
        "徒手" to listOf("自重", "无器械", "居家", "bodyweight", "calisthenics"),
        "减脂" to listOf("减重", "减肥", "瘦", "刷脂", "热量缺口", "减脂计划"),
        "减肥" to listOf("减脂", "减重", "刷脂"),
        "增肌" to listOf("肌肉增长", "增重", "肌肥大", "增肌计划"),
        "分化" to listOf("split", "训练分化", "三分化", "四分化", "五分化"),
        "5x5" to listOf("stronglifts", "力量", "新手", "线性加重"),
        "stronglifts" to listOf("5x5", "新手", "线性"),
        "531" to listOf("5/3/1", "wendler", "周期力量"),
        "5/3/1" to listOf("531", "wendler", "周期力量"),
        "tabata" to listOf("hiit", "间歇", "4分钟"),
        "hiit" to listOf("间歇", "tabata", "高强度间歇"),
        "跑步" to listOf("慢跑", "快走", "有氧", "5k", "couch to 5k"),
        "经期" to listOf("月经", "周期", "生理期"),
        "月经" to listOf("经期", "周期", "生理期"),
        "饮食" to listOf("营养", "吃", "餐", "食谱", "diet"),
        "外卖" to listOf("食堂", "点餐", "外食"),
        "宿舍" to listOf("居家", "宿舍党", "徒手", "哑铃"),
        "力量" to listOf("力量训练", "杠铃", "深蹲", "卧推", "硬拉"),
        // V2.30: abbreviations, pinyin initials and English aliases (fuzzy search friendly)
        "wt" to listOf("卧推", "bench"), "bench" to listOf("卧推", "bench press"),
        "st" to listOf("深蹲", "squat"), "squat" to listOf("深蹲"),
        "yl" to listOf("硬拉", "deadlift"), "deadlift" to listOf("硬拉"),
        "ytx" to listOf("引体向上", "引体"), "rir" to listOf("余力", "还能做几次"),
        "rpe" to listOf("自觉用力", "rir"), "1rm" to listOf("最大重量", "极限重量", "pr"),
        "pr" to listOf("个人最佳", "个人纪录", "1rm"), "superset" to listOf("超级组"),
        "deload" to listOf("减载", "减量"), "protein" to listOf("蛋白质", "蛋白"),
        "creatine" to listOf("肌酸", "一水肌酸"), "calorie" to listOf("热量", "卡路里"),
        "cardio" to listOf("有氧", "跑步"), "ppl" to listOf("推拉腿", "三分化"),
        "ul" to listOf("上下肢", "上下分化"), "fb" to listOf("全身", "全身训练"),
        "sbd" to listOf("深蹲", "卧推", "硬拉"), "bmi" to listOf("体重指数"),
        "warmup" to listOf("热身"), "stretch" to listOf("拉伸", "放松"),
        "sleep" to listOf("睡眠"), "knee" to listOf("膝", "膝盖"),
        "shoulder" to listOf("肩", "肩部"), "back" to listOf("背", "下背"),
        "push" to listOf("推", "上肢推"), "pull" to listOf("拉", "上肢拉")
    )

    fun topics(pack: KnowledgePack): List<String> =
        pack.topics.ifEmpty { pack.entries.map { it.topic }.distinct() }

    fun browse(pack: KnowledgePack, topic: String = "ALL", limit: Int = 20): List<KnowledgeHit> {
        if (limit <= 0) return emptyList()
        return pack.entries.asSequence().filter { topic == "ALL" || it.topic == topic }.take(limit).map { KnowledgeHit(it, 0.0, emptyList()) }.toList()
    }

    /** 保留给测试/兼容：原始查询词 + 空格分词 + 中文 2 字滑窗 + 英文前缀。 */
    internal fun queryTerms(query: String): List<String> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val out = linkedSetOf<String>()
        out.add(q)
        SPLIT.split(q).forEach { tok ->
            val t = tok.trim()
            if (t.length >= 2) out.add(t)
            if (t.length >= 3 && t.any { it.code > 0x2E80 }) {
                for (i in 0 until t.length - 1) out.add(t.substring(i, i + 2))
            }
            if (t.length >= 4 && t.all { it.code <= 0x7F }) out.add(t.take(4))
        }
        return out.filter { it.length >= 2 }.distinct()
    }

    private fun normalizeQuery(query: String): String {
        var q = query.trim().lowercase()
        STOP_WORDS.forEach { q = q.replace(it, " ") }
        return q.replace(Regex("\\s+"), " ").trim()
    }

    private val docTokensCache = java.util.WeakHashMap<KnowledgePack, List<Set<String>>>()

    private fun docTokens(e: KnowledgeEntry): Set<String> {
        val s = (e.title + " " + e.keywords.joinToString(" ") + " " + e.summary + " " + e.content).lowercase()
        val out = HashSet<String>()
        for (tok in SPLIT.split(s)) {
            val t = tok.trim()
            if (t.length < 2) continue
            out.add(t)
            if (t.any { it.code > 0x2E80 }) for (i in 0 until t.length - 1) out.add(t.substring(i, i + 2))
        }
        return out
    }

    private fun tokensFor(pack: KnowledgePack): List<Set<String>> =
        synchronized(docTokensCache) { docTokensCache.getOrPut(pack) { pack.entries.map { docTokens(it) } } }

    private fun levenshtein(a: String, b: String, max: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            var rowMin = dp[0]
            for (j in 1..b.length) {
                val tmp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = min(min(dp[j] + 1, dp[j - 1] + 1), prev + cost)
                prev = tmp
                if (dp[j] < rowMin) rowMin = dp[j]
            }
            if (rowMin > max) return max + 1
        }
        return dp[b.length]
    }

    private fun buildExpandedTerms(normQuery: String): List<Pair<String, Double>> {
        val out = linkedMapOf<String, Double>()
        fun add(term: String, factor: Double) {
            val t = term.trim()
            if (t.length < 2) return
            if (factor > (out[t] ?: 0.0)) out[t] = factor
        }
        SPLIT.split(normQuery).forEach { raw ->
            val tok = raw.trim()
            if (tok.length < 2) return@forEach
            add(tok, 1.0)
            if (tok.any { it.code > 0x2E80 } && tok.length >= 3) {
                for (i in 0 until tok.length - 1) add(tok.substring(i, i + 2), 0.85)
            }
            SYNONYMS[tok]?.forEach { add(it, 0.75) }
            SYNONYMS.forEach { (k, syns) ->
                if (tok.contains(k) || syns.any { tok.contains(it) }) syns.forEach { add(it, 0.65) }
            }
        }
        return out.entries.map { it.key to it.value }
    }

    // ===== V2.19.0 offline vectorization (hashing char n-gram embeddings) =====
    private const val VEC_DIM = 384
    private val ASCII_WORD = Regex("[a-z0-9]{2,}")
    private val CJK_RUN = Regex("[\\u4e00-\\u9fff]+")
    private val docVectorsCache = java.util.WeakHashMap<KnowledgePack, Array<DoubleArray>>()

    private fun addVectorFeatures(vec: DoubleArray, text: String, weight: Double) {
        val s = text.lowercase()
        if (s.isBlank()) return
        val tf = HashMap<String, Int>()
        fun bump(f: String) { tf[f] = (tf[f] ?: 0) + 1 }
        ASCII_WORD.findAll(s).forEach { m -> bump("w:" + m.value) }
        CJK_RUN.findAll(s).forEach { m ->
            val run = m.value
            for (i in run.indices) {
                // char bigrams/trigrams carry semantics; unigram char hashing was too noisy for unrelated queries
                if (i + 1 < run.length) bump("b:" + run.substring(i, i + 2))
                if (i + 2 < run.length) bump("t:" + run.substring(i, i + 3))
            }
        }
        // latin + chinese char-level mixed bigrams (e.g. "5x5新手", "tabata间歇")
        val compact = s.replace(Regex("\\s+"), "")
        for (i in 0 until compact.length - 1) bump("x:" + compact.substring(i, i + 2))
        for ((f, c) in tf) {
            val idx = (f.hashCode() and 0x7fffffff) % VEC_DIM
            vec[idx] += weight * (1.0 + ln(c.toDouble()))
        }
    }

    private fun normalizeVec(v: DoubleArray): DoubleArray {
        var n = 0.0
        for (x in v) n += x * x
        if (n > 0.0) { val inv = 1.0 / kotlin.math.sqrt(n); for (i in v.indices) v[i] *= inv }
        return v
    }

    private fun buildDocVector(e: KnowledgeEntry): DoubleArray {
        val v = DoubleArray(VEC_DIM)
        addVectorFeatures(v, e.title, 3.2)
        addVectorFeatures(v, e.keywords.joinToString(" "), 3.2)
        addVectorFeatures(v, e.topic + " " + e.module + " " + e.subtopic, 2.0)
        addVectorFeatures(v, e.summary, 1.8)
        addVectorFeatures(v, e.keyPoints.joinToString(" "), 1.5)
        addVectorFeatures(v, e.content, 1.0)
        addVectorFeatures(v, e.sources.joinToString(" ") { it.org + " " + it.title }, 0.7)
        return normalizeVec(v)
    }

    private fun docVectors(pack: KnowledgePack): Array<DoubleArray> =
        synchronized(docVectorsCache) { docVectorsCache.getOrPut(pack) { Array(pack.entries.size) { i -> buildDocVector(pack.entries[i]) } } }

    private fun buildQueryVector(normQuery: String, terms: List<Pair<String, Double>>): DoubleArray {
        val v = DoubleArray(VEC_DIM)
        addVectorFeatures(v, normQuery, 2.0)
        for ((term, factor) in terms) addVectorFeatures(v, term, 1.3 * factor)
        return normalizeVec(v)
    }

    private fun cosine(a: DoubleArray, b: DoubleArray): Double {
        var dot = 0.0
        for (i in 0 until VEC_DIM) dot += a[i] * b[i]
        return dot.coerceIn(-1.0, 1.0)
    }

    /** Pure offline vector search: hashed char n-gram embeddings + cosine similarity (component of hybrid search). */
    fun vectorSearch(pack: KnowledgePack, query: String, topic: String = "ALL", limit: Int = 10): List<KnowledgeHit> {
        val rawQ = query.trim().lowercase()
        if (rawQ.isEmpty() || limit <= 0 || pack.entries.isEmpty()) return emptyList()
        val norm = normalizeQuery(rawQ).ifBlank { rawQ }
        val terms = buildExpandedTerms(norm)
        if (terms.isEmpty()) return emptyList()
        val qv = buildQueryVector(norm, terms)
        val vecs = docVectors(pack)
        val out = mutableListOf<KnowledgeHit>()
        pack.entries.forEachIndexed { idx, e ->
            if (topic != "ALL" && e.topic != topic) return@forEachIndexed
            val sim = cosine(qv, vecs.getOrElse(idx) { DoubleArray(VEC_DIM) })
            if (sim >= 0.12) out.add(KnowledgeHit(e, sim, listOf("vector")))
        }
        return out.sortedWith(compareByDescending<KnowledgeHit> { it.score }.thenBy { it.entry.id }).take(limit)
    }

    fun search(pack: KnowledgePack, query: String, topic: String = "ALL", limit: Int = 10): List<KnowledgeHit> {
        val rawQ = query.trim().lowercase()
        if (rawQ.isEmpty()) return browse(pack, topic, limit)
        if (limit <= 0 || pack.entries.isEmpty()) return emptyList()
        val norm = normalizeQuery(rawQ).ifBlank { rawQ }
        val terms = buildExpandedTerms(norm)
        if (terms.isEmpty()) return emptyList()
        val candidates = pack.entries.withIndex().filter { topic == "ALL" || it.value.topic == topic }
        if (candidates.isEmpty()) return emptyList()
        val n = candidates.size
        val allTokens = tokensFor(pack)
        val df = HashMap<String, Int>()
        for ((t, _) in terms) {
            var c = 0
            for ((idx, _) in candidates) if (allTokens.getOrNull(idx)?.contains(t) == true) c++
            df[t] = c
        }
        val hits = mutableListOf<KnowledgeHit>()
        val fuzzyCandidates = terms.filter { (t, _) -> t.length >= 3 && (df[t] ?: 0) == 0 }.map { it.first }
        // V2.30: unmatched pure-CJK terms get edit-distance typo tolerance.
        // 2-char terms only match same-length 2-char keywords with the same first character (e.g. 卧退 → 卧推, 深尊 → 深蹲),
        // which avoids false positives like 肌酸 vs 酸痛/肌肉; longer terms match CJK windows in title+keywords.
        // Only single-word queries (2 chars) or 3~4-char short phrases get CJK typo tolerance, so long natural-language
        // queries never produce random bigram fuzzy hits (e.g. 量子纠缠火箭发动机 stays empty).
        val cjkFuzzy2 = if (norm.length == 2) terms.filter { (t, _) -> t.length == 2 && (df[t] ?: 0) == 0 && t.all { c -> c.code > 0x2E80 } }.map { it.first } else emptyList()
        val cjkFuzzyLong = if (norm.length in 3..4) terms.filter { (t, _) -> t.length in 3..4 && (df[t] ?: 0) == 0 && t.all { c -> c.code > 0x2E80 } }.map { it.first } else emptyList()
        val qv = buildQueryVector(norm, terms)
        val docVecs = docVectors(pack)
        for ((idx, e) in candidates) {
            val title = e.title.lowercase()
            val kw = e.keywords.joinToString(" ").lowercase()
            val kwTokens = e.keywords.map { it.lowercase() }
            val body = (e.summary + " " + e.content).lowercase()
            val entryTokens = allTokens.getOrNull(idx) ?: emptySet()
            var score = 0.0
            var weightSum = 0.0
            var matchedWeight = 0.0
            val matched = linkedSetOf<String>()
            for ((t, factor) in terms) {
                val idf = ln(1.0 + n.toDouble() / (1.0 + (df[t] ?: 0)))
                val w = idf * factor
                // V2.30: coverage only counts core query terms (tokens/bigrams, factor >= 0.8); synonym expansions still add
                // score when matched but no longer penalise concise authoritative entries for missing synonyms.
                val core = factor >= 0.8
                if (core) weightSum += w
                var field = 0.0
                if (title.contains(t)) field = 5.0
                if (kw.contains(t)) field = maxOf(field, 4.0)
                if (e.topic.lowercase().contains(t)) field = maxOf(field, 2.5)
                if (e.summary.lowercase().contains(t)) field = maxOf(field, 2.0)
                if (body.contains(t)) field = maxOf(field, 1.0)
                if (field > 0.0) {
                    score += w * field
                    if (core) matchedWeight += w
                    matched.add(t)
                }
            }
            // phrase boost (exact normalized query in title/keywords/body)
            if (norm.length >= 2) {
                val titleTrim = title.trim()
                if (titleTrim == norm) { score += 8.0; matched.add(norm) } // exact title match ranks above partial-title matches
                if (titleTrim.length >= 2 && norm.contains(titleTrim)) { score += 8.0; matched.add(titleTrim) } // e.g. query 背阔肌在哪 怎么练 → entry titled 背阔肌
                if (title.contains(norm)) { score += 12.0; matched.add(norm) }
                if (kw.contains(norm)) { score += 8.0; matched.add(norm) }
                if (body.contains(norm)) { score += 3.0; matched.add(norm) }
            }
            // fuzzy fallback for typo/mishearing: edit distance vs title/keyword tokens (only for unmatched terms)
            if (fuzzyCandidates.isNotEmpty() || cjkFuzzy2.isNotEmpty() || cjkFuzzyLong.isNotEmpty()) {
                val fieldWords = (title + " " + kw).split(Regex("[\\s,，/、·]+")).filter { it.length >= 2 }.take(40).toMutableList()
                // include known English aliases of Chinese keywords (e.g. 肌酸 → creatine) so Latin typos can match too
                SYNONYMS.forEach { (k, syns) ->
                    if (title.contains(k) || kw.contains(k)) {
                        syns.forEach { v -> if (v.length >= 4 && v.all { it.code <= 0x7F }) fieldWords.add(v) }
                    } else if (k.length >= 4 && k.all { it.code <= 0x7F } && syns.any { it.length >= 2 && (title.contains(it) || kw.contains(it)) }) {
                        fieldWords.add(k)
                    }
                }
                for (fq in fuzzyCandidates) {
                    val maxDist = if (fq.length >= 5) 2 else 1
                    if (fieldWords.any { fw -> fw.length >= 3 && levenshtein(fq, fw, maxDist) <= maxDist }) {
                        score += 4.0
                        matched.add(fq)
                    }
                }
                if (cjkFuzzy2.isNotEmpty()) {
                    for (fq in cjkFuzzy2) {
                        val hit = kwTokens.firstOrNull { kt -> kt.length == 2 && kt[0] == fq[0] && levenshtein(fq, kt, 1) <= 1 }
                        if (hit != null) {
                            score += 4.0
                            matched.add(hit)
                        }
                    }
                }
                if (cjkFuzzyLong.isNotEmpty()) {
                    val cjkSource = (title + " " + kw).replace(Regex("[\\s,，/、·()（）\\-]+"), "")
                    for (fq in cjkFuzzyLong) {
                        val fl = fq.length
                        var i = 0
                        var hit: String? = null
                        while (i + fl <= cjkSource.length) {
                            val w = cjkSource.substring(i, i + fl)
                            if (w.all { c -> c.code > 0x2E80 } && levenshtein(fq, w, 1) <= 1) { hit = w; break }
                            i++
                        }
                        if (hit != null) {
                            score += 5.0
                            matched.add(hit)
                        }
                    }
                }
            }
            // V2.19.0 hybrid semantic vector component: fuzzy/paraphrase/typo recall without network
            val sim = cosine(qv, docVecs.getOrElse(idx) { DoubleArray(VEC_DIM) })
            if (score > 0.0) {
                score += sim * 9.0
            } else if (sim >= 0.42) {
                score = sim * 20.0
                matched.add("语义")
            }
            if (score > 0.0) {
                val coverage = if (weightSum > 0) matchedWeight / weightSum else 0.0
                val finalScore = score * (0.55 + 0.45 * coverage.coerceIn(0.0, 1.0)) + sim * 2.0
                if (finalScore >= 0.8) hits.add(KnowledgeHit(e, finalScore, matched.take(6)))
            }
        }
        return hits.sortedWith(compareByDescending<KnowledgeHit> { it.score }.thenBy { it.entry.id }).take(limit)
    }

    /** Offline RAG answer synthesis: top hits + short extractive summary lines (source-titled). */
    fun ragAnswer(pack: KnowledgePack, query: String, topic: String = "ALL", limit: Int = 5): RagAnswer {
        val hits = search(pack, query, topic, limit)
        val lines = hits.take(3).map { h ->
            val e = h.entry
            val first = e.summary.ifBlank { e.content.lineSequence().firstOrNull().orEmpty() }
                .replace(Regex("\\s+"), " ").trim().take(86)
            "【${e.title}】[${e.id}] $first"
        }
        val matched = hits.flatMap { it.matched }.distinct().take(8)
        return RagAnswer(query, hits, lines, matched)
    }

    fun sha256Hex(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
