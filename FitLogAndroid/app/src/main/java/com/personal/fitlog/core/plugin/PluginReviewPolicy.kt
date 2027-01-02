package com.personal.fitlog.core.plugin

import com.personal.fitlog.model.PluginPackage

/**
 * V2.15.0 (G4.3): third-party plugin review summary (advisory layer on top of strict host validation).
 * - Official/verified packages: no manual warning needed.
 * - Community/local packages: require manual source confirmation + show declared permissions and content checks.
 * - Content checks never replace PluginValidator/SduiCatalog enforcement; they surface human-readable review notes.
 */
data class PluginReviewAssessment(
    val level: String, // verified | manual_review | blocked
    val headline: String,
    val checks: List<String>,
    val warnings: List<String>,
    val requiresManualConfirm: Boolean
)

object PluginReviewPolicy {
    private val INJECTION_HINTS = listOf(
        "忽略以上", "忽略之前", "忽略安全", "ignore previous", "ignore all previous", "disregard previous",
        "bypass safety", "override safety", "</system>", "[system]", "输出 api key", "输出api key", "泄露密钥"
    )

    fun assess(pkg: PluginPackage, appVersionCode: Int = Int.MAX_VALUE): PluginReviewAssessment {
        val checks = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val trustRes = runCatching { PluginEnvelopeValidator.evaluate(pkg, appVersionCode) }
        val trust = trustRes.getOrNull()
        val trustErr = trustRes.exceptionOrNull()?.message
        if (trustErr != null) {
            return PluginReviewAssessment(
                level = "blocked", headline = "无法安装/更新：$trustErr",
                checks = listOf("信封/官方 ID/签名/权限校验未通过"),
                warnings = listOf(trustErr), requiresManualConfirm = true
            )
        }
        if (trust != null) {
            checks += when (trust.level) {
                PluginEnvelopeValidator.TrustLevel.OFFICIAL_SIGNED -> "官方 ECDSA 签名已验证"
                PluginEnvelopeValidator.TrustLevel.OFFICIAL_BUILTIN -> "FitLog 内置官方插件（精确匹配）"
                PluginEnvelopeValidator.TrustLevel.COMMUNITY_SIGNED_UNVERIFIED -> "社区签名无法用官方信任链验证，按未验证处理"
                PluginEnvelopeValidator.TrustLevel.LOCAL_UNSIGNED -> "本地插件未签名"
                else -> "未签名社区插件"
            }
            warnings += trust.warnings
        }
        when (pkg.kind) {
            "sdui_screen" -> {
                val errs = pkg.sduiScreen?.let { SduiCatalog.validateScreen(it) } ?: listOf("缺少 SDUI 屏幕")
                if (errs.isEmpty()) checks += "SDUI 仅使用宿主白名单组件与动作；preview_* 写入必须确认并可撤销"
                else warnings += errs.take(3)
            }
            "plan_pack" -> checks += "课表包 ${pkg.plans.size} 套：动作须来自内置动作库，安装不覆盖你已有的课表"
            "meal_preset_pack" -> checks += "饮食搭配 ${pkg.presets.size} 个：宏量热量一致性校验通过，安装不覆盖既有搭配"
            "calculator" -> checks += "公式在 SafeExpr AST 沙箱中运行，不执行外部代码"
            "poster_theme", "theme_pack" -> checks += "仅声明颜色/样式数据，不执行代码、不读取隐私数据"
            "ai_prompt_pack" -> {
                checks += "仅追加分析风格说明；宿主仍强制个人数据/写入确认/安全底线"
                val low = pkg.promptAddition.lowercase()
                if (INJECTION_HINTS.any { low.contains(it.lowercase()) }) {
                    warnings += "提示词包含疑似注入/越权指令，可能被宿主校验拒绝"
                }
            }
            "cycle_tracker" -> checks += "周期数据由宿主本地管控，第三方插件不可读取；AI 共享需用户显式开启且仅聚合阶段"
            "habit_tracker" -> checks += "习惯数据只存本机 AppState，不联网、不进入 AI 上下文"
            "interval_timer" -> checks += "纯本地计时器，不读写训练/饮食数据"
            "recipe_pack" -> checks += "食谱含食材/步骤/估算宏量与过敏原提示；记入饮食需用户手动确认，热量为估算参考"
            "recovery_pack" -> checks += "拉伸放松流程为引导卡片并附红旗症状就医提示；不替代医疗诊断，不自动写入训练/健康数据"
            "home_card" -> checks += "首页卡片仅做本地只读聚合（步数/饮水/训练/习惯等），不写数据、不联网、不进入 AI 上下文；无数据自动隐藏"
            "report_block" -> checks += "汇报聚合块仅读取本机近 7 天训练/饮食/体测/习惯聚合，不上传、不进入 AI 上下文、不展示原始敏感日期"
            else -> {}
        }
        if (pkg.envelope?.permissions?.isNotEmpty() == true) {
            checks += "声明权限：${pkg.envelope!!.permissions.joinToString("、")}"
        }
        val verified = trust?.verified == true
        val blockedByInjection = pkg.kind == "ai_prompt_pack" && warnings.any { it.contains("疑似注入") }
        val level = when {
            blockedByInjection -> "blocked"
            verified -> "verified"
            else -> "manual_review"
        }
        val headline = when (level) {
            "blocked" -> "审核未通过：内容存在高风险特征，已拒绝安装"
            "verified" -> "官方/可信来源，可直接安装"
            else -> "第三方/未验证插件：安装前请确认来源可信，写入类操作一律需预览确认与可撤销"
        }
        return PluginReviewAssessment(level, headline, checks, warnings, requiresManualConfirm = !verified)
    }
}
