package com.personal.fitlog.ui.coach

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.ai.AiClient
import com.personal.fitlog.ai.AiUrls
import com.personal.fitlog.ai.AiUsageMath
import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.PlanStandards
import com.personal.fitlog.core.TrainingInsights
import com.personal.fitlog.core.coach.AiCoachEngine
import com.personal.fitlog.core.coach.FitCommandBus
import com.personal.fitlog.core.knowledge.KnowledgeEntry
import com.personal.fitlog.core.knowledge.KnowledgePackRepo
import com.personal.fitlog.core.knowledge.KnowledgeSearch
import com.personal.fitlog.core.coach.CoachOfflinePlanner
import com.personal.fitlog.core.coach.SavedCoachMsg
import com.personal.fitlog.core.muscle.MuscleCatalogRepo
import com.personal.fitlog.model.*
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

private typealias CoachUiMsg = SavedCoachMsg

/** V2.3.3 detailed auto-add result for the coach UI (exact refs keep "▶ 练这套" mapped even when some plans are skipped). */
private data class AutoAddUiResult(
    val ids: List<String> = emptyList(),
    val refs: List<String> = emptyList(),
    val skipped: Int = 0,
    val total: Int = 0
)

private data class PendingApply(
    val msgIdx: Int,
    val msgTimeMs: Long,
    val chIdx: Int,
    val ch: AiCoachEngine.CoachChange
)

private fun aiApplyKey(msgTimeMs: Long, chIdx: Int, ch: AiCoachEngine.CoachChange): String =
   "${msgTimeMs}:$chIdx:${ch.type}:${ch.title.hashCode()}"

private fun aiQuotaButtonLabel(s: com.personal.fitlog.model.AppSettings): String = when {
    // V2.25: user-facing labels only — no ¥ balance / token counts / model names in the top bar.
    s.aiTrialMode -> if (s.aiTrialRemainingFen > 0.005) "AI 体验" else "体验已用完"
    s.aiKey.isBlank() -> "连接 AI"
    else -> "AI 已连接"
}


