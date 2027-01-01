package com.personal.fitlog.core.knowledge

import kotlinx.serialization.Serializable
import java.security.MessageDigest

/**
 * V2.4.1 随包知识包（拉伸 / 动作要领 / 营养 / 补剂 / 伤病预防 / 训练原则）与离线关键词检索。
 * 纯 JVM 可测；不联网、不读取用户私有数据。资源文件：assets/knowledge_pack.json + knowledge_pack.sha256（完整性校验）。
 */
@Serializable
data class KnowledgeEntry(
    val id: String,
    val topic: String,
    val title: String,
    val keywords: List<String> = emptyList(),
    val summary: String = "",
    val content: String,
    val source: String = "FitLog 原创整理 · 参考公开运动营养与训练共识"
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

object KnowledgeSearch {
    private val SPLIT = Regex("[\\s,，。.;；:：/、()（）\\-+]+")

    fun topics(pack: KnowledgePack): List<String> =
        pack.topics.ifEmpty { pack.entries.map { it.topic }.distinct() }

    fun browse(pack: KnowledgePack, topic: String = "ALL", limit: Int = 20): List<KnowledgeHit> {
        if (limit <= 0) return emptyList()
        return pack.entries
            .asSequence()
            .filter { topic == "ALL" || it.topic == topic }
            .take(limit)
            .map { KnowledgeHit(it, 0.0, emptyList()) }
            .toList()
    }

    /** 提取检索词：空格分词 + 中文长词拆 2 字滑窗，兼顾「小臂拉伸」命中「小臂」「拉伸」。 */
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
            if (t.length >= 4 && t.all { it.code <= 0x7F }) {
                // English long words: also match prefix 4 chars for simple stemming
                out.add(t.take(4))
            }
        }
        return out.filter { it.length >= 2 }.distinct()
    }

    fun search(pack: KnowledgePack, query: String, topic: String = "ALL", limit: Int = 10): List<KnowledgeHit> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return browse(pack, topic, limit)
        val terms = queryTerms(q)
        val hits = mutableListOf<KnowledgeHit>()
        for (e in pack.entries) {
            if (topic != "ALL" && e.topic != topic) continue
            val title = e.title.lowercase()
            val kw = e.keywords.joinToString(" ").lowercase()
            val body = (e.summary + " " + e.content + " " + e.source).lowercase()
            var score = 0.0
            val matched = linkedSetOf<String>()
            if (title.contains(q)) { score += 10.0; matched.add(q) }
            if (kw.contains(q)) { score += 7.0; matched.add(q) }
            if (body.contains(q)) { score += 3.0; matched.add(q) }
            for (t in terms) {
                if (t == q) continue
                if (title.contains(t)) { score += 4.0; matched.add(t) }
                if (kw.contains(t)) { score += 3.0; matched.add(t) }
                if (body.contains(t)) { score += 1.0; matched.add(t) }
            }
            // Topic name itself in query gives a small boost
            if (q.contains(e.topic.lowercase())) { score += 1.5; matched.add(e.topic) }
            if (score > 0.0) hits.add(KnowledgeHit(e, score, matched.take(4)))
        }
        return hits.sortedWith(compareByDescending<KnowledgeHit> { it.score }.thenBy { it.entry.id }).take(limit)
    }

    fun sha256Hex(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
