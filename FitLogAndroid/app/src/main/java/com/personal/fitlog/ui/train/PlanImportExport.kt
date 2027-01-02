package com.personal.fitlog.ui.train

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.personal.fitlog.data.BackupManager
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.ai.AiClient
import com.personal.fitlog.core.Engine
import com.personal.fitlog.data.FitRepository
import com.personal.fitlog.model.AppState
import com.personal.fitlog.ui.theme.*
import com.personal.fitlog.ui.common.SoftTextField
import com.personal.fitlog.ui.common.TonalButton
import kotlinx.coroutines.launch
import com.personal.fitlog.ui.common.SafeFormDialog
import androidx.compose.ui.text.style.TextOverflow

@Composable
fun ImportExportDialog(
    state: AppState,
    repo: FitRepository,
    onDismiss: () -> Unit,
    toast: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val aiClient = remember { AiClient() }

    var mode by remember { mutableStateOf(0) } // 0 JSON, 1 CSV, 2 AI, 3 导出
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    // File open for JSON or CSV
    val openJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = BackupManager.readStreamBounded(context.contentResolver.openInputStream(uri), 10 * 1024 * 1024)
                        val s = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
                        val plans = Engine.parsePlansFromJson(s)
                        repo.importPlans(plans)
                        "成功导入 ${plans.size} 套 JSON 计划！"
                    }
                }
                busy = false
                res.onSuccess { msg -> toast(msg); onDismiss() }.onFailure { error = it.message ?: "JSON 导入失败" }
            }
        }
    }

    val openCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = BackupManager.readStreamBounded(context.contentResolver.openInputStream(uri), 10 * 1024 * 1024)
                        val s = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
                        val plans = Engine.parseCsvToPlans(s)
                        repo.importPlans(plans)
                        "成功从 CSV 导入 ${plans.size} 套训练模板！"
                    }
                }
                busy = false
                res.onSuccess { msg -> toast(msg); onDismiss() }.onFailure { error = it.message ?: "CSV 导入失败" }
            }
        }
    }

    // Export file writers
    var pendingExportKind by remember { mutableStateOf("") }
    val saveJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            runCatching {
                val plans = state.plans.filter { it.phase == state.activePhase }.sortedBy { it.code }
                val content = Engine.plansToExportJson(plans)
                context.contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                toast("已导出 JSON 训练计划文件")
                onDismiss()
            }.onFailure { toast("导出失败：${it.message}") }
        }
    }
    val saveCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            runCatching {
                val plans = state.plans.filter { it.phase == state.activePhase }.sortedBy { it.code }
                val content = "﻿" + Engine.exportStrongCsv(plans)
                context.contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                toast("已导出 Strong 格式 CSV，可直接导入 openGym / Strong")
                onDismiss()
            }.onFailure { toast("导出失败：${it.message}") }
        }
    }

    SafeFormDialog(
        title = "训练计划 · 导入与导出",
        onDismiss = { if (!busy) onDismiss() },
        onConfirm = null,
        dismissText = "关闭",
        errorMessage = error.ifBlank { null }
    ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("JSON", "CSV", "AI文字", "导出").forEachIndexed { idx, label ->
                        FilterChip(
                            selected = mode == idx,
                            onClick = { mode = idx; error = "" },
                            label = { Text(label, fontSize = 12.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
        Spacer(Modifier.height(10.dp))

                    when (mode) {
                        0 -> {
                            Text("支持两种格式：① 简单格式（name + exs[n/sets/reps/w]）② 原生课表 JSON。导入后自动放入「自定义/导入」分组。", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(6.dp))
                            SoftTextField(
                                value = text, onValueChange = { text = it },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
                                placeholder = { Text("粘贴计划 JSON...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                TonalButton(onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                                    if (!clip.isNullOrBlank()) text = clip else toast("剪贴板为空")
                                }, modifier = Modifier.weight(1f)) { Text("从剪贴板粘贴", fontSize = 12.sp) }
                                TonalButton(onClick = { openJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }, modifier = Modifier.weight(1f)) { Text("选择 JSON 文件", fontSize = 12.sp) }
                            }
                            Spacer(Modifier.height(6.dp))
                            TextButton(onClick = {
                                text = """{"name":"自定义上肢强化","note":"热身5min｜爬坡20min","exs":[{"n":"哑铃平板卧推","sets":4,"reps":12,"w":12,"step":2},{"n":"高位下拉","sets":4,"reps":12,"w":25,"step":2.5},{"n":"坐姿腿弯举","sets":3,"reps":15,"w":15,"step":2.5}]}"""
                            }) { Text("填入 JSON 示例", fontSize = 12.sp) }
                            Button(
                                onClick = {
                                    runCatching {
                                        val plans = Engine.parsePlansFromJson(text)
                                        repo.importPlans(plans)
                                        toast("成功导入 ${plans.size} 套计划！已切到自定义分组")
                                        onDismiss()
                                    }.onFailure { error = it.message ?: "JSON 格式有误" }
                                },
                                enabled = !busy, modifier = Modifier.fillMaxWidth()
                            ) { Text("导入 JSON 计划", fontWeight = FontWeight.Bold) }
                        }

                        1 -> {
                            Text("兼容 Strong CSV、Hevy CSV（及我们导出的计划 CSV）。导入后会按「课表名称」聚合成可直接打卡的训练模板，动作重量取最后一次重量。", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { openCsvLauncher.launch(arrayOf("*/*")) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("📂 从手机选择 CSV 文件导入", fontWeight = FontWeight.Bold) }
                            Spacer(Modifier.height(8.dp))
                            Text("或者粘贴 CSV 文本：", fontSize = 11.5.sp)
                            SoftTextField(
                                value = text, onValueChange = { text = it },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp),
                                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                            )
                            Spacer(Modifier.height(8.dp))
                            TonalButton(onClick = {
                                runCatching {
                                    val plans = Engine.parseCsvToPlans(text)
                                    repo.importPlans(plans)
                                    toast("CSV 已导入为 ${plans.size} 套自定义课表！")
                                    onDismiss()
                                }.onFailure { error = it.message ?: "CSV 解析失败" }
                            }, enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("从上方文本导入 CSV") }
                        }

                        2 -> {
                            Text("把私教微信/纸上写的计划原样粘贴进来（或训练建议文字），AI 自动转成结构化课表并导入，无需 API 也能用手动 JSON 导入。", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            SoftTextField(
                                value = text, onValueChange = { text = it },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 150.dp),
                                placeholder = { Text("例如：周一练背：高位下拉4组15次 20kg、坐姿划船4组15次 15kg、面拉3组15次；练完爬坡20分钟...", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(
                                enabled = !busy,
                                onClick = {
                                    busy = true; error = ""
                                    scope.launch {
                                        aiClient.parsePlanText(state.settings, text)
                                            .onSuccess { jsonStr ->
                                                runCatching {
                                                    val plans = Engine.parsePlansFromJson(jsonStr)
                                                    repo.importPlans(plans)
                                                    toast("AI 成功转换并导入 ${plans.size} 套课表！")
                                                    onDismiss()
                                                }.onFailure { error = "AI 返回解析失败：${it.message}" }
                                            }
                                            .onFailure { error = it.message ?: "AI 调用失败（检查网络与 Key）" }
                                        busy = false
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(if (busy) "AI 正在生成课表..." else "✨ AI 转换并导入") }
                        }

                        3 -> {
                            Text("导出当前分组「${if (state.activePhase == "P1") "阶段一" else if (state.activePhase == "P2") "阶段二" else "自定义"}」的课表，可导入 openGym / Strong 或分享给朋友。", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = { saveCsvLauncher.launch("FitLog-${state.activePhase}-Strong.csv") },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("导出为 Strong CSV 文件（openGym 可导）") }
                            Spacer(Modifier.height(8.dp))
                            TonalButton(
                                onClick = { saveJsonLauncher.launch("FitLog-${state.activePhase}-plans.json") },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("导出为 JSON 计划文件") }
                            Spacer(Modifier.height(8.dp))
                            TonalButton(
                                onClick = {
                                    val plans = state.plans.filter { it.phase == state.activePhase }.sortedBy { it.code }
                                    val content = Engine.plansToExportJson(plans)
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("FitLog plans", content))
                                    toast("已复制当前阶段计划 JSON 到剪贴板")
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("复制当前阶段 JSON 到剪贴板") }
                            Spacer(Modifier.height(8.dp))
                            Text("提示：openGym 支持 Settings / Import 里的 Strong CSV 导入；也可直接复制上方 JSON 喂给 AI 转换。", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

    }
}
