package com.personal.fitlog.ui.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.coach.AiTargetAdvisor
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.UserProfile
import com.personal.fitlog.reminder.ReminderScheduler
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*

/**
 * V2.10.0 / V2.12.0: standalone AI profile self-assessment (single source of truth for AI-native profile fields).
 * - Basic identity (nickname/height/age/gender/bioGoal/avatar) stays in 个人资料;
 * - Everything here (goals, training, injuries, diet, rhythm, daily activity, sleep, diet context) lives only here;
 * - Body composition (BodyScan) is read automatically, never duplicated;
 * - Bottom shows an explainable AI target suggestion with explicit confirm-before-apply.
 */
@Composable
fun AiAssessmentScreen(
    state: AppState,
    onBack: () -> Unit,
    onSaved: (UserProfile) -> Unit,
    onApplyTargets: (trainKcal: Int, restKcal: Int, trainProtein: Int, restProtein: Int) -> Unit = { _, _, _, _ -> },
    toast: (String) -> Unit
) {
    val p = state.userProfile
    val palette = LocalFitPalette.current
    var selectedGoals by remember {
        mutableStateOf(
            (if (p.goalTypes.isNotEmpty()) p.goalTypes else p.goalType.split("、", "+", ",", "，").map { it.trim() })
                .map { it.trim() }.filter { it.isNotBlank() }.distinct()
        )
    }
    var trainingLevel by remember { mutableStateOf(p.trainingLevel) }
    var weeklyDays by remember { mutableIntStateOf(p.weeklyDays.coerceIn(1, 7)) }
    var trainingPlace by remember { mutableStateOf(p.trainingPlace.ifBlank { "健身房" }) }
    var injuryNote by remember { mutableStateOf(p.injuryNote) }
    var dietPreference by remember { mutableStateOf(p.dietPreference) }
    var bioGoal by remember { mutableStateOf(p.bioGoal) }
    var bedTime by remember { mutableStateOf(p.bedTime) }
    var wakeTime by remember { mutableStateOf(p.wakeTime) }
    var workoutTime by remember { mutableStateOf(p.workoutTime) }
    var mealCount by remember { mutableIntStateOf(p.mealCount.coerceIn(1, 6)) }
    var mealRhythm by remember { mutableStateOf(p.mealRhythmNote) }
    var snack by remember { mutableStateOf(p.eveningSnack) }
    var dailyActivity by remember { mutableStateOf(p.dailyActivity) }
    var sleepQuality by remember { mutableStateOf(p.sleepQuality) }
    var dietContext by remember { mutableStateOf(p.dietContext) }
    var targetWeight by remember { mutableStateOf(p.targetWeightKg?.let { Engine.formatNum(it, 1) } ?: "") }
    var trainingNote by remember { mutableStateOf(p.trainingNote) }
    var err by remember { mutableStateOf("") }
    var showApplyTargets by remember { mutableStateOf(false) }

    fun appendChoice(cur: String, v: String): String {
        if (v == "无") return "无"
        val parts = cur.split("、", "，", ",").map { it.trim() }.filter { it.isNotBlank() && it != "无" }.toMutableList()
        if (parts.contains(v)) parts.remove(v) else parts.add(v)
        return parts.joinToString("、")
    }

    fun previewProfile(): UserProfile = p.copy(
        goalType = selectedGoals.joinToString("、"), goalTypes = selectedGoals, trainingLevel = trainingLevel.trim(),
        weeklyDays = weeklyDays.coerceIn(1, 7), trainingPlace = trainingPlace.trim(),
        injuryNote = injuryNote.trim().take(120), dietPreference = dietPreference.trim().take(120),
        bioGoal = bioGoal.trim().ifBlank { "科学增肌 · 健康减脂" },
        bedTime = bedTime.trim(), wakeTime = wakeTime.trim(), workoutTime = workoutTime.trim(),
        mealCount = mealCount.coerceIn(1, 6), mealRhythmNote = mealRhythm.trim().take(160), eveningSnack = snack.trim().take(30),
        dailyActivity = dailyActivity.trim().take(20), sleepQuality = sleepQuality.trim().take(20),
        dietContext = dietContext.trim().take(20),
        targetWeightKg = targetWeight.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it in 30.0..300.0 },
        trainingNote = trainingNote.trim().take(160)
    )

    val previewState = state.copy(userProfile = previewProfile())
    // V2.14.0: 没填完关键项前不显示任何目标数字（避免用默认值/占位值给出看似正式的建议）
    val missingInputs = remember(previewState, state.bodyScans) { AiTargetAdvisor.missingInputs(previewState) }
    val suggestion = remember(previewState, state.bodyScans) {
        if (missingInputs.isEmpty()) AiTargetAdvisor.suggest(previewState) else null
    }

    if (showApplyTargets && suggestion != null) {
        AlertDialog(
            onDismissRequest = { showApplyTargets = false },
            title = { Text("应用 AI 建议目标？", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("确认后才会写入「每日营养目标」，可随时在 设置中心 → 训练与提醒 → 每日营养目标 手动修改。", fontSize = 12.sp, lineHeight = 18.sp, color = palette.onSurfaceVariant)
                    Spacer(Modifier.height(2.dp))
                    Text("训练日：现在 ${state.settings.trainDayTargetKcal} kcal / 蛋白 ${state.settings.trainDayProteinG}g → 建议 ${suggestion.trainKcal} kcal / 蛋白 ${suggestion.trainProteinG}g", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, lineHeight = 18.sp)
                    Text("休息日：现在 ${state.settings.restDayTargetKcal} kcal / 蛋白 ${state.settings.restDayProteinG}g → 建议 ${suggestion.restKcal} kcal / 蛋白 ${suggestion.restProteinG}g", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, lineHeight = 18.sp)
                    Text(suggestion.mealDistribution, fontSize = 11.sp, lineHeight = 16.sp, color = palette.onSurfaceVariant)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onApplyTargets(suggestion.trainKcal, suggestion.restKcal, suggestion.trainProteinG, suggestion.restProteinG)
                    showApplyTargets = false
                    toast("已应用 AI 建议目标（训练日 ${suggestion.trainKcal}kcal / 休息日 ${suggestion.restKcal}kcal）")
                }) { Text("确认应用") }
            },
            dismissButton = { TextButton(onClick = { showApplyTargets = false }) { Text("先不应用") } }
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Surface(color = palette.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = palette.onSurface)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("AI 个人评估", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                    Text("唯一完整画像入口 · AI 私教/识菜/离线速评会明确引用 · 基础身份在个人资料修改", fontSize = 11.sp, color = palette.onSurfaceVariant)
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(color = palette.accentSoft, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        if (p.assessmentDone) "已完善画像 · 可随时更新" else "还没有完善画像 · 完成后 AI 回答会明确写「参考了你的…」",
                        fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "这里集中维护训练目标、经验、场地、伤病、饮食偏好、作息与餐次节律；昵称/身高/年龄/头像等基础资料在「个人资料」修改，身体体测表自动读取，均不重复填写。",
                        fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp
                    )
                }
            }

            SectionCard(contentPadding = PaddingValues(14.dp)) {
                SectionTitle("1. 你的目标与训练基础")
                Text("主要目标 *（可多选，如 减脂+增肌 = 身体重组）", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                HorizontalChipRow(modifier = Modifier.padding(vertical = 4.dp)) {
                    listOf("减脂", "增肌", "塑形", "力量", "体态", "健康").forEach { g ->
                        val selected = selectedGoals.contains(g)
                        ChoiceChipSimple(g, selected, {
                            selectedGoals = if (selected) selectedGoals - g else (selectedGoals + g).distinct()
                        })
                    }
                }
                if (selectedGoals.contains("减脂") && selectedGoals.contains("增肌")) {
                    Surface(color = palette.accentSoft, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                        Text("已识别为「减脂+增肌（身体重组）」：AI 建议会按接近维持热量 + 高蛋白 + 力量训练处理，不套用大幅减脂缺口或大幅增肌盈余；进度较慢，重点看腰围、体脂与力量趋势。", fontSize = 11.5.sp, color = palette.accentSoftText, lineHeight = 15.sp, modifier = Modifier.padding(9.dp))
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("训练经验 *", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                HorizontalChipRow(modifier = Modifier.padding(vertical = 4.dp)) {
                    listOf("新手", "有基础", "进阶").forEach { lv ->
                        ChoiceChipSimple(lv, trainingLevel == lv, { trainingLevel = if (trainingLevel == lv) "" else lv })
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("每周可训练天数", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                HorizontalChipRow(modifier = Modifier.padding(vertical = 4.dp)) {
                    listOf(2, 3, 4, 5, 6).forEach { n ->
                        ChoiceChipSimple("$n 天", weeklyDays == n, { weeklyDays = n })
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("训练场地 / 器械", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                HorizontalChipRow(modifier = Modifier.padding(vertical = 4.dp)) {
                    listOf("健身房", "居家哑铃", "居家徒手", "混合").forEach { pl ->
                        ChoiceChipSimple(pl, trainingPlace == pl, { trainingPlace = pl })
                    }
                }
                Spacer(Modifier.height(6.dp))
                SoftTextField(
                    value = bioGoal, onValueChange = { bioGoal = it.take(80) },
                    label = { Text("目标补充（选填，如 想改善圆肩/腰腹）") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                SoftTextField(
                    value = trainingNote, onValueChange = { trainingNote = it.take(160) },
                    label = { Text("训练偏好 / 备注（选填，如 不喜欢波比跳、右膝旧伤）") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            }

            SectionCard(contentPadding = PaddingValues(14.dp)) {
                SectionTitle("2. 身体限制与饮食偏好", subtitle = "让 AI 避开不适合你的动作与食物；身体体测表会自动读取")
                Text("伤病 / 不适 / 医生限制 *（可多选或补充）", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                HorizontalChipRow(modifier = Modifier.padding(vertical = 4.dp)) {
                    listOf("无", "膝", "腰", "肩", "其他").forEach { v ->
                        val selected = if (v == "无") injuryNote.trim() == "无" else injuryNote.split("、", "，", ",").any { it.trim() == v }
                        ChoiceChipSimple(v, selected, { injuryNote = if (v == "无") "无" else appendChoice(injuryNote, v) })
                    }
                }
                SoftTextField(
                    value = injuryNote, onValueChange = { injuryNote = it.take(120) },
                    label = { Text("伤病补充（如 右膝深蹲不适 / 无）") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text("饮食偏好 / 限制 *（可多选或补充）", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                HorizontalChipRow(modifier = Modifier.padding(vertical = 4.dp)) {
                    listOf("无", "乳糖不耐", "不吃海鲜", "素食", "控糖", "不吃辣").forEach { v ->
                        val selected = if (v == "无") dietPreference.trim() == "无" else dietPreference.split("、", "，", ",").any { it.trim() == v }
                        ChoiceChipSimple(v, selected, { dietPreference = if (v == "无") "无" else appendChoice(dietPreference, v) })
                    }
                }
                SoftTextField(
                    value = dietPreference, onValueChange = { dietPreference = it.take(120) },
                    label = { Text("饮食偏好补充（如 乳糖不耐 / 不吃香菜）") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            }

            SectionCard(contentPadding = PaddingValues(14.dp)) {
                SectionTitle("3. 作息与饮食节律", subtitle = "跨天作息也可以直接填，如 02:00 睡、11:00 起")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftTextField(value = bedTime, onValueChange = { bedTime = it.take(5) }, label = { Text("通常入睡 HH:mm") }, singleLine = true, modifier = Modifier.weight(1f))
                    SoftTextField(value = wakeTime, onValueChange = { wakeTime = it.take(5) }, label = { Text("通常起床 HH:mm") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                SoftTextField(value = workoutTime, onValueChange = { workoutTime = it.take(5) }, label = { Text("通常训练 HH:mm") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text("每天通常吃几顿正餐？", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                HorizontalChipRow(modifier = Modifier.padding(vertical = 4.dp)) {
                    listOf(1, 2, 3, 4, 5).forEach { n ->
                        ChoiceChipSimple(if (n == 5) "5 餐+" else "$n 餐", if (n == 5) mealCount >= 5 else mealCount == n, { mealCount = n })
                    }
                }
                Text("晚间 / 夜宵习惯 *", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                HorizontalChipRow(modifier = Modifier.padding(vertical = 4.dp)) {
                    listOf("不吃夜宵", "偶尔水果", "水果", "少量零食", "水果+零食", "看情况").forEach { lbl ->
                        ChoiceChipSimple(lbl, snack == lbl, { snack = if (snack == lbl) "" else lbl })
                    }
                }
                SoftTextField(
                    value = mealRhythm, onValueChange = { mealRhythm = it.take(120) },
                    label = { Text("进餐时间 / 加餐习惯（选填）") },
                    placeholder = { Text("如 12:00 午餐、19:30 晚餐、22:30 水果或少量零食") },
                    modifier = Modifier.fillMaxWidth(), maxLines = 2
                )
            }

            SectionCard(contentPadding = PaddingValues(14.dp)) {
                SectionTitle("4. 日常活动、睡眠与饮食场景", subtitle = "用于 AI 目标热量/蛋白估算，请填完（下方三项均为必选）")
                Text("日常活动量 *", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                HorizontalChipRow(modifier = Modifier.padding(vertical = 4.dp)) {
                    listOf("久坐办公", "轻度走动", "经常站立或走动", "体力工作").forEach { a ->
                        ChoiceChipSimple(a, dailyActivity == a, { dailyActivity = if (dailyActivity == a) "" else a })
                    }
                }
                Text("睡眠质量 *", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                HorizontalChipRow(modifier = Modifier.padding(vertical = 4.dp)) {
                    listOf("很好", "一般", "容易醒", "经常熬夜").forEach { q ->
                        ChoiceChipSimple(q, sleepQuality == q, { sleepQuality = if (sleepQuality == q) "" else q })
                    }
                }
                Text("饮食场景 *", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                HorizontalChipRow(modifier = Modifier.padding(vertical = 4.dp)) {
                    listOf("自己做饭", "食堂为主", "外卖为主", "混合").forEach { c ->
                        ChoiceChipSimple(c, dietContext == c, { dietContext = if (dietContext == c) "" else c })
                    }
                }
                Spacer(Modifier.height(4.dp))
                SoftTextField(
                    value = targetWeight, onValueChange = { v -> targetWeight = v.filter { it.isDigit() || it == '.' }.take(5) },
                    label = { Text("目标体重 kg（选填，如 68.5）") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth()
                )
            }

            SectionCard(contentPadding = PaddingValues(14.dp)) {
                val scans = state.bodyScans.sortedByDescending { it.date }
                val latest = scans.firstOrNull()
                SectionTitle("5. 身体状态数据（自动读取，无需重复填写）")
                if (latest == null) {
                    Text("还没有体测记录。可到「身体数据与体测」录入体重/体脂/骨骼肌/内脏脂肪等，AI 会自动读取最近 8 次体测并结合本画像分析。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                } else {
                    val parts = buildList {
                        latest.weightKg?.let { add("体重 ${Engine.formatNum(it, 1)}kg") }
                        latest.bodyFatPct?.let { add("体脂 ${Engine.formatNum(it, 1)}%") }
                        latest.skeletalMuscleKg?.let { add("骨骼肌 ${Engine.formatNum(it, 1)}kg") }
                        latest.visceralFat?.let { add("内脏脂肪 ${Engine.formatNum(it, 1)}") }
                        latest.bmrKcal?.let { add("BMR ${it.toInt()}kcal") }
                        latest.waistCm?.let { add("腰围 ${Engine.formatNum(it, 1)}cm") }
                    }
                    Text("最近体测（${latest.date}）：" + parts.joinToString(" · ").ifBlank { "已记录" }, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, lineHeight = 17.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("已保存共 ${scans.size} 次体测；AI 会自动读取最近 8 次完整指标（体重/体脂/骨骼肌/肌肉量/内脏脂肪/水分/无机盐/蛋白/BMR/腰臀比/健康评分）。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                }
            }

            // V2.14.0: gated AI target suggestion — only shown after required assessment inputs are complete
            SectionCard(contentPadding = PaddingValues(14.dp)) {
                SectionTitle("6. AI 建议每日目标（预览，确认后才应用）", subtitle = "填完上方所有必填项后自动生成；可解释、可手动覆盖")
                val sg = suggestion
                if (sg == null) {
                    Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("还没填完，暂不显示建议数字", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                            Text("还需要补充：", fontSize = 11.sp, color = palette.onSurfaceVariant)
                            missingInputs.forEach { m -> Text("• $m", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp) }
                            Text("补齐后这里会自动出现训练日/休息日热量与蛋白质建议，仍需要你确认才会写入。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                        }
                    }
                } else {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(color = palette.accentSoft, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("训练日", fontSize = 11.sp, color = palette.accentSoftText, fontWeight = FontWeight.Bold)
                                Text("${sg.trainKcal} kcal", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                                Text("蛋白 ${sg.trainProteinG} g", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                            }
                        }
                        Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("休息日", fontSize = 11.sp, color = palette.onSurfaceVariant, fontWeight = FontWeight.Bold)
                                Text("${sg.restKcal} kcal", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                                Text("蛋白 ${sg.restProteinG} g", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(sg.mealDistribution, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, lineHeight = 17.sp)
                    Spacer(Modifier.height(5.dp))
                    sg.basis.forEach { b ->
                        Text("• $b", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.sp)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(sg.safetyNote, fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "当前设置：训练日 ${state.settings.trainDayTargetKcal} kcal / 蛋白 ${state.settings.trainDayProteinG}g；休息日 ${state.settings.restDayTargetKcal} kcal / 蛋白 ${state.settings.restDayProteinG}g",
                        fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    TonalButton(
                        onClick = { showApplyTargets = true },
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        containerColor = palette.accentSoft, contentColor = palette.accentSoftText
                    ) { Text("预览差异并应用 AI 建议目标 ›", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                }
            }

            if (err.isNotBlank()) {
                Surface(color = FitRed.copy(alpha = 0.08f), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(err, color = FitRed, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        Surface(color = palette.surface, shadowElevation = 6.dp) {
            Column {
                HorizontalDivider(color = palette.outline.copy(alpha = 0.5f))
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TonalButton(onClick = onBack, modifier = Modifier.weight(0.8f).height(46.dp)) { Text("稍后再说", fontSize = 13.sp) }
                    PrimaryButton(
                        onClick = {
                            if (!ReminderScheduler.isValidHm(bedTime) || !ReminderScheduler.isValidHm(wakeTime) || !ReminderScheduler.isValidHm(workoutTime)) {
                                err = "入睡 / 起床 / 训练时间请按 HH:mm 格式填写（如 02:00 / 11:00 / 17:30）"
                            } else {
                                val tw = targetWeight.trim().toDoubleOrNull()
                                if (targetWeight.isNotBlank() && (tw == null || tw !in 30.0..300.0)) {
                                    err = "目标体重请填写 30~300 kg，或留空"
                                } else if (missingInputs.isNotEmpty()) {
                                    err = "还有必填项未完成：${missingInputs.joinToString("、")}。填完后再保存，避免把不完整画像标成「已完善」。"
                                } else {
                                    val updated = previewProfile().copy(assessmentDone = true, assessmentUpdatedAtMs = System.currentTimeMillis())
                                    onSaved(updated)
                                    toast("AI 个人评估已保存：AI 私教、识菜与离线速评会自动引用")
                                    onBack()
                                }
                            }
                        },
                        modifier = Modifier.weight(1.4f).height(46.dp), shape = RoundedCornerShape(12.dp)
                    ) { Text(if (p.assessmentDone) "更新 AI 画像" else "保存 AI 画像", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}
