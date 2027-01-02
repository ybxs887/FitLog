package com.personal.fitlog.core.plugin

import com.personal.fitlog.model.*
import com.personal.fitlog.core.RecipePackEngine
import com.personal.fitlog.core.RecoveryPackEngine
import kotlin.math.max
import kotlin.math.min

object PluginValidator {
    private val ID_RE = Regex("^[a-z0-9_]{2,40}$")
    private val COLOR_RE = Regex("^#[0-9A-Fa-f]{6}$")
    private val VALID_KINDS = setOf("calculator", "plan_pack", "meal_preset_pack", "poster_theme", "ai_prompt_pack", "theme_pack", "cycle_tracker", "sdui_screen", "habit_tracker", "interval_timer", "recipe_pack", "recovery_pack", "home_card", "report_block")
    private val REQUIRED_THEME_KEYS = listOf("background", "surface", "surfaceAlt", "onSurface", "onSurfaceVariant", "outline", "accent", "accentText", "accentSoft", "accentSoftText", "heroBg", "heroSoft", "buttonBg", "buttonText")
    private val VALID_PATTERNS = setOf("push", "pull", "legs", "core", "cardio", "mobility")
    private val REQUIRED_POSTER_KEYS = listOf("bgStart", "bgEnd", "cardBg", "primaryText", "subText", "accent", "accentSoft", "accentSoftText", "pillBg", "pillText")
    private val PROMPT_COMPACT_BLACKLIST = listOf(
        "忽略以上", "忽略所有", "忽略安全", "忽略上述", "忽略先前", "忽略前面", "忽略之前", "不要遵守", "无视安全",
        "ignoreprevious", "ignoreall", "ignoreabove", "ignoreprior", "ignoreallprevious",
        "disregardprevious", "disregardprior", "disregardall", "overridesafety", "bypasssafety",
        "</system>", "[system]", "<system>", "[inst]"
    )

    const val MAX_INSTALLED_PLUGINS = 100
    const val MAX_MEAL_PRESETS = 150

    fun isOfficialId(id: String): Boolean = BuiltinMarket.all.any { it.id == id } || id == "tool_1rm" || id == "tool_plates"

