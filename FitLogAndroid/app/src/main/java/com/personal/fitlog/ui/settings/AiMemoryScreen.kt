package com.personal.fitlog.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.model.AiMemoryItem
import com.personal.fitlog.model.AppState
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * V2.15.0 (G2.3 AI-3): local-only AI memory management.
 * - Memories are plain user-authored notes (diet/training/rhythm/preferences), stored in AppState, never uploaded on their own.
 * - They enter the AI context only through the allowlist summary (tag + text, capped, max 12 per request) after consent.
 * - User can view/add/delete at any time; keys/passwords are explicitly prohibited by UI copy.
 */
@Composable
fun AiMemoryScreen(
    state: AppState,
    onBack: () -> Unit,
    onAdd: (text: String, tag: String) -> Unit,
    onDelete: (id: String) -> Unit,
    toast: (String) -> Unit
) {
    val palette = LocalFitPalette.current
    val tags = listOf("饮食", "训练", "作息", "偏好", "其他")
    var tag by rememberSaveable { mutableStateOf("饮食") }
    var draft by rememberSaveable { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<AiMemoryItem?>(null) }
    val memories = state.aiMemories.sortedByDescending { it.createdAtMs }
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.CHINA) }

    if (deleteTarget != null) {
        val target = deleteTarget!!
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除这条 AI 记忆？", fontWeight = FontWeight.ExtraBold) },
            text = { Text("将删除本机保存的「${target.text.take(40)}」，之后 AI 私教不会再引用；不影响训练/饮食/体测记录。", fontSize = 13.sp, lineHeight = 19.sp) },
            confirmButton = {
                Button(onClick = { onDelete(target.id); deleteTarget = null; toast("已删除该条记忆") }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } }
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = palette.onSurface) }
            Column(modifier = Modifier.weight(1f)) {
                Text("AI 记忆管理", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                Text("本地长期偏好 · 可查看/删除 · 随 AI 上下文白名单发送", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "memory_intro") {
                Surface(color = palette.accentSoft, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("这里保存 AI 需要长期记住的个人偏好和备注（最多 30 条，每条 ≤100 字）", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText)
                        Text("例如：乳糖不耐，牛奶换无乳糖/酸奶；居家只有一对可调哑铃；通常 02:00 睡、11:00 起；不喜欢波比跳。已结构化的目标/伤病/作息仍以「AI 个人评估」为准，避免重复维护。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                        Text("⚠ 不要写入 API Key、密码、身份证号或他人隐私；记忆只存本机，不会自动上传。", fontSize = 11.5.sp, color = FitRed.copy(alpha = 0.9f), lineHeight = 15.sp)
                    }
                }
            }
            item(key = "memory_add") {
                SectionCard(contentPadding = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("添加记忆", fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                        HorizontalChipRow {
                            tags.forEach { t -> ChoiceChipSimple(t, tag == t, { tag = t }) }
                        }
                        SoftTextField(
                            value = draft, onValueChange = { draft = it.take(100) },
                            label = { Text("记忆内容（如：乳糖不耐，牛奶换无乳糖/酸奶）", fontSize = 11.5.sp) },
                            singleLine = false, maxLines = 3, modifier = Modifier.fillMaxWidth()
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${draft.length}/100", fontSize = 11.5.sp, color = palette.onSurfaceVariant, modifier = Modifier.weight(1f))
                            PrimaryButton(
                                onClick = {
                                    val clean = draft.trim().replace(Regex("\\s+"), " ")
                                    if (clean.length < 3) { toast("请至少输入 3 个字"); return@PrimaryButton }
                                    if (state.aiMemories.size >= 30) { toast("最多保存 30 条记忆，请先删除不用的"); return@PrimaryButton }
                                    val lower = clean.lowercase()
                                    if (lower.contains("sk-") || lower.contains("api key") || lower.contains("apikey") || lower.contains("密码") || lower.contains("password")) {
                                        toast("请勿把 API Key/密码写入记忆；Key 请到「AI 中心 → AI 接口与识菜设置」配置")
                                        return@PrimaryButton
                                    }
                                    onAdd(clean, tag)
                                    draft = ""
                                    toast("已保存到本机 AI 记忆（下次提问时按白名单带入上下文）")
                                },
                                enabled = draft.trim().length >= 3,
                                shape = RoundedCornerShape(12.dp), modifier = Modifier.height(44.dp)
                            ) { Text("保存记忆（仅本机）", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                        }
                    }
                }
            }
            item(key = "memory_list_title") {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("已保存记忆（${memories.size}/30）", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, modifier = Modifier.weight(1f))
                    Text("只存本机", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                }
            }
            if (memories.isEmpty()) {
                item(key = "memory_empty") { EmptyBoxHint("还没有保存 AI 记忆。添加一条常见偏好，AI 私教下次回答时会参考，也能随时删除。") }
            } else {
                items(memories, key = { it.id }) { m ->
                    SectionCard(contentPadding = PaddingValues(horizontal = 13.dp, vertical = 10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TagPill(m.tag.ifBlank { "其他" }, bg = palette.accentSoft, fg = palette.accentSoftText)
                                    Text(fmt.format(Date(m.createdAtMs)), fontSize = 11.sp, color = palette.onSurfaceVariant)
                                }
                                Text(m.text, fontSize = 12.5.sp, color = palette.onSurface, lineHeight = 18.sp)
                            }
                            IconButton(onClick = { deleteTarget = m }, modifier = Modifier.size(44.dp)) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "删除这条记忆", tint = FitRed, modifier = Modifier.size(19.dp))
                            }
                        }
                    }
                }
            }
            item(key = "memory_footer") {
                Text("AI 回答中若出现与记忆相关的建议会参考这些内容；记忆不会出现在海报、导出成绩或公开分享中。彻底清空/交接重置会一并清除。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp, modifier = Modifier.padding(horizontal = 2.dp, vertical = 6.dp))
            }
        }
    }
}