@Composable
fun AiCoachScreen(
    state: AppState,
    app: FitApplication,
    onBack: () -> Unit,
    onOpenAiConfig: () -> Unit,
    toast: (String) -> Unit,
    isFloating: Boolean = false,
    isActive: Boolean = true,
    onGoPlans: () -> Unit = {},
    onStartPlanNow: (String) -> Unit = {},
    initialPrompt: String = "",
    onInitialPromptConsumed: () -> Unit = {}
) {
    val palette = LocalFitPalette.current
    val context = LocalContext.current
    val repo = app.repo
    val scope = rememberCoroutineScope()
    val aiClient = remember { AiClient() }
    val lib = remember { repo.allLibrary() }

    var skillText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        skillText = runCatching { context.assets.open("ai_coach_skill.md").bufferedReader().use { it.readText() } }.getOrDefault("")
        runCatching { MuscleCatalogRepo.ensureLoaded(context) }
    }

    val history = app.coachHistory
    val historyRev by history.revision.collectAsState()
    val currentSessionId = remember(historyRev) { history.currentSessionId() }
    val messages: List<CoachUiMsg> = remember(historyRev) { history.currentMessages() }

    // Shared job state across floating / full-screen screens so minimizing never allows duplicate parallel API calls
    val busyShared by history.busy.collectAsState()
    val stageShared by history.stage.collectAsState()
    val repairingShared by history.repairing.collectAsState()
    val statusNoteShared by history.statusNote.collectAsState()
    var input by rememberSaveable { mutableStateOf("") }
    // V2.4: 从数据洞察深链进入时预填提问（只填入输入框，仍由用户确认后发送）
    LaunchedEffect(initialPrompt) {
        if (initialPrompt.isNotBlank()) {
            input = initialPrompt
            onInitialPromptConsumed()
        }
    }
    val busy = busyShared
    val coachBusyStage = stageShared
    val coachBusyRepairing = repairingShared
    var replaceConfirm by remember { mutableStateOf<PendingApply?>(null) }
    var pendingApply by remember { mutableStateOf<PendingApply?>(null) }
    var pendingConsent by remember { mutableStateOf<Pair<String, String>?>(null) } // question to host
    var showHistoryDialog by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    var confirmDeleteSessionId by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(isActive) {
        if (!isActive) {
            showHistoryDialog = false
            confirmClearHistory = false
            confirmDeleteSessionId = null
        }
    }

    fun addMsg(m: CoachUiMsg) {
        history.appendMessage(m)
    }

    LaunchedEffect(currentSessionId, messages.size, busy) {
        if (messages.isNotEmpty() || busy) {
            val lastIdx = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
            runCatching { listState.scrollToItem(lastIdx) }
        }
    }

    val currentHost = remember(state.settings.aiUrl, state.settings.aiTrialMode, state.settings.aiTrialUrl) {
        if (state.settings.aiTrialMode) "ybxs887.cn（FitLog 试用网关）"
        else runCatching { java.net.URI(AiUrls.normalizeChatUrl(state.settings.aiUrl)).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: "api.deepseek.com"
    }

    // V2.14.0: unified FitCommandBus apply (preview -> confirm -> one transaction -> persistent undo). No auto-write on receipt.
    fun applyBusChanges(
        changes: List<AiCoachEngine.CoachChange>,
        applyKey: String,
        label: String,
        changeIndices: List<Int> = changes.indices.toList()
    ): FitCommandBus.ApplyResult {
        val res = FitCommandBus.apply(repo.state.value, changes, applyKey, label, changeIndices)
        if (res.applied) {
            val ok = repo.update { res.newState }
            if (!ok) return res.copy(applied = false, message = "本地数据当前处于保护/写入失败状态，变更未应用，请先处理保存问题后重试")
        }
        return res
    }

    fun resolveLocalSavedPlanId(msg: CoachUiMsg, changeIdx: Int, planIdx: Int, plName: String): String? {
        if (msg.autoAddedPlanRefs.isNotEmpty()) {
            val ref = msg.autoAddedPlanRefs.firstOrNull { r ->
                val parts = r.split("|")
                parts.size >= 3 && parts[0].toIntOrNull() == changeIdx && parts[1].toIntOrNull() == planIdx
            } ?: return null
            val pid = ref.substringAfterLast("|")
            return pid.takeIf { id -> state.plans.any { it.id == id } }
        }
        // Legacy messages (saved before V2.3.3) have no refs: match by exact / standardized name only (never positional fallback!)
        val saved = msg.autoAddedPlanIds.mapNotNull { id -> state.plans.firstOrNull { it.id == id } }
        val clean = plName.trim()
        return saved.firstOrNull { it.name.trim() == clean || it.name.trim().endsWith(" · $clean") }?.id
    }

    fun undoAutoAdded(msgIdx: Int, msgTimeMs: Long, ids: List<String>) {
        ids.forEach { pid -> runCatching { repo.deletePlan(pid) } }
        history.updateCurrentMessage(msgIdx, msgTimeMs) { it.copy(autoAddedPlanIds = emptyList(), autoAddedPlanRefs = emptyList()) }
        toast("已撤销本次新增的课表（原有计划与历史记录未动）")
    }

    fun duplicateSuffix(res: AutoAddUiResult): String = if (res.skipped > 0) "（跳过 ${res.skipped} 套完全重复）" else ""

    fun runOfflineAdvice(question: String) {
        runCatching { KnowledgePackRepo.ensureLoaded(context) }
        val offBase = AiCoachEngine.offlineProposal(repo.state.value, lib, question)
        val rag = if (question.isNotBlank() && offBase.changes.isEmpty()) KnowledgePackRepo.pack?.let { pk -> KnowledgeSearch.ragAnswer(pk, AiCoachEngine.buildRagQuery(repo.state.value, question), limit = 6) } else null
        val off = if (rag != null && rag.hits.isNotEmpty()) {
            val withKb = offBase.copy(analysis = offBase.analysis + "\n\n【离线知识库 RAG 检索（本地模糊匹配）】\n" + rag.summaryLines.joinToString("\n") { "• $it" })
            val tips = listOf("知识库参考：" + rag.hits.take(2).joinToString("、") { it.entry.title }) + offBase.nutritionTips
            withKb.copy(nutritionTips = tips.distinct().take(4))
        } else offBase
        val dietAns = if (com.personal.fitlog.core.DietCoachEngine.isDietQuestion(question) && off.changes.isEmpty()) {
            runCatching { com.personal.fitlog.core.DietCoachEngine.offlineAnswer(repo.state.value, question, KnowledgePackRepo.pack) }.getOrNull()
        } else null
        val offFinal = if (dietAns != null) {
            off.copy(
                analysis = off.analysis + "\n\n【个性化饮食建议（本地画像 + 近期记录计算）】\n" + dietAns.take(1100),
                nutritionTips = (listOf("饮食目标：" + dietAns.lineSequence().firstOrNull().orEmpty().take(50)) + off.nutritionTips).distinct().take(4)
            )
        } else off
        // V2.14.0: offline plans also require explicit confirm (no auto-write); persistent undo after apply.
        val hasAdd = offFinal.changes.any { it.type == "add_plans" }
        val offlineBlocks = if (rag != null && rag.hits.isNotEmpty()) listOf(
            AiBlock.evidence(
                rag.hits.take(4).map { h -> "[${h.entry.id}] ${h.entry.title} · ${h.entry.evidenceLevel.ifBlank { h.entry.topic }} · ${h.entry.source.take(60)}" },
                title = "知识库引用（离线 RAG）", modelLabel = "离线 RAG · 本机规则"
            )
        ) else emptyList()
        addMsg(CoachUiMsg(role = "coach", proposal = offFinal, isOffline = true, blocks = offlineBlocks))
        toast(
            if (hasAdd) "已生成本地课表建议：请预览后点「确认加入」（不会自动写入，可一键撤销）"
            else "已用本机离线规则引擎给出速评（未消耗任何 API 额度）"
        )
    }

    suspend fun chatWithNetRetry(sys: String, msg: String): String {
        val sNow = repo.state.value.settings
        if (sNow.aiTrialMode) {
            val iid = repo.ensureTrialInstallId()
            try {
                val res = withContext(Dispatchers.IO) { aiClient.chatTextTrial(sNow, iid, sys, msg, maxTokens = 1600) }
                repo.update { st -> st.copy(settings = st.settings.copy(aiTrialRemainingFen = res.remainingFen)) }
                return res.text
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                val m = e.message.orEmpty()
                val nonRetry = m.contains("额度已用完") || m.contains("尚未配置") || m.contains("HTTP 4") || m.contains("停用") || m.contains("上限")
                if (nonRetry) throw e
                history.statusNote.value = "网络波动或限流，正在自动重试…"
                kotlinx.coroutines.delay(1200)
                try {
                    val res = withContext(Dispatchers.IO) { aiClient.chatTextTrial(sNow, iid, sys, msg, maxTokens = 1600) }
                    repo.update { st -> st.copy(settings = st.settings.copy(aiTrialRemainingFen = res.remainingFen)) }
                    return res.text
                } finally {
                    history.statusNote.value = ""
                }
            }
        }
        return try {
            withContext(Dispatchers.IO) { aiClient.chatText(repo.state.value.settings, sys, msg, maxTokens = 6000) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            val m = e.message.orEmpty()
            val nonRetry = m.contains("HTTP 401") || m.contains("HTTP 403") || m.contains("HTTP 402") || m.contains("请先填写 模型密钥")
            if (nonRetry) throw e
            history.statusNote.value = "网络波动或限流，正在自动重试…"
            kotlinx.coroutines.delay(1200)
            try {
                withContext(Dispatchers.IO) { aiClient.chatText(repo.state.value.settings, sys, msg, maxTokens = 6000) }
            } finally {
                history.statusNote.value = ""
            }
        }
    }

    fun startRemoteJob(question: String) {
        // Atomic single-flight guard: double taps / multiple callers cannot start two paid requests or race busy=false.
        if (!history.busy.compareAndSet(expect = false, update = true)) {
            toast("AI 正在回复中，请等当前回复完成后再发送")
            return
        }
        val startSid = history.currentSessionId()
        val recentCtx = history.recentContextBlock()
        runCatching { KnowledgePackRepo.ensureLoaded(context) }
        addMsg(CoachUiMsg(role = "user", text = question))
        history.stage.value = 0
        history.repairing.value = false
        // V2.15.0: capture RAG citations for this turn so the coach bubble renders an evidence AiBlock (explainability L6).
        val ragEvidenceRef = java.util.concurrent.atomic.AtomicReference<List<String>>(emptyList())
        scope.launch {
            try {
                // Stage 0 -> 1: build local summary off main thread
                val prep = withContext(Dispatchers.Default) {
                    val ctx = AiCoachEngine.buildContextSummary(repo.state.value, MuscleCatalogRepo.catalog)
                    val libBase = AiCoachEngine.buildExerciseCatalogPrompt(lib)
                    // V2.4.3: 端上离线 RAG 检索 Top-5（模糊/同义词/问题清洗）注入上下文（仅公共知识库，不上传用户私有数据）
                    val kpRag = KnowledgePackRepo.pack?.let { pk -> KnowledgeSearch.ragAnswer(pk, AiCoachEngine.buildRagQuery(repo.state.value, question), limit = 6) }
                    val kpHits = kpRag?.hits ?: emptyList()
                    ragEvidenceRef.set(kpHits.take(5).map { h ->
                       "[${h.entry.id}] ${h.entry.title} · ${h.entry.evidenceLevel.ifBlank { h.entry.topic }} · ${h.entry.source.take(60)}"
                    })
                    val kpBlock = AiCoachEngine.buildRagContext(kpHits)
                    val libPrompt = libBase + kpBlock
                    val sys = AiCoachEngine.buildSystemPrompt(skillText)
                    val historyBlock = if (recentCtx.isNotBlank()) "\n\n【我们最近几轮对话摘要（仅供衔接上下文，课表调整以本次新请求为准）】\n$recentCtx" else ""
                                        val userMsg = "以下是我的最新训练、体测与饮食摘要（JSON）：\n$ctx\n\n$libPrompt\n\n$historyBlock\n\n【我的本次请求】\n$question\n\n【课表输出规则】若我要求制定/新建训练计划或课表，请用 add_plans（放符合周频率的 1~4 套完整课表，App 会先展示预览，等我确认后才加入「训练日」（不要自动写入）；不要用 replace_plans 覆盖我现有的课表）；若要求修改现有某一套课表请用 update_plans（填 targetPlanId，plans 只放那 1 套）；每项 change 可带 level 字段标注粒度（单日课表/多日方案/阶段计划，不填由系统推断）。请按 Skill 约定先写结构化分行分析（要点间换行，不把 ①②③ 挤在一段），why 控制在 60 字内，再输出完整闭合的 ```json 代码块。"
                    listOf(ctx, libPrompt, sys, userMsg)
                }
                history.stage.value = 1
                // Stage 1 -> 2: network round 1
                val raw1 = chatWithNetRetry(prep[2], prep[3])
                history.stage.value = 2
                val p1 = withContext(Dispatchers.Default) { AiCoachEngine.parseAndValidate(raw1, lib, existingPlans = repo.state.value.plans) }
                val result: AiCoachEngine.CoachProposal = if (p1.ok) {
                    p1.proposal!!
                } else {
                    // Exactly ONE repair round — never an infinite paid retry loop
                    history.repairing.value = true
                    history.stage.value = 1
                    val repairMsg = AiCoachEngine.buildRepairPrompt(p1.errors) + "\n" + prep[1] +
                       "\n\n用户数据摘要供参考：\n" + prep[0] +
                       "\n\n【你上次未通过校验的回复】\n" + raw1.take(5000) +
                       "\n\n请重新输出修正后的完整回复（含简短分析与末尾 JSON 代码块）："
                    val raw2 = chatWithNetRetry(prep[2], repairMsg)
                    history.stage.value = 2
                    val p2 = withContext(Dispatchers.Default) { AiCoachEngine.parseAndValidate(raw2, lib, existingPlans = repo.state.value.plans) }
                    p2.proposal ?: AiCoachEngine.CoachProposal(
                        summary = "AI 回复暂未通过本地安全校验",
                        analysis = (p2.plainTextFallback.ifBlank { p1.plainTextFallback.ifBlank { raw1.take(900) } }) +
                           "\n\n（已自动重试修复 1 次，仍未完全符合结构化课表契约，本次未对课表做任何修改。你可以换种更具体的问法再试。）",
                        changes = emptyList(), nutritionTips = emptyList(), rawText = raw2
                    )
                }
                // V2.14.0: never auto-apply model changes; show preview card and wait for explicit confirmation button.
                // Bind result to the session that asked the question; never leak into a newly switched session.
                if (history.currentSessionId() == startSid) {
                    val evLines = ragEvidenceRef.get()
                    val evidenceBlocks = if (evLines.isNotEmpty()) listOf(
                        AiBlock.evidence(
                            evLines, title = "知识库引用（离线 RAG）",
                            modelLabel = if (state.settings.aiTrialMode) "离线 RAG · AI 体验 AI" else "离线 RAG · 自填 API"
                        )
                    ) else emptyList()
                    addMsg(CoachUiMsg(role = "coach", proposal = result, blocks = evidenceBlocks))
                    if (result.changes.isNotEmpty()) {
                        toast("AI 已生成课表方案：请预览后点确认应用（不会自动写入，可一键撤销）")
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val friendly = com.personal.fitlog.ai.MealJsonRepair.friendlyError(e.message)
                if (history.currentSessionId() == startSid) {
                    addMsg(CoachUiMsg(role = "coach", text = "这次 AI 请求没完成（你的问题、课表与历史记录都没有改动）：\n$friendly\n\n可以点下方「重试刚才的问题」联网重发，或点「用离线规则回答」直接用本机引擎给你排计划 / 解答（不消耗额度）。", isError = true, retryQuestion = question))
                }
            } finally {
                // single-flight job: always release busy flags even if the host screen/session changed
                history.busy.value = false
                history.stage.value = 0
                history.repairing.value = false
                history.statusNote.value = ""
            }
        }
    }

    fun sendQuestion(q: String, forceOffline: Boolean = false) {
        val cleanQ = q.trim()
        if (cleanQ.isEmpty() || busy) return
        val s = repo.state.value.settings
        if (forceOffline || (!s.aiTrialMode && s.aiKey.isBlank())) {
            addMsg(CoachUiMsg(role = "user", text = cleanQ))
            runOfflineAdvice(cleanQ)
            return
        }
        if (s.aiCoachConsentHost != currentHost) {
            pendingConsent = cleanQ to currentHost
        } else {
            startRemoteJob(cleanQ)
        }
    }

    fun applyCoachChange(
        ch: AiCoachEngine.CoachChange,
        changeIdx: Int = 0,
        applyKey: String = "",
        msgIdx: Int? = null,
        msgTimeMs: Long = 0L
    ) {
        val key = applyKey.ifBlank { "ui_${ch.type}_${System.currentTimeMillis()}" }
        val res = applyBusChanges(listOf(ch), key, label = ch.title, changeIndices = listOf(changeIdx))
        if (msgIdx != null && res.applied) {
            history.updateCurrentMessage(msgIdx, msgTimeMs) {
                it.copy(
                    autoAddedPlanIds = if (ch.type == "add_plans") res.addedPlanIds else it.autoAddedPlanIds,
                    autoAddedPlanRefs = if (ch.type == "add_plans") res.addedPlanRefs else it.autoAddedPlanRefs,
                    autoAddSkipped = res.skippedDuplicates,
                    appliedChangeKeys = (it.appliedChangeKeys + key).distinct().takeLast(8)
                )
            }
        } else if (msgIdx != null && !res.applied && res.skippedDuplicates > 0) {
            history.updateCurrentMessage(msgIdx, msgTimeMs) { it.copy(autoAddSkipped = res.skippedDuplicates) }
        }
        when {
            res.applied -> {
                toast(res.message + "（可点「撤销本次应用」，重启 App 后仍可撤销）")
                scope.launch { runCatching { listState.animateScrollToItem(0) } }
            }
            res.alreadyApplied -> toast(res.message)
            else -> toast(res.message.ifBlank { "没有可应用的课表变更" })
        }
    }

    fun undoLastAiChange(expectedKey: String? = null) {
        val u = repo.state.value.lastAiUndo ?: run { toast("没有可撤销的 AI 课表变更（可能已撤销，或之后修改课表/开始训练已使旧撤销失效）"); return }
        if (expectedKey != null && u.applyKey != expectedKey) {
            toast("这次应用已被后续 AI 变更或手动修改替代，无法单独撤销；请使用顶部「上次 AI 变更」撤销最新一次")
            return
        }
        val ok = repo.update { s -> FitCommandBus.undo(s) ?: s }
        if (!ok) { toast("撤销写入失败，请先处理本地保存问题"); return }
        history.clearAppliedKey(u.applyKey)
        toast("已撤销「${u.label.take(24)}」，恢复到应用前的训练日/草稿/阶段")
    }

    // Data-sharing consent dialog (per host, revocable — openGym-inspired boundary, original UI)
    if (isActive) pendingConsent?.let { (q, host) ->
        AlertDialog(
            onDismissRequest = { pendingConsent = null },
            title = { Text("发送数据给 AI 前请确认", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (state.settings.aiTrialMode) "将经公共试用网关发送：$host（作者服务器转发到 AI 模型，不保存对话正文）"
                        else "将从本机直接请求：$host",
                        fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText
                    )
                    Text("会发送的数据（逐项列明，仅用于本次回答）：", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                       "• 个人画像与评估：性别、年龄、身高、目标、训练水平、每周可练天数、场地、活动量、睡眠质量、伤病/训练/饮食/作息备注等你填写的内容\n" +
                       "• 体测：最近 8 次记录的体重、BMI、体脂率/量、腰围、骨骼肌、肌肉量、去脂体重、内脏脂肪、水分、无机盐、蛋白、BMR、腰臀比、健康评分、身体年龄\n" +
                       "• 训练摘要：近 28 天最多 24 次（日期、课表名、时长、容量、组数、部分动作重量×次数），以及近 7/14/28 天频率统计\n" +
                       "• 饮食：有记录日的热量与蛋白/碳水/脂肪、目标、完整记录天数（未记录日不按 0 计）\n" +
                       "• 健康/手表数据（仅在你已同步时）：今日步数、睡眠时长、平均/最低/最高心率、HRV、血氧\n" +
                       "• 经期阶段（仅当经期插件已启用且你手动开启共享）：周期第几天、阶段、平均周期长度；不含原始日期、历史或备注\n" +
                       "• 你手动保存的 AI 长期记忆（标签 + 文本）\n" +
                       "• 现有课表摘要、最近 4 条历史对话摘要（衔接上下文）、你本次输入的问题文本；如你主动附图，则包含该图片",
                        fontSize = 11.sp, color = palette.onSurface, lineHeight = 17.5.sp
                    )
                    Text("绝不发送：昵称、模型密钥、训练/打卡照片、提醒配置。Key 只用于 HTTPS 请求头，不写入提示词。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                    Text("撤回方式：AI 体验可在「我的 → AI 中心 → AI 接口与识菜设置」关闭或换成自己的 Key；经期共享可在经期插件内随时关闭；AI 记忆可在「AI 长期记忆」逐条删除；清除本机数据或卸载 App 会同时清除已记住的同意。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                }
            },
            confirmButton = {
                PrimaryButton(onClick = {
                    repo.updateSettings { it.copy(aiCoachConsentHost = host) }
                    pendingConsent = null
                    startRemoteJob(q)
                }, shape = RoundedCornerShape(12.dp)) { Text("同意并发送", fontSize = 12.5.sp) }
            },
            dismissButton = { TextButton(onClick = { pendingConsent = null }) { Text("暂不发送") } }
        )
    }

    if (isActive) replaceConfirm?.let { pa ->
        val ch = pa.ch
        val isUpd = ch.type == "update_plans"
        val oldTarget = ch.plans.firstOrNull()?.let { np -> state.plans.firstOrNull { it.id == (if (ch.targetPlanId.isNotBlank()) ch.targetPlanId else np.id) } }
        AlertDialog(
            onDismissRequest = { replaceConfirm = null },
            title = { Text(if (isUpd) "确认直接修改这套课表？" else "替换全部训练日模板？", fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (isUpd && ch.plans.firstOrNull() != null && oldTarget != null) {
                        Text("目标课表：${oldTarget.name} → ${ch.plans.first().name}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText)
                        Text("具体改动如下：", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                        AiCoachEngine.diffPlanLines(oldTarget, ch.plans.first()).forEach { d ->
                            Text(d, fontSize = 12.sp, color = palette.onSurface, lineHeight = 18.sp)
                        }
                        Text("\n\n• 只替换这一套课表，其它训练日模板与历史记录 100% 不动\n• 当前草稿若已勾组会保留不动；未勾组则自动同步新计划\n• 应用后可一键撤销恢复到修改前模板；之后手动改课表或开始训练则旧撤销自动失效", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp)
                    } else {
                        Text("将把现有全部训练日模板替换为「${ch.title}」的 ${ch.plans.size} 套课表。\n\n• 你的历史训练记录、体测、饮食 100% 不动\n• 若当前已有勾组未归档，会保留你正在练的草稿\n• 应用后可一键撤销恢复到替换前模板；之后手动改课表或开始训练则旧撤销自动失效", fontSize = 12.sp, lineHeight = 19.sp)
                    }
                }
            },
            confirmButton = {
                PrimaryButton(onClick = {
                    val p = pa
                    replaceConfirm = null
                    applyCoachChange(
                        p.ch, changeIdx = p.chIdx,
                        applyKey = aiApplyKey(p.msgTimeMs, p.chIdx, p.ch),
                        msgIdx = p.msgIdx, msgTimeMs = p.msgTimeMs
                    )
                }, shape = RoundedCornerShape(12.dp)) { Text(if (isUpd) "确认修改这套" else "确认替换") }
            },
            dismissButton = { TextButton(onClick = { replaceConfirm = null }) { Text("取消") } }
        )
    }

    // V2.14.0: add_plans explicit confirmation (preview card above is the preview; this is the final confirm)
    if (isActive) pendingApply?.let { pa ->
        AlertDialog(
            onDismissRequest = { pendingApply = null },
            title = { Text("确认加入训练日？", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("将把以下 ${pa.ch.plans.size} 套课表加入「训练日」：", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    pa.ch.plans.forEach { pl -> Text("• ${pl.name}（${pl.exercises.size} 个动作）", fontSize = 12.5.sp, color = palette.onSurface) }
                    Text("理由：${pa.ch.why}", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                    Text("• 只追加新课表，不覆盖原有训练日与历史记录\n• 当前已勾组的草稿不会被打断；未勾组则切换到新计划\n• 应用后顶部会出现「一键撤销」，重启 App 后仍可撤销", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                }
            },
            confirmButton = {
                PrimaryButton(onClick = {
                    val p = pa
                    pendingApply = null
                    applyCoachChange(p.ch, changeIdx = p.chIdx, applyKey = aiApplyKey(p.msgTimeMs, p.chIdx, p.ch), msgIdx = p.msgIdx, msgTimeMs = p.msgTimeMs)
                }, shape = RoundedCornerShape(12.dp)) { Text("确认加入") }
            },
            dismissButton = { TextButton(onClick = { pendingApply = null }) { Text("先不加入") } }
        )
    }

    if (isActive && showHistoryDialog) {
        val allSessions = remember(historyRev) { history.allSessions() }
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            title = { Text("历史对话（${allSessions.size}/20）", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("对话只保存在本机（最多保留最近 20 段、每段 60 条）。点任意一段恢复继续聊。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                    if (allSessions.isEmpty()) {
                        Text("还没有已保存的历史对话。聊几句后会自动记在这里。", fontSize = 12.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
                    }
                    allSessions.forEach { s ->
                        val isCur = s.id == currentSessionId
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = if (isCur) palette.accentSoft.copy(alpha = 0.7f) else palette.surfaceAlt,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable(enabled = !busy) {
                                        if (busy) {
                                            toast("AI 正在回复，请等当前回复完成后再切换对话")
                                        } else {
                                            history.openSession(s.id)
                                            showHistoryDialog = false
                                            toast("已恢复「${s.title}」，接着聊吧")
                                        }
                                    }.padding(vertical = 4.dp)
                                ) {
                                    Text(s.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA).format(java.util.Date(s.updatedAtMs)) + " · ${s.messages.size} 条" + (if (isCur) " · 当前" else ""),
                                        fontSize = 11.5.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        if (busy) toast("AI 正在回复，请等当前回复完成后再删除对话")
                                        else confirmDeleteSessionId = s.id
                                    },
                                    enabled = !busy,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) { Text("删除", fontSize = 11.5.sp, color = FitRed) }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (allSessions.isNotEmpty()) {
                        TextButton(onClick = { if (busy) toast("AI 正在回复，请等当前回复完成后再清空历史") else confirmClearHistory = true }, enabled = !busy) { Text("全部清空", fontSize = 12.sp, color = FitRed) }
                    }
                    TextButton(onClick = { showHistoryDialog = false }) { Text("关闭", fontSize = 12.sp) }
                }
            }
        )
    }

    if (isActive) confirmDeleteSessionId?.let { delSid ->
        AlertDialog(
            onDismissRequest = { confirmDeleteSessionId = null },
            title = { Text("删除这段历史对话？") },
            text = { Text("只删除这一段聊天记录，不影响其它对话与训练数据，删除后不可恢复。") },
            confirmButton = {
                Button(onClick = {
                    val wasCur = delSid == history.currentSessionId()
                    history.deleteSession(delSid)
                    confirmDeleteSessionId = null
                    toast("已删除该段会话记录")
                }, colors = ButtonDefaults.buttonColors(containerColor = FitRed)) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteSessionId = null }) { Text("取消") } }
        )
    }

    if (isActive && confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            title = { Text("清空全部 AI 私教会话记录？", fontWeight = FontWeight.Bold) },
            text = { Text("将删除本机保存的所有历史对话。这只会清除聊天记录，不会改动你的课表、训练历史或饮食数据，不可恢复。") },
            confirmButton = {
                Button(onClick = {
                    history.clearAll()
                    confirmClearHistory = false
                    showHistoryDialog = false
                    toast("已清空本机 AI 私教会话记录")
                }, colors = ButtonDefaults.buttonColors(containerColor = FitRed)) { Text("确认清空") }
            },
            dismissButton = { TextButton(onClick = { confirmClearHistory = false }) { Text("取消") } }
        )
    }

    Column(
        modifier = Modifier.fillMaxSize().background(palette.background)
            // Floating panel already sits inside MainActivity 的 imePadding() 容器里，避免重复加 IME 高度把内容压扁
            .then(if (isFloating) Modifier else Modifier.imePadding())
    ) {
        // Top bar
        Row(modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 12.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(if (isFloating) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = if (isFloating) "最小化收回悬浮球" else "返回", tint = palette.onSurface) }
            Column(modifier = Modifier.weight(1f)) {
                Text("AI 私教助手", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                Text(if (isFloating) "悬浮窗模式 · 收起后对话与后台任务继续保留" else "读懂你的训练数据 · 你批准才改课表 · 可一键撤销", fontSize = 11.5.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = { onOpenAiConfig() }) { Text(aiQuotaButtonLabel(state.settings), fontSize = 12.sp, color = palette.accentSoftText, maxLines = 1) }
        }

            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { showHistoryDialog = true }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                    Text("历史对话 (${remember(historyRev) { history.allSessions().size }})", fontSize = 11.5.sp, color = palette.accentSoftText, fontWeight = FontWeight.SemiBold)
                }
                Text("自动保存在本机", fontSize = 11.sp, color = palette.onSurfaceVariant, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                TextButton(
                    onClick = {
                        val started = history.startNewSession()
                        toast(if (started) "已开始新对话（上一段已存入「历史对话」）" else "当前已经是空白新对话啦")
                    },
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                ) { Text("＋ 新对话", fontSize = 11.5.sp, color = palette.onSurface) }
            }
            LazyColumn(
                state = listState, modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // V2.14.0: persistent undo bar (survives page exit / app restart)
                state.lastAiUndo?.let { undoRec ->
                    item(key = "undo_bar") {
                        Surface(color = palette.accentSoft, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("上次 AI 变更：${undoRec.label.take(26)}", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("可恢复到应用前的训练日/草稿/阶段；修改课表或开始训练后此撤销自动失效（重启后仍保留）", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 14.sp)
                                }
                                TextButton(onClick = { undoLastAiChange(null) }) { Text("一键撤销", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText) }
                            }
                        }
                    }
                }

                // V2.20.x: keep the first screen light — greeting + 3 suggested prompts; the evidence board appears only
                // after a conversation has started so zero-data panels no longer dominate the empty state.
                if (messages.isNotEmpty()) {
                    item(key = "coach_evidence_board") {
                        CoachEvidenceBoard(state = state)
                    }
                }
                if (messages.isEmpty()) {
                    item(key = "coach_welcome") {
                        SectionCard(contentPadding = PaddingValues(14.dp)) {
                            Text("我是你的 FitLog 私教", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                when {
                                    state.settings.aiTrialMode -> "AI 私教与识菜正在使用免费体验额度（提问会经作者服务器转发给 AI 模型，不保存对话正文）。想用自己的模型可到「我的 → AI 中心 → AI 接口设置」切换。"
                                    state.settings.aiKey.isBlank() -> "当前未连接 AI 模型，可以先点下面任意卡片体验离线规则私教（也能在本机生成课表，仍需你预览确认后才会加入训练日）；也可以到「我的 → AI 中心 → AI 接口设置」开启免费AI 体验或填写自己的 Key。"
                                    else -> "已连接你的 AI 模型。第一次发送前会向你确认要发送的数据摘要；课表新增或修改都会先预览、经你确认后才写入，应用后可一键撤销。"
                                },
                                fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp
                            )
                            Spacer(Modifier.height(12.dp))
                            val quicks = listOf(
                                Triple("定制我的训练计划", "根据我的人群特点、体测目标与最近训练，帮我制定一套可执行的定制训练计划（2~4套训练日模板），说明理由，不要删除我的历史。", "新手会按每周天数、场地与目标推荐经典计划；先预览再确认"),
                                Triple("复盘我近 4 周训练", "请复盘我近28天的训练频率、推拉平衡、容量趋势与恢复情况，指出最需要改进的一点。只给分析和建议，不要改课表。", "只分析，不改动课表"),
                                Triple("分析我的饮食与蛋白", "请结合我的体重、体脂目标与近7天饮食记录均值，评估热量和蛋白质吃得够不够，给出接地气的吃法建议。不要改课表。", "只看饮食营养")
                            )
                            quicks.forEach { (title, prompt, tag) ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = !busy) { sendQuestion(prompt) },
                                    color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText)
                                        Spacer(Modifier.height(3.dp))
                                        Text(tag, fontSize = 11.sp, color = palette.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                    item(key = "coach_safety_info") {
                        Surface(color = palette.surfaceAlt.copy(alpha = 0.6f), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Text("安全说明：AI 给出的课表会先通过安全校验（动作必须来自内置动作库、组次重量有上限）；新增、修改、替换课表都不会自动写入，必须先预览并由你确认，应用后还可「一键撤销」。知识库与系统课程在「我的 → 健身知识中心」。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp, modifier = Modifier.padding(12.dp))
                        }
                    }
                }

                items(messages.size, key = { i -> "msg_$i" }) { idx ->
                    val m = messages[idx]
                    if (m.role == "user") {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Surface(color = palette.buttonBg, shape = RoundedCornerShape(16.dp), modifier = Modifier.widthIn(max = 310.dp)) {
                                Text(m.text, color = palette.buttonText, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp))
                            }
                        }
                    } else {
                        SectionCard(contentPadding = PaddingValues(14.dp)) {
                            val prop = m.proposal
                            if (prop != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TagPill(if (m.isOffline) "本机规则引擎" else "AI 私教", bg = palette.accentSoft, fg = palette.accentSoftText)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(prop.summary, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface, lineHeight = 21.sp)
                                if (prop.analysis.isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    val splitAns = remember(prop.analysis) {
                                        com.personal.fitlog.core.coach.AiCoachEngine.splitCoachSections(prop.analysis.replace("**", "").replace("`", ""))
                                    }
                                    val aLines = remember(splitAns.first) { AiCoachEngine.structureAnalysisLines(splitAns.first) }
                                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        aLines.forEach { line ->
                                            val colonIdx = line.indexOf("：").let { if (it < 0) line.indexOf(":") else it }
                                            if (colonIdx in 1..22) {
                                                val head = line.substring(0, colonIdx + 1)
                                                val rest = line.substring(colonIdx + 1).trim()
                                                Text(
                                                    buildAnnotatedString {
                                                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = palette.onSurface)) { append(head) }
                                                        append(" ")
                                                        append(rest)
                                                    },
                                                    fontSize = 12.5.sp, lineHeight = 20.sp, color = palette.onSurface
                                                )
                                            } else {
                                                Text(line, fontSize = 12.5.sp, lineHeight = 20.sp, color = palette.onSurface)
                                            }
                                        }
                                    }
                                    // V2.29: appended blocks (offline RAG retrieval / local diet advice) fold into "依据与补充".
                                    if (splitAns.second.isNotEmpty()) {
                                        var showPropEvidence by rememberSaveable(m.timeMs) { mutableStateOf(false) }
                                        Spacer(Modifier.height(8.dp))
                                        Surface(
                                            color = palette.surfaceAlt, shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { showPropEvidence = !showPropEvidence }
                                        ) {
                                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text("依据与补充（${splitAns.second.size} 项）", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, modifier = Modifier.weight(1f))
                                                    Text(if (showPropEvidence) "收起 ▴" else "展开 ▾", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText)
                                                }
                                                if (showPropEvidence) {
                                                    Spacer(Modifier.height(5.dp))
                                                    splitAns.second.forEach { (title, body) ->
                                                        Text("【$title】", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, modifier = Modifier.padding(top = 2.dp))
                                                        body.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { ln ->
                                                            Text("• $ln", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (prop.nutritionTips.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    prop.nutritionTips.forEach { tip -> Text("• $tip", fontSize = 11.5.sp, color = palette.accentSoftText, lineHeight = 17.sp, modifier = Modifier.padding(vertical = 1.dp)) }
                                }
                                prop.changes.forEachIndexed { chIdx, ch ->
                                    Spacer(Modifier.height(10.dp))
                                    Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            // Per-change added plans: exact refs (V2.3.3) or legacy message-wide ids
                                            val cardKey = aiApplyKey(m.timeMs, chIdx, ch)
                                            val chAddedIds = if (m.autoAddedPlanRefs.isNotEmpty()) {
                                                m.autoAddedPlanRefs.filter { it.substringBefore("|").toIntOrNull() == chIdx }
                                                    .map { it.substringAfterLast("|") }
                                                    .filter { id -> state.plans.any { it.id == id } }
                                            } else m.autoAddedPlanIds.filter { id -> state.plans.any { it.id == id } }
                                            val chApplied = cardKey in m.appliedChangeKeys ||
                                                (ch.type == "add_plans" && chAddedIds.isNotEmpty()) ||
                                                (ch.type != "add_plans" && m.autoAddedPlanRefs.any { it.substringBefore("|").toIntOrNull() == chIdx })
                                            val canUndoThisCard = state.lastAiUndo?.applyKey == cardKey
                                            val chFirstPid = chAddedIds.firstOrNull()
                                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                TagPill(ch.levelLabel, bg = palette.surface, fg = palette.accentSoftText)
                                                Text(
                                                    when (ch.type) {
                                                       "update_plans" -> "修改现有课表：${ch.plans.firstOrNull()?.name ?: ch.title}（只改这一套）"
                                                       "replace_plans" -> "整体替换全部课表：${ch.title}（${ch.plans.size} 套）"
                                                        else -> "方案：${ch.title}（追加 ${ch.plans.size} 套课表）"
                                                    },
                                                    fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f)
                                                )
                                            }
                                            Text("理由：${ch.why}", fontSize = 11.5.sp, color = palette.accentSoftText, lineHeight = 17.sp)
                                            if (ch.type == "update_plans") {
                                                val np = ch.plans.firstOrNull()
                                                val op = np?.let { p -> state.plans.firstOrNull { it.id == (if (ch.targetPlanId.isNotBlank()) ch.targetPlanId else p.id) } }
                                                if (np != null && op != null) {
                                                    Surface(color = palette.surface, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                                        Column(modifier = Modifier.padding(8.dp)) {
                                                            Text("改动预览（对比当前「${op.name}」）：", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText)
                                                            AiCoachEngine.diffPlanLines(op, np).forEach { dl ->
                                                                Text(dl, fontSize = 11.sp, color = palette.onSurface, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            if (ch.type == "add_plans" && chAddedIds.isNotEmpty()) {
                                                Text("✓ 已生成为正式课表放进「训练日」列表（新增 ${chAddedIds.size} 套" + (if (m.autoAddSkipped > 0) "，本次跳过 ${m.autoAddSkipped} 套完全重复" else "") + "，你原有计划未动），点下面按钮直接照着练：", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText, lineHeight = 17.sp)
                                                PrimaryButton(
                                                    onClick = { if (chFirstPid != null) onStartPlanNow(chFirstPid) },
                                                    enabled = chFirstPid != null,
                                                    modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(10.dp)
                                                ) {
                                                    val firstName = state.plans.firstOrNull { it.id == chFirstPid }?.name ?: ch.plans.firstOrNull()?.name ?: "这套计划"
                                                    Text(if (chAddedIds.size > 1) "直接开练第 1 课「$firstName」→" else "直接开练这套计划 →", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                                    TonalButton(onClick = { onGoPlans() }, modifier = Modifier.weight(1f).height(48.dp), contentPadding = PaddingValues(horizontal = 6.dp)) {
                                                        Text("查看计划列表", fontSize = 12.sp, maxLines = 1)
                                                    }
                                                    if (canUndoThisCard) {
                                                        TonalButton(onClick = { undoLastAiChange(cardKey) }, modifier = Modifier.weight(1f).height(48.dp), contentPadding = PaddingValues(horizontal = 6.dp)) {
                                                            Text("撤销本次应用", fontSize = 12.sp, maxLines = 1)
                                                        }
                                                    }
                                                }
                                            }
                                            ch.plans.forEachIndexed { planIdx, pl ->
                                                Spacer(Modifier.height(4.dp))
                                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                    Text("【${pl.name}】", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                                    if (ch.type == "add_plans" && chAddedIds.isNotEmpty()) {
                                                        val localPid = resolveLocalSavedPlanId(m, chIdx, planIdx, pl.name)
                                                        if (localPid != null) {
                                                            Spacer(Modifier.width(8.dp))
                                                            TonalButton(
                                                                onClick = { onStartPlanNow(localPid) },
                                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                                modifier = Modifier.height(36.dp)
                                                            ) { Text("▶ 练这套", fontSize = 11.5.sp, color = palette.accentSoftText, maxLines = 1) }
                                                        }
                                                    }
                                                }
                                                pl.exercises.forEach { pe ->
                                                    val mt = Engine.metricTypeOf(pe)
                                                    val dose = when (mt) {
                                                       "cardio_dist_time" -> "${pe.targetMinutes.takeIf { it > 0 } ?: pe.minReps} 分钟" + (if (pe.targetDistanceKm > 0) " · ${Engine.formatNum(pe.targetDistanceKm, 1)} km" else "")
                                                       "duration_sec" -> "${pe.sets} 组 × ${pe.minReps} 秒"
                                                        else -> "${pe.sets} 组 × ${if (pe.minReps == pe.maxReps) "${pe.minReps}" else "${pe.minReps}~${pe.maxReps}"} 次" + (if (pe.weightKg > 0) " · ${Engine.formatNum(pe.weightKg, 1)}kg" else "")
                                                    }
                                                    Text(" · ${pe.name}：$dose", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                                                }
                                            }
                                            Spacer(Modifier.height(4.dp))
                                            if (ch.type != "add_plans" && chApplied) {
                                                Text(
                                                    if (ch.type == "update_plans") "✓ 已修改并应用（只改了目标课表；历史记录未动）"
                                                    else "✓ 已整体替换全部训练日模板（历史记录未动）",
                                                    fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText, lineHeight = 17.sp
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                                    TonalButton(onClick = { onGoPlans() }, modifier = Modifier.weight(1f).height(48.dp), contentPadding = PaddingValues(horizontal = 6.dp)) {
                                                        Text("查看计划列表", fontSize = 12.sp, maxLines = 1)
                                                    }
                                                    if (canUndoThisCard) {
                                                        TonalButton(onClick = { undoLastAiChange(cardKey) }, modifier = Modifier.weight(1f).height(48.dp), contentPadding = PaddingValues(horizontal = 6.dp)) {
                                                            Text("撤销本次应用", fontSize = 12.sp, maxLines = 1)
                                                        }
                                                    }
                                                }
                                            } else if (ch.type != "add_plans") {
                                                PrimaryButton(
                                                    onClick = { replaceConfirm = PendingApply(msgIdx = idx, msgTimeMs = m.timeMs, chIdx = chIdx, ch = ch) },
                                                    modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(10.dp)
                                                ) {
                                                    Text(if (ch.type == "update_plans") "确认修改这一套课表（先看改动）" else "确认替换全部课表（保留历史）", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                                }
                                            } else if (ch.type == "add_plans" && chAddedIds.isEmpty() && m.autoAddSkipped > 0 && m.autoAddedPlanIds.isEmpty() && m.autoAddedPlanRefs.isEmpty()) {
                                                Text("这些课表与「训练日」里已有课表完全一致，已跳过未重复添加；同名但内容不同的课表会另存为「（2）」新版本。", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                                            } else if (ch.type == "add_plans" && chApplied && chAddedIds.isEmpty()) {
                                                Text("✓ 这次新增已应用过；对应课表后来被手动删除或替换，如需重新生成请再发一次请求。", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                                            } else if (chAddedIds.isEmpty()) {
                                                PrimaryButton(
                                                    onClick = { pendingApply = PendingApply(msgIdx = idx, msgTimeMs = m.timeMs, chIdx = chIdx, ch = ch) },
                                                    modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(10.dp)
                                                ) { Text("确认加入「训练日」（先确认，可撤销）", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                                            }
                                        }
                                    }
                                }
                                // V2.14.0: FitLog 内 AI 主动给可点选项（点击=发送下一条消息，不直接改数据）
                                if (prop.options.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text("你可以选一个继续：", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurfaceVariant)
                                    Spacer(Modifier.height(4.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        prop.options.forEach { opt ->
                                            TonalButton(
                                                onClick = { if (!busy) sendQuestion(opt.prompt.ifBlank { opt.label }) },
                                                enabled = !busy,
                                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                            ) {
                                                Text("${opt.label}  ›", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                            } else {
                                if (m.isError) TagPill("提示", bg = MaterialTheme.colorScheme.errorContainer, fg = MaterialTheme.colorScheme.onErrorContainer)
                                val structuredAns = remember(m.text) { com.personal.fitlog.core.coach.AiCoachEngine.structureCoachAnswer(m.text) }
                                var showAnswerEvidence by rememberSaveable(m.timeMs) { mutableStateOf(false) }
                                // V2.29: answer structure — conclusion (<=3 lines) + bullet points + collapsible evidence; never invents lines.
                                if (structuredAns.structured && structuredAns.conclusion.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = if (m.isError) 6.dp else 0.dp)) {
                                        structuredAns.conclusion.forEach { line ->
                                            Text(line, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, lineHeight = 20.sp)
                                        }
                                        if (structuredAns.points.isNotEmpty()) {
                                            Spacer(Modifier.height(2.dp))
                                            structuredAns.points.forEach { pt ->
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Text("•", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                                                    Text(pt, fontSize = 12.5.sp, color = palette.onSurface, lineHeight = 19.sp, modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                    if (structuredAns.evidence.isNotEmpty()) {
                                        Spacer(Modifier.height(8.dp))
                                        Surface(
                                            color = palette.surfaceAlt, shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { showAnswerEvidence = !showAnswerEvidence }
                                        ) {
                                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text("依据与参考（${structuredAns.evidence.size}）", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, modifier = Modifier.weight(1f))
                                                    Text(if (showAnswerEvidence) "收起 ▴" else "展开 ▾", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText)
                                                }
                                                if (showAnswerEvidence) {
                                                    Spacer(Modifier.height(5.dp))
                                                    structuredAns.evidence.forEach { e ->
                                                        Text("• $e", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Text(m.text, fontSize = 13.sp, color = palette.onSurface, lineHeight = 19.5.sp, modifier = Modifier.padding(top = if (m.isError) 6.dp else 0.dp))
                                }
                                if (m.isError && m.retryQuestion.isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        PrimaryButton(onClick = { sendQuestion(m.retryQuestion) }, enabled = !busy, modifier = Modifier.height(40.dp), shape = RoundedCornerShape(10.dp)) {
                                            Text("重试刚才的问题", fontSize = 12.sp)
                                        }
                                        TonalButton(onClick = { runOfflineAdvice(m.retryQuestion) }, enabled = !busy, modifier = Modifier.height(40.dp)) {
                                            Text("用离线规则回答", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                            // V2.15.0 (AI-2): host-rendered AiBlocks (RAG evidence / insight / preview blocks) for coach messages
                            if (m.blocks.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    m.blocks.forEach { blk ->
                                        com.personal.fitlog.ui.common.AiBlockView(block = blk)
                                    }
                                }
                            }
                            // V2.15.0 (AI-2/AI-3): local feedback entry (feeds future offline eval golden set; never uploaded)
                            if (!m.isError && m.role == "coach") {
                                Spacer(Modifier.height(4.dp))
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("这条回答：", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                                    TextButton(
                                        onClick = {
                                            history.updateCurrentMessage(idx, m.timeMs) { it.copy(feedback = 1, feedbackAtMs = System.currentTimeMillis()) }
                                            toast("已标记「有用」，感谢反馈")
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                        modifier = Modifier.height(36.dp)
                                    ) { Text(if (m.feedback == 1) "有用 ✓" else "有用", fontSize = 11.sp, color = if (m.feedback == 1) palette.accentSoftText else palette.onSurfaceVariant, fontWeight = if (m.feedback == 1) FontWeight.Bold else FontWeight.Normal) }
                                    TextButton(
                                        onClick = {
                                            history.updateCurrentMessage(idx, m.timeMs) { it.copy(feedback = -1, feedbackAtMs = System.currentTimeMillis()) }
                                            toast("已标记「不准确」：可继续追问或在知识中心纠错，反馈只存本机")
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                        modifier = Modifier.height(36.dp)
                                    ) { Text(if (m.feedback == -1) "不准确 ✓" else "不准确", fontSize = 11.sp, color = if (m.feedback == -1) FitRed else palette.onSurfaceVariant, fontWeight = if (m.feedback == -1) FontWeight.Bold else FontWeight.Normal) }
                                }
                            }
                        }
                    }
                }

                if (busy) {
                    item(key = "coach_busy") {
                        SectionCard(contentPadding = PaddingValues(14.dp)) {
                            val steps = listOf(
                                Triple("已核对并汇总本地训练/体测/饮食摘要", coachBusyStage > 0, coachBusyStage == 0),
                                Triple(
                                    if (coachBusyRepairing) "首次回复格式未过校验，正在自动修复（仅 1 次）…" else if (statusNoteShared.isNotBlank()) statusNoteShared else "AI 私教正在分析数据并生成课表建议",
                                    coachBusyStage > 1, coachBusyStage == 1
                                ),
                                Triple("本地封闭契约安全校验（动作白名单 / 组次上限）", coachBusyStage > 2, coachBusyStage == 2)
                            )
                            steps.forEachIndexed { i, (label, done, active) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                                        when {
                                            done -> Icon(Icons.Default.CheckCircle, contentDescription = "已完成", tint = palette.accent, modifier = Modifier.size(20.dp))
                                            active -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.2.dp, color = palette.accent)
                                            else -> Box(modifier = Modifier.size(12.dp).clip(RoundedCornerShape(6.dp)).background(palette.outline.copy(alpha = 0.45f)))
                                        }
                                    }
                                    Text(
                                        label, fontSize = 12.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        color = if (done || active) palette.onSurface else palette.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text("真实阶段进度（非假动画）· 深度回复约需 15~45 秒，请稍候不要重复发送", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                        }
                    }
                }
            }

            // Bottom input bar (always above keyboard and bottom nav)
            Surface(color = palette.surface, shadowElevation = 4.dp) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftTextField(
                        value = input, onValueChange = { input = it.take(1500) },
                        placeholder = { Text("问私教：今天练什么 / 帮我调课表…", fontSize = 12.5.sp) },
                        singleLine = false, maxLines = 3, shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { val q = input.trim(); if (q.isNotEmpty()) { input = ""; sendQuestion(q) } },
                        enabled = !busy && input.isNotBlank(), shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.buttonBg, contentColor = palette.buttonText),
                        modifier = Modifier.height(48.dp).width(64.dp), contentPadding = PaddingValues(0.dp)
                    ) { Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "发送", modifier = Modifier.size(20.dp)) }
                }
            }
    }
}

@Composable
private fun CoachEvidenceBoard(state: AppState) {
    val palette = LocalFitPalette.current
    val ev = remember(state.history, state.nutritionDays, state.bodyScans, state.settings.trainDayProteinG, state.settings.restDayProteinG) {
        TrainingInsights.buildCoachEvidence(state)
    }
    Surface(
        color = palette.buttonBg,
        contentColor = palette.buttonText,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("你的训练证据面板", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = palette.buttonText)
                    Text("AI 定计划前先看真实数据 · 本机实时计算", fontSize = 11.sp, color = palette.buttonText.copy(alpha = 0.72f))
                }
                Surface(color = palette.buttonText.copy(alpha = 0.12f), shape = RoundedCornerShape(20.dp)) {
                    Text("实时", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.buttonText, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CoachKpiTile(
                    label = "近 28 天训练",
                    value = "${ev.sessions28d} 次",
                    sub = "正式组 ${ev.workingSets28d}",
                    modifier = Modifier.weight(1f)
                )
                if (ev.liftName != null && ev.liftE1rmNow != null) {
                    val d = ev.liftE1rmDeltaPct
                    CoachKpiTile(
                        label = "${ev.liftName} 1RM",
                        value = "${Engine.formatNum(ev.liftE1rmNow, 1)}kg",
                        sub = if (d != null && kotlin.math.abs(d) >= 0.1) ("较首次 " + (if (d > 0) "+" else "") + "${d}%") else "估算 1RM（kg）",
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    CoachKpiTile(
                        label = "近7天日均蛋白",
                        value = ev.protein7dAvgG?.let { "${it}g" } ?: "—",
                        sub = "目标 ${ev.proteinTargetRange}",
                        modifier = Modifier.weight(1f)
                    )
                }
                CoachKpiTile(
                    label = "最新体重",
                    value = ev.weightLatestKg?.let { "${Engine.formatNum(it, 1)}" } ?: "—",
                    sub = if (ev.weightDeltaKg != null) "${ev.weightCompareLabel} ${if (ev.weightDeltaKg > 0) "+" else ""}${ev.weightDeltaKg}kg" else "记录体测后更新",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(14.dp))
            Text("近 14 天部位正式组分布", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.buttonText.copy(alpha = 0.8f))
            Spacer(Modifier.height(6.dp))
            val maxSets = maxOf(ev.pushSets14d, ev.pullSets14d, ev.legsSets14d, ev.coreSets14d, 1)
            listOf("推" to ev.pushSets14d, "拉" to ev.pullSets14d, "腿臀" to ev.legsSets14d, "核心" to ev.coreSets14d).forEach { (name, v) ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, fontSize = 11.sp, color = palette.buttonText.copy(alpha = 0.85f), modifier = Modifier.width(34.dp))
                    Box(modifier = Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(palette.buttonText.copy(alpha = 0.14f))) {
                        Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(v.toFloat() / maxSets).clip(RoundedCornerShape(4.dp)).background(palette.buttonText))
                    }
                    Text("${v}组", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.buttonText, modifier = Modifier.width(36.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(ev.insightLine, fontSize = 11.5.sp, lineHeight = 17.sp, color = palette.buttonText.copy(alpha = 0.9f))
        }
    }
}

@Composable
private fun CoachKpiTile(label: String, value: String, sub: String, modifier: Modifier = Modifier) {
    val palette = LocalFitPalette.current
    Surface(color = palette.buttonText.copy(alpha = 0.10f), shape = RoundedCornerShape(12.dp), modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp)) {
            Text(label, fontSize = 11.sp, color = palette.buttonText.copy(alpha = 0.80f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(value, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = palette.buttonText, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Text(sub, fontSize = 11.sp, color = palette.buttonText.copy(alpha = 0.82f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