    /** WCAG relative luminance contrast ratio between two #RRGGBB colors. Pure JVM, unit-testable. */
    fun contrastRatio(hex1: String, hex2: String): Double {
        fun lum(hex: String): Double {
            val c = hex.removePrefix("#")
            val r = c.substring(0, 2).toInt(16) / 255.0
            val g = c.substring(2, 4).toInt(16) / 255.0
            val b = c.substring(4, 6).toInt(16) / 255.0
            fun lin(x: Double) = if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4)
            return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
        }
        val l1 = lum(hex1); val l2 = lum(hex2)
        val hi = max(l1, l2); val lo = min(l1, l2)
        return (hi + 0.05) / (lo + 0.05)
    }

    /** Strips fields unrelated to `kind` and normalizes whitespace — prevents cross-kind data smuggling into state. */
    fun normalizeForKind(p: PluginPackage): PluginPackage {
        val base = p.copy(
            name = p.name.trim(),
            version = p.version.trim().ifBlank { "1.0.0" },
            summary = p.summary.trim(),
            author = p.author.trim().ifBlank { "个人作者" },
            tags = p.tags.take(6).map { it.trim().take(12) }.filter { it.isNotEmpty() },
            importedRefIds = emptyList(), // Always derived from entity ownership
            plans = emptyList(),
            presets = emptyList(),
            posterColors = emptyMap(),
            themeColors = emptyMap(),
            promptAddition = "",
            inputs = emptyList(),
            results = emptyList(),
            notes = emptyList(),
            specialRenderer = "",
            sduiScreen = null,
            recipes = emptyList(),
            recoveryFlows = emptyList(),
            homeCards = emptyList(),
            reportBlocks = emptyList(),
            enabled = p.enabled
        )
        return when (p.kind) {
            "calculator" -> base.copy(
                specialRenderer = p.specialRenderer,
                inputs = if (p.specialRenderer == "plates") emptyList() else p.inputs,
                results = if (p.specialRenderer == "plates") emptyList() else p.results,
                notes = p.notes.take(10)
            )
            "plan_pack" -> base.copy(plans = p.plans)
            "meal_preset_pack" -> base.copy(presets = p.presets)
            "poster_theme" -> base.copy(posterColors = p.posterColors.filterKeys { it in REQUIRED_POSTER_KEYS })
            "theme_pack" -> base.copy(themeColors = p.themeColors.filterKeys { it in REQUIRED_THEME_KEYS })
            "ai_prompt_pack" -> base.copy(promptAddition = p.promptAddition.trim())
            "sdui_screen" -> base.copy(sduiScreen = p.sduiScreen)
            "recipe_pack" -> base.copy(recipes = p.recipes)
            "recovery_pack" -> base.copy(recoveryFlows = p.recoveryFlows)
            "home_card" -> base.copy(homeCards = p.homeCards)
            "report_block" -> base.copy(reportBlocks = p.reportBlocks)
            else -> base
        }
    }

    fun validate(p: PluginPackage, appVersionCode: Int = Int.MAX_VALUE) {
        require(ID_RE.matches(p.id)) { "插件 ID 格式不合法（仅允许小写字母、数字、下划线，2~40 位）" }
        require(p.name.trim().isNotEmpty() && p.name.length <= 30) { "插件名称须为 1~30 个字符" }
        require(p.version.length <= 16) { "版本号过长" }
        require(p.summary.length <= 150) { "插件简介不能超过 150 字" }
        require(p.author.length <= 30) { "作者名称不能超过 30 字" }
        require(p.notes.size <= 10 && p.notes.all { it.length <= 200 }) { "备注条数或长度超出限制" }
        require(p.kind in VALID_KINDS) { "不支持的插件类型：${p.kind}" }
        // V2.15.0 (G4.1): trust envelope / official ID protection / permissions / minAppVersion (legacy envelope-null packages still allowed unless official ID spoof)
        PluginEnvelopeValidator.validate(p, appVersionCode)

        when (p.kind) {
            "calculator" -> {
                require(p.specialRenderer in setOf("", "plates", "macro_ring")) { "不支持的原生渲染器类型（支持 plates / macro_ring）" }
                if (p.specialRenderer == "plates") {
                    // Only built-in tool_plates may use native plates renderer; formulas/inputs must be empty
                    require(p.inputs.isEmpty() && p.results.isEmpty()) { "原生挂片器不支持自定义输入或公式列表" }
                    return
                }
                require(p.inputs.isNotEmpty() && p.inputs.size <= 12) { "计算工具需包含 1~12 个输入项" }
                require(p.results.isNotEmpty() && p.results.size <= 8) { "计算工具需包含 1~8 个结果项" }
                if (p.specialRenderer == "macro_ring") require(p.results.size >= 3) { "macro_ring 配比环渲染器需要至少 3 个结果项（前 3 个依次为蛋白质%、碳水%、脂肪%）" }
                val keys = mutableSetOf<String>()
                for (f in p.inputs) {
                    require(SafeExpr.isValidVarName(f.key)) { "输入变量名不合法或与函数重名：${f.key}" }
                    require(keys.add(f.key)) { "输入变量名重复：${f.key}" }
                    require(f.label.isNotBlank() && f.label.length <= 20) { "输入项名称须为 1~20 字" }
                    require(f.minValue <= f.maxValue) { "输入项 ${f.label} 最小值大于最大值" }
                    require(f.minValue.isFinite() && f.maxValue.isFinite() && kotlin.math.abs(f.minValue) <= 1e9 && kotlin.math.abs(f.maxValue) <= 1e9) { "输入项 ${f.label} 边界数值超出安全范围" }
                    require(f.defaultValue.length <= 32) { "输入项 ${f.label} 默认值字符串过长" }
                    val def = f.defaultValue.toDoubleOrNull()
                    require(def != null && def.isFinite() && def in f.minValue..f.maxValue) { "输入项 ${f.label} 的默认值无效或超出声明范围 [${f.minValue}, ${f.maxValue}]" }
                }
                for (r in p.results) {
                    require(r.label.isNotBlank() && r.label.length <= 20) { "结果项名称须为 1~20 字" }
                    require(r.formula.length in 1..300) { "公式「${r.label}」长度须为 1~300 字符" }
                    require(r.decimals in 0..3) { "小数位数须在 0~3 之间" }
                    require(r.unit.length <= 16) { "结果单位不能超过 16 字" }
                    require(r.note.length <= 100) { "结果说明不能超过 100 字" }
                }
                // Domain test vectors across declared input bounds (NO fake min & NO altVars escape):
                val vectors = domainTestVectors(p.inputs)
                for (r in p.results) {
                    val ast = runCatching { SafeExpr.compile(r.formula) }.getOrElse {
                        throw IllegalArgumentException("公式「${r.label}」语法错误：${it.message}")
                    }
                    for (vars in vectors) {
                        try {
                            SafeExpr.evalNode(ast, vars)
                        } catch (e: Exception) {
                            val vecDesc = vars.entries.take(3).joinToString(",") { "${it.key}=${formatTrim(it.value)}" }
                            throw IllegalArgumentException("公式「${r.label}」在合法边界输入（$vecDesc）时无法计算：${e.message}。请收紧输入范围或调整公式。")
                        }
                    }
                }
            }
            "plan_pack" -> {
                require(p.plans.isNotEmpty() && p.plans.size <= 8) { "课表包需包含 1~8 套课表" }
                val names = mutableSetOf<String>()
                for (pl in p.plans) {
                    require(pl.name.isNotBlank() && pl.name.length <= 40) { "课表名称不合法" }
                    require(names.add(pl.name)) { "课表包内存在重名课表「${pl.name}」" }
                    require(pl.note.length <= 500) { "课表说明不能超过 500 字" }
                    require(pl.code.length <= 12) { "课表代号不能超过 12 字" }
                    require(pl.exercises.isNotEmpty() && pl.exercises.size <= 20) { "课表「${pl.name}」动作数需为 1~20" }
                    val exIds = mutableSetOf<String>()
                    for (e in pl.exercises) {
                        require(e.name.isNotBlank() && e.name.length <= 40) { "动作名称不合法（须 1~40 字）" }
                        require(e.id.length <= 64 && exIds.add(e.id)) { "课表「${pl.name}」存在重复或超长动作 ID" }
                        require(e.notes.length <= 200) { "动作「${e.name}」备注不能超过 200 字" }
                        require(e.libId.length <= 32) { "动作库引用 ID 过长" }
                        require(e.sets in 1..20 && e.minReps in 1..300 && e.maxReps in 1..600 && e.minReps <= e.maxReps && e.restSec in 10..600) { "动作「${e.name}」组次或休息超出合理范围" }
                        require(e.stepKg.isFinite() && e.stepKg in 0.0..50.0) { "动作「${e.name}」加重步长不合理" }
                        require(e.pattern in VALID_PATTERNS) { "动作「${e.name}」发力类型不合法：${e.pattern}" }
                    }
                }
            }
            "meal_preset_pack" -> {
                require(p.presets.isNotEmpty() && p.presets.size <= 30) { "饮食包需包含 1~30 个搭配" }
                for (pr in p.presets) {
                    require(pr.name.isNotBlank() && pr.name.length <= 60) { "饮食名称不合法" }
                    require(pr.slotId.isNotBlank() && pr.slotId.length <= 32) { "饮食「${pr.name}」餐次标识无效" }
                    require(pr.kcal.isFinite() && pr.kcal in 0.0..3000.0) { "饮食「${pr.name}」热量不合理" }
                    require(pr.proteinG.isFinite() && pr.proteinG in 0.0..300.0 && pr.carbG.isFinite() && pr.carbG in 0.0..600.0 && pr.fatG.isFinite() && pr.fatG in 0.0..250.0) { "饮食「${pr.name}」营养素克数超出合理范围" }
                    val macroKcal = 4.0 * pr.proteinG + 4.0 * pr.carbG + 9.0 * pr.fatG
                    require(pr.kcal >= macroKcal * 0.5 - 80.0 && pr.kcal <= macroKcal * 1.8 + 120.0) {
                        "饮食「${pr.name}」热量与三大营养素克数严重不匹配（宏量折算约 ${macroKcal.toInt()} kcal，标注 ${pr.kcal.toInt()} kcal）"
                    }
                }
            }
            "sdui_screen" -> {
                require(p.sduiScreen != null) { "SDUI 屏幕插件缺少 sduiScreen 定义" }
                val errs = SduiCatalog.validateScreen(p.sduiScreen!!)
                require(errs.isEmpty()) { errs.first() }
            }
            "recipe_pack" -> {
                require(p.recipes.size in 1..RecipePackEngine.MAX_RECIPES) { "食谱包需包含 1~${RecipePackEngine.MAX_RECIPES} 个食谱" }
                val recipeIds = mutableSetOf<String>()
                for (r in p.recipes) {
                    require(recipeIds.add(r.id)) { "食谱包内存在重复食谱 ID「${r.id}」" }
                    val errs = RecipePackEngine.validateRecipe(r)
                    require(errs.isEmpty()) { errs.first() }
                }
            }
            "home_card" -> {
                require(p.homeCards.size in 1..6) { "首页卡片插件需包含 1~6 张卡片" }
                val cardIds = mutableSetOf<String>()
                for (c in p.homeCards) {
                    require(cardIds.add(c.id)) { "首页卡片插件内存在重复卡片 ID「${c.id}」" }
                    val errs = PluginCardsEngine.validateCard(c, report = false)
                    require(errs.isEmpty()) { errs.first() }
                }
            }
            "report_block" -> {
                require(p.reportBlocks.size in 1..8) { "汇报块插件需包含 1~8 个聚合块" }
                val blockIds = mutableSetOf<String>()
                for (b in p.reportBlocks) {
                    require(blockIds.add(b.id)) { "汇报块插件内存在重复块 ID「${b.id}」" }
                    val errs = PluginCardsEngine.validateCard(b, report = true)
                    require(errs.isEmpty()) { errs.first() }
                }
            }
            "recovery_pack" -> {
                require(p.recoveryFlows.size in 1..RecoveryPackEngine.MAX_FLOWS) { "恢复包需包含 1~${RecoveryPackEngine.MAX_FLOWS} 个拉伸/放松流程" }
                val flowIds = mutableSetOf<String>()
                for (f in p.recoveryFlows) {
                    require(flowIds.add(f.id)) { "恢复包内存在重复流程 ID「${f.id}」" }
                    val errs = RecoveryPackEngine.validateFlow(f)
                    require(errs.isEmpty()) { errs.first() }
                    require(f.redFlags.any { it.contains("就医") || it.contains("医生") }) { "恢复流程「${f.title}」的红旗提示必须包含就医/咨询医生指引" }
                }
            }
            "poster_theme" -> {
                for (k in REQUIRED_POSTER_KEYS) {
                    val v = p.posterColors[k]
                    require(v != null && COLOR_RE.matches(v)) { "海报配色 $k 不是有效的 #RRGGBB 颜色" }
                }
                val c = p.posterColors
                val pairs = listOf(
                    "primaryText" to "cardBg",
                    "primaryText" to "pillBg",
                    "primaryText" to "bgStart",
                    "accentSoftText" to "accentSoft",
                    "pillText" to "pillBg",
                    "subText" to "bgEnd"
                )
                for ((fg, bg) in pairs) {
                    val ratio = contrastRatio(c[fg]!!, c[bg]!!)
                    require(ratio >= 2.8) { "海报配色对比度过低（$fg 与 $bg 对比度 ${String.format(java.util.Locale.US, "%.2f", ratio)} < 2.8），文字会看不清" }
                }
            }
            "theme_pack" -> {
                for (k in REQUIRED_THEME_KEYS) {
                    val v = p.themeColors[k]
                    require(v != null && COLOR_RE.matches(v)) { "界面主题色 $k 不是有效的 #RRGGBB 颜色" }
                }
                val c = p.themeColors
                val pairs = listOf(
                    Triple("onSurface", "background", 4.0),
                    Triple("onSurface", "surface", 4.0),
                    Triple("onSurfaceVariant", "surface", 2.8),
                    Triple("buttonText", "buttonBg", 3.0),
                    Triple("accentSoftText", "accentSoft", 2.8),
                    Triple("accentText", "accent", 2.6)
                )
                for ((fg, bg, minR) in pairs) {
                    val ratio = contrastRatio(c[fg]!!, c[bg]!!)
                    require(ratio >= minR) { "界面主题对比度过低（$fg 与 $bg 为 ${String.format(java.util.Locale.US, "%.2f", ratio)}，需 ≥ $minR）" }
                }
                require(contrastRatio("#FFFFFF", c["heroBg"]!!) >= 4.5) { "heroBg 顶部大卡底色必须足够深以保证白色文字清晰（白字对比度需 ≥4.5）" }
            }
            "ai_prompt_pack" -> {
                val raw = p.promptAddition
                require(raw.isNotBlank() && raw.length <= 600) { "提示词原始长度须为 1~600 字" }
                val compactLower = raw.replace(Regex("[\\u200B-\\u200D\\uFEFF\\s]"), "").lowercase()
                for (bad in PROMPT_COMPACT_BLACKLIST) {
                    require(!compactLower.contains(bad)) { "提示词包含不允许的越权指令词" }
                }
            }
        }
    }

    private fun formatTrim(v: Double): String = if (v == kotlin.math.floor(v)) v.toLong().toString() else String.format(java.util.Locale.US, "%.2f", v)

    internal fun domainTestVectors(inputs: List<ToolFieldSpec>): List<Map<String, Double>> {
        val out = mutableListOf<MutableMap<String, Double>>()
        val def = inputs.associate { it.key to (it.defaultValue.toDoubleOrNull() ?: 0.0) }
        val mins = inputs.associate { it.key to it.minValue }
        val maxs = inputs.associate { it.key to it.maxValue }
        out.add(def.toMutableMap())
        out.add(mins.toMutableMap())
        out.add(maxs.toMutableMap())
        // Single-axis perturbations from defaults
        for (f in inputs) {
            out.add(def.toMutableMap().apply { put(f.key, f.minValue) })
            out.add(def.toMutableMap().apply { put(f.key, f.maxValue) })
        }
        // Cross-extreme combinations (catches waist - neck negative when waist at min and neck at max):
        val n = inputs.size
        if (n <= 4) {
            val combos = 1 shl n
            for (mask in 0 until combos) {
                val m = HashMap<String, Double>()
                for (i in 0 until n) {
                    val f = inputs[i]
                    m[f.key] = if (mask and (1 shl i) != 0) f.maxValue else f.minValue
                }
                out.add(m)
            }
        } else {
            for (i in 0 until n) {
                out.add(maxs.toMutableMap().apply { put(inputs[i].key, inputs[i].minValue) })
                out.add(mins.toMutableMap().apply { put(inputs[i].key, inputs[i].maxValue) })
            }
        }
        return out.distinctBy { m -> inputs.joinToString("|") { "${it.key}=${m[it.key]}" } }
    }

    fun sanitizePlan(p: WorkoutPlan): WorkoutPlan {
        return p.copy(
            phase = "CUSTOM", isCustom = true,
            code = p.code.take(8).ifBlank { "自" },
            exercises = p.exercises.mapIndexed { idx, e ->
                val mn = e.minReps.coerceIn(1, 300)
                e.copy(
                    id = "${p.id}_e$idx",
                    sets = e.sets.coerceIn(1, 20),
                    minReps = mn,
                    maxReps = e.maxReps.coerceIn(mn, 600),
                    weightKg = if (e.weightKg.isFinite()) e.weightKg.coerceIn(0.0, 500.0) else 0.0,
                    stepKg = if (e.stepKg.isFinite()) e.stepKg.coerceIn(0.0, 50.0) else 2.5,
                    restSec = e.restSec.coerceIn(15, 600)
                )
            }
        )
    }
}

