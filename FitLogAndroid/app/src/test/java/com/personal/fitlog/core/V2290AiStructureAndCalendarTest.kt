package com.personal.fitlog.core

import com.personal.fitlog.core.coach.AiCoachEngine
import com.personal.fitlog.model.WorkoutSession
import org.junit.Assert.*
import org.junit.Test
import java.time.YearMonth

class V2290AiStructureAndCalendarTest {
    @Test
    fun structureCoachAnswer_splitsConclusionPointsEvidence_withoutInventing() {
        val raw = """
            结论：你本周训练频率稳定，但推拉略微失衡。
            建议先把拉类动作每周增加 3 组，先别加重量。

            1. 周三加 3 组引体向上或高位下拉
            2. 周日保留原有上肢推，不再增加胸部组数
            3. 睡眠不足 6 小时时把 RIR 留到 2~3

            参考知识库：Starting Strength
            参考知识库：推拉腿分化

            【离线知识库 RAG 检索（本地模糊匹配）】
            [kb_001] 推拉平衡 · 科普 · 来源A
            [kb_002] 恢复与睡眠 · 科普 · 来源B
        """.trimIndent()
        val ans = AiCoachEngine.structureCoachAnswer(raw)
        assertTrue(ans.structured)
        assertEquals(2, ans.conclusion.size)
        assertTrue(ans.conclusion[0].startsWith("结论："))
        assertEquals(3, ans.points.size)
        assertTrue(ans.points[0].contains("引体向上"))
        assertFalse(ans.points[0].startsWith("1.")) // numbering stripped for clean bullet rendering
        assertEquals(4, ans.evidence.size)
        assertTrue(ans.evidence.any { it.contains("Starting Strength") })
        assertTrue(ans.evidence.any { it.contains("kb_002") })
        // never fabricate citations: only lines present in the source appear
        assertTrue(ans.evidence.none { it.contains("kb_999") })
    }

    @Test
    fun structureCoachAnswer_shortSingleLineStaysPlain_andEmptyIsSafe() {
        val short = AiCoachEngine.structureCoachAnswer("今天休息一下，明天正常练。")
        assertEquals(listOf("今天休息一下，明天正常练。"), short.conclusion)
        assertTrue(short.points.isEmpty())
        assertTrue(short.evidence.isEmpty())
        assertFalse(short.structured)

        val empty = AiCoachEngine.structureCoachAnswer("   ")
        assertTrue(empty.conclusion.isEmpty())
        assertFalse(empty.structured)
    }

    @Test
    fun splitCoachSections_separatesRagAndDietBlocksFromMainAnalysis() {
        val raw = "主分析第一行\n主分析第二行\n\n【离线知识库 RAG 检索（本地模糊匹配）】\n[1] A\n[2] B\n\n【个性化饮食建议（本地画像+近期记录计算）】\n早餐 500kcal\n午餐 600kcal"
        val (main, sections) = AiCoachEngine.splitCoachSections(raw)
        assertEquals("主分析第一行\n主分析第二行", main)
        assertEquals(2, sections.size)
        assertEquals("离线知识库 RAG 检索（本地模糊匹配）", sections[0].first)
        assertTrue(sections[0].second.contains("[1] A"))
        assertEquals("个性化饮食建议（本地画像+近期记录计算）", sections[1].first)
        assertTrue(sections[1].second.contains("午餐 600kcal"))

        val ans = AiCoachEngine.structureCoachAnswer(raw)
        assertEquals(2, ans.conclusion.size)
        assertTrue(ans.evidence.any { it.contains("个性化饮食建议") })
    }

    private fun session(id: String, date: String, plan: String, vol: Double, sets: Int, seed: Boolean = false) = WorkoutSession(
        id = id, date = date, startEpochMs = 0, endEpochMs = 0, durationSec = 3600,
        planName = plan, volumeKg = vol, totalSets = sets, fromSeed = seed
    )

    @Test
    fun historyCalendar_monthGroupsSameDaySessions_andKeepsMultipleTags() {
        val history = listOf(
            session("a", "2027-01-05", "A 上肢推（胸+肩）", 9800.0, 12),
            session("b", "2027-01-05", "P1-腿", 4200.0, 9),
            session("c", "2027-01-06", "B 下肢（腿+臀）", 5100.0, 10),
            session("d", "2026-12-31", "跨月记录", 3000.0, 8),
            session("seed", "2027-01-07", "演示基线", 9999.0, 12, seed = true)
        )
        val jan = HistoryCalendarEngine.month(history, YearMonth.of(2027, 1), excludeSeed = false)
        assertEquals(31, jan.days.size)
        assertEquals(4, jan.leadingBlanks) // 2027-01-01 is Friday → Mon=0..Fri=4
        val d5 = jan.days.first { it.dayOfMonth == 5 }
        assertEquals(2, d5.sessionCount)
        assertEquals(14000, d5.volumeKg)
        assertEquals(21, d5.totalSets)
        assertEquals(listOf("上肢推", "腿"), d5.tags)
        assertEquals(listOf("a", "b"), d5.sessionIds)
        val d7 = jan.days.first { it.dayOfMonth == 7 }
        assertEquals(1, d7.sessionCount) // seed included when excludeSeed=false
        val d6 = jan.days.first { it.dayOfMonth == 6 }
        assertEquals(listOf("下肢"), d6.tags)

        val janNoSeed = HistoryCalendarEngine.month(history, YearMonth.of(2027, 1), excludeSeed = true)
        assertEquals(0, janNoSeed.days.first { it.dayOfMonth == 7 }.sessionCount)
        val empty = janNoSeed.days.first { it.dayOfMonth == 1 }
        assertEquals(0, empty.sessionCount)
        assertTrue(empty.tags.isEmpty())
    }

    @Test
    fun historyCalendar_shortVolumeAndTagFormatting() {
        assertEquals("850", HistoryCalendarEngine.shortVolume(850))
        assertEquals("9.8k", HistoryCalendarEngine.shortVolume(9800))
        assertEquals("1.3w", HistoryCalendarEngine.shortVolume(12500))
        assertEquals("12.0w", HistoryCalendarEngine.shortVolume(120000))
        assertEquals("上肢推", HistoryCalendarEngine.shortPlanTag("A 上肢推（胸+肩）"))
        assertEquals("腿", HistoryCalendarEngine.shortPlanTag("P1-腿"))
        assertEquals("自定义", HistoryCalendarEngine.shortPlanTag("自定义"))
        assertEquals("训练", HistoryCalendarEngine.shortPlanTag(""))
    }
}
