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
import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.PlanStandards
import com.personal.fitlog.core.TrainingInsights
import com.personal.fitlog.core.coach.AiCoachEngine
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

    var mode by rememberSaveable { mutableStateOf("coach") }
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
    var undoSnapshot by remember { mutableStateOf<List<WorkoutPlan>?>(null) }
    var replaceConfirm by remember { mutableStateOf<AiCoachEngine.CoachChange?>(null) }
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

    fun autoInsertAddPlans(changes: List<AiCoachEngine.CoachChange>, changeIndexOffset: Int = 0): AutoAddUiResult {
        val outcome = CoachOfflinePlanner.prepareAutoAddPlansDetailed(changes, repo.state.value.plans)
        if (outcome.added.isNotEmpty()) repo.importPlans(outcome.added)
        val ids = outcome.added.map { it.id }
        val refs = outcome.entries.filter { !it.skippedDuplicate && it.planId.isNotBlank() }
            .map { "${it.changeIndex + changeIndexOffset}|${it.planIndex}|${it.planId}" }
        return AutoAddUiResult(ids = ids, refs = refs, skipped = outcome.skippedDuplicates, total = outcome.entries.size)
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
        val rag = if (question.isNotBlank() && offBase.changes.isEmpty()) KnowledgePackRepo.pack?.let { pk -> KnowledgeSearch.ragAnswer(pk, question, limit = 5) } else null
        val off = if (rag != null && rag.hits.isNotEmpty()) {
            val withKb = offBase.copy(analysis = offBase.analysis + "\n\n【离线知识库 RAG 检索（本地模糊匹配）】\n" + rag.summaryLines.joinToString("\n") { "• $it" })
            val tips = listOf("知识库参考：" + rag.hits.take(2).joinToString("、") { it.entry.title }) + offBase.nutritionTips
            withKb.copy(nutritionTips = tips.distinct().take(4))
        } else offBase
        val res = autoInsertAddPlans(off.changes)
        val displayProposal = if (res.skipped > 0) off.copy(
            summary = if (res.ids.isEmpty()) "这些课表已在「训练日」里（与已有课表完全一致，未重复添加）"
                      else "${off.summary}：新增 ${res.ids.size} 套" + duplicateSuffix(res),
            analysis = off.analysis + "\n④ 查重结果：新增 ${res.ids.size} 套，跳过 ${res.skipped} 套与现有课表完全相同的重复项（同名但内容不同会另存为「（2）」新版本，不覆盖旧课表）。"
        ) else off
        addMsg(CoachUiMsg(role = "coach", proposal = displayProposal, isOffline = true, autoAddedPlanIds = res.ids, autoAddedPlanRefs = res.refs, autoAddSkipped = res.skipped))
        when {
            res.ids.isNotEmpty() -> toast("已按你的描述生成 ${res.ids.size} 套课表并直接加入「训练日」" + duplicateSuffix(res))
            res.skipped > 0 -> toast("这 ${res.skipped} 套课表与「训练日」已有课表完全一致，未重复添加")
            else -> toast("已用本机离线规则引擎给出速评（未消耗任何 API 额度）")
        }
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
            val m = e.message.orEmpty()
            val nonRetry = m.contains("HTTP 401") || m.contains("HTTP 403") || m.contains("HTTP 402") || m.contains("请先填写 API Key")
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
        val recentCtx = history.recentContextBlock()
        runCatching { KnowledgePackRepo.ensureLoaded(context) }
        addMsg(CoachUiMsg(role = "user", text = question))
        history.busy.value = true
        history.stage.value = 0
        history.repairing.value = false
        scope.launch {
            try {
                // Stage 0 -> 1: build local summary off main thread
                val prep = withContext(Dispatchers.Default) {
                    val ctx = AiCoachEngine.buildContextSummary(repo.state.value, MuscleCatalogRepo.catalog)
                    val libBase = AiCoachEngine.buildExerciseCatalogPrompt(lib)
                    // V2.4.3: 端上离线 RAG 检索 Top-5（模糊/同义词/问题清洗）注入上下文（仅公共知识库，不上传用户私有数据）
                    val kpRag = KnowledgePackRepo.pack?.let { pk -> KnowledgeSearch.ragAnswer(pk, question, limit = 5) }
                    val kpHits = kpRag?.hits ?: emptyList()
                    val kpBlock = if (kpHits.isEmpty()) "" else "\n\n【FitLog 离线知识库 RAG 检索结果（公共科普，仅供参考，不替代医生诊断；如与用户数据冲突以用户数据为准）】\n" +
                        kpHits.mapIndexed { i, h ->
                            val e = h.entry
                            val cite = if (e.sources.isNotEmpty()) e.sources.joinToString("；") { s -> listOf(s.org, s.title, s.year?.toString().orEmpty()).filter { it.isNotBlank() }.joinToString("，") } else e.source
                            val ev = if (e.evidenceLevel.isNotBlank()) "【${e.evidenceLevel}】" else ""
                            "${i + 1}. [${e.id}] [${e.topic}]${ev} ${e.title}：${e.summary} ${e.content.replace(Regex("\\s+"), " ").take(260)}（来源：$cite）"
                        }.joinToString("\n")
                    val libPrompt = libBase + kpBlock
                    val sys = AiCoachEngine.buildSystemPrompt(skillText)
                    val historyBlock = if (recentCtx.isNotBlank()) "\n\n【我们最近几轮对话摘要（仅供衔接上下文，课表调整以本次新请求为准）】\n$recentCtx" else ""
                                        val userMsg = "以下是我的最新训练、体测与饮食摘要（JSON）：\n$ctx\n\n$libPrompt\n\n$historyBlock\n\n【我的本次请求】\n$question\n\n【课表输出规则】若我要求制定/新建训练计划或课表，请用 add_plans（放符合周频率的 1~4 套完整课表，App 会自动直接加进我的本地「训练日」，不要用 replace_plans 覆盖我现有的课表）；若要求修改现有某一套课表请用 update_plans（填 targetPlanId，plans 只放那 1 套）；每项 change 可带 level 字段标注粒度（单日课表/多日方案/阶段计划，不填由系统推断）。请按 Skill 约定先写结构化分行分析（要点间换行，不把 ①②③ 挤在一段），why 控制在 60 字内，再输出完整闭合的 ```json 代码块。"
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
                val autoRes = autoInsertAddPlans(result.changes)
                val hasAddChange = result.changes.any { it.type == "add_plans" }
                val displayResult = if (hasAddChange && autoRes.skipped > 0) result.copy(
                    summary = if (autoRes.ids.isEmpty()) "这些课表已在「训练日」里（与已有课表完全一致，未重复添加）"
                              else "${result.summary}（新增 ${autoRes.ids.size} 套，跳过 ${autoRes.skipped} 套完全重复）",
                    analysis = result.analysis + "\n④ 查重结果：新增 ${autoRes.ids.size} 套，跳过 ${autoRes.skipped} 套与现有课表完全相同的重复项（同名但内容不同会另存为「（2）」新版本，不覆盖旧课表）。"
                ) else result
                when {
                    autoRes.ids.isNotEmpty() -> toast("已为你制定并新增 ${autoRes.ids.size} 套课表到「训练 → 训练日」" + duplicateSuffix(autoRes))
                    autoRes.skipped > 0 -> toast("这 ${autoRes.skipped} 套课表与「训练日」已有课表完全一致，未重复添加")
                }
                addMsg(CoachUiMsg(role = "coach", proposal = displayResult, autoAddedPlanIds = autoRes.ids, autoAddedPlanRefs = autoRes.refs, autoAddSkipped = autoRes.skipped))
            } catch (e: Exception) {
                val friendly = com.personal.fitlog.ai.MealJsonRepair.friendlyError(e.message)
                addMsg(CoachUiMsg(role = "coach", text = "这次 AI 请求没完成（你的问题、课表与历史记录都没有改动）：\n$friendly\n\n你可以点下方「重试刚才的问题」一键重发，也可以点右上角「离线速评」让我用本机引擎直接给你排计划。", isError = true, retryQuestion = question))
            } finally {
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

    fun applyCoachChange(ch: AiCoachEngine.CoachChange) {
        undoSnapshot = repo.state.value.plans
        if (ch.type == "add_plans") {
            val res = autoInsertAddPlans(listOf(ch))
            when {
                res.ids.isNotEmpty() -> toast("已新增 ${res.ids.size} 套课表到「训练日」" + duplicateSuffix(res) + "（不影响当前已勾组进度；可点上方撤销）")
                res.skipped > 0 -> toast("这些课表与「训练日」已有课表完全一致，未重复添加")
                else -> toast("没有可加入的课表")
            }
        } else if (ch.type == "update_plans") {
            val newP = ch.plans.firstOrNull()
            if (newP != null) {
                repo.update { s ->
                    if (s.plans.none { it.id == newP.id }) return@update s
                    val newPlans = s.plans.map { if (it.id == newP.id) newP else it }
                    val hasChecked = s.draft?.exercises?.any { ex -> ex.sets.any { it.done } } == true
                    val refreshDraft = s.draft != null && s.draft!!.planId == newP.id && !hasChecked
                    s.copy(
                        plans = newPlans,
                        draft = if (refreshDraft) repo.draftForPlan(newP) else s.draft
                    )
                }
                toast("已直接修改课表「${newP.name}」（其它模板与历史不动；可点上方一键撤销）")
            }
        } else {
            val ts = System.currentTimeMillis()
            val batch = ch.title.trim().take(30).ifBlank { "AI 定制" }
            val mapped = ch.plans.mapIndexed { idx, p ->
                p.copy(
                    id = "ai_plan_${ts}_$idx", phase = "CUSTOM", isCustom = true, originPluginId = "",
                    name = PlanStandards.composeName(p.name, batch),
                    note = p.note.take(180),
                    source = PlanStandards.SRC_AI, batchTitle = p.batchTitle.trim().ifBlank { batch }.take(30), createdAtMs = ts
                )
            }
            if (mapped.isNotEmpty()) {
                val first = mapped.first()
                repo.update { s ->
                    val hasChecked = s.draft?.exercises?.any { e -> e.sets.any { it.done } } == true
                    val keepDraft = hasChecked && s.draft != null
                    s.copy(
                        plans = mapped,
                        selectedPlanId = if (keepDraft) s.draft!!.planId else first.id,
                        draft = if (keepDraft) s.draft else repo.draftForPlan(first)
                    )
                }
                toast("已整体应用「${ch.title}」训练日模板（历史记录完整保留；可点上方一键撤销）")
            }
        }
        // Bring the green 一键撤销 bar (top of list) straight into view after applying so undo is truly one tap away
        scope.launch { runCatching { listState.animateScrollToItem(0) } }
    }

    // Data-sharing consent dialog (per host, revocable — openGym-inspired boundary, original UI)
    if (isActive) pendingConsent?.let { (q, host) ->
        AlertDialog(
            onDismissRequest = { pendingConsent = null },
            title = { Text("发送数据给 AI 前请确认", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (state.settings.aiTrialMode) "将经公共试用网关发送：$host（作者服务器转发到 deepseek-flash，不保存对话正文）"
                        else "将从本机直接请求：$host",
                        fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText
                    )
                    Text("会发送的摘要数据（白名单字段）：", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("• 身体基本参数：性别、年龄、身高、目标\n• 最近体测：日期、体重、体脂率、腰围、骨骼肌\n• 近 28 天最多 24 次训练摘要：课表名、时长、容量、部分主项重量次数\n• 近 7 天饮食热量/蛋白均值与目标\n• 现有课表的名称、动作与组次重量摘要（供你要求修改计划时定位）\n• 最近 4 条历史对话摘要（用于衔接上下文，非全部历史）\n• 你这次输入的问题文本", fontSize = 11.5.sp, color = palette.onSurface, lineHeight = 18.sp)
                    Text("绝不发送：你的昵称、API Key、训练照片、打卡照片、提醒配置。Key 只用于 HTTPS 请求头发给接口方，本身不会写入提示词。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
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

    if (isActive) replaceConfirm?.let { ch ->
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
                        Text("\n\n• 只替换这一套课表，其它训练日模板与历史记录 100% 不动\n• 当前草稿若已勾组会保留不动；未勾组则自动同步新计划\n• 应用后可一键撤销恢复到修改前模板", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp)
                    } else {
                        Text("将把现有全部训练日模板替换为「${ch.title}」的 ${ch.plans.size} 套课表。\n\n• 你的历史训练记录、体测、饮食 100% 不动\n• 若当前已有勾组未归档，会保留你正在练的草稿\n• 应用后可一键撤销恢复到替换前模板", fontSize = 12.sp, lineHeight = 19.sp)
                    }
                }
            },
            confirmButton = { PrimaryButton(onClick = { val c = ch; replaceConfirm = null; applyCoachChange(c) }, shape = RoundedCornerShape(12.dp)) { Text(if (isUpd) "确认修改这套" else "确认替换") } },
            dismissButton = { TextButton(onClick = { replaceConfirm = null }) { Text("取消") } }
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
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable {
                                        history.openSession(s.id)
                                        undoSnapshot = null
                                        showHistoryDialog = false
                                        toast("已恢复「${s.title}」，接着聊吧")
                                    }.padding(vertical = 4.dp)
                                ) {
                                    Text(s.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA).format(java.util.Date(s.updatedAtMs)) + " · ${s.messages.size} 条" + (if (isCur) " · 当前" else ""),
                                        fontSize = 10.5.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        confirmDeleteSessionId = s.id
                                    },
                                    modifier = Modifier.heightIn(min = 40.dp),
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
                        TextButton(onClick = { confirmClearHistory = true }) { Text("全部清空", fontSize = 12.sp, color = FitRed) }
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
                    if (wasCur) undoSnapshot = null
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
                    undoSnapshot = null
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
                Text(if (isFloating) "悬浮窗模式 · 收起后对话与后台任务继续保留" else "读懂你的训练数据 · 你批准才改课表 · 可一键撤销", fontSize = 10.5.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = { onOpenAiConfig() }) { Text(when { state.settings.aiTrialMode -> "公共额度 · ¥${Engine.formatNum(state.settings.aiTrialRemainingFen.coerceAtLeast(0.0), 2)}"; state.settings.aiKey.isBlank() -> "配 Key"; else -> "API 设置" }, fontSize = 12.sp, color = palette.accentSoftText) }
        }

        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
            SegmentedControl(
                options = listOf("coach" to "私教对话", "knowledge" to "知识包", "notes" to "教程笔记"),
                selectedKey = mode, onSelect = { mode = it }
            )
        }

        if (mode == "coach") {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { showHistoryDialog = true }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                    Text("历史对话 (${remember(historyRev) { history.allSessions().size }})", fontSize = 11.5.sp, color = palette.accentSoftText, fontWeight = FontWeight.SemiBold)
                }
                Text("自动保存在本机", fontSize = 10.sp, color = palette.onSurfaceVariant, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                TextButton(
                    onClick = {
                        val started = history.startNewSession()
                        undoSnapshot = null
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
                if (undoSnapshot != null) {
                    item(key = "undo_bar") {
                        Surface(color = palette.accentSoft, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("上次应用了 AI 课表变更（历史训练不受影响）", fontSize = 11.5.sp, color = palette.accentSoftText, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    val snap = undoSnapshot ?: return@TextButton
                                    repo.update { s ->
                                        val keep = s.draft?.takeIf { d -> snap.any { it.id == d.planId } }
                                        s.copy(plans = snap, selectedPlanId = keep?.planId ?: snap.firstOrNull()?.id.orEmpty(), draft = keep ?: snap.firstOrNull()?.let { p -> repo.draftForPlan(p) })
                                    }
                                    undoSnapshot = null
                                    toast("已一键恢复为 AI 修改前的训练日模板")
                                }) { Text("一键撤销", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText) }
                            }
                        }
                    }
                }

                if (messages.isEmpty()) {
                    item(key = "coach_evidence_board") {
                        CoachEvidenceBoard(state = state)
                    }
                    item(key = "coach_welcome") {
                        SectionCard(contentPadding = PaddingValues(14.dp)) {
                            Text("👋 我是你的 FitLog 私教", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                when {
                                    state.settings.aiTrialMode -> "正在使用公共额度试用（默认开启）：提问会经作者服务器（ybxs887.cn）转发到 deepseek-flash，剩余约 ¥${Engine.formatNum(state.settings.aiTrialRemainingFen.coerceAtLeast(0.0), 2)}；AI 私教与拍照识菜共用每设备 ¥0.50，不保存对话正文。额度用完或不想用可到「我的 → AI 接口」填写自己的 Key 并关闭试用。"
                                    state.settings.aiKey.isBlank() -> "你已关闭公共试用且未填主模型 API Key，可以先点下面任意卡片体验「本机离线规则私教速评」（训练计划可以直接生成并加进你的「训练日」）；也可以到「我的 → AI 接口」重新开启公共额度或填自己的 Key。"
                                    else -> "已连接你的主模型接口。第一次发送前会向你确认要发送的数据摘要；AI 新增的训练计划会自动加进「训练日」（不覆盖你原有课表，永远可一键撤销），修改现有课表仍会先展示预览等你确认。"
                                },
                                fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp
                            )
                            Spacer(Modifier.height(12.dp))
                            val quicks = listOf(
                                Triple("✨ 给我定制专属课表", "根据我的人群特点、体测目标与最近训练，帮我制定一套可执行的定制训练计划（2~4套训练日模板），说明理由，不要删除我的历史。", "AI 私教会自动读取你的训练与体测摘要"),
                                Triple("📊 复盘我近4周训练", "请复盘我近28天的训练频率、推拉平衡、容量趋势与恢复情况，指出最需要改进的一点。只给分析和建议，不要改课表。", "只分析不改动"),
                                Triple("🍱 分析我的饮食与蛋白", "请结合我的体重、体脂目标与近7天饮食记录均值，评估热量和蛋白质吃得够不够，给出接地气的吃法建议。不要改课表。", "只看饮食营养"),
                                Triple("🛌 今天该练还是休息？", "请根据我最近练了哪些部位与训练量，判断今天适合练什么或该休息恢复，如果适合练就建议这节课怎么安排。", "恢复评估"),
                                Triple("🛠 帮我修改现有课表", "请根据我的数据帮我精准修改现有某一套课表（例如调整推拉比、替换某个动作或改组数重量）。如果很明确改哪一套请用 update_plans（填 targetPlanId，plans 只放修改后那一套完整课表），不要动其它课表；如果不确定该改哪套，先用文字给建议问我、changes 给 []。", "只改指定那一套 · 先预览再确认")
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
                            Text("安全边界：AI 的所有课表建议都要先通过本地封闭类型校验（动作必须来自内置动作库、组次重量有硬上限、必须给出理由）。新增课表会自动写入「训练日」并支持一键撤销，不会覆盖你原有课表；修改现有课表仍会先预览、由你确认后才应用。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp, modifier = Modifier.padding(12.dp))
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
                                    TagPill(if (m.isOffline) "本机规则引擎" else "AI 私教 · ${state.settings.aiModel.take(14)}", bg = palette.accentSoft, fg = palette.accentSoftText)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(prop.summary, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface, lineHeight = 21.sp)
                                if (prop.analysis.isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    val aLines = remember(prop.analysis) { AiCoachEngine.structureAnalysisLines(prop.analysis) }
                                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        aLines.forEach { line ->
                                            val colonIdx = line.indexOf("：").let { if (it < 0) line.indexOf(":") else it }
                                            if (colonIdx in 1..22) {
                                                val head = line.substring(0, colonIdx + 1)
                                                val rest = line.substring(colonIdx + 1).trim()
                                                Text(
                                                    buildAnnotatedString {
                                                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = palette.onSurface)) { append(head) }
                                                        append("  ")
                                                        append(rest)
                                                    },
                                                    fontSize = 12.5.sp, lineHeight = 20.sp, color = palette.onSurface
                                                )
                                            } else {
                                                Text(line, fontSize = 12.5.sp, lineHeight = 20.sp, color = palette.onSurface)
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
                                            val chAddedIds = if (m.autoAddedPlanRefs.isNotEmpty()) {
                                                m.autoAddedPlanRefs.filter { it.substringBefore("|").toIntOrNull() == chIdx }
                                                    .map { it.substringAfterLast("|") }
                                                    .filter { id -> state.plans.any { it.id == id } }
                                            } else m.autoAddedPlanIds.filter { id -> state.plans.any { it.id == id } }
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
                                                            Text("改动预览（对比当前「${op.name}」）：", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText)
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
                                                    TonalButton(onClick = { onGoPlans() }, modifier = Modifier.weight(1.2f).height(40.dp), contentPadding = PaddingValues(horizontal = 6.dp)) {
                                                        Text("查看计划列表", fontSize = 12.sp, maxLines = 1)
                                                    }
                                                    TonalButton(onClick = { undoAutoAdded(idx, m.timeMs, m.autoAddedPlanIds) }, modifier = Modifier.weight(1f).height(40.dp), contentPadding = PaddingValues(horizontal = 6.dp)) {
                                                        Text("撤销新增", fontSize = 12.sp, maxLines = 1)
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
                                                    Text("  · ${pe.name}：$dose", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                                                }
                                            }
                                            Spacer(Modifier.height(4.dp))
                                            if (ch.type != "add_plans") {
                                                PrimaryButton(
                                                    onClick = { replaceConfirm = ch },
                                                    modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(10.dp)
                                                ) {
                                                    Text(if (ch.type == "update_plans") "确认修改这一套课表（先看改动）" else "确认替换全部课表（保留历史）", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                                }
                                            } else if (chAddedIds.isEmpty() && m.autoAddSkipped > 0) {
                                                Text("这些课表与「训练日」里已有课表完全一致，已跳过未重复添加；同名但内容不同的课表会另存为「（2）」新版本。", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                                            } else if (chAddedIds.isEmpty()) {
                                                PrimaryButton(
                                                    onClick = {
                                                        val res = autoInsertAddPlans(listOf(ch), changeIndexOffset = chIdx)
                                                        if (res.ids.isEmpty()) {
                                                            if (res.skipped > 0) {
                                                                history.updateCurrentMessage(idx, m.timeMs) { it.copy(autoAddSkipped = res.skipped) }
                                                                toast("这些课表与「训练日」里已有课表完全一致，未重复添加")
                                                            } else toast("没有可加入的课表")
                                                        } else {
                                                            history.updateCurrentMessage(idx, m.timeMs) { it.copy(autoAddedPlanIds = res.ids, autoAddedPlanRefs = res.refs, autoAddSkipped = res.skipped) }
                                                            toast(if (res.skipped > 0) "新增 ${res.ids.size} 套、跳过重复 ${res.skipped} 套" else "已加入 ${res.ids.size} 套课表到「训练日」")
                                                        }
                                                    },
                                                    modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(10.dp)
                                                ) { Text("一键加入「训练日」（新增，不动旧课表）", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
                                            }
                                        }
                                    }
                                }
                            } else {
                                if (m.isError) TagPill("提示", bg = MaterialTheme.colorScheme.errorContainer, fg = MaterialTheme.colorScheme.onErrorContainer)
                                Text(m.text, fontSize = 12.5.sp, color = palette.onSurface, lineHeight = 19.sp, modifier = Modifier.padding(top = if (m.isError) 6.dp else 0.dp))
                                if (m.isError && m.retryQuestion.isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    PrimaryButton(onClick = { sendQuestion(m.retryQuestion) }, enabled = !busy, modifier = Modifier.height(40.dp), shape = RoundedCornerShape(10.dp)) {
                                        Text("↻ 重试刚才的问题", fontSize = 12.sp)
                                    }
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
                            Text("真实阶段进度（非假动画）· 深度回复约需 15~45 秒，请稍候不要重复发送", fontSize = 10.5.sp, color = palette.onSurfaceVariant)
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
        } else if (mode == "knowledge") {
            KnowledgePackTab(
                context = context,
                toast = toast,
                onAskCoach = { q -> mode = "coach"; input = q }
            )
        } else {
            TutorialKnowledgeTab(state = state, context = context, aiClient = aiClient, toast = toast)
        }
    }
}

/** V2.4.1 随包离线知识包检索：只读 assets 资源（已做 SHA-256 完整性校验），不联网、不读用户私有数据。 */
@Composable
private fun KnowledgePackTab(context: Context, toast: (String) -> Unit, onAskCoach: (String) -> Unit) {
    val palette = LocalFitPalette.current
    val scope = rememberCoroutineScope()
    var reloadKey by remember { mutableStateOf(0) }
    val pack = remember(reloadKey) {
        KnowledgePackRepo.ensureLoaded(context)
        KnowledgePackRepo.pack
    }
    val packStatus = remember(reloadKey) { KnowledgePackRepo.status }
    var checking by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var topic by rememberSaveable { mutableStateOf("ALL") }
    val prefs = remember { context.getSharedPreferences("fitlog_kp_feedback", Context.MODE_PRIVATE) }
    var fbRev by remember { mutableStateOf(0) }
    var expandedIds by remember { mutableStateOf(setOf<String>()) }
    var displayLimit by remember { mutableStateOf(12) }
    LaunchedEffect(topic, query) { displayLimit = 12 }
    val usefulIds = remember(fbRev) { prefs.getStringSet("useful", emptySet())?.toSet() ?: emptySet() }
    var noteFor by remember { mutableStateOf<KnowledgeEntry?>(null) }
    val topics = remember(pack) { pack?.let { KnowledgeSearch.topics(it) } ?: emptyList() }
    val rag = remember(pack, query, topic) {
        val p = pack ?: return@remember null
        if (query.isBlank()) null else KnowledgeSearch.ragAnswer(p, query, topic, limit = 12)
    }
    val results = remember(pack, query, topic, rag) {
        val p = pack ?: return@remember emptyList()
        if (query.isBlank()) KnowledgeSearch.browse(p, topic, displayLimit) else rag?.hits ?: emptyList()
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "kp_header") {
            SectionCard(contentPadding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("离线知识包", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface, modifier = Modifier.weight(1f))
                    TagPill(if (pack != null) packStatus else "加载失败", bg = if (pack != null) palette.accentSoft else palette.surfaceAlt, fg = if (pack != null) palette.accentSoftText else palette.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("内置 383 条专业内容（动作库 / 拉伸 / 肌肉百科 / 营养食物 / 学院课程 / 补剂 / 伤病 / 原则），支持服务器签名更新与离线 RAG 模糊检索，不读取你的私有数据。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp, modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            checking = true
                            scope.launch {
                                val res = KnowledgePackRepo.checkForUpdate(context)
                                checking = false
                                reloadKey++
                                toast(res.message)
                            }
                        },
                        enabled = !checking
                    ) { Text(if (checking) "检查中…" else "检查更新", fontSize = 11.5.sp, color = palette.accentSoftText, maxLines = 1, softWrap = false) }
                }
                Spacer(Modifier.height(8.dp))
                SoftTextField(
                    value = query, onValueChange = {
                        query = it.take(40)
                        // 输入搜索词时自动回到「全部」主题，避免带着旧主题筛出 0 条造成困惑
                        if (it.isNotBlank()) topic = "ALL"
                    },
                    placeholder = { Text("搜：小臂拉伸 / 肌酸 / 卧推 / 鸡胸肉热量…", fontSize = 12.5.sp) },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = palette.onSurfaceVariant, modifier = Modifier.size(18.dp)) },
                    shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()
                )
                if (topics.isNotEmpty() && query.isBlank()) {
                    Spacer(Modifier.height(8.dp))
                    HorizontalChipRow {
                        ChoiceChipSimple("全部", topic == "ALL", { topic = "ALL" })
                        topics.forEach { t -> ChoiceChipSimple(t, topic == t, { topic = t }) }
                    }
                }
            }
        }
        if (pack == null) {
            item(key = "kp_error") {
                SectionCard { EmptyBoxHint(packStatus.ifBlank { "知识包加载失败，请检查安装包完整性" }) }
            }
        } else if (results.isEmpty()) {
            item(key = "kp_empty") {
                SectionCard { EmptyBoxHint("知识包里没找到「${query.trim()}」，换个关键词试试，例如：小臂拉伸 / 肌酸 / 卧推 / 圆肩 / 睡眠") }
            }
        } else {
            item(key = "kp_count") {
                Text(
                    when {
                        query.isNotBlank() -> "找到 ${results.size} 条相关结果 · 已按相关度排序"
                        topic != "ALL" -> "「$topic」共 ${results.size} 条"
                        else -> "共 ${pack.entries.size} 条 · 当前显示 ${results.size} 条（可按主题筛选或直接搜索）"
                    },
                    fontSize = 11.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(horizontal = 2.dp)
                )
            }
            if (rag != null && rag.summaryLines.isNotEmpty()) {
                item(key = "kp_rag_answer") {
                    Surface(color = palette.accentSoft, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TagPill("离线 RAG", bg = palette.surface, fg = palette.accentSoftText)
                                Text("综合要点（引用 ${rag.summaryLines.size} 条知识）", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                            }
                            rag.summaryLines.forEach { line ->
                                Text("• $line", fontSize = 11.5.sp, color = palette.onSurface, lineHeight = 17.sp)
                            }
                            if (rag.matchedTerms.isNotEmpty()) {
                                Text("匹配词：${rag.matchedTerms.joinToString(" · ")}", fontSize = 10.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text("离线本地检索综合，仅供科普参考；可继续看下方来源条目或点「问私教」", fontSize = 10.sp, color = palette.onSurfaceVariant)
                        }
                    }
                }
            }
            items(results.size, key = { i -> "kp_${results[i].entry.id}" }) { i ->
                val hit = results[i]
                val e = hit.entry
                val expanded = e.id in expandedIds
                SectionCard(contentPadding = PaddingValues(13.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TagPill(e.topic, bg = palette.accentSoft, fg = palette.accentSoftText)
                        if (e.evidenceLevel.isNotBlank()) {
                            TagPill(e.evidenceLevel.take(8), bg = palette.surfaceAlt, fg = palette.onSurfaceVariant)
                        }
                        Text(e.title, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f))
                    }
                    if (e.summary.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(e.summary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText, lineHeight = 17.sp)
                    }
                    Spacer(Modifier.height(4.dp))
                    if (e.content.isNotBlank()) {
                        Text(
                            e.content, fontSize = 12.sp, color = palette.onSurface, lineHeight = 18.sp,
                            maxLines = if (expanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (e.content.length > 48) {
                            Text(
                                if (expanded) "收起全文 ▴" else "展开全文 ▾",
                                fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(RoundedCornerShape(8.dp)).clickable {
                                    expandedIds = if (expanded) expandedIds - e.id else expandedIds + e.id
                                }.padding(top = 10.dp, bottom = 4.dp)
                            )
                        }
                    }
                    if (hit.matched.isNotEmpty()) {
                        Spacer(Modifier.height(3.dp))
                        Text("命中：${hit.matched.joinToString(" · ")}", fontSize = 10.sp, color = palette.accentSoftText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(3.dp))
                    val sourceLine = if (e.sources.isNotEmpty()) {
                        e.sources.joinToString("；") { s -> listOf(s.org, s.title, s.year?.toString().orEmpty()).filter { it.isNotBlank() }.joinToString(" · ") }
                    } else e.source
                    Text(sourceLine, fontSize = 9.5.sp, color = palette.onSurfaceVariant.copy(alpha = 0.85f), lineHeight = 13.sp)
                    if (e.contraindications.isNotBlank()) {
                        Text("注意：${e.contraindications.take(80)}", fontSize = 9.5.sp, color = FitRed.copy(alpha = 0.85f), lineHeight = 13.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        val isUseful = e.id in usefulIds
                        Box(
                            modifier = Modifier.heightIn(min = 42.dp).clip(RoundedCornerShape(8.dp)).clickable {
                                val next = if (isUseful) usefulIds - e.id else usefulIds + e.id
                                prefs.edit().putStringSet("useful", next).apply()
                                fbRev++
                            }.padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (isUseful) "👍 有用 ✓" else "👍 有用",
                                fontSize = 11.sp, fontWeight = FontWeight.Medium,
                                color = if (isUseful) palette.accentSoftText else palette.onSurfaceVariant
                            )
                        }
                        val hasNote = !prefs.getString("note_${e.id}", "").isNullOrBlank()
                        Box(
                            modifier = Modifier.heightIn(min = 42.dp).clip(RoundedCornerShape(8.dp)).clickable { noteFor = e }.padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (hasNote) "✎ 已纠错" else "✎ 纠错",
                                fontSize = 11.sp, fontWeight = FontWeight.Medium,
                                color = if (hasNote) palette.accentSoftText else palette.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        TonalButton(
                            onClick = { onAskCoach("关于「${e.title}」：请结合我的训练与饮食数据，告诉我怎么用、注意什么，并给一条今天就能执行的建议。") },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.height(40.dp)
                        ) { Text("问私教 ›", fontSize = 11.sp, color = palette.accentSoftText, maxLines = 1, softWrap = false) }
                    }
                }
            }
            if (query.isBlank()) {
                val totalForTopic = if (topic == "ALL") pack.entries.size else pack.entries.count { it.topic == topic }
                if (results.size < totalForTopic) {
                    item(key = "kp_load_more") {
                        TonalButton(
                            onClick = { displayLimit += 12 },
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        ) { Text("加载更多（还有 ${totalForTopic - results.size} 条）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
            item(key = "kp_disclaimer") {
                Text("以上为通用健康科普，不替代医生/康复师/营养师诊断；疼痛、麻木、胸闷或伤病请及时就医。", fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
            }
        }
    }

    noteFor?.let { e ->
        var noteText by remember(e.id) { mutableStateOf(prefs.getString("note_${e.id}", "") ?: "") }
        AlertDialog(
            onDismissRequest = { noteFor = null },
            title = { Text("反馈纠错 · ${e.title.take(16)}", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("纠错内容只保存在本机（用于后续知识包更新参考），不会上传。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                    Spacer(Modifier.height(8.dp))
                    SoftTextField(value = noteText, onValueChange = { noteText = it.take(300) }, placeholder = { Text("哪里不准确 / 想补充什么…") }, singleLine = false, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                PrimaryButton(onClick = {
                    prefs.edit().putString("note_${e.id}", noteText.trim()).apply()
                    fbRev++
                    noteFor = null
                    toast(if (noteText.isBlank()) "已清除纠错笔记" else "已记录纠错笔记（仅保存在本机）")
                }, shape = RoundedCornerShape(10.dp)) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { noteFor = null }) { Text("取消") } }
        )
    }
}

/** openGym Coach-inspired data evidence board: shows real local KPIs before any chat starts. */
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
                    Text("实时", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.buttonText, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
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
            Text(label, fontSize = 9.5.sp, color = palette.buttonText.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(value, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = palette.buttonText, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Text(sub, fontSize = 9.sp, color = palette.buttonText.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TutorialKnowledgeTab(state: AppState, context: Context, aiClient: AiClient, toast: (String) -> Unit) {
    val palette = LocalFitPalette.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("fitlog_coach_tutorials", Context.MODE_PRIVATE) }

    fun loadNotes(): List<Pair<Long, Pair<String, String>>> {
        val raw = prefs.getString("items", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        val list = mutableListOf<Pair<Long, Pair<String, String>>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list.add(Triple(o.optLong("ts", 0L), o.optString("title", "教程笔记"), o.optString("body", "")).let { Pair(it.first, Pair(it.second, it.third)) })
        }
        return list.sortedByDescending { it.first }
    }

    fun saveNotes(list: List<Triple<Long, String, String>>) {
        val arr = JSONArray()
        list.sortedByDescending { it.first }.take(40).forEach { (ts, title, body) ->
            arr.put(JSONObject().put("ts", ts).put("title", title).put("body", body))
        }
        prefs.edit().putString("items", arr.toString()).apply()
    }

    var rawTutorial by rememberSaveable { mutableStateOf("") }
    var noteTitle by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf(loadNotes()) }
    var showCrowdLib by remember { mutableStateOf(false) }

    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "tutorial_input_card") {
            SectionCard(contentPadding = PaddingValues(14.dp)) {
                Text("教程要点提炼（不爬 Cookie、不碰登录墙）", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                Spacer(Modifier.height(5.dp))
                Text("你在小红书 / B站 / 百度看到好教程时，复制它的公开文字简介、字幕或笔记文字粘贴到下面（App 不模拟登录、不抓 Cookie，防封号与版权风险）。AI 会按「适用人群 / 动作要领 / 常见错误 / 禁忌提醒」整理成卡片存进本机知识库，随时翻看。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                Spacer(Modifier.height(8.dp))
                SoftTextField(value = noteTitle, onValueChange = { noteTitle = it.take(30) }, label = { Text("给这篇教程起个名字（如：深蹲膝内扣纠正）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                SoftTextField(value = rawTutorial, onValueChange = { rawTutorial = it.take(8000) }, placeholder = { Text("粘贴教程文字、视频字幕或你自己的训练心得…", maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = false, minLines = 4, maxLines = 10, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TonalButton(onClick = {
                        if (rawTutorial.trim().length < 10) { toast("请先粘贴至少 10 个字以上的教程内容"); return@TonalButton }
                        val clean = rawTutorial.trim().replace(Regex("\\s+"), " ")
                        val sentences = clean.split(Regex("(?<=[。！？；\\n])")).map { it.trim() }.filter { it.length >= 6 }.take(6)
                        val body = "【本地整理摘要（未调用 AI）】\n" + sentences.joinToString("\n") { "• $it" }
                        val title = noteTitle.trim().ifBlank { "教程笔记 ${java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))}" }
                        val next = listOf(Triple(System.currentTimeMillis(), title, body)) + notes.map { Triple(it.first, it.second.first, it.second.second) }
                        saveNotes(next); notes = loadNotes(); rawTutorial = ""
                        toast("已保存到本机教程知识库")
                    }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("本地整理保存", fontSize = 12.sp) }
                    PrimaryButton(onClick = {
                        if (rawTutorial.trim().length < 10) { toast("请先粘贴至少 10 个字以上的教程内容"); return@PrimaryButton }
                        if (state.settings.aiKey.isBlank()) { toast("未配置主模型 API Key，已自动改用本地整理"); return@PrimaryButton }
                        busy = true
                        val source = rawTutorial.take(8000)
                        scope.launch {
                            try {
                                val out = withContext(Dispatchers.IO) {
                                    aiClient.chatText(
                                        state.settings,
                                        "你是健身动作与训练教程整理助手。把用户粘贴的公开教程文字提炼成结构化要点，严格分四小节输出：1) 适用人群；2) 核心要领（3~5点）；3) 常见错误与避坑；4) 安全禁忌与不适合人群。总字数控制在 350 字内，简体中文，忠于原文，不编造原文没有的危险负重参数。",
                                        source, maxTokens = 1200
                                    )
                                }
                                val title = noteTitle.trim().ifBlank { "AI 教程提炼 ${java.time.LocalDate.now()}" }
                                val next = listOf(Triple(System.currentTimeMillis(), title, out.trim())) + notes.map { Triple(it.first, it.second.first, it.second.second) }
                                saveNotes(next); notes = loadNotes(); rawTutorial = ""; noteTitle = ""
                                toast("AI 已提炼并保存到本机知识库")
                            } catch (e: Exception) {
                                toast("AI 提炼失败：${e.message}（可点「本地整理保存」）")
                            } finally { busy = false }
                        }
                    }, enabled = !busy, modifier = Modifier.weight(1.15f)) { Text(if (busy) "提炼中…" else "AI 提炼并保存", fontSize = 12.sp) }
                }
            }
        }

        item(key = "crowd_knowledge_card") {
            SectionCard(contentPadding = PaddingValues(14.dp)) {
                Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { showCrowdLib = !showCrowdLib }, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("AI 内置人群训练参考原则库", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f))
                    Text(if (showCrowdLib) "收起" else "展开", fontSize = 12.sp, color = palette.accentSoftText)
                }
                if (showCrowdLib) {
                    Spacer(Modifier.height(6.dp))
                    Text(AiCoachEngine.CROWD_KNOWLEDGE, fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 18.sp)
                }
            }
        }

        if (notes.isEmpty()) {
            item(key = "notes_empty") { EmptyBoxHint("还没有保存教程笔记。把你在网上看到的优质训练文字粘贴到上方，提炼后存在这里。") }
        } else {
            items(notes.size, key = { i -> "note_${notes[i].first}" }) { i ->
                val (ts, pair) = notes[i]
                SectionCard(contentPadding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(pair.first, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            val next = notes.filterIndexed { idx, _ -> idx != i }.map { Triple(it.first, it.second.first, it.second.second) }
                            saveNotes(next); notes = loadNotes(); toast("已删除这条教程笔记")
                        }) { Text("删除", fontSize = 11.sp, color = FitRed) }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(pair.second, fontSize = 12.sp, color = palette.onSurface, lineHeight = 19.sp)
                }
            }
        }
    }
}
