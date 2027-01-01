package com.personal.fitlog.core.coach

import com.personal.fitlog.core.SeedData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CoachHistoryManagerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun newMgr(file: File): CoachHistoryManager {
        var counter = 0
        return CoachHistoryManager(file, CoroutineScope(Dispatchers.Unconfined)) {
            counter++
            "test_s_$counter"
        }
    }

    @Test
    fun appendAndReload_persistsMessagesAndProposalsAcrossRestart() {
        val f = File(tmp.root, "history.json")
        val m1 = newMgr(f)
        m1.appendMessage(SavedCoachMsg(role = "user", text = "帮我复盘本周胸背平衡"), nowMs = 1000L)
        val plan = SeedData.defaultPlans().first()
        val prop = AiCoachEngine.CoachProposal(
            summary = "推多啦少需平衡", analysis = "建议增加划船",
            changes = listOf(AiCoachEngine.CoachChange(type = "add_plans", title = "背部补强", why = "拉类不足", plans = listOf(plan))),
            nutritionTips = listOf("蛋白达标"), rawText = "raw"
        )
        m1.appendMessage(SavedCoachMsg(role = "coach", proposal = prop), nowMs = 2000L)
        val origId = m1.currentSessionId()
        m1.flushNow()
        assertTrue(f.exists() && f.length() > 20L)

        val m2 = newMgr(f)
        assertEquals(origId, m2.currentSessionId())
        val msgs = m2.currentMessages()
        assertEquals(2, msgs.size)
        assertEquals("帮我复盘本周胸背平衡", msgs[0].text)
        assertEquals("推多啦少需平衡", msgs[1].proposal?.summary)
        assertEquals(plan.name, msgs[1].proposal?.changes?.first()?.plans?.first()?.name)
        assertEquals("背部补强", msgs[1].proposal?.changes?.first()?.title)
        assertFalse(m2.recentContextBlock().contains("昵称"))
    }

    @Test
    fun newSessionOpenSwitchAndDeleteBehaveCleanly() {
        val f = File(tmp.root, "hist2.json")
        val m = newMgr(f)
        assertFalse(m.startNewSession()) // already empty new session -> no-op

        m.appendMessage(SavedCoachMsg(role = "user", text = "第一段问题"), nowMs = 1000L)
        val id1 = m.currentSessionId()
        assertEquals("第一段问题", m.allSessions().first().title)

        assertTrue(m.startNewSession(nowMs = 2000L))
        assertEquals(0, m.currentMessages().size)
        assertEquals(1, m.allSessions().size) // empty new session not stored as history item
        assertFalse(m.startNewSession()) // still empty -> no duplicate

        m.appendMessage(SavedCoachMsg(role = "user", text = "第二段问题"), nowMs = 3000L)
        assertEquals(2, m.allSessions().size)

        assertTrue(m.openSession(id1))
        assertEquals("第一段问题", m.currentMessages().first().text)

        // Context block takes up to last 4 turns and formats role labels
        m.appendMessage(SavedCoachMsg(role = "coach", text = "回复A"), nowMs = 4000L)
        m.appendMessage(SavedCoachMsg(role = "user", text = "追问B"), nowMs = 5000L)
        m.appendMessage(SavedCoachMsg(role = "coach", text = "回复C"), nowMs = 6000L)
        m.appendMessage(SavedCoachMsg(role = "user", text = "追问D"), nowMs = 7000L)
        m.appendMessage(SavedCoachMsg(role = "user", text = "最新问题E"), nowMs = 8000L)
        val ctx = m.recentContextBlock()
        val lines = ctx.split("\n")
        assertEquals(4, lines.size)
        assertTrue(lines.last().contains("最新问题E"))
        assertFalse(ctx.contains("第一段问题")) // old turns beyond last 4 not included

        m.deleteSession(id1)
        assertTrue(m.allSessions().none { it.id == id1 })
        assertEquals(0, m.currentMessages().size) // deleting current switches to fresh empty session
    }

    @Test
    fun limitsCapAt20SessionsAnd60Messages() {
        val f = File(tmp.root, "hist3.json")
        val m = newMgr(f)
        for (i in 1..65) {
            m.appendMessage(SavedCoachMsg(role = "user", text = "msg$i"), nowMs = i.toLong())
        }
        val msgs = m.currentMessages()
        assertEquals(60, msgs.size)
        assertEquals("msg6", msgs.first().text)
        assertEquals("msg65", msgs.last().text)

        // Create 25 distinct non-empty sessions
        for (s in 1..25) {
            m.startNewSession(nowMs = 1000L + s * 10)
            m.appendMessage(SavedCoachMsg(role = "user", text = "session_$s"), nowMs = 1000L + s * 10 + 1)
        }
        assertTrue(m.allSessions().size <= CoachHistoryManager.MAX_SESSIONS)
        assertEquals(20, m.allSessions().size)
    }

    @Test
    fun clearAllWipesDiskImmediatelyAndCorruptFileNeverCrashes() {
        val f = File(tmp.root, "hist4.json")
        val m = newMgr(f)
        m.appendMessage(SavedCoachMsg(role = "user", text = "secret chat text"), nowMs = 1L)
        m.flushNow()
        assertTrue(f.readText(Charsets.UTF_8).contains("secret chat text"))

        m.clearAll()
        assertEquals(0, m.allSessions().size)
        assertFalse(f.readText(Charsets.UTF_8).contains("secret chat text"))
        val afterClear = newMgr(f)
        assertEquals(0, afterClear.allSessions().size)

        f.writeText("{corrupted json not valid!!!", Charsets.UTF_8)
        val safe = newMgr(f) // must not throw
        assertEquals(0, safe.currentMessages().size)
    }
}
