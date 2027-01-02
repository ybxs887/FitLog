package com.personal.fitlog.ui.plugins

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.plugin.PluginSubmissionPolicy
import com.personal.fitlog.core.plugin.PluginValidator
import com.personal.fitlog.core.plugin.SafeExpr
import com.personal.fitlog.model.PluginPackage
import com.personal.fitlog.model.PluginSubmission
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** Local developer workbench: paste JSON -> validate with exact PluginValidator -> dry-run -> install. */
@Composable
fun PluginDevToolDialog(
    onDismiss: () -> Unit,
    onInstall: (PluginPackage) -> Result<String>,
    toast: (String) -> Unit
) {
    val palette = LocalFitPalette.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val json = remember { Json { ignoreUnknownKeys = true } }
    val prettyJson = remember { Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true } }

    val samples = remember {
        listOf(
            "计算器" to """{
  "id": "my_whey_calc", "name": "乳清蛋白勺数换算", "kind": "calculator", "version": "1.0.0",
  "summary": "输入想补的蛋白克数算需要几勺乳清",
  "inputs": [
    {"key": "p", "label": "目标补蛋白(g)", "defaultValue": "30", "minValue": 5, "maxValue": 100},
    {"key": "per", "label": "每勺含蛋白(g)", "defaultValue": "24", "minValue": 15, "maxValue": 30}
  ],
  "results": [
    {"label": "需要乳清勺数", "formula": "p / per", "unit": "勺", "decimals": 2},
    {"label": "按克称量粉重", "formula": "p / per * 30", "unit": "g", "decimals": 0}
  ]
}""",
            "主题皮肤" to """{
  "id": "my_ocean_theme", "name": "我的深海主题", "kind": "theme_pack", "version": "1.0.0",
  "summary": "自定义全局界面配色皮肤",
  "themeColors": {
    "background":"#F2FAF7","surface":"#FFFFFF","surfaceAlt":"#E4F4EE","onSurface":"#122B23","onSurfaceVariant":"#4E6F63",
    "outline":"#D1EAE0","accent":"#0D9488","accentText":"#FFFFFF","accentSoft":"#CCFBF1","accentSoftText":"#0F766E",
    "heroBg":"#0F2E27","heroSoft":"#18473D","buttonBg":"#0F766E","buttonText":"#FFFFFF"
  }
}""",
            "配比环工具" to """{
  "id": "my_macro_ring", "name": "我的宏量比环", "kind": "calculator", "specialRenderer": "macro_ring",
  "summary": "前3个结果依次作为蛋白/碳水/脂肪占比画环",
  "inputs": [
    {"key":"p","label":"蛋白g","defaultValue":"140","minValue":10,"maxValue":350},
    {"key":"c","label":"碳水g","defaultValue":"220","minValue":20,"maxValue":600},
    {"key":"f","label":"脂肪g","defaultValue":"60","minValue":10,"maxValue":200}
  ],
  "results": [
    {"label":"蛋白%","formula":"p*4/(p*4+c*4+f*9)*100","unit":"%","decimals":1},
    {"label":"碳水%","formula":"c*4/(p*4+c*4+f*9)*100","unit":"%","decimals":1},
    {"label":"脂肪%","formula":"f*9/(p*4+c*4+f*9)*100","unit":"%","decimals":1}
  ]
}""",
            "课表包" to """{
  "id": "my_chest_day", "name": "我的练胸日课表包", "kind": "plan_pack",
  "plans": [
    { "id":"p1", "name":"胸肌强化 A", "code":"A",
      "exercises":[
        {"name":"坐姿器械推胸","libId":"0577","sets":3,"minReps":8,"maxReps":12,"weightKg":25,"stepKg":2.5,"restSec":90,"pattern":"push"},
        {"name":"蝴蝶机夹胸","libId":"0000","sets":3,"minReps":12,"maxReps":15,"weightKg":20,"stepKg":2.5,"restSec":60,"pattern":"push"}
      ]
    }
  ]
}""",
            "饮食包" to """{
  "id": "my_bfast_pack", "name": "我的早餐预设包", "kind": "meal_preset_pack",
  "presets": [
    {"id":"b1","slotId":"breakfast","name":"鸡蛋牛奶燕麦杯","kcal":420,"proteinG":24,"carbG":48,"fatG":14},
    {"id":"b2","slotId":"breakfast","name":"全麦鸡胸三明治","kcal":380,"proteinG":26,"carbG":40,"fatG":11}
  ]
}""",
            "海报皮肤" to """{
  "id": "my_poster_sky", "name": "我的海盐海报", "kind": "poster_theme",
  "posterColors": {
    "bgStart":"#F0F8FF","bgEnd":"#DCEEFF","cardBg":"#FFFFFF","primaryText":"#102A43","subText":"#627D98",
    "accent":"#0284C7","accentSoft":"#E0F2FE","accentSoftText":"#0369A1","pillBg":"#EDF5FC","pillText":"#243B53"
  }
}""",
            "AI 风格" to """{
  "id": "my_ai_style", "name": "我的清爽点评风格", "kind": "ai_prompt_pack",
  "promptAddition": "请用更简短的三句话点评这餐：先说亮点，再说一个最值得改的点，最后给一个下一餐的具体替换建议。"
}"""
        )
    }

    // Fix example plan_pack second exercise libId to a guaranteed valid real id from catalog via known id below
    val safeSamples = remember {
        samples.map { (n, s) -> n to s.replace("\"libId\":\"0000\"", "\"libId\":\"\"") }
    }

    var text by rememberSaveable { mutableStateOf(safeSamples.first().second) }
    var checkedList by remember { mutableStateOf<List<PluginPackage>>(emptyList()) }
    var statusMsg by remember { mutableStateOf("") }
    var statusOk by remember { mutableStateOf(false) }
    var dryRunLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var submissions by remember { mutableStateOf<List<PluginSubmission>>(emptyList()) }
    var publishJson by remember { mutableStateOf("") }
    var publishError by remember { mutableStateOf("") }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null && publishJson.isNotBlank()) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(publishJson.toByteArray(Charsets.UTF_8)) }
            }.onSuccess { toast("已导出投稿发布包 JSON") }.onFailure { toast("导出失败：${it.message ?: "无法写入文件"}") }
        }
    }

    fun buildPublishBundle() {
        try {
            val subs = checkedList.map { PluginSubmissionPolicy.build(it, appVersionCode = com.personal.fitlog.BuildConfig.VERSION_CODE) }
            submissions = subs
            publishJson = prettyJson.encodeToString(ListSerializer(PluginSubmission.serializer()), subs)
            publishError = ""
        } catch (e: Exception) {
            submissions = emptyList()
            publishJson = ""
            publishError = "生成发布包失败：${e.message ?: "未知错误"}"
        }
    }

    fun doValidate() {
        submissions = emptyList(); publishJson = ""; publishError = ""
        try {
            val t = text.trim()
            val rawList: List<PluginPackage> = when {
                t.startsWith("[") -> json.decodeFromString(ListSerializer(PluginPackage.serializer()), t)
                t.startsWith("{") && t.contains("\"plugins\"") -> {
                    val obj = kotlinx.serialization.json.Json.parseToJsonElement(t).jsonObject
                    json.decodeFromString(ListSerializer(PluginPackage.serializer()), obj["plugins"].toString())
                }
                else -> listOf(json.decodeFromString(PluginPackage.serializer(), t))
            }
            if (rawList.isEmpty()) { statusOk = false; statusMsg = "JSON 里没有找到插件对象"; checkedList = emptyList(); return }
            if (rawList.size > 20) { statusOk = false; statusMsg = "单次最多校验安装 20 个插件"; checkedList = emptyList(); return }
            val clean = rawList.map { PluginValidator.normalizeForKind(it) }
            clean.forEach { PluginValidator.validate(it) }
            // Check official ID collision protection note
            checkedList = clean
            statusOk = true
            statusMsg = "✓ 全部 ${clean.size} 个插件通过官方安全与公式校验！"
            val dry = mutableListOf<String>()
            clean.filter { it.kind == "calculator" && it.specialRenderer != "plates" }.forEach { pkg ->
                val vars = pkg.inputs.associate { f -> f.key to (f.defaultValue.toDoubleOrNull() ?: 0.0) }
                pkg.results.take(4).forEach { r ->
                    val v = runCatching { SafeExpr.eval(r.formula, vars) }.getOrNull()
                    dry.add("「${pkg.name}」${r.label} = ${if (v != null) Engine.formatNum(v, r.decimals) else "—"} ${r.unit}")
                }
            }
            dryRunLines = dry
        } catch (e: Exception) {
            checkedList = emptyList()
            statusOk = false
            statusMsg = "✗ 校验未通过：${e.message ?: "JSON 格式错误"}"
            dryRunLines = emptyList()
        }
    }

    LaunchedEffect(Unit) { doValidate() }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.imePadding(),
        title = { Text("插件开发工具台（本地校验）", fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("粘贴插件 JSON（无需写代码，纯数据声明）。点下方模板可一键填入参考写法：", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                HorizontalChipRow {
                    safeSamples.forEach { (lbl, s) ->
                        ChoiceChipSimple(lbl, false, { text = s; doValidate() })
                    }
                }
                SoftTextField(
                    value = text, onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 150.dp, max = 260.dp),
                    singleLine = false, maxLines = 20, shape = RoundedCornerShape(12.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TonalButton(onClick = { doValidate() }, modifier = Modifier.weight(1f)) { Text("重新校验并试运行", fontSize = 12.sp) }
                }
                if (statusMsg.isNotBlank()) {
                    Surface(color = if (statusOk) palette.accentSoft else Color(0xFFFEF2F2), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(statusMsg, color = if (statusOk) palette.accentSoftText else FitRed, fontSize = 12.sp, modifier = Modifier.padding(10.dp), lineHeight = 18.sp)
                    }
                }
                if (dryRunLines.isNotEmpty()) {
                    Text("默认值试算预览：", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    dryRunLines.take(12).forEach { Text("• $it", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                if (checkedList.isNotEmpty()) {
                    Text("待安装：${checkedList.joinToString("、") { it.name }}", fontSize = 11.sp, color = palette.onSurfaceVariant)
                    TonalButton(onClick = { buildPublishBundle() }, enabled = statusOk, modifier = Modifier.fillMaxWidth()) { Text("生成投稿发布包（含审核摘要 / SHA-256）", fontSize = 12.sp) }
                }
                if (publishError.isNotBlank()) {
                    Surface(color = Color(0xFFFEF2F2), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(publishError, color = FitRed, fontSize = 11.5.sp, modifier = Modifier.padding(10.dp), lineHeight = 17.sp)
                    }
                }
                if (submissions.isNotEmpty()) {
                    Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("投稿发布包（${submissions.size} 个插件）", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                            submissions.take(3).forEach { s ->
                                Text("• ${s.name} v${s.version} · ${s.kind} · 审核：${s.reviewLevel}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                                Text("  SHA-256：${s.packageSha256}", fontSize = 9.5.sp, color = palette.onSurfaceVariant)
                                s.checks.take(4).forEach { c -> Text("  ✓ $c", fontSize = 10.sp, color = palette.onSurfaceVariant, lineHeight = 14.sp) }
                                s.warnings.take(3).forEach { w -> Text("  ⚠ $w", fontSize = 10.sp, color = FitRed.copy(alpha = 0.85f), lineHeight = 14.sp) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                TonalButton(onClick = {
                                    clipboard.setText(AnnotatedString(publishJson))
                                    toast("已复制投稿发布包 JSON")
                                }, modifier = Modifier.weight(1f)) { Text("复制 JSON", fontSize = 11.5.sp) }
                                TonalButton(onClick = { exportLauncher.launch("fitlog-plugin-submission.json") }, modifier = Modifier.weight(1f)) { Text("导出 JSON 文件", fontSize = 11.5.sp) }
                            }
                            Text("发布包包含规范化插件 JSON、包 SHA-256 与审核摘要（信任来源/权限/内容检查），可提交到官方市场/仓库审核；未签名社区包需人工审核，本 App 不执行外部代码、不联网提交。", fontSize = 10.sp, color = palette.onSurfaceVariant, lineHeight = 14.sp)
                            Text("作者发布与审核流程：① 校验并试运行 → ② 生成投稿发布包 → ③ 导出 fitlog-plugin-submission.json 提交官方仓库/PR → ④ 维护者用 plugin_market_admin.py validate / publish 审核发布（保留多版本索引，plugins.json 仅下发最新可用版本）→ ⑤ 投诉或问题版本用 takedown 写入 revocations.json，客户端自动停用并提示回滚。", fontSize = 10.sp, color = palette.accentSoftText, lineHeight = 14.sp)
                        }
                    }
                }
                Text("提示：官方 ID 不可被同名第三方插件覆盖；含课表/饮食包会自动避免覆盖你已有同名内容。", fontSize = 10.sp, color = palette.onSurfaceVariant, lineHeight = 14.sp)
            }
        },
        confirmButton = {
            PrimaryButton(
                onClick = {
                    if (!statusOk || checkedList.isEmpty()) return@PrimaryButton
                    var okCount = 0
                    var lastMsg = ""
                    checkedList.forEach { p ->
                        val r = onInstall(p)
                        r.fold({ okCount++; lastMsg = it }, { e -> lastMsg = e.message ?: "安装失败" })
                    }
                    if (okCount == checkedList.size) {
                        toast("成功安装/更新 $okCount 个插件！")
                    } else {
                        statusOk = false
                        statusMsg = "安装完成 $okCount/${checkedList.size} 个；失败原因：$lastMsg"
                    }
                    if (okCount > 0) onDismiss()
                },
                enabled = statusOk && checkedList.isNotEmpty(),
                shape = RoundedCornerShape(12.dp)
            ) { Text("安装到本机测试", fontSize = 12.5.sp) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}
