package com.personal.fitlog.ui.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.FitApplication
import com.personal.fitlog.data.update.UpdateState

/**
 * 应用内更新弹窗宿主：在 MainActivity 根组合中挂载一次即可。
 * 启动后静默检查一次（无新版/失败均不打扰）；设置页「检查更新」走 manual 流程。
 */
@Composable
fun UpdateHost(app: FitApplication) {
    val state by app.updateManager.state.collectAsState()

    LaunchedEffect(Unit) {
        app.updateManager.checkForUpdate(manual = false)
    }

    when (val s = state) {
        UpdateState.Hidden -> Unit

        UpdateState.Checking -> AlertDialog(
            onDismissRequest = { },
            title = { Text("检查更新") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircularProgressIndicator(modifier = Modifier.height(28.dp))
                    Text("正在连接更新服务器…", fontSize = 14.sp)
                }
            },
            confirmButton = { }
        )

        is UpdateState.UpToDate -> AlertDialog(
            onDismissRequest = { app.updateManager.dismiss() },
            title = { Text("已是最新版本") },
            text = { Text("当前版本 v${s.currentName}，无需更新。", fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = { app.updateManager.dismiss() }) { Text("好的") }
            }
        )

        is UpdateState.Available -> AlertDialog(
            onDismissRequest = { app.updateManager.dismiss() },
            title = { Text("发现新版本 v${s.release.versionName}") },
            text = {
                Column(modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    val notes = s.release.releaseNotes.filter { it.isNotBlank() }
                    if (notes.isNotEmpty()) {
                        notes.forEach { line ->
                            Text("· $line", fontSize = 13.5.sp, lineHeight = 20.sp)
                            Spacer(Modifier.height(4.dp))
                        }
                    } else {
                        Text("修复问题并优化体验，建议更新。", fontSize = 13.5.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "安装包约 ${s.edition.sizeBytes / 1024 / 1024} MB · 与当前版本同一官方签名，覆盖安装不会丢失训练、饮食与设置数据。",
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { app.updateManager.startDownload() }) {
                    Text("立即更新", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { app.updateManager.dismiss() }) { Text("以后再说") }
            }
        )

        is UpdateState.Downloading -> AlertDialog(
            onDismissRequest = { },
            title = { Text("正在下载 v${s.release.versionName}") },
            text = {
                Column {
                    LinearProgressIndicator(
                        progress = { s.percent / 100f },
                        modifier = Modifier.fillMaxWidth().height(8.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("${s.percent}% · 安装包约 ${s.edition.sizeBytes / 1024 / 1024} MB，请保持网络畅通", fontSize = 12.5.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("正在后台下载（通知栏显示进度）：切到其他应用或锁屏也会继续；完成后自动校验并发出安装提醒，点通知或回到应用即可安装。", fontSize = 11.sp, lineHeight = 16.sp)
                }
            },
            confirmButton = { }
        )

        is UpdateState.Ready -> AlertDialog(
            onDismissRequest = { app.updateManager.dismiss() },
            title = { Text("更新包已就绪") },
            text = {
                Text(
                    "安装包已通过 SHA-256 与官方发布证书校验。\n点击「立即安装」，在系统安装器中确认即可完成覆盖更新，数据与设置都会保留。",
                    fontSize = 13.5.sp,
                    lineHeight = 21.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { app.updateManager.install(s.file) }) {
                    Text("立即安装", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { app.updateManager.dismiss() }) { Text("稍后安装") }
            }
        )

        is UpdateState.Error -> AlertDialog(
            onDismissRequest = { app.updateManager.dismiss() },
            title = { Text("更新未完成") },
            text = { Text(s.message, fontSize = 13.5.sp, lineHeight = 20.sp) },
            confirmButton = {
                TextButton(onClick = { app.updateManager.retry() }) { Text("重试") }
            },
            dismissButton = {
                TextButton(onClick = { app.updateManager.dismiss() }) { Text("取消") }
            }
        )
    }
}
