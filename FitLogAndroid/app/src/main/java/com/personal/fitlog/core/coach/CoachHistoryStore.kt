package com.personal.fitlog.core.coach

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.personal.fitlog.model.AiBlock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Persistable chat message (mirrors CoachUiMsg fields 1:1; proposal is @Serializable too). */
@Serializable
data class SavedCoachMsg(
    val role: String, // user | coach
    val text: String = "",
    val proposal: AiCoachEngine.CoachProposal? = null,
    val isError: Boolean = false,
    val isOffline: Boolean = false,
    val timeMs: Long = 0L,
    val autoAddedPlanIds: List<String> = emptyList(), // add_plans auto-inserted into local plans list (drives persistent "已加入/撤销" card state)
    val retryQuestion: String = "", // non-blank on error bubbles to enable 1-tap retry of the original question
    val autoAddedPlanRefs: List<String> = emptyList(), // V2.3.3 "changeIdx|planIdx|planId": exact mapping for “▶ 练这套” (skips not present)
    val autoAddSkipped: Int = 0, // V2.3.3 number of exact-duplicate plans skipped by auto-add (0 = never attempted, e.g. legacy message)
    // V2.14.0: deterministic apply keys persisted per message so preview cards show correct applied/undone state
    // independent of the global appliedAiKeys window. Cleared across sessions on explicit undo.
    val appliedChangeKeys: List<String> = emptyList(),
    // V2.15.0 (AI-2/AI-3): host-rendered AI blocks (insight/evidence/plan_diff/meal_draft) + local feedback for eval
    val blocks: List<AiBlock> = emptyList(),
    val feedback: Int = 0, // 1 = useful, -1 = inaccurate, 0 = none
    val feedbackAtMs: Long = 0L
)

@Serializable
data class CoachChatSession(
    val id: String,
    val title: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val messages: List<SavedCoachMsg> = emptyList()
)

@Serializable
private data class CoachHistoryFile(
    val version: Int = 1,
    val currentId: String = "",
    val sessions: List<CoachChatSession> = emptyList()
)

/**
 * Pure-JVM session history manager (only java.io.File + kotlinx.serialization + coroutines StateFlow).
 * - Single source of truth shared by full-screen and floating AI Coach screens (avoids diverging copies).
 * - Local-only: NEVER stores API keys and NEVER uploads history anywhere by itself.
 * - Bounded storage: max 20 non-empty sessions, max 60 messages per session, message text capped.
 * - Atomic file write + monotonic sequence guard so a slow older async write can never overwrite a newer one.
 * - Process/runtime-scoped coach job busy state (shared so minimizing does not allow duplicate parallel API jobs).
 */