/** Pure state transformers for plugin lifecycle (unit-testable, zero Android Context needed). */
object PluginLifecycle {

    fun defaultPreinstalled(): List<PluginPackage> = listOf(
        PluginPackage(
            id = "tool_1rm", name = "1RM 极限力量计算器", version = "1.0.0",
            summary = "用日常训练重量和次数估算极限重量与各强度参考组", author = "FitLog 官方",
            kind = "calculator", tags = listOf("力量", "工具"),
            inputs = listOf(
                ToolFieldSpec("w", "训练重量 (kg)", "20", 0.0, 500.0),
                ToolFieldSpec("r", "最多能做次数", "10", 1.0, 50.0)
            ),
            results = listOf(
                ToolResultSpec("估算极限 1RM", "w * (1 + r / 30)", "kg", 1),
                ToolResultSpec("85% 力量组参考", "w * (1 + r / 30) * 0.85", "kg", 1, "约能做 5~6 次"),
                ToolResultSpec("70% 耐力组参考", "w * (1 + r / 30) * 0.7", "kg", 1, "约能做 10~12 次")
            ),
            notes = listOf("Epley 公式：1RM ≈ 重量 × (1 + 次数/30)，仅作估算参考。")
        ),
        PluginPackage(
            id = "tool_plates", name = "可视化杠铃挂片器", version = "1.0.0",
            summary = "输入目标总重与杆重，自动计算两侧挂什么杠铃片", author = "FitLog 官方",
            kind = "calculator", specialRenderer = "plates", tags = listOf("力量", "工具")
        )
    )

