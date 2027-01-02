package com.personal.fitlog.eval

import com.personal.fitlog.core.eval.AiOfflineEval
import com.personal.fitlog.core.knowledge.KnowledgePack
import com.personal.fitlog.model.LibraryExercise
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * V2.17.0: release-gate offline AI reliability harness (L1-L6), deterministic & network-free.
 * Any failure here blocks release. Report is written to docs/eval/ for audit.
 */
class AiOfflineEvalTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val pack: KnowledgePack = json.decodeFromString(
        KnowledgePack.serializer(),
        File("src/main/assets/knowledge_pack.json").readText(Charsets.UTF_8)
    )
    private val library: List<LibraryExercise> = json.decodeFromString(
        kotlinx.serialization.builtins.ListSerializer(LibraryExercise.serializer()),
        File("src/main/assets/exercises.json").readText(Charsets.UTF_8)
    )

    @Test
    fun fullOfflineHarness_meetsReleaseGate_andWritesReport() {
        val report = AiOfflineEval.run(pack, library)
        val failures = report.failures.joinToString("\n") { "[${it.suite}] ${it.name}: ${it.detail}" }
        assertEquals("Offline AI harness failures:\n$failures", 0, report.failed)
        assertTrue("harness should have at least 40 checks, got ${report.total}", report.total >= 78)
        assertEquals(1.0, report.passRate, 0.0001)
        // Core suites must all be present and fully green
        listOf("RAG 检索与引用", "时间轴与数据覆盖率", "输出 Schema 与校验器", "提示词、隐私与安全策略", "AI 写入总线与离线规划", "有氧单位与器械适配", "AI-2 主动洞察卡与 AiBlock", "AI-3 记忆与多模态草稿", "G4 插件信任与 SDUI 白名单", "G4 插件动作与周期插件", "G3 肌肉层级分类与动作匹配").forEach { suite ->
            assertTrue("suite missing: $suite", report.suiteCount(suite) >= 3)
            assertEquals("suite failed: $suite", 1.0, report.suitePassRate(suite), 0.0001)
        }

        // Persist audit report under docs/eval/
        val outDir = File("../docs/eval").canonicalFile
        outDir.mkdirs()
        File(outDir, "V2.17.0_offline_eval.md").writeText(report.toMarkdown(), Charsets.UTF_8)
    }

    @Test
    fun harnessIsDeterministic_acrossTwoRuns() {
        val a = AiOfflineEval.run(pack, library)
        val b = AiOfflineEval.run(pack, library)
        assertEquals(a.total, b.total)
        assertEquals(a.passed, b.passed)
        assertEquals(a.results.map { it.passed }, b.results.map { it.passed })
    }
}
