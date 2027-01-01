package com.personal.fitlog.core.knowledge

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class KnowledgePackTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val packRaw: String = File("src/main/assets/knowledge_pack.json").readText(Charsets.UTF_8)
    private val pack: KnowledgePack = json.decodeFromString(KnowledgePack.serializer(), packRaw)

    @Test fun bundledPack_integrityDigestMatchesAndHasAllTopics() {
        val shaFile = File("src/main/assets/knowledge_pack.sha256").readText(Charsets.UTF_8).trim().lowercase()
        val actual = KnowledgeSearch.sha256Hex(packRaw.toByteArray(Charsets.UTF_8))
        assertEquals(shaFile, actual)
        assertTrue(pack.entries.size >= 35)
        assertEquals(listOf("拉伸放松", "动作要领", "营养", "补剂", "伤病预防", "训练原则"), KnowledgeSearch.topics(pack))
        assertTrue(pack.entries.all { it.id.isNotBlank() && it.title.isNotBlank() && it.content.isNotBlank() && it.keywords.isNotEmpty() })
        assertEquals(pack.entries.size, pack.entries.map { it.id }.distinct().size)
    }

    @Test fun searchForearmStretchHitsFlexorAndExtensor() {
        val hits = KnowledgeSearch.search(pack, "小臂拉伸", limit = 5)
        assertTrue(hits.isNotEmpty())
        val topIds = hits.take(3).map { it.entry.id }
        assertTrue(topIds.any { it.startsWith("st_forearm") })
        assertTrue(hits[0].matched.isNotEmpty())

        val ext = KnowledgeSearch.search(pack, "前臂外侧 网球肘", limit = 3)
        assertEquals("st_forearm_extensor", ext.first().entry.id)
    }

    @Test fun searchCreatineAndBenchAndTopicFilter() {
        val cre = KnowledgeSearch.search(pack, "肌酸", limit = 3)
        assertEquals("su_creatine", cre.first().entry.id)
        assertTrue(cre.first().entry.content.contains("3~5g"))

        val bench = KnowledgeSearch.search(pack, "卧推 肩胛", limit = 3)
        assertEquals("ex_bench_press", bench.first().entry.id)

        val supp = KnowledgeSearch.search(pack, "肌酸", topic = "补剂", limit = 10)
        assertTrue(supp.isNotEmpty() && supp.all { it.entry.topic == "补剂" })
        assertTrue(KnowledgeSearch.search(pack, "肌酸", topic = "拉伸放松", limit = 10).isEmpty())
    }

    @Test fun blankQueryBrowsesTopic_andQueryTermsHandleChineseBigrams() {
        val all = KnowledgeSearch.browse(pack, "ALL", limit = 5)
        assertEquals(5, all.size)
        val nutrition = KnowledgeSearch.browse(pack, "营养", limit = 20)
        assertTrue(nutrition.size >= 8 && nutrition.all { it.entry.topic == "营养" })
        assertEquals(emptyList<KnowledgeHit>(), KnowledgeSearch.browse(pack, "ALL", limit = 0))

        val terms = KnowledgeSearch.queryTerms("小臂拉伸 RIR")
        assertTrue(terms.contains("小臂"))
        assertTrue(terms.contains("拉伸"))
        assertTrue(terms.contains("rir"))
        assertTrue(KnowledgeSearch.search(pack, "RIR", limit = 2).any { it.entry.id == "tr_rir_progression" })
    }

    @Test fun noMatchReturnsEmpty() {
        assertTrue(KnowledgeSearch.search(pack, "量子纠缠火箭发动机", limit = 5).isEmpty())
    }
}
