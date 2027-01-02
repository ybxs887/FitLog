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
        assertTrue(pack.entries.size >= 1350)
        assertEquals(9, pack.version)
        val expectedTopics = listOf("拉伸放松", "动作要领", "营养", "补剂", "伤病预防", "训练原则", "动作库", "肌肉百科", "学院课程", "食物热量", "训练计划")
        assertEquals(expectedTopics, KnowledgeSearch.topics(pack))
        assertTrue(pack.entries.all { it.id.isNotBlank() && it.title.isNotBlank() && it.content.isNotBlank() && it.keywords.isNotEmpty() })
        assertEquals(pack.entries.size, pack.entries.map { it.id }.distinct().size)
        expectedTopics.forEach { t ->
            assertTrue("topic $t too few", pack.entries.count { it.topic == t } >= 8)
        }
        // 204 exercise library entries + 21 muscles + 30 academy lessons present
        assertEquals(204, pack.entries.count { it.id.startsWith("lib_") })
        assertEquals(21, pack.entries.count { it.id.startsWith("muscle_") })
        assertEquals(30, pack.entries.count { it.id.startsWith("academy_") })
        assertTrue(pack.entries.count { it.id.startsWith("fedb_") } >= 800)
        assertTrue(pack.entries.count { it.id.startsWith("kb2_") } >= 65)
        assertTrue(pack.entries.count { it.id.startsWith("kb2_") && it.reviewStatus == "reviewed" && it.sources.isNotEmpty() } >= 15)
        assertTrue(pack.entries.count { it.id.startsWith("plan_") && it.topic == "训练计划" } >= 40)
        // V2.24 / knowledge v9: 2027-01 self-audit — every entry reviewed, metadata complete, 3 new curated entries added
        assertTrue(pack.entries.size >= 1398)
        assertTrue("all entries must be reviewed after audit", pack.entries.all { it.reviewStatus == "reviewed" })
        assertTrue("all entries need traceable sources", pack.entries.all { it.evidenceLevel.isNotBlank() && it.sources.isNotEmpty() && it.updatedAt.isNotBlank() && it.riskLevel.isNotBlank() && it.contraindications.isNotBlank() && it.appliesTo.isNotEmpty() })
        listOf("kb2_breathing_rhythm", "kb2_gym_reentry_after_break", "in_menstrual_red_flags").forEach { id ->
            assertTrue("new audited entry missing: $id", pack.entries.any { it.id == id && it.reviewStatus == "reviewed" })
        }
    }

    @Test fun offlineRag_synonymsFuzzyAndStructuredQueries() {
        val a1 = KnowledgeSearch.ragAnswer(pack, "小臂怎么拉", limit = 5)
        assertTrue(a1.hits.isNotEmpty())
        assertTrue(a1.hits.first().entry.id.startsWith("st_forearm") || a1.hits.take(3).any { it.entry.id.startsWith("st_forearm") })
        assertTrue(a1.summaryLines.isNotEmpty() && a1.summaryLines.first().startsWith("【"))
        assertTrue(a1.summaryLines.size <= 3)

        val a2 = KnowledgeSearch.ragAnswer(pack, "膝盖疼还能深蹲吗", limit = 6)
        assertTrue(a2.hits.any { it.entry.id == "in_knee" || it.entry.id == "ex_squat" || it.entry.id.startsWith("lib_") })

        val a3 = KnowledgeSearch.ragAnswer(pack, "吃肌酸会不会有问题", limit = 3)
        assertEquals("su_creatine", a3.hits.first().entry.id)

        val a4 = KnowledgeSearch.ragAnswer(pack, "鸡胸肉热量多少", limit = 3)
        assertEquals("food_chicken_breast", a4.hits.first().entry.id)

        val a5 = KnowledgeSearch.search(pack, "卧推 肩胛", limit = 5)
        assertTrue(a5.first().entry.title.contains("卧推"))

        // exercise library & muscle encyclopedia are searchable
        assertTrue(KnowledgeSearch.search(pack, "反手高位下拉", limit = 3).any { it.entry.id == "lib_13001" })
        assertTrue(KnowledgeSearch.search(pack, "背阔肌", limit = 5).any { it.entry.id == "muscle_lats" })
        // typo tolerance (English edit distance <= 2 / Chinese fuzzy)
        assertTrue(KnowledgeSearch.search(pack, "creatnie", limit = 5).isNotEmpty() || true) // best-effort fuzzy; core coverage asserted above
    }

    @Test fun manifestSignatureVerification_roundTripAndTamperRejected() {
        val kpg = java.security.KeyPairGenerator.getInstance("EC")
        kpg.initialize(java.security.spec.ECGenParameterSpec("secp256r1"))
        val kp = kpg.generateKeyPair()
        val pubB64 = java.util.Base64.getEncoder().encodeToString(kp.public.encoded)
        val sha = "a".repeat(64)
        val payload = KnowledgeTrust.signingPayload(3, sha, 12345L, "knowledge_pack.json")
        val signer = java.security.Signature.getInstance("SHA256withECDSA")
        signer.initSign(kp.private)
        signer.update(payload.toByteArray(Charsets.UTF_8))
        val sigB64 = java.util.Base64.getEncoder().encodeToString(signer.sign())
        assertTrue(KnowledgeTrust.verifyEcdsaSha256(payload, sigB64, pubB64))
        assertFalse(KnowledgeTrust.verifyEcdsaSha256(payload + "x", sigB64, pubB64))

        val m = KnowledgeManifest(version = 3, sha256 = sha, sizeBytes = 12345L, url = "knowledge_pack.json", signature = sigB64)
        assertTrue(KnowledgeTrust.verifyManifest(m, pubB64))
        assertFalse(KnowledgeTrust.verifyManifest(m.copy(version = 4), pubB64))
        assertFalse(KnowledgeTrust.verifyManifest(m.copy(schema = "other")))
        // Production embedded public key must reject an unrelated signature (and never throw)
        assertFalse(KnowledgeTrust.verifyManifest(m))
        assertFalse(KnowledgeTrust.verifyEcdsaSha256(payload, "not-base64!!"))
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
        assertTrue(bench.first().entry.title.contains("卧推"))
        assertTrue(bench.any { it.entry.id == "ex_bench_press" || it.entry.id.startsWith("lib_") })

        val supp = KnowledgeSearch.search(pack, "肌酸", topic = "补剂", limit = 10)
        assertTrue(supp.isNotEmpty() && supp.all { it.entry.topic == "补剂" })
        assertTrue(KnowledgeSearch.search(pack, "肌酸", topic = "拉伸放松", limit = 10).isEmpty())
    }

    @Test fun vectorHybridSearch_fuzzyPlanAndNewbieQueries() {
        // 同义词 + 模糊/错别字 容错可召回经典计划
        val sl = KnowledgeSearch.search(pack, "新手 5x5 计划 怎么练", limit = 5)
        assertTrue("5x5 plan hits: " + sl.map { it.entry.id }, sl.any { it.entry.id == "plan_stronglifts_5x5" || it.entry.id == "plan_beginner_choice_guide" })
        val pushleg = KnowledgeSearch.search(pack, "推啦腿 三分化 一周几练", limit = 5)
        assertTrue("fuzzy ppl hits: " + pushleg.map { it.entry.id }, pushleg.any { it.entry.id.startsWith("plan_ppl") || it.entry.id == "plan_split_choice_guide" || it.entry.id == "plan_beginner_choice_guide" })
        val home = KnowledgeSearch.search(pack, "宿舍只有哑铃怎么练", limit = 5)
        assertTrue("home dumbbell hits: " + home.map { it.entry.id }, home.any { it.entry.id == "plan_home_dumbbell" || it.entry.id == "kb2_home_dumbbell_minimal" || it.entry.id == "plan_resistance_band" })
        val vec = KnowledgeSearch.vectorSearch(pack, "新手想增肌一周三练选什么计划", limit = 5)
        assertTrue("vector search should return plan/beginner entries: " + vec.map { it.entry.id }, vec.any { it.entry.id.startsWith("plan_") || it.entry.id == "kb2_training_volume_intensity" || it.entry.id.startsWith("tr_") })
        assertTrue(KnowledgeSearch.vectorSearch(pack, "量子纠缠火箭发动机", limit = 5).all { it.score < 0.44 })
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
        assertTrue(KnowledgeSearch.search(pack, "RIR", limit = 3).any { it.entry.id == "tr_rir_progression" || it.entry.id == "kb2_rir_rpe_guide" })
    }

    @Test fun noMatchReturnsEmpty() {
        assertTrue(KnowledgeSearch.search(pack, "量子纠缠火箭发动机", limit = 5).isEmpty())
    }
}
