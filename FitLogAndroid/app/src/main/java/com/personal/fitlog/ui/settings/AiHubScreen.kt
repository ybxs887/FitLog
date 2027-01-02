package com.personal.fitlog.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.fitlog.ai.AiUsageMath
import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.coach.AiTargetAdvisor
import com.personal.fitlog.model.AppState
import com.personal.fitlog.ui.common.SectionCard
import com.personal.fitlog.ui.theme.LocalFitPalette

/**
 * V2.16.0 (G1/G2 UX): unified AI center — one entry from 「我的」/「设置中心」 for coach, API/vision config,
 * personal assessment and local memories, replacing scattered AI rows.
 */
@Composable
fun AiHubScreen(
    state: AppState,
    onBack: () -> Unit,
    onOpenAiCoach: () -> Unit,
    onOpenAiConfig: () -> Unit,
    onOpenAssessment: () -> Unit,
    onOpenAiMemory: () -> Unit
) {
    val palette = LocalFitPalette.current
    val s = state.settings
    val missing = AiTargetAdvisor.missingInputs(state)
    val assessmentDone = missing.isEmpty()
    val modeTitle = when {
        s.aiTrialMode -> "公共额度试用中 · 约剩 ¥${Engine.formatNum(s.aiTrialRemainingFen.coerceAtLeast(0.0), 2)}"
        s.aiKey.isNotBlank() -> "已连接自己的主模型 · ${s.aiModel.ifBlank { "未命名" }}"
        else -> "未配置在线 Key · 可先用离线规则私教"
    }
    val modeSub = when {
        s.aiTrialMode -> "公共额度可直接用 AI 私教和拍照识菜，无需申请 Key；也可以换成自己的模型 Key。"
        s.aiKey.isNotBlank() -> "Key 只保存在本机；${AiUsageMath.shortSummary(s)}。AI 写入前会先给你预览，确认后才保存，并可撤销。"
        else -> "没有 Key 也能用离线规则私教排课与复盘；需要更强模型时再配置即可。"
    }
    val assessmentSummary = if (assessmentDone) "画像与节律已完善" else "还差 ${missing.size} 项：目标 / 经验 / 场地 / 伤病 / 饮食偏好 / 作息 / 活动量与睡眠"
    val aiStyleCount = state.installedPlugins.count { it.kind == "ai_prompt_pack" && it.enabled }

    Column(modifier = Modifier.fillMaxSize().background(palette.background)) {
        Row(modifier = Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = palette.onSurface) }
            Column(modifier = Modifier.weight(1f)) {
                Text("AI 中心", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                Text("一个入口，搞定私教、识菜、评估与记忆", fontSize = 11.sp, color = palette.onSurfaceVariant, maxLines = 1)
            }
        }
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionCard(contentPadding = PaddingValues(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("当前 AI 状态", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSoftText)
                    Text(modeTitle, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = palette.onSurface)
                    Text(modeSub, fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("AI 个人评估：$assessmentSummary", fontSize = 11.5.sp, color = palette.onSurfaceVariant, lineHeight = 17.sp)
                    Text("AI 记忆：${state.aiMemories.size} 条（仅本机） · 已启用 AI 分析风格插件：$aiStyleCount 个", fontSize = 11.5.sp, color = palette.onSurfaceVariant)
                }
            }

            SectionCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                HubRow(
                    "💬 AI 私教助手",
                    "对话、课表调整（先预览再确认，可撤销）、训练复盘与知识问答",
                    "进入 ›",
                    onOpenAiCoach
                )
                HubDivider()
                HubRow(
                    "🔌 AI 接口与识菜设置",
                    "公共额度、自己的 Key、看图与识菜方式",
                    "设置 ›",
                    onOpenAiConfig
                )
                HubDivider()
                HubRow(
                    "🧬 AI 个人评估",
                    if (assessmentDone) "目标、经验、场地、伤病、饮食与作息画像（已完善）" else "2 分钟完善画像：$assessmentSummary",
                    if (assessmentDone) "已完善 ›" else "去完善 ›",
                    onOpenAssessment
                )
                HubDivider()
                HubRow(
                    "🧠 AI 记忆管理",
                    "本地长期偏好与备注（如乳糖不耐、只有哑铃），只在本机，可随时删除",
                    "${state.aiMemories.size} 条 ›",
                    onOpenAiMemory
                )
            }

            SectionCard(contentPadding = PaddingValues(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("数据与安全说明", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    Text("• AI 修改课表或写入数据前会先展示预览，确认后才保存，并支持一键撤销。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                    Text("• 只发送完成当前任务所需的数据；周期数据默认不共享；API Key 只存本机。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                    Text("• 回答会标注知识来源与证据等级；AI 结果仅作健身参考，不替代医疗诊断。", fontSize = 11.sp, color = palette.onSurfaceVariant, lineHeight = 16.sp)
                }
            }
        }
    }
}