class CoachHistoryManager(
    private val file: File,
    private val ioScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val idGenerator: () -> String = { "cs_" + java.util.UUID.randomUUID().toString().replace("-", "").take(12) }
) {
    companion object {
        const val MAX_SESSIONS = 20
        const val MAX_MSGS_PER_SESSION = 60
        const val MAX_CONTEXT_TURNS = 4
        private const val MAX_MSG_TEXT_LEN = 6000
    }

    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val revision = MutableStateFlow(0L)
    val busy = MutableStateFlow(false)
    val stage = MutableStateFlow(0)
    val repairing = MutableStateFlow(false)
    val statusNote = MutableStateFlow("") // transient status line (e.g. network auto-retry in progress)

    private var currentId: String = ""
    private var sessions: List<CoachChatSession> = emptyList() // non-empty sessions only, sorted by updatedAtMs desc
    private var writeSeq: Long = 0L
    @Volatile private var lastPersistedSeq: Long = 0L
    private val diskMutex = Mutex()

    init {
        loadInitial()
    }

    private fun newId(): String = idGenerator()

    private fun loadInitial() {
        synchronized(lock) {
            val loaded = runCatching {
                if (file.exists() && file.length() in 2..4_000_000L) {
                    json.decodeFromString(CoachHistoryFile.serializer(), file.readText(Charsets.UTF_8))
                } else null
            }.getOrNull()

            if (loaded != null) {
                val cleanSessions = loaded.sessions
                    .filter { it.id.isNotBlank() && it.messages.isNotEmpty() }
                    .distinctBy { it.id }
                    .map { s -> s.copy(messages = s.messages.takeLast(MAX_MSGS_PER_SESSION).map { sanitizeMsg(it) }) }
                    .sortedByDescending { it.updatedAtMs }
                    .take(MAX_SESSIONS)
                sessions = cleanSessions
                currentId = loaded.currentId.takeIf { id -> id.isNotBlank() } ?: cleanSessions.firstOrNull()?.id ?: newId()
            } else {
                sessions = emptyList()
                currentId = newId()
            }
        }
    }

    private fun sanitizeMsg(m: SavedCoachMsg): SavedCoachMsg = m.copy(text = m.text.take(MAX_MSG_TEXT_LEN))

    fun currentSessionId(): String = synchronized(lock) { currentId }

    fun currentMessages(): List<SavedCoachMsg> = synchronized(lock) {
        sessions.firstOrNull { it.id == currentId }?.messages?.toList() ?: emptyList()
    }

    fun allSessions(): List<CoachChatSession> = synchronized(lock) {
        sessions.sortedByDescending { it.updatedAtMs }
    }

    /** Appends a message to current session, stamping timeMs if missing. */
    fun appendMessage(msg: SavedCoachMsg, nowMs: Long = System.currentTimeMillis()) {
        val stamped = sanitizeMsg(if (msg.timeMs > 0L) msg else msg.copy(timeMs = nowMs))
        mutateAndPersist { curSessions, curId ->
            val existing = curSessions.firstOrNull { it.id == curId }
            val updated: CoachChatSession = if (existing != null) {
                val newMsgs = (existing.messages + stamped).takeLast(MAX_MSGS_PER_SESSION)
                existing.copy(messages = newMsgs, updatedAtMs = nowMs, title = existing.title.ifBlank { makeTitle(newMsgs, nowMs) })
            } else {
                CoachChatSession(
                    id = curId,
                    title = makeTitle(listOf(stamped), nowMs),
                    createdAtMs = nowMs,
                    updatedAtMs = nowMs,
                    messages = listOf(stamped)
                )
            }
            val merged = (listOf(updated) + curSessions.filterNot { it.id == updated.id })
                .sortedByDescending { it.updatedAtMs }
                .take(MAX_SESSIONS)
            Pair(curId, merged)
        }
    }

    /** Updates one message in the current session by index (verified by timeMs), persists to disk and notifies UI. */
    fun updateCurrentMessage(index: Int, expectedTimeMs: Long, transform: (SavedCoachMsg) -> SavedCoachMsg) {
        mutateAndPersist { curSessions, curId ->
            val sess = curSessions.firstOrNull { it.id == curId } ?: return@mutateAndPersist Pair(curId, curSessions)
            val msgs = sess.messages.toMutableList()
            val targetIdx = if (index in msgs.indices && msgs[index].timeMs == expectedTimeMs) index
                else msgs.indexOfFirst { it.timeMs == expectedTimeMs }
            if (targetIdx !in msgs.indices) return@mutateAndPersist Pair(curId, curSessions)
            msgs[targetIdx] = transform(msgs[targetIdx])
            val updated = sess.copy(messages = msgs, updatedAtMs = System.currentTimeMillis())
            val merged = (listOf(updated) + curSessions.filterNot { it.id == updated.id }).sortedByDescending { it.updatedAtMs }
            Pair(curId, merged)
        }
    }

    /** V2.14.0: removes an applied key from every message after explicit undo, so cards reopen for re-apply. */
    fun clearAppliedKey(key: String, nowMs: Long = System.currentTimeMillis()) {
        if (key.isBlank()) return
        mutateAndPersist { curSessions, curId ->
            var changed = false
            val next = curSessions.map { sess ->
                if (sess.messages.none { key in it.appliedChangeKeys }) sess
                else {
                    changed = true
                    sess.copy(messages = sess.messages.map { m ->
                        if (key in m.appliedChangeKeys) m.copy(appliedChangeKeys = m.appliedChangeKeys - key) else m
                    }, updatedAtMs = nowMs)
                }
            }
            Pair(curId, if (changed) next.sortedByDescending { it.updatedAtMs } else curSessions)
        }
    }

    /** Starts a fresh empty session if current has messages. Returns true if a new session was created. */
    fun startNewSession(nowMs: Long = System.currentTimeMillis()): Boolean {
        var created = false
        synchronized(lock) {
            val hasCurrentMsgs = sessions.any { it.id == currentId && it.messages.isNotEmpty() }
            if (!hasCurrentMsgs) return false
            currentId = newId()
            created = true
        }
        if (created) notifyAndPersist(nowMs)
        return created
    }

    fun openSession(id: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        synchronized(lock) {
            if (sessions.none { it.id == id }) return false
            currentId = id
        }
        notifyAndPersist(nowMs)
        return true
    }

    fun deleteSession(id: String, nowMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            sessions = sessions.filterNot { it.id == id }
            if (currentId == id) currentId = newId()
        }
        notifyAndPersist(nowMs)
    }

    /** Synchronously clears memory and overwrites disk right away. */
    fun clearAll() {
        synchronized(lock) {
            sessions = emptyList()
            currentId = newId()
        }
        revision.value = revision.value + 1
        flushNow()
    }

    /** Recent context summary (up to [limit] latest turns) for continuity when user asks a follow-up question. */
    fun recentContextBlock(limit: Int = MAX_CONTEXT_TURNS): String {
        val recent = currentMessages().takeLast(limit.coerceIn(1, 12))
        if (recent.isEmpty()) return ""
        return recent.map { m ->
            if (m.role == "user") {
                "用户：" + (m.text.ifBlank { m.proposal?.summary.orEmpty() }).take(300).replace("\n", " ")
            } else {
                val body = m.proposal?.let { (it.summary + " " + it.analysis).trim() }.orEmpty().ifBlank { m.text }
                "私教：" + body.take(400).replace("\n", " ")
            }
        }.joinToString("\n")
    }

    /** Immediate synchronous persistence (used by tests and explicit clear). */
    fun flushNow() {
        val snapshot: Pair<Long, CoachHistoryFile> = synchronized(lock) {
            val seq = ++writeSeq
            Pair(seq, CoachHistoryFile(currentId = currentId, sessions = sessions))
        }
        writeSnapshotSync(snapshot.first, snapshot.second)
    }

    private fun makeTitle(msgs: List<SavedCoachMsg>, nowMs: Long): String {
        val firstUser = msgs.firstOrNull { it.role == "user" && it.text.isNotBlank() }?.text
            ?: msgs.firstOrNull { it.text.isNotBlank() }?.text
        val clean = firstUser?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        return if (clean.isNotBlank()) clean.take(20) else SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(nowMs)) + " 的对话"
    }

    private fun sanitizePair(curSessions: List<CoachChatSession>, curId: String): List<CoachChatSession> {
        return curSessions
            .filter { it.id.isNotBlank() && it.messages.isNotEmpty() }
            .distinctBy { it.id }
            .map { it.copy(messages = it.messages.takeLast(MAX_MSGS_PER_SESSION).map { m -> sanitizeMsg(m) }) }
            .sortedByDescending { it.updatedAtMs }
            .take(MAX_SESSIONS)
    }

    private inline fun mutateAndPersist(crossinline block: (List<CoachChatSession>, String) -> Pair<String, List<CoachChatSession>>) {
        val snap: Pair<Long, CoachHistoryFile> = synchronized(lock) {
            val (nextId, nextSessions) = block(sessions, currentId)
            currentId = nextId
            sessions = sanitizePair(nextSessions, nextId)
            val seq = ++writeSeq
            Pair(seq, CoachHistoryFile(currentId = currentId, sessions = sessions))
        }
        revision.value = revision.value + 1
        ioScope.launch {
            diskMutex.withLock { writeSnapshotSync(snap.first, snap.second) }
        }
    }

    private fun notifyAndPersist(nowMs: Long) {
        val snap: Pair<Long, CoachHistoryFile> = synchronized(lock) {
            val seq = ++writeSeq
            Pair(seq, CoachHistoryFile(currentId = currentId, sessions = sessions))
        }
        revision.value = revision.value + 1
        ioScope.launch {
            diskMutex.withLock { writeSnapshotSync(snap.first, snap.second) }
        }
    }

    private fun writeSnapshotSync(seq: Long, root: CoachHistoryFile) {
        synchronized(lock) {
            if (seq < lastPersistedSeq) return
            try {
                val text = json.encodeToString(CoachHistoryFile.serializer(), root)
                val parent = file.parentFile
                if (parent != null && !parent.exists()) parent.mkdirs()
                val tmp = File(parent, file.name + ".tmp")
                tmp.writeText(text, Charsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText(text, Charsets.UTF_8)
                    runCatching { tmp.delete() }
                }
                lastPersistedSeq = seq
            } catch (_: Exception) {
                // Never crash chat on disk write failure; in-memory session remains intact.
            }
        }
    }
}
