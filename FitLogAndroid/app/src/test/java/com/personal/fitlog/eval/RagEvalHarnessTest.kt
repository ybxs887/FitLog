package com.personal.fitlog.eval

import com.personal.fitlog.core.eval.RagEvalHarness
import com.personal.fitlog.core.knowledge.KnowledgePack
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * V2.14.0: release-gate style offline RAG golden evaluation (L5).
 * Runs against the bundled knowledge pack used by the APK; no network and no Android framework.
 */
class RagEvalHarnessTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val packRaw: String = File("src/main/assets/knowledge_pack.json").readText(Charsets.UTF_8)
    private val pack: KnowledgePack = json.decodeFromString(KnowledgePack.serializer(), packRaw)

    @Test
    fun goldenSetV1_meetsRecallMrrAndCitationIntegrityBar() {
        val cases = RagEvalHarness.goldenV1()
        val report = RagEvalHarness.evaluate(pack, cases)

        // Release gate: all golden questions must find at least one expected evidence entry in top-K,
        // all citations must point at real entries, and ranking quality must stay high.
        val details = report.failures.joinToString("\n") { f ->
            "FAIL ${f.case.id}: expected=${f.case.expectedAnyIds}${f.case.expectedTopic} got=${f.hits.map { it.entry.id }}"
        }
        assertEquals("Golden RAG cases failed:\n$details", 0, report.failures.size)
        assertEquals(1.0, report.recallAtK, 0.0001)
        assertEquals(1.0, report.citationIntegrityRate, 0.0001)
        assertTrue("MRR too low: ${report.mrr}", report.mrr >= 0.80)
        assertEquals(cases.size, report.total)
        assertEquals(cases.size, report.passed)
    }

    @Test
    fun goldenIdsAllExistInBundledPack_andRandomCitationIntegrityHolds() {
        val ids = pack.entries.map { it.id }.toSet()
        RagEvalHarness.goldenV1().forEach { c ->
            c.expectedAnyIds.forEach { id ->
                assertTrue("golden id missing from pack: $id", id in ids)
            }
        }
        // Structured-entry fields used for citations must be present for curated evidence.
        val curated = pack.entries.filter { it.id.startsWith("kb2_") }
        assertTrue(curated.size >= 18)
        curated.forEach { e ->
            assertTrue("${e.id} missing evidenceLevel", e.evidenceLevel.isNotBlank())
            assertTrue("${e.id} missing sources", e.sources.isNotEmpty())
            assertTrue("${e.id} missing updatedAt", e.updatedAt.isNotBlank())
            assertTrue("${e.id} missing riskLevel", e.riskLevel.isNotBlank())
        }
    }
}