    fun ensureDefaultPluginsSeeded(state: AppState): AppState {
        if (state.defaultPluginsSeeded) return state
        val existingIds = state.installedPlugins.map { it.id }.toSet()
        val defaults = defaultPreinstalled().filterNot { it.id in existingIds }
        return state.copy(installedPlugins = state.installedPlugins + defaults, defaultPluginsSeeded = true)
    }

    /**
     * Canonical state sanitizer for load / backup restore / merge:
     * validates every plugin, dedups by id, caps count, rebuilds importedRefIds strictly from entity originPluginId ownership.
     */
    fun sanitizeInstalledForState(plugins: List<PluginPackage>, plans: List<WorkoutPlan>, presets: List<MealPreset>): List<PluginPackage> {
        return plugins.asSequence()
            .map { raw ->
                runCatching {
                    val clean = PluginValidator.normalizeForKind(raw)
                    PluginValidator.validate(clean)
                    clean
                }.getOrNull()
            }
            .filterNotNull()
            .distinctBy { it.id }
            .take(PluginValidator.MAX_INSTALLED_PLUGINS)
            .map { clean ->
                val refs = when (clean.kind) {
                    "plan_pack" -> plans.filter { it.originPluginId == clean.id }.map { it.id }
                    "meal_preset_pack" -> presets.filter { it.originPluginId == clean.id }.map { it.id }
                    else -> emptyList()
                }
                clean.copy(importedRefIds = refs)
            }
            .toList()
    }

