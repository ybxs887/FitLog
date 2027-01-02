package com.personal.fitlog.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.personal.fitlog.FitApplication
import com.personal.fitlog.data.FeedbackClient
import com.personal.fitlog.data.FeedbackImagePrep
import com.personal.fitlog.model.AppState
import com.personal.fitlog.ui.common.*
import com.personal.fitlog.ui.theme.FitRed
import com.personal.fitlog.ui.theme.LocalFitPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * V2.19.x: in-app feedback dialog (problem report / feature request / content correction).
 * Reaches author server without needing WeChat; optional contact for reply; optional up to 3 compressed screenshots
 * (only sent when the user explicitly attaches them); no 模型密钥 or health/training/diet history is attached.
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val categories = listOf("功能异常", "使用体验", "内容/专业问题", "新功能建议", "其他")
    var category by remember { mutableStateOf(categories.first()) }
    var content by remember { mutableStateOf("") }
    var contact by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var preparing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var doneMsg by remember { mutableStateOf("") }
    var showPrivacy by remember { mutableStateOf(false) }
    val pickedImages = remember { mutableStateListOf<FeedbackImagePrep.Prepared>() }
    val canSubmit = !busy && !preparing && content.trim().length in 2..2000

    val pickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && pickedImages.size < FeedbackImagePrep.MAX_IMAGES) {
            preparing = true; error = ""
            scope.launch {
                val prepared = withContext(Dispatchers.IO) {
                    runCatching { FeedbackImagePrep.prepare(context, uri) }.getOrNull()
                }
                preparing = false
                if (prepared != null) pickedImages.add(prepared) else error = "图片读取失败，换一张截图试试"
            }
        }
    }

    Dialog(onDismissRequest = { if (!busy) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        SafeDialogFrame(maxHeightFraction = 0.92f, widthFraction = 0.94f, shape = RoundedCornerShape(24.dp), color = palette.surface) {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("问题反馈与建议", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                        Text("直接发给作者，不需要加微信；可匿名，只用于改进 FitLog", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                    }
                    TextButton(onClick = { if (!busy) onDismiss() }) { Text("关闭", fontSize = 12.5.sp, color = palette.onSurfaceVariant) }
                }
                if (doneMsg.isNotBlank()) {
                    Surface(color = palette.accentSoft, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = palette.accent, modifier = Modifier.size(36.dp))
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
                Text("${content.trim().length}/2000", fontSize = 11.5.sp, color = palette.onSurfaceVariant, modifier = Modifier.align(Alignment.End))
                SoftTextField(
                    value = contact,
                    onValueChange = { if (it.length <= 80) contact = it },
                    label = { Text("联系方式（选填：微信 / 邮箱 / QQ，方便作者回复）") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), maxLines = 1
                )

                // Optional screenshot attachments (problem reports are much easier to act on with a screenshot).
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("截图（选填，最多 ${FeedbackImagePrep.MAX_IMAGES} 张）", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, modifier = Modifier.weight(1f))
                    Text("${pickedImages.size}/${FeedbackImagePrep.MAX_IMAGES}", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    pickedImages.forEachIndexed { idx, img ->
                        Box(modifier = Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)).background(palette.surfaceAlt)) {
                            Image(
                                bitmap = img.thumbnail.asImageBitmap(),
                                contentDescription = "已添加的截图 ${idx + 1}",
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Box(
                                modifier = Modifier.align(Alignment.TopEnd).size(24.dp).clip(CircleShape)
                                    .background(Color(0x99000000))
                                    .clickable(enabled = !busy) { pickedImages.removeAt(idx) },
                                contentAlignment = Alignment.Center
                            ) { Text("×", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                    if (pickedImages.size < FeedbackImagePrep.MAX_IMAGES) {
                        Surface(
                            modifier = Modifier.size(72.dp).clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = !busy && !preparing) {
                                    error = ""
                                    pickLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                            color = palette.surfaceAlt, shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, palette.outline)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                if (preparing) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = palette.accent)
                                } else {
                                    Icon(Icons.Default.Add, contentDescription = "添加截图", tint = palette.accentSoftText, modifier = Modifier.size(22.dp))
                                    Text("添加截图", fontSize = 11.sp, color = palette.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                // V2.26: privacy details are one tap away instead of a wall of text above the submit row.
                Surface(
                    color = palette.surfaceAlt, shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { showPrivacy = !showPrivacy }
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("会发送什么？安全吗？", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.onSurface, modifier = Modifier.weight(1f))
                            Text(if (showPrivacy) "收起 ▴" else "展开 ▾", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText)
                        }
                        if (showPrivacy) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "只发送你填写的文字、可选联系方式、版本号、设备型号、随机安装标识（防刷）以及你主动附加的截图（压缩到约 1280px 并移除位置等元数据，只在你点「提交反馈」时发送）。不会上传未附加的相册内容、模型密钥、训练、饮食、健康或经期数据；请不要在反馈里填写密码或密钥。",
                                fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp
                            )
                        }
                    }
                }
                if (error.isNotBlank()) Text(error, fontSize = 11.5.sp, color = FitRed, lineHeight = 16.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("v$appVersion · 仅本机数据，不上传历史", fontSize = 11.sp, color = palette.onSurfaceVariant, modifier = Modifier.weight(1f))
                    TonalButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.height(44.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)) { Text("取消", fontSize = 12.5.sp) }
                    PrimaryButton(
                        onClick = {
                            if (!canSubmit) return@PrimaryButton
                            busy = true; error = ""
                            val iid = app.repo.ensureTrialInstallId()
                            val attached = pickedImages.map { it.dataUrl }
                            scope.launch {
                                val (ok, msg) = FeedbackClient.submit(
                                    settings = app.repo.state.value.settings,
                                    installId = iid,
                                    category = category,
                                    content = content,
                                    contact = contact,
                                    appVersion = appVersion,
                                    page = "app_settings",
                                    images = attached
                                )
                                busy = false
                                if (ok) {
                                    doneMsg = msg + if (attached.isNotEmpty()) "（含 ${attached.size} 张截图）" else ""
                                    toast("反馈已提交，谢谢！")
                                } else {
                                    error = msg
                                }
                            }
                        },
                        enabled = canSubmit,
                        modifier = Modifier.height(44.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text(if (busy) "提交中…" else if (preparing) "图片处理中…" else "提交反馈", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}
