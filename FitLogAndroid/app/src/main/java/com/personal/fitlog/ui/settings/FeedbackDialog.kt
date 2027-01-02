package com.personal.fitlog.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.personal.fitlog.FitApplication
import com.personal.fitlog.data.FeedbackClient
import com.personal.fitlog.model.AppState
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.LocalFitPalette
import com.personal.fitlog.ui.theme.FitRed
import kotlinx.coroutines.launch

/**
 * V2.19.0: in-app feedback dialog (problem report / feature request / content correction).
 * Reaches author server without needing WeChat; optional contact for reply; no sensitive data attached.
 */
@Composable
fun FeedbackDialog(
    state: AppState,
    app: FitApplication,
    appVersion: String,
    onDismiss: () -> Unit,
    toast: (String) -> Unit
) {
    val palette = LocalFitPalette.current
    val scope = rememberCoroutineScope()
    val categories = listOf("功能异常", "使用体验", "内容/专业问题", "新功能建议", "其他")
    var category by remember { mutableStateOf(categories.first()) }
    var content by remember { mutableStateOf("") }
    var contact by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var doneMsg by remember { mutableStateOf("") }
    val canSubmit = !busy && content.trim().length in 2..2000

    Dialog(onDismissRequest = { if (!busy) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        SafeDialogFrame(maxHeightFraction = 0.9f, widthFraction = 0.94f, shape = RoundedCornerShape(24.dp), color = palette.surface) {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("💬 问题反馈与建议", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                        Text("直接发给作者，不需要加微信；可匿名，只用于改进 FitLog", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                    }
                    TextButton(onClick = { if (!busy) onDismiss() }) { Text("关闭", fontSize = 12.5.sp, color = palette.onSurfaceVariant) }
                }
                if (doneMsg.isNotBlank()) {
                    Surface(color = palette.accentSoft, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("✅", fontSize = 30.sp)
                            Text("反馈已提交", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = palette.accentSoftText)
                            Text(doneMsg, fontSize = 12.5.sp, color = palette.onSurface, textAlign = TextAlign.Center, lineHeight = 18.sp)
                            Text("谢谢你的反馈，作者会尽快查看；如果是严重问题可以补充联系方式方便回复。", fontSize = 11.5.sp, color = palette.onSurfaceVariant, textAlign = TextAlign.Center, lineHeight = 17.sp)
                            PrimaryButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(12.dp)) { Text("完成", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold) }
                        }
                    }
                    return@SafeDialogFrame
                }
                Text("反馈类型", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                HorizontalChipRow {
                    categories.forEach { c -> ChoiceChipSimple(c, category == c, { category = c }) }
                }
                SoftTextField(
                    value = content,
                    onValueChange = { if (it.length <= 2000) { content = it; error = "" } },
                    label = { Text("请描述遇到的问题或想要的功能（2~2000 字）") },
                    modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 8
                )
                Text("${content.trim().length}/2000", fontSize = 10.5.sp, color = palette.onSurfaceVariant, modifier = Modifier.align(Alignment.End))
                SoftTextField(
                    value = contact,
                    onValueChange = { if (it.length <= 80) contact = it },
                    label = { Text("联系方式（选填：微信 / 邮箱 / QQ，方便作者回复）") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), maxLines = 1
                )
                Surface(color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "隐私说明：只发送你填写的文字、可选联系方式、App 版本号、设备型号与随机安装标识（用于防刷）；不会上传你的 API Key、训练、饮食、健康、经期或照片。请不要在反馈里填写密码或 API Key。",
                        fontSize = 10.5.sp, color = palette.onSurfaceVariant, lineHeight = 15.5.sp, modifier = Modifier.padding(10.dp)
                    )
                }
                if (error.isNotBlank()) Text(error, fontSize = 11.5.sp, color = FitRed, lineHeight = 16.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("v$appVersion · 仅本机数据，不上传历史", fontSize = 10.5.sp, color = palette.onSurfaceVariant, modifier = Modifier.weight(1f))
                    TonalButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.height(44.dp)) { Text("取消", fontSize = 12.5.sp) }
                    PrimaryButton(
                        onClick = {
                            if (!canSubmit) return@PrimaryButton
                            busy = true; error = ""
                            val iid = app.repo.ensureTrialInstallId()
                            scope.launch {
                                val (ok, msg) = FeedbackClient.submit(
                                    settings = app.repo.state.value.settings,
                                    installId = iid,
                                    category = category,
                                    content = content,
                                    contact = contact,
                                    appVersion = appVersion,
                                    page = "app_settings"
                                )
                                busy = false
                                if (ok) {
                                    doneMsg = msg
                                    toast("反馈已提交，谢谢！")
                                } else {
                                    error = msg
                                }
                            }
                        },
                        enabled = canSubmit,
                        modifier = Modifier.height(44.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text(if (busy) "提交中…" else "提交反馈", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                }
                Text("提交即表示同意作者仅将反馈用于排查问题和改进产品；如需删除反馈可再提交一条说明。", fontSize = 10.sp, color = palette.onSurfaceVariant, lineHeight = 14.5.sp)
            }
        }
    }
}