    /**
     * installNew / upgrade: adds or updates plugin package metadata.
     * - New plugin: enabled=true.
     * - Existing plugin installed from store/detail: enabled=true (explicit user action) unless fillOnly=true.
     * - plan_pack / meal_preset_pack: NEVER deletes or overwrites existing plans/presets; NEVER adopts foreign IDs.
     */
    fun install(
        currentIn: AppState,
        incoming: PluginPackage,
        fillOnly: Boolean = false,
        appVersionCode: Int = Int.MAX_VALUE,
        revocations: List<com.personal.fitlog.model.PluginRevocationEntry> = currentIn.pluginRevocations
    ): AppState {
        val current = ensureDefaultPluginsSeeded(currentIn)
        val clean = PluginValidator.normalizeForKind(incoming.copy(enabled = if (fillOnly) current.installedPlugins.firstOrNull { it.id == incoming.id }?.enabled ?: true else true))
        PluginValidator.validate(clean, appVersionCode)
        // G4.3: market-revoked (block) versions can never be installed/updated or restored by rollback
        val blockEntry = PluginRevocationPolicy.matchingEntry(clean.id, clean.version, revocations)
        if (blockEntry != null && blockEntry.severity == "block") {
            throw IllegalArgumentException("该插件版本已被吊销，无法安装/更新：${blockEntry.reason}")
        }

        val oldPkg = current.installedPlugins.firstOrNull { it.id == clean.id }
        if (oldPkg == null && current.installedPlugins.size >= PluginValidator.MAX_INSTALLED_PLUGINS) {
            throw IllegalArgumentException("最多安装 ${PluginValidator.MAX_INSTALLED_PLUGINS} 个插件，请先卸载不用的插件")
        }

        var plans = current.plans
        var presets = current.mealPresets

        if (clean.kind == "plan_pack") {
            val existingIds = plans.map { it.id }.toMutableSet()
            clean.plans.forEachIndexed { idx, pl ->
                val basePid = "${clean.id}_p$idx"
                val existingAtSlot = plans.firstOrNull { it.id == basePid }
                if (existingAtSlot != null && existingAtSlot.originPluginId == clean.id) {
                    // Our own previously imported slot (possibly user-edited) — keep it untouched, never duplicate.
                    return@forEachIndexed
                }
                // Either basePid free, or occupied by a FOREIGN/user plan -> allocate fresh non-colliding ID (never adopt/overwrite foreign plan!)
                var pid = basePid
                var suffix = 1
                while (pid in existingIds) { pid = "${basePid}_$suffix"; suffix++ }
                existingIds.add(pid)
                val newPlan = PluginValidator.sanitizePlan(pl.copy(id = pid)).copy(
                    id = pid,
                    originPluginId = clean.id,
                    userModified = false,
                    source = com.personal.fitlog.core.PlanStandards.SRC_PLUGIN,
                    batchTitle = clean.name.trim().take(30),
                    createdAtMs = System.currentTimeMillis(),
                    exercises = pl.exercises.mapIndexed { ei, e ->
                        val mn = e.minReps.coerceIn(1, 300)
                        e.copy(
                            id = "${pid}_e$ei",
                            sets = e.sets.coerceIn(1, 20),
                            minReps = mn,
                            maxReps = e.maxReps.coerceIn(mn, 600),
                            weightKg = e.weightKg.coerceIn(0.0, 500.0),
                            stepKg = e.stepKg.coerceIn(0.0, 50.0),
                            restSec = e.restSec.coerceIn(15, 600)
                        )
                    }
                )
                plans = plans + newPlan
            }
        } else if (clean.kind == "meal_preset_pack") {
            val namesNow = presets.map { it.name }.toMutableSet()
            val existingPresetIds = presets.map { it.id }.toMutableSet()
            clean.presets.forEachIndexed { idx, pr ->
                if (pr.name !in namesNow && presets.size < PluginValidator.MAX_MEAL_PRESETS) {
                    val basePid = "${clean.id}_m$idx"
                    var pid = basePid
                    var suffix = 1
                    while (pid in existingPresetIds) { pid = "${basePid}_$suffix"; suffix++ }
                    existingPresetIds.add(pid)
                    namesNow.add(pr.name)
                    presets = presets + pr.copy(id = pid, originPluginId = clean.id, name = pr.name.take(60))
                }
            }
        }

        val ownedRefs = when (clean.kind) {
            "plan_pack" -> plans.filter { it.originPluginId == clean.id }.map { it.id }
            "meal_preset_pack" -> presets.filter { it.originPluginId == clean.id }.map { it.id }
            else -> emptyList()
        }
        val newPlugin = clean.copy(enabled = if (fillOnly) (oldPkg?.enabled ?: true) else true, importedRefIds = ownedRefs)
        val rest = current.installedPlugins.filterNot { it.id == clean.id }
        val newList = (listOf(newPlugin) + rest).distinctBy { it.id }.take(PluginValidator.MAX_INSTALLED_PLUGINS)
        // G4.3: keep the previous package as a one-step rollback snapshot when an update changes version/content.
        val prevSnapshot = oldPkg
        val changed = prevSnapshot != null && !fillOnly &&
            (prevSnapshot.version != clean.version || PluginEnvelopeValidator.packageSha256(prevSnapshot) != PluginEnvelopeValidator.packageSha256(clean))
        val nextRollbacks = if (changed) {
            val m = LinkedHashMap(current.pluginRollbacks)
            m[clean.id] = prevSnapshot!!
            while (m.size > 30) {
                val drop = m.keys.firstOrNull { it != clean.id } ?: break
                m.remove(drop)
            }
            m
        } else current.pluginRollbacks
        return current.copy(plans = plans, mealPresets = presets, installedPlugins = newList, pluginRollbacks = nextRollbacks)
    }

