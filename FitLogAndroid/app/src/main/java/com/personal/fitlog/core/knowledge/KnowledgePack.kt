package com.personal.fitlog.core.knowledge

import kotlinx.serialization.Serializable
import java.security.MessageDigest
import kotlin.math.ln
import kotlin.math.min

/**
 * 随包知识库（v7：1353 条 / 10 主题，含开源动作库与 73 条带引用专业条目）与离线 RAG 检索：
 * - 数据：原创/引用科普与课程 + 开源动作库 897 条 + 肌肉百科 + 食物热量（随包 v7 共 1353 条）
 * - 检索：BM25 风格加权 + 中文 2 字滑窗 + 同义词/口语扩展 + 编辑距离模糊匹配 + 问题句式清洗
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
        "拉肚子" to listOf("腹泻"), "抽筋" to listOf("痉挛"), "鼠标手" to listOf("腕管", "小臂", "前臂")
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
        for ((idx, e) in candidates) {
            val title = e.title.lowercase()
            val kw = e.keywords.joinToString(" ").lowercase()
            val body = (e.summary + " " + e.content).lowercase()
            val entryTokens = allTokens.getOrNull(idx) ?: emptySet()
            var score = 0.0
            var weightSum = 0.0
            var matchedWeight = 0.0
            val matched = linkedSetOf<String>()
            for ((t, factor) in terms) {
                val idf = ln(1.0 + n.toDouble() / (1.0 + (df[t] ?: 0)))
                val w = idf * factor
                weightSum += w
                var field = 0.0
                if (title.contains(t)) field = 5.0
                if (kw.contains(t)) field = maxOf(field, 4.0)
                if (e.topic.lowercase().contains(t)) field = maxOf(field, 2.5)
                if (e.summary.lowercase().contains(t)) field = maxOf(field, 2.0)
                if (body.contains(t)) field = maxOf(field, 1.0)
                if (field > 0.0) {
                    score += w * field
                    matchedWeight += w
                    matched.add(t)
                }
            }
            // phrase boost (exact normalized query in title/keywords/body)
            if (norm.length >= 2) {
                if (title.contains(norm)) { score += 12.0; matched.add(norm) }
                if (kw.contains(norm)) { score += 8.0; matched.add(norm) }
                if (body.contains(norm)) { score += 3.0; matched.add(norm) }
            }
            // fuzzy fallback for typo/mishearing: edit distance vs title/keyword tokens (only for unmatched terms)
            if (fuzzyCandidates.isNotEmpty()) {
                val fieldWords = (title + " " + kw).split(Regex("[\\s,，/、]+")).filter { it.length >= 3 }.take(30)
                for (fq in fuzzyCandidates) {
                    val maxDist = if (fq.length >= 5) 2 else 1
                    if (fieldWords.any { fw -> levenshtein(fq, fw, maxDist) <= maxDist }) {
                        score += 4.0
                        matched.add(fq)
                    }
                }
            }
            if (score > 0.0) {
                val coverage = if (weightSum > 0) matchedWeight / weightSum else 0.0
                val finalScore = score * (0.55 + 0.45 * coverage.coerceIn(0.0, 1.0))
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
