package com.personal.fitlog.ui.knowledge

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.core.knowledge.KnowledgeEntry
import com.personal.fitlog.core.knowledge.KnowledgeHit
import com.personal.fitlog.core.knowledge.RagAnswer
import com.personal.fitlog.core.knowledge.KnowledgePackRepo
import com.personal.fitlog.core.knowledge.KnowledgeSearch
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 随包专业知识库检索：只读 assets 资源（已做 SHA-256 完整性校验），不联网、不读用户私有数据。 */
@Composable
fun KnowledgePackTab(context: Context, toast: (String) -> Unit, onAskCoach: (String) -> Unit) {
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
    // V2.14.0: search runs off the main thread with a short debounce; 1298-entry fuzzy scan never blocks typing.
    var rag by remember { mutableStateOf<RagAnswer?>(null) }
    var results by remember { mutableStateOf<List<KnowledgeHit>>(emptyList()) }
    var searching by remember { mutableStateOf(true) }
    var lastComputedQuery by remember { mutableStateOf("") }
    LaunchedEffect(pack, query, topic, displayLimit, reloadKey) {
        val p = pack
        if (p == null) { rag = null; results = emptyList(); searching = false; lastComputedQuery = query.trim(); return@LaunchedEffect }
        searching = true
        results = emptyList()
        rag = null
        val q = query.trim()
        if (q.isNotEmpty()) delay(160)
        val computed = withContext(Dispatchers.Default) {
            if (q.isEmpty()) Pair(null, KnowledgeSearch.browse(p, topic, displayLimit))
            else {
                val r = KnowledgeSearch.ragAnswer(p, q, topic, limit = 12)
                Pair(r, r.hits)
            }
        }
        rag = computed.first
        results = computed.second
        lastComputedQuery = q
        searching = false
    }
    val ragNow = rag
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "kp_header") {
            SectionCard(contentPadding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("专业知识库", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface, modifier = Modifier.weight(1f))
                    TagPill(if (pack != null) packStatus else "加载失败", bg = if (pack != null) palette.accentSoft else palette.surfaceAlt, fg = if (pack != null) palette.accentSoftText else palette.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val srcLabel = if (KnowledgePackRepo.source == "remote") "已更新" else "内置"
                    val topicLabels = topics.filter { it != "ALL" }.joinToString(" / ")
                    Text("$srcLabel ${pack?.entries?.size ?: 0} 条专业内容（$topicLabels），支持服务器签名更新与离线 RAG 模糊检索，不读取你的私有数据。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp, modifier = Modifier.weight(1f))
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
                    placeholder = { Text("搜：小臂拉伸 / 肌酸 / 卧推 / 增肌计划（支持错字、缩写与口语）", fontSize = 12.5.sp) },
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
        } else if (searching || query.trim() != lastComputedQuery) {
            item(key = "kp_loading") {
                SectionCard { EmptyBoxHint("正在检索专业知识库…") }
            }
        } else if (results.isEmpty()) {
            item(key = "kp_empty") {
                SectionCard { EmptyBoxHint("知识库里没找到「${query.trim()}」，换个关键词试试，例如：小臂拉伸 / 肌酸 / 卧推 / 圆肩 / 睡眠") }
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
            if (ragNow != null && ragNow.summaryLines.isNotEmpty()) {
                item(key = "kp_rag_answer") {
                    Surface(color = palette.accentSoft, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TagPill("离线 RAG", bg = palette.surface, fg = palette.accentSoftText)
                                Text("综合要点（引用 ${ragNow.summaryLines.size} 条知识）", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                            }
                            ragNow.summaryLines.forEach { line ->
                                Text("• $line", fontSize = 11.5.sp, color = palette.onSurface, lineHeight = 17.sp)
                            }
                            if (ragNow.matchedTerms.isNotEmpty()) {
                                Text("匹配词：${ragNow.matchedTerms.joinToString(" · ")}", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text("离线本地检索综合，仅供科普参考；可继续看下方来源条目或点「问私教」", fontSize = 11.sp, color = palette.onSurfaceVariant)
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
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable {
                                    expandedIds = if (expanded) expandedIds - e.id else expandedIds + e.id
                                }.padding(top = 10.dp, bottom = 4.dp)
                            )
                        }
                    }
                    if (hit.matched.isNotEmpty()) {
                        Spacer(Modifier.height(3.dp))
                        Text("命中：${hit.matched.joinToString(" · ")}", fontSize = 11.sp, color = palette.accentSoftText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(3.dp))
                    val sourceLine = if (e.sources.isNotEmpty()) {
                        e.sources.joinToString("；") { s -> listOf(s.org, s.title, s.year?.toString().orEmpty()).filter { it.isNotBlank() }.joinToString(" · ") }
                    } else e.source
                    Text(sourceLine, fontSize = 11.sp, color = palette.onSurfaceVariant.copy(alpha = 0.85f), lineHeight = 13.sp)
                    if (e.contraindications.isNotBlank()) {
                        Text("注意：${e.contraindications.take(80)}", fontSize = 11.sp, color = FitRed.copy(alpha = 0.85f), lineHeight = 13.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        val isUseful = e.id in usefulIds
                        Box(
                            modifier = Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable {
                                val next = if (isUseful) usefulIds - e.id else usefulIds + e.id
                                prefs.edit().putStringSet("useful", next).apply()
                                fbRev++
                            }.padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (isUseful) " 有用 ✓" else " 有用",
                                fontSize = 11.sp, fontWeight = FontWeight.Medium,
                                color = if (isUseful) palette.accentSoftText else palette.onSurfaceVariant
                            )
                        }
                        val hasNote = !prefs.getString("note_${e.id}", "").isNullOrBlank()
                        Box(
                            modifier = Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable { noteFor = e }.padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (hasNote) "已纠错" else "纠错",
                                fontSize = 11.sp, fontWeight = FontWeight.Medium,
                                color = if (hasNote) palette.accentSoftText else palette.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        TonalButton(
                            onClick = { onAskCoach("关于「${e.title}」：请结合我的训练与饮食数据，告诉我怎么用、注意什么，并给一条今天就能执行的建议。") },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.height(48.dp)
                        ) { Text("带入提问 ›", fontSize = 11.sp, color = palette.accentSoftText, maxLines = 1, softWrap = false) }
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
                Text("以上为通用健康科普，不替代医生/康复师/营养师诊断；疼痛、麻木、胸闷或伤病请及时就医。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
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