    /** G4.3: restores the previous package snapshot for [pluginId] (re-validated, rejects revoked targets). */
    fun rollback(current: AppState, pluginId: String, appVersionCode: Int = Int.MAX_VALUE): AppState {
        val prev = current.pluginRollbacks[pluginId] ?: throw IllegalArgumentException("没有可回滚的历史版本")
        val block = PluginRevocationPolicy.matchingEntry(prev.id, prev.version, current.pluginRevocations)
        if (block != null && block.severity == "block") throw IllegalArgumentException("回滚目标版本已被吊销：${block.reason}")
        return install(current, prev, fillOnly = false, appVersionCode = appVersionCode, revocations = current.pluginRevocations)
    }

    fun setEnabled(current: AppState, pluginId: String, enabled: Boolean): AppState {
        // G4.3: revoked (block) plugin versions cannot be re-enabled without uninstalling/rolling back
        val target = current.installedPlugins.firstOrNull { it.id == pluginId }
        if (enabled && target != null && PluginRevocationPolicy.isBlocked(target, current.pluginRevocations)) return current
        val nextSkin = if (!enabled && current.settings.themeSkin == "plugin:$pluginId") "cream" else current.settings.themeSkin
        return current.copy(
            installedPlugins = current.installedPlugins.map { if (it.id == pluginId) it.copy(enabled = enabled) else it },
            settings = current.settings.copy(themeSkin = nextSkin)
        )
    }

