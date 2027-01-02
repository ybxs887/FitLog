package com.personal.fitlog.ui.knowledge

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.personal.fitlog.FitApplication
import com.personal.fitlog.ai.AiClient
import com.personal.fitlog.core.coach.AiCoachEngine
import com.personal.fitlog.model.AppState
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun TutorialNotesTab(state: AppState, app: FitApplication, context: Context, aiClient: AiClient, toast: (String) -> Unit) {
    val repo = app.repo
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
                Text("你在小红书 / B站 / 百度看到好教程时，复制它的公开文字简介、字幕或笔记文字粘贴到下面（App 不模拟登录、不抓 Cookie，防封号与版权风险）。AI 会按「适用人群 / 动作要领 / 常见错误 / 禁忌提醒」整理成卡片存进本机教程笔记，随时翻看。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (state.settings.aiTrialMode) "当前使用公共额度：只把你粘贴的这段文本经作者服务器转发给模型（不读取训练/体测/饮食等其它数据），可用「本地整理保存」完全离线整理。教程笔记只存本机，不进入 ZIP 备份（换机/清空会丢失）。"
                    else "AI 提炼只发送你粘贴的这段文本到你配置的 AI 接口；不想联网可用「本地整理保存」。",
                    fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp
                )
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
                        toast("已保存到本机教程笔记")
                    }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("本地整理保存", fontSize = 12.sp) }
                    PrimaryButton(onClick = {
                        if (rawTutorial.trim().length < 10) { toast("请先粘贴至少 10 个字以上的教程内容"); return@PrimaryButton }
                        val sNow = state.settings
                        if (!sNow.aiTrialMode && sNow.aiKey.isBlank()) { toast("公共试用已关闭且未配置 API Key，请点左侧「本地整理保存」或到「我的 → AI 中心 → AI 接口与识菜设置」配置"); return@PrimaryButton }
                        busy = true
                        val source = rawTutorial.take(8000)
                        val sysPrompt = "你是健身动作与训练教程整理助手。把用户粘贴的公开教程文字提炼成结构化要点，严格分四小节输出：1) 适用人群；2) 核心要领（3~5点）；3) 常见错误与避坑；4) 安全禁忌与不适合人群。总字数控制在 350 字内，简体中文，忠于原文，不编造原文没有的危险负重参数。"
                        scope.launch {
                            try {
                                val out = withContext(Dispatchers.IO) {
                                    if (sNow.aiTrialMode) {
                                        val iid = repo.ensureTrialInstallId()
                                        val res = aiClient.chatTextTrial(sNow, iid, sysPrompt, source, maxTokens = 1200)
                                        repo.update { st -> st.copy(settings = st.settings.copy(aiTrialRemainingFen = res.remainingFen)) }
                                        res.text
                                    } else {
                                        aiClient.chatText(sNow, sysPrompt, source, maxTokens = 1200)
                                    }
                                }
                                val title = noteTitle.trim().ifBlank { "AI 教程提炼 ${java.time.LocalDate.now()}" }
                                val next = listOf(Triple(System.currentTimeMillis(), title, out.trim())) + notes.map { Triple(it.first, it.second.first, it.second.second) }
                                saveNotes(next); notes = loadNotes(); rawTutorial = ""; noteTitle = ""
                                toast("AI 已提炼并保存到本机教程笔记")
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                toast("AI 提炼失败：${e.message}（可点「本地保存」）")
                            } finally { busy = false }
                        }
                    }, enabled = !busy, modifier = Modifier.weight(1.15f)) { Text(if (busy) "提炼中…" else "AI 提炼并保存", fontSize = 12.sp) }
                }
            }
        }

        item(key = "crowd_knowledge_card") {
            SectionCard(contentPadding = PaddingValues(14.dp)) {
                Row(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable { showCrowdLib = !showCrowdLib }, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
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
