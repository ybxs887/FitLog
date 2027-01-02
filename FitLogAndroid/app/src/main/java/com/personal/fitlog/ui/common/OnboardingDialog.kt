package com.personal.fitlog.ui.common

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.personal.fitlog.ui.theme.*
import androidx.compose.ui.text.style.TextOverflow

@Composable
fun OnboardingDialog(
    initialProfile: com.personal.fitlog.model.UserProfile? = null,
    initialWeightKg: Double? = null,
    replay: Boolean = false,
    onCancel: (() -> Unit)? = null,
    onComplete: (
        mode: String, nickname: String, heightCm: Double, age: Int, gender: String, weightKg: Double?,
        bedTime: String, wakeTime: String, workoutTime: String, mealCount: Int, mealRhythmNote: String, eveningSnack: String
    ) -> Unit
) {
    fun numText(v: Double): String = if (v == v.toInt().toDouble()) v.toInt().toString() else String.format(java.util.Locale.US, "%.1f", v)
    var nickname by remember { mutableStateOf(initialProfile?.nickname.orEmpty()) }
    var height by remember { mutableStateOf(initialProfile?.heightCm?.let { numText(it) } ?: "170") }
    var weight by remember { mutableStateOf(initialWeightKg?.let { numText(it) } ?: "") }
    var age by remember { mutableStateOf((initialProfile?.age ?: 25).toString()) }
    var gender by remember { mutableStateOf(initialProfile?.gender?.takeIf { it == "male" || it == "female" } ?: "male") }
    var mode by remember { mutableStateOf("clean") }
    var bedTime by remember { mutableStateOf(initialProfile?.bedTime ?: "02:00") }
    var wakeTime by remember { mutableStateOf(initialProfile?.wakeTime ?: "11:00") }
    var workoutTime by remember { mutableStateOf(initialProfile?.workoutTime ?: "17:30") }
    var mealCount by remember { mutableStateOf(initialProfile?.mealCount ?: 3) }
    var mealRhythmNote by remember { mutableStateOf(initialProfile?.mealRhythmNote.orEmpty()) }
    var eveningSnack by remember { mutableStateOf(initialProfile?.eveningSnack.orEmpty()) }
    var err by remember { mutableStateOf("") }
    val palette = LocalFitPalette.current

    // In-Activity full-screen layer (NOT an android.app.Dialog window) so WindowInsets (navigationBars/systemBars/ime)
    // always match the main Activity window on Samsung, Xiaomi/HyperOS, Huawei in 3-button or gesture navigation.
    androidx.activity.compose.BackHandler(enabled = true) { if (replay) onCancel?.invoke() }
    Surface(modifier = Modifier.fillMaxSize().background(palette.background).systemBarsPadding(), color = palette.background) {
        Column(modifier = Modifier.fillMaxSize().imePadding()) {
                // Scrollable welcoming content
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
                ) {
                    Spacer(Modifier.height(14.dp))
                    if (replay && onCancel != null) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { onCancel() }, contentPadding = PaddingValues(0.dp)) { Text("关闭引导", fontSize = 12.sp, color = palette.accentSoftText) }
                        }
                        Spacer(Modifier.height(2.dp))
                    }
                    Surface(
                        modifier = Modifier.size(56.dp),
                        shape = RoundedCornerShape(18.dp),
                        color = palette.accentSoft
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.FitnessCenter, contentDescription = null, tint = palette.accentSoftText, modifier = Modifier.size(30.dp))
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Text(if (replay) "新手引导与基础资料" else "欢迎使用 FitLog", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    Spacer(Modifier.height(8.dp))
                    Text(if (replay) "重新查看新手引导并更新基础资料与作息节律；不会清空训练、饮食、课表或 AI 设置。" else "记录训练、饮食与体测，一键给教练做汇报。\n训练与体测记录默认保存在本机。", fontSize = 14.sp, color = palette.onSurfaceVariant, lineHeight = 22.sp)

                    Spacer(Modifier.height(30.dp))
                    Text("你的基本资料", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    Spacer(Modifier.height(12.dp))

                    SoftTextField(
                        value = nickname, onValueChange = { nickname = it },
                        label = { Text("昵称") }, placeholder = { Text("怎么称呼你？例如 阿杰 / 小林", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true, shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SoftTextField(
                            value = height, onValueChange = { height = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("身高 cm") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)
                        )
                        SoftTextField(
                            value = age, onValueChange = { age = it.filter { c -> c.isDigit() } },
                            label = { Text("年龄") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    SoftTextField(
                        value = weight, onValueChange = { weight = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("当前体重 kg（选填）") }, placeholder = { Text("填写后热量与蛋白估算更精准", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf("male" to "男生", "female" to "女生").forEach { (k, lbl) ->
                            val sel = gender == k
                            Surface(
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { gender = k },
                                color = if (sel) palette.buttonBg else palette.surface,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    lbl,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (sel) palette.buttonText else palette.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 12.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(26.dp))
                    Text("你的作息与饮食节律", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text("AI 会参考这些信息安排训练与给出饮食建议，不会硬套“早睡早起/一日三餐”。例如：02:00 睡、11:00 起、只吃午餐和晚餐、晚上吃点水果或零食。之后可在「我的 → 编辑资料」修改。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SoftTextField(
                            value = bedTime, onValueChange = { bedTime = it.take(5) },
                            label = { Text("通常入睡 HH:mm") }, placeholder = { Text("02:00") }, singleLine = true,
                            shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)
                        )
                        SoftTextField(
                            value = wakeTime, onValueChange = { wakeTime = it.take(5) },
                            label = { Text("通常起床 HH:mm") }, placeholder = { Text("11:00") }, singleLine = true,
                            shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    SoftTextField(
                        value = workoutTime, onValueChange = { workoutTime = it.take(5) },
                        label = { Text("通常训练时间 HH:mm（选填）") }, placeholder = { Text("17:30") }, singleLine = true,
                        shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("每天通常吃几顿正餐？", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(2 to "2 餐", 3 to "3 餐", 4 to "4 餐及以上").forEach { (n, lbl) ->
                            val sel = if (n == 4) mealCount >= 4 else mealCount == n
                            Surface(
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { mealCount = n },
                                color = if (sel) palette.buttonBg else palette.surface,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(lbl, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (sel) palette.buttonText else palette.onSurfaceVariant, modifier = Modifier.padding(vertical = 11.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("晚间/夜宵习惯（可多选感觉最接近的一项）", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                    Spacer(Modifier.height(6.dp))
                    HorizontalChipRow {
                        listOf("不吃夜宵", "偶尔水果", "水果", "少量零食", "水果+零食", "看情况").forEach { lbl ->
                            ChoiceChipSimple(lbl, eveningSnack == lbl, { eveningSnack = if (eveningSnack == lbl) "" else lbl })
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SoftTextField(
                        value = mealRhythmNote, onValueChange = { mealRhythmNote = it.take(120) },
                        label = { Text("进餐时间 / 加餐习惯（选填）") },
                        placeholder = { Text("如 12:00 午餐、19:30 晚餐、22:30 水果或少量零食") },
                        shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(), maxLines = 2
                    )
                    if (err.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(err, fontSize = 12.sp, color = com.personal.fitlog.ui.theme.FitRed)
                    }

                    if (!replay) {
                    Spacer(Modifier.height(28.dp))
                    Text("初始训练日模板", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text("不含任何他人的身体数据或训练记录，只选择适合你的课表结构", fontSize = 12.sp, color = palette.onSurfaceVariant)

                    val modes = listOf(
                        Triple("clean", "新手推拉腿 A/B/C", "上肢推 / 上肢拉 / 下肢腿臀，从轻起步打基础"),
                        Triple("templates_only", "经典四分化 A/B/C/D", "背+后束 / 腿 / 胸+肩 / 体能核心，含两阶段进阶")
                    )
                    Spacer(Modifier.height(10.dp))
                    modes.forEach { (k, title, desc) ->
                        val sel = mode == k
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(16.dp)).clickable { mode = k },
                            color = if (sel) palette.surface else palette.surfaceAlt,
                            border = if (sel) BorderStroke(1.5.dp, palette.accent) else null,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(
                                    selected = sel, onClick = { mode = k },
                                    colors = RadioButtonDefaults.colors(selectedColor = palette.accent)
                                )
                                Spacer(Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                                    Spacer(Modifier.height(3.dp))
                                    Text(desc, fontSize = 12.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                                }
                            }
                        }
                    }
                    Text("开启后会按你的身高、体重、年龄与性别自动估算基础代谢和每日参考目标，之后随时可在「我的」修改。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                    Spacer(Modifier.height(20.dp))
                    } else {
                        Spacer(Modifier.height(28.dp))
                        Text("训练日模板", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                        Spacer(Modifier.height(4.dp))
                        Text("重新查看新手引导不会改动你现有的训练日模板、历史训练、饮食记录或 AI 设置。如需更换模板，请到「训练 → 训练日」或首页新手模板入口操作；如想调整目标/经验/伤病等画像，请到「我的 → AI 中心 → AI 个人评估」。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                        Spacer(Modifier.height(20.dp))
                    }
                }

                // Fixed bottom CTA
                Surface(color = palette.background, modifier = Modifier.navigationBarsPadding()) {
                    Button(
                        onClick = {
                            val hm = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")
                            if (!hm.matches(bedTime.trim()) || !hm.matches(wakeTime.trim()) || !hm.matches(workoutTime.trim())) {
                                err = "作息时间请按 HH:mm 格式填写，例如 02:00 / 11:00 / 17:30"
                            } else {
                                err = ""
                                onComplete(
                                    mode,
                                    nickname.trim().ifBlank { "朋友" },
                                    height.toDoubleOrNull() ?: 170.0,
                                    age.toIntOrNull() ?: 25,
                                    gender,
                                    weight.toDoubleOrNull()?.takeIf { it in 25.0..250.0 },
                                    bedTime.trim(), wakeTime.trim(), workoutTime.trim(),
                                    mealCount, mealRhythmNote.trim(), eveningSnack
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).heightIn(min = 52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.buttonBg, contentColor = palette.buttonText)
                    ) { Text(if (replay) "保存基础资料并返回" else "开启我的 FitLog", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
    }
}
