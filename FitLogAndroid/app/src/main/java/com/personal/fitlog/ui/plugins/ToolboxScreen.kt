package com.personal.fitlog.ui.plugins

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.core.Engine
import com.personal.fitlog.model.PluginPackage
import com.personal.fitlog.core.plugin.SafeExpr
import com.personal.fitlog.model.AppState
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*

@Composable
fun ToolboxScreen(
    state: AppState,
    app: FitApplication,
    onBack: () -> Unit,
    onOpenMarket: () -> Unit,
    toast: (String) -> Unit
) {
    val palette = LocalFitPalette.current
    val tools = remember(state.installedPlugins) {
        state.installedPlugins.filter { it.kind == "calculator" && it.enabled }
    }
    // V2.19.x: installed functional plugins with their own screen are first-class citizens here too
    // (cycle tracker, habit tracker, interval timer, recovery flow, recipes, SDUI screens).
    val runnablePlugins = remember(state.installedPlugins) { PluginEntries.installedRunnable(state.installedPlugins) }
    var openPluginId by rememberSaveable { mutableStateOf<String?>(null) }
    var uninstallTarget by remember { mutableStateOf<com.personal.fitlog.model.PluginPackage?>(null) }
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
    val effectiveExpanded = expandedId?.takeIf { id -> tools.any { it.id == id } }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = palette.onSurface)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("工具与插件", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                Text("已装功能插件 ${runnablePlugins.size} 个 · 计算工具 ${tools.size} 个", fontSize = 11.sp, color = palette.onSurfaceVariant)
            }
            TonalButton(onClick = onOpenMarket, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                Text("插件市场 ›", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.accentSoftText)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1) Functional plugins: open their own full-screen UI with one tap.
            item(key = "runnable_plugins_header") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("功能插件", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    Text("经期记录、习惯打卡、间歇计时、放松流程、食谱便当等，安装后在这里随时打开", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                }
            }
            if (runnablePlugins.isEmpty()) {
                item(key = "empty_runnable") {
                    SectionCard(contentPadding = PaddingValues(14.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("还没有已装的功能插件", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                            Text("去插件市场挑一个：经期与周期记录、习惯打卡、间歇计时、拉伸与放松流程、食谱便当，装好后会出现在这里和「我的 → 已装功能插件」。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                            TonalButton(onClick = onOpenMarket, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                                Text("去插件市场看看 ›", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText)
                            }
                        }
                    }
                }
            }
            items(runnablePlugins, key = { "run_${it.id}" }) { plugin ->
                SectionCard(contentPadding = PaddingValues(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { openPluginId = plugin.id },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(modifier = Modifier.size(40.dp), shape = RoundedCornerShape(11.dp), color = palette.accentSoft) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(PluginEntries.iconFor(plugin.kind), contentDescription = null, tint = palette.accentSoftText, modifier = Modifier.size(21.dp))
                            }
                        }
                        Spacer(Modifier.width(11.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(plugin.name, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(plugin.summary, fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "卸载", fontSize = 11.5.sp, color = FitRed, maxLines = 1,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { uninstallTarget = plugin }.padding(horizontal = 8.dp, vertical = 10.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        TonalButton(
                            onClick = { openPluginId = plugin.id },
                            containerColor = palette.accentSoft, contentColor = palette.accentSoftText,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) { Text("打开", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }

            // 2) Calculators: expandable inline formula tools.
            item(key = "calc_tools_header") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(top = 4.dp)) {
                    Text("计算工具", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    Text("已安装的计算工具，点开即可实时计算，数据只在本机", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                }
            }
            if (tools.isEmpty()) {
                item(key = "empty_tools") {
                    SectionCard(contentPadding = PaddingValues(14.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("还没有启用的计算工具", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                            Text("去插件市场挑一个计算工具安装后即可在这里使用。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                            TonalButton(onClick = onOpenMarket, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                                Text("去插件市场挑选工具 ›", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText)
                            }
                        }
                    }
                }
            }

            items(tools, key = { it.id }) { tool ->
                val isOpen = effectiveExpanded == tool.id
                SectionCard(contentPadding = PaddingValues(16.dp)) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { expandedId = if (isOpen) null else tool.id },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(modifier = Modifier.size(38.dp), shape = RoundedCornerShape(10.dp), color = palette.accentSoft) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Calculate, contentDescription = null, tint = palette.accentSoftText, modifier = Modifier.size(20.dp))
                                }
                            }
                            Spacer(Modifier.width(11.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tool.name, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(tool.summary, fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
                            }
                            Spacer(Modifier.width(4.dp))
                            Icon(if (isOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = if (isOpen) "收起" else "展开", tint = palette.onSurfaceVariant, modifier = Modifier.size(22.dp))
                        }

                        if (isOpen) {
                            Spacer(Modifier.height(12.dp))
                            HorizontalDivider(color = palette.outline.copy(alpha = 0.5f), thickness = 0.6.dp)
                            Spacer(Modifier.height(12.dp))
                            if (tool.specialRenderer == "plates") {
                                PlateVisualizerWidget()
                            } else {
                                FormulaCalculatorWidget(tool)
                            }
                        }
                    }
                }
            }
        }
    }

    uninstallTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { uninstallTarget = null },
            title = { Text("卸载「${target.name}」？", fontWeight = FontWeight.Bold) },
            text = { Text("卸载后该插件会从「工具与插件」和「我的 → 已装功能插件」移除；训练、饮食、经期等已保存的本机数据不会删除，之后可在插件市场重新安装。", fontSize = 12.5.sp, lineHeight = 18.sp) },
            confirmButton = {
                Button(onClick = {
                    val ok = app.repo.uninstallPluginPackage(target.id)
                    toast(if (ok) "已卸载「${target.name}」" else "卸载失败，请稍后重试")
                    uninstallTarget = null
                }, colors = ButtonDefaults.buttonColors(containerColor = FitRed)) { Text("确认卸载") }
            },
            dismissButton = { TextButton(onClick = { uninstallTarget = null }) { Text("取消") } }
        )
    }

    openPluginId?.let { pid ->
        PluginScreenHost(
            pluginId = pid, state = state, app = app,
            onBack = { openPluginId = null }, toast = toast
        )
    }
}

private val INPUT_PARTIAL_RE = Regex("^-?\\d{0,8}(\\.\\d{0,4})?$")

@Composable
private fun FormulaCalculatorWidget(tool: PluginPackage) {
    val palette = LocalFitPalette.current
    // Bundle-safe serialized input map state (survives leaving to Market overlay and returning, or rotation)
    var serialized by rememberSaveable(tool.id, tool.inputs.hashCode()) {
        mutableStateOf(tool.inputs.joinToString("\n") { "${it.key}=${it.defaultValue}" })
    }
    val inputsMap: Map<String, String> = remember(serialized) {
        serialized.lines().mapNotNull { line ->
            val idx = line.indexOf('=')
            if (idx <= 0) null else line.substring(0, idx) to line.substring(idx + 1)
        }.toMap()
    }
    fun updateField(key: String, value: String) {
        val next = tool.inputs.associate { it.key to (if (it.key == key) value else (inputsMap[it.key] ?: it.defaultValue)) }
        serialized = tool.inputs.joinToString("\n") { "${it.key}=${next[it.key].orEmpty()}" }
    }

    // Strict finite parse: invalid/empty input NEVER falls back to default value silently
    val parsedVars: Map<String, Double>? = run {
        val m = LinkedHashMap<String, Double>()
        for (f in tool.inputs) {
            val raw = inputsMap[f.key].orEmpty().trim()
            val d = raw.toDoubleOrNull()
            if (d == null || !d.isFinite()) return@run null
            m[f.key] = d
        }
        m
    }

    // Pre-compiled AST cache per tool (never re-parses formula strings on every keystroke/recomposition)
    val compiledResults = remember(tool) {
        tool.results.map { r -> runCatching { SafeExpr.compile(r.formula) }.getOrNull() }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tool.inputs.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                pair.forEach { f ->
                    val raw = inputsMap[f.key] ?: ""
                    val d = raw.toDoubleOrNull()
                    val outOfRange = d != null && d.isFinite() && (d < f.minValue || d > f.maxValue)
                    SoftTextField(
                        value = raw,
                        onValueChange = { inp ->
                            val clean = inp.take(24)
                            if (clean.isEmpty() || INPUT_PARTIAL_RE.matches(clean)) updateField(f.key, clean)
                        },
                        label = { Text(if (outOfRange) "${f.label}（建议${Engine.formatNum(f.minValue, 0)}~${Engine.formatNum(f.maxValue, 0)}）" else f.label, fontSize = 11.sp, color = if (outOfRange) FitAmber else palette.onSurfaceVariant) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        if (parsedVars == null) {
            Text("请输入完整的有效数字后显示计算结果", fontSize = 11.5.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        }

        if (tool.specialRenderer == "macro_ring" && parsedVars != null) {
            val vals = tool.results.take(3).map { r -> runCatching { SafeExpr.eval(r.formula, parsedVars) }.getOrDefault(0.0).coerceAtLeast(0.0) }
            val sum = vals.sum()
            if (sum > 0.01) {
                MacroRingWidget(vals[0], vals[1], vals[2], tool.results.take(3).map { it.label })
                Spacer(Modifier.height(8.dp))
            }
        }

        Spacer(Modifier.height(2.dp))
        tool.results.take(8).forEachIndexed { idx, res ->
            val valueStr = if (parsedVars == null) "—" else runCatching {
                val ast = compiledResults.getOrNull(idx) ?: return@runCatching "—"
                val v = SafeExpr.evalNode(ast, parsedVars)
                val raw = Engine.formatNum(v, if (kotlin.math.abs(v) > 1_000_000) 0 else res.decimals)
                if (raw.length > 14) raw.take(14) + "…" else raw
            }.getOrDefault("—")

            Surface(
                color = if (idx == 0) palette.accentSoft else palette.surfaceAlt,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(res.label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = if (idx == 0) palette.accentSoftText else palette.onSurface)
                        if (res.note.isNotBlank()) Text(res.note, fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 14.sp)
                    }
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(valueStr, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = if (idx == 0) palette.accentSoftText else palette.onSurface, maxLines = 1)
                        if (res.unit.isNotBlank()) {
                            Spacer(Modifier.width(3.dp))
                            Text(res.unit, fontSize = 11.sp, color = palette.onSurfaceVariant, modifier = Modifier.padding(bottom = 2.dp), maxLines = 1)
                        }
                    }
                }
            }
        }

        if (tool.notes.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            tool.notes.take(10).forEach { n ->
                Text("• $n", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
            }
        }
    }
}

@Composable
private fun PlateVisualizerWidget() {
    val palette = LocalFitPalette.current
    var targetStr by rememberSaveable { mutableStateOf("60") }
    var barKg by rememberSaveable { mutableStateOf(20.0) }

    val plan = remember(targetStr, barKg) {
        val t = targetStr.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return@remember null
        Engine.computePlatePlan(t, barKg)
    }

    val plateColor = { w: Double ->
        when (w) {
            25.0 -> Color(0xFFDC2626)
            20.0 -> Color(0xFF2563EB)
            15.0 -> Color(0xFFEAB308)
            10.0 -> Color(0xFF10B981)
            5.0 -> Color(0xFFF8FAFC)
            2.5 -> Color(0xFFEF4444)
            else -> Color(0xFF38BDF8)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SoftTextField(
            value = targetStr,
            onValueChange = { inp -> targetStr = inp.filter { c -> c.isDigit() || c == '.' }.take(6) },
            label = { Text("目标总重 (kg)", fontSize = 11.sp) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("杠重", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
            listOf(20.0, 15.0, 10.0).forEach { b ->
                TonalButton(
                    onClick = { barKg = b },
                    containerColor = if (barKg == b) palette.buttonBg else palette.surfaceAlt,
                    contentColor = if (barKg == b) palette.buttonText else palette.onSurface,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).height(40.dp)
                ) { Text("${b.toInt()}kg 杆", fontSize = 12.sp, maxLines = 1) }
            }
        }

        if (plan == null) {
            Text("请输入 ${barKg.toInt()}~1000kg 之间的有效目标总重", fontSize = 12.sp, color = FitRed)
        } else {
            val plates = plan.platesPerSide.take(24) // bounded visual count; full breakdown in text below
            // One shared source of truth text — graphics & numbers always match
            Box(
                modifier = Modifier.fillMaxWidth().height(78.dp).background(palette.surfaceAlt, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    Row(modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                        plates.asReversed().forEach { w ->
                            Box(
                                modifier = Modifier.width((w.coerceAtLeast(1.0) * 0.6 + 4).dp).height((36 + (w / 25.0) * 26).dp).clip(RoundedCornerShape(3.dp))
                                    .background(plateColor(w)).then(if (w == 5.0) Modifier.border(BorderStroke(1.dp, Color(0xFF94A3B8)), RoundedCornerShape(3.dp)) else Modifier),
                                contentAlignment = Alignment.Center
                            ) {
                                if (w >= 10.0) Text(w.toInt().toString(), fontSize = 8.sp, color = if (w == 15.0) Color(0xFF111827) else Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Box(modifier = Modifier.width(16.dp).height(20.dp).background(Color(0xFF64748B)))
                    Box(modifier = Modifier.width(28.dp).height(9.dp).background(Color(0xFF94A3B8)))
                    Box(modifier = Modifier.width(16.dp).height(20.dp).background(Color(0xFF64748B)))
                    Row(modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                        plates.forEach { w ->
                            Box(
                                modifier = Modifier.width((w.coerceAtLeast(1.0) * 0.6 + 4).dp).height((36 + (w / 25.0) * 26).dp).clip(RoundedCornerShape(3.dp))
                                    .background(plateColor(w)).then(if (w == 5.0) Modifier.border(BorderStroke(1.dp, Color(0xFF94A3B8)), RoundedCornerShape(3.dp)) else Modifier),
                                contentAlignment = Alignment.Center
                            ) {
                                if (w >= 10.0) Text(w.toInt().toString(), fontSize = 8.sp, color = if (w == 15.0) Color(0xFF111827) else Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            Surface(color = palette.accentSoft, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Text(Engine.computePlateLoading(plan.targetKg, barKg), fontSize = 12.sp, color = palette.accentSoftText, fontWeight = FontWeight.Medium, modifier = Modifier.padding(10.dp), lineHeight = 18.sp)
            }
            Text("色标：红25 · 蓝20 · 黄15 · 绿10 · 白5 · 小红2.5 · 浅蓝1.25kg", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
        }
    }
}


@Composable
private fun MacroRingWidget(v1: Double, v2: Double, v3: Double, labels: List<String>) {
    val palette = LocalFitPalette.current
    val sum = (v1 + v2 + v3).coerceAtLeast(1e-6)
    val isPct = sum in 80.0..120.0
    val c1 = if (isPct) v1 / 100.0 else v1 / sum
    val c2 = if (isPct) v2 / 100.0 else v2 / sum
    val c3 = (1.0 - c1 - c2).coerceAtLeast(0.0)
    val colors = listOf(Color(0xFFF43F5E), Color(0xFF0EA5E9), Color(0xFFF59E0B))
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(modifier = Modifier.size(108.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                val stroke = size.minDimension * 0.22f
                val arcSize = Size(size.width - stroke, size.height - stroke)
                val tl = androidx.compose.ui.geometry.Offset(stroke / 2f, stroke / 2f)
                var startAngle = -90f
                listOf(c1, c2, c3).forEachIndexed { i, frac ->
                    val sweep = (frac * 360f).toFloat().coerceAtLeast(0f)
                    if (sweep > 0f) drawArc(colors[i], startAngle = startAngle, sweepAngle = (sweep - 2f).coerceAtLeast(0.5f), useCenter = false, topLeft = tl, size = arcSize, style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                    startAngle += sweep
                }
            }
            Text("${Engine.formatNum(c1 * 100, 0)}%", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            val pcts = listOf(c1 * 100, c2 * 100, c3 * 100)
            labels.take(3).forEachIndexed { i, lb ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(9.dp).clip(RoundedCornerShape(3.dp)).background(colors[i]))
                    Spacer(Modifier.width(6.dp))
                    Text(lb, fontSize = 11.5.sp, color = palette.onSurfaceVariant, modifier = Modifier.weight(1f), maxLines = 1)
                    Text("${Engine.formatNum(pcts[i], 1)}%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                }
            }
        }
    }
}
