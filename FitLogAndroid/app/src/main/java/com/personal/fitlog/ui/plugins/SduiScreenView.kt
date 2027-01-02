package com.personal.fitlog.ui.plugins

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.coach.FitCommandBus
import com.personal.fitlog.core.plugin.SduiActionBridge
import com.personal.fitlog.core.plugin.SduiCatalog
import com.personal.fitlog.core.plugin.SduiComponent
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.PluginPackage
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import java.time.LocalDate

/**
 * V2.15.0 (G4.2): host-only SDUI screen renderer.
 * - Renders only SduiCatalog.ALLOWED_COMPONENTS; unknown screens are rejected before rendering.
 * - preview_* buttons call SduiActionBridge.preview() (NO write), then show an explicit confirm dialog.
 * - Confirm applies plans/meals through FitCommandBus (single transaction + persistent undo); top banner offers one-tap undo.
 * - Safe navigation actions are delegated to host via onNavigate; scripts/URLs are impossible by schema.
 */
@Composable
fun SduiScreenView(
    state: AppState,
    app: FitApplication,
    plugin: PluginPackage,
    onBack: () -> Unit,
    toast: (String) -> Unit,
    onNavigate: (String) -> Unit = {}
) {
    val palette = LocalFitPalette.current
    val context = LocalContext.current
    val repo = app.repo
    val screen = plugin.sduiScreen
    val errors = remember(screen) { screen?.let { SduiCatalog.validateScreen(it) } ?: listOf("该插件缺少 SDUI 屏幕定义") }
    val libraryIds = remember { app.repo.allLibrary().map { it.id }.toSet() }
    val selected = remember { mutableStateMapOf<String, String>() }
    var pendingPreview by remember { mutableStateOf<SduiActionBridge.Preview?>(null) }

    fun handleAction(c: SduiComponent) {
        val action = c.actionType.trim().lowercase()
        if (action.startsWith("preview_")) {
            val now = System.currentTimeMillis()
            val pv = SduiActionBridge.preview(c, plugin.id, repo.state.value, libraryIds, now)
            if (pv.ok) pendingPreview = pv else toast(pv.error.ifBlank { "预览生成失败" })
            return
        }
        when (action) {
            "toast" -> toast(c.actionTarget.ifBlank { c.actionLabel }.take(160))
            "copy_text" -> {
                runCatching {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("FitLog", c.actionTarget.take(500)))
                }
                toast("已复制到剪贴板")
            }
            "refresh_calc" -> toast("已刷新（静态 SDUI 组件无需重算）")
            "open_diet", "open_train", "open_plans", "open_ai_coach", "open_toolbox", "open_body", "open_market" -> {
                onBack()
                onNavigate(action)
            }
            else -> toast("该动作暂不支持：${c.actionType}")
        }
    }

    if (pendingPreview != null) {
        val pv = pendingPreview!!
        AlertDialog(
            onDismissRequest = { pendingPreview = null },
            shape = RoundedCornerShape(22.dp),
            title = { Text("确认应用预览？", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pv.block?.let { blk -> AiBlockView(block = blk) }
                    Text("只有点下方「确认应用」才会写入本机数据；应用后顶部会保留持久化「一键撤销」（重启 App 仍可撤销）。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                }
            },
            confirmButton = {
                PrimaryButton(onClick = {
                    if (pv.change != null) {
                        val res = SduiActionBridge.confirmPlan(repo.state.value, pv)
                        if (res.applied) {
                            repo.update { res.newState }
                            toast(res.message + "（可在顶部一键撤销）")
                        } else {
                            toast(res.message.ifBlank { "没有可应用的变更" })
                        }
                    } else if (pv.mealDraft != null) {
                        val res = SduiActionBridge.confirmMeal(repo.state.value, pv, LocalDate.now().toString(), userConfirmed = true)
                        if (res.applied) {
                            repo.update { res.newState }
                            toast(res.message + "（可在顶部一键撤销）")
                        } else {
                            toast(res.message.ifBlank { "餐食未写入" })
                        }
                    }
                    pendingPreview = null
                }, shape = RoundedCornerShape(12.dp)) { Text("确认应用", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { pendingPreview = null }) { Text("取消") } }
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = palette.onSurface) }
            Column(modifier = Modifier.weight(1f)) {
                Text(screen?.title?.ifBlank { plugin.name } ?: plugin.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("SDUI 插件 · ${plugin.name} v${plugin.version} · 仅宿主白名单组件", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (errors.isNotEmpty()) {
                item(key = "sdui_errors") {
                    Surface(color = FitRed.copy(alpha = 0.10f), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("该 SDUI 屏幕未通过宿主白名单校验，已拒绝渲染：", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = FitRed)
                            errors.take(6).forEach { e -> Text("• $e", fontSize = 11.5.sp, color = FitRed, lineHeight = 16.sp) }
                        }
                    }
                }
            }
            // Persistent undo banner (plans/meal writes from SDUI or AI coach)
            state.lastAiUndo?.let { undoRec ->
                item(key = "sdui_undo_bar") {
                    Surface(color = palette.accentSoft, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("上次变更：${undoRec.label.take(26)}", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("持久保存；修改课表/开始训练/再次变更后旧撤销会自动失效", fontSize = 10.sp, color = palette.onSurfaceVariant, lineHeight = 14.sp)
                            }
                            TextButton(onClick = {
                                val ok = repo.update { s -> FitCommandBus.undo(s) ?: s }
                                toast(if (ok) "已撤销「${undoRec.label.take(24)}」" else "撤销失败，请先处理本地保存问题")
                            }) { Text("一键撤销", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText) }
                        }
                    }
                }
            }
            if (screen != null && errors.isEmpty()) {
                itemsIndexed(screen.components, key = { idx, c -> "sdui_${idx}_${c.id}" }) { _, c ->
                    when (c.type) {
                        "section" -> Text(c.text.ifBlank { c.label }, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface, modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp))
                        "card" -> SectionCard(contentPadding = PaddingValues(14.dp)) { Text(c.text.ifBlank { c.label }, fontSize = 12.5.sp, color = palette.onSurface, lineHeight = 18.sp) }
                        "text" -> Text(c.text.ifBlank { c.label }, fontSize = 12.sp, color = palette.onSurface, lineHeight = 18.sp, modifier = Modifier.padding(horizontal = 2.dp))
                        "quote" -> Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(c.text.ifBlank { c.label }, fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp, modifier = Modifier.padding(11.dp))
                        }
                        "metric" -> SectionCard(contentPadding = PaddingValues(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(c.label.ifBlank { c.id }, fontSize = 12.sp, color = palette.onSurfaceVariant, modifier = Modifier.weight(1f))
                                Text(c.value + if (c.unit.isNotBlank()) " ${c.unit}" else "", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                            }
                        }
                        "progress" -> SectionCard(contentPadding = PaddingValues(12.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row { Text(c.label.ifBlank { "进度" }, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, modifier = Modifier.weight(1f)); Text(c.value + "%", fontSize = 11.5.sp, color = palette.onSurfaceVariant) }
                                val pct = (c.value.toFloatOrNull() ?: 0f) / 100f
                                RoundedProgressBar(pct = pct.coerceIn(0f, 1f), color = palette.accent, height = 8.dp)
                                if (c.text.isNotBlank()) Text(c.text, fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                            }
                        }
                        "chips" -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(c.label.ifBlank { c.id }, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, modifier = Modifier.padding(horizontal = 2.dp))
                            HorizontalChipRow {
                                c.options.forEach { opt ->
                                    val cur = selected[c.id] ?: c.options.firstOrNull().orEmpty()
                                    ChoiceChipSimple(opt, cur == opt, { selected[c.id] = opt })
                                }
                            }
                        }
                        "input", "slider" -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(c.label.ifBlank { c.id }, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                            SoftTextField(
                                value = selected[c.id] ?: c.value,
                                onValueChange = { v -> selected[c.id] = v.take(80) },
                                placeholder = { Text(c.text.ifBlank { "输入…" }, fontSize = 12.sp) },
                                singleLine = true, modifier = Modifier.fillMaxWidth()
                            )
                        }
                        "result", "calc" -> SectionCard(contentPadding = PaddingValues(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(c.label.ifBlank { c.id }, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                                    if (c.text.isNotBlank()) Text(c.text, fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                                }
                                Text(c.value + if (c.unit.isNotBlank()) " ${c.unit}" else "", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText)
                            }
                        }
                        "table" -> SectionCard(contentPadding = PaddingValues(12.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (c.label.isNotBlank()) Text(c.label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                                c.options.forEach { row -> Text("• $row", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp) }
                            }
                        }
                        "divider" -> HorizontalDivider(color = palette.outline.copy(alpha = 0.5f))
                        "button" -> {
                            val isPreview = SduiCatalog.isPreviewWriteAction(c.actionType)
                            if (isPreview) {
                                PrimaryButton(onClick = { handleAction(c) }, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(12.dp)) {
                                    Text(c.actionLabel, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            } else {
                                TonalButton(onClick = { handleAction(c) }, modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                                    Text(c.actionLabel, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        else -> Unit
                    }
                }
            }
            item(key = "sdui_footer") {
                Text("SDUI 插件不能执行外部代码、读取 API Key 或直接改历史；preview_* 写入必须经确认并保留一键撤销。", fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp, modifier = Modifier.padding(horizontal = 2.dp, vertical = 6.dp))
            }
        }
    }
}
