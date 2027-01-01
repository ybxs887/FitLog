package com.personal.fitlog.ui.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.core.Engine
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.UserProfile
import com.personal.fitlog.reminder.ReminderScheduler
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.*

/**
 * V2.10.0: standalone AI profile self-assessment ("像付费 App 的入门问卷").
 * Saves structured UserProfile fields; AI coach / meal analyzer / offline planner cite these fields.
 * Body composition table (BodyScan) is read automatically and is NOT duplicated here.
 */
@Composable
fun AiAssessmentScreen(
    state: AppState,
    onBack: () -> Unit,
    onSaved: (UserProfile) -> Unit,
    toast: (String) -> Unit
) {
    val p = state.userProfile
    val palette = LocalFitPalette.current
    var goalType by remember { mutableStateOf(p.goalType) }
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
    var err by remember { mutableStateOf("") }

    fun appendChoice(cur: String, v: String): String {
        if (v == "无") return "无"
        val parts = cur.split("、", "，", ",").map { it.trim() }.filter { it.isNotBlank() && it != "无" }.toMutableList()
        if (parts.contains(v)) parts.remove(v) else parts.add(v)
        return parts.joinToString("、")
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
                    Text("2 分钟完善画像 · AI 私教 / 识菜 / 离线速评会明确引用你的节律与目标", fontSize = 11.sp, color = palette.onSurfaceVariant)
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
                        "例如：每日 2 餐 + 晚间水果/零食、02:00 入睡 / 11:00 起床、居家哑铃每周 3 练、膝/腰/肩注意、乳糖不耐。AI 不会硬套早睡早起或一日三餐。",
                        fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp
                    )
                }
            }

            SectionCard(contentPadding = PaddingValues(14.dp)) {
                SectionTitle("1. 你的目标与训练基础")
                Text("主要目标", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                HorizontalChipRow(modifier = Modifier.padding(vertical = 4.dp)) {
                    listOf("减脂", "增肌", "塑形", "力量", "体态", "健康").forEach { g ->
                        ChoiceChipSimple(g, goalType == g, { goalType = if (goalType == g) "" else g })
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("训练经验", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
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
            }

            SectionCard(contentPadding = PaddingValues(14.dp)) {
                SectionTitle("2. 身体限制与饮食偏好", subtitle = "让 AI 避开不适合你的动作与食物；身体体测表会自动读取")
                Text("伤病 / 不适 / 医生限制（可多选或补充）", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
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
                Text("饮食偏好 / 限制（可多选或补充）", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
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
                Text("晚间 / 夜宵习惯", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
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
                val scans = state.bodyScans.sortedByDescending { it.date }
                val latest = scans.firstOrNull()
                SectionTitle("4. 身体状态数据（自动读取，无需重复填写）")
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
                    Text("已保存共 ${scans.size} 次体测；AI 会自动读取最近 8 次的完整指标（体重/体脂/骨骼肌/肌肉量/内脏脂肪/水分/无机盐/蛋白/BMR/腰臀比/健康评分），无需在这里重复填写。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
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
                                val updated = p.copy(
                                    goalType = goalType.trim(), trainingLevel = trainingLevel.trim(),
                                    weeklyDays = weeklyDays.coerceIn(1, 7), trainingPlace = trainingPlace.trim(),
                                    injuryNote = injuryNote.trim().take(120), dietPreference = dietPreference.trim().take(120),
                                    bioGoal = bioGoal.trim().ifBlank { "科学增肌 · 健康减脂" },
                                    bedTime = bedTime.trim(), wakeTime = wakeTime.trim(), workoutTime = workoutTime.trim(),
                                    mealCount = mealCount.coerceIn(1, 6), mealRhythmNote = mealRhythm.trim().take(160), eveningSnack = snack.trim().take(30),
                                    assessmentDone = true, assessmentUpdatedAtMs = System.currentTimeMillis()
                                )
                                onSaved(updated)
                                toast("AI 个人画像已保存：AI 私教、识菜与离线速评会自动引用")
                                onBack()
                            }
                        },
                        modifier = Modifier.weight(1.4f).height(46.dp), shape = RoundedCornerShape(12.dp)
                    ) { Text(if (p.assessmentDone) "更新 AI 画像" else "保存 AI 画像", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}