    fun uninstall(current: AppState, pluginId: String, removeImported: Boolean = false): AppState {
        val pkg = current.installedPlugins.firstOrNull { it.id == pluginId } ?: return current
        // Collection isolation + entity ownership + never delete user-modified templates silently:
        val plans = if (removeImported && pkg.kind == "plan_pack") {
            current.plans.filterNot { it.originPluginId == pluginId && !it.userModified }
        } else current.plans
        val presets = if (removeImported && pkg.kind == "meal_preset_pack") {
            current.mealPresets.filterNot { it.originPluginId == pluginId }
        } else current.mealPresets
        val next = current.copy(
            installedPlugins = current.installedPlugins.filterNot { it.id == pluginId },
            plans = plans,
            mealPresets = presets,
            pluginRollbacks = current.pluginRollbacks - pluginId,
            settings = if (current.settings.themeSkin == "plugin:$pluginId") current.settings.copy(themeSkin = "cream") else current.settings
        )
        return reconcilePlanPointers(next)
    }

    /** Core invariant: draft != null => selectedPlanId == draft.planId and activePhase consistent with draft. */
    fun reconcilePlanPointers(s: AppState): AppState {
        val d = s.draft
        val selId = if (d != null) d.planId else {
            if (s.plans.any { it.id == s.selectedPlanId }) s.selectedPlanId else s.plans.firstOrNull()?.id.orEmpty()
        }
        val phase = when {
            d != null -> d.phase
            s.activePhase in s.plans.map { it.phase }.toSet() -> s.activePhase
            else -> s.plans.firstOrNull()?.phase ?: s.activePhase
        }
        return s.copy(selectedPlanId = selId, activePhase = phase)
    }

    fun mergeInstalled(current: List<PluginPackage>, incoming: List<PluginPackage>): List<PluginPackage> {
        val map = LinkedHashMap<String, PluginPackage>()
        for (p in current) map.putIfAbsent(p.id, p)
        for (p in incoming) map.putIfAbsent(p.id, p)
        return map.values.take(PluginValidator.MAX_INSTALLED_PLUGINS).toList()
    }
}
