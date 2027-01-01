package com.personal.fitlog.core.plugin

import com.personal.fitlog.model.AppSettings
import com.personal.fitlog.model.AppState

/**
 * Stage-1 in-process plugin architecture (inspired by Cordis / DeepSeek Harness capability slots & SiYuan plugin manifest).
 * Safe, offline, zero dynamic code loading risk; prepares clean extension slots and lifecycle metadata for V3 marketplace.
 */
enum class PluginPermission(val label: String) {
    LOCAL_DATA("本地数据"),
    NETWORK("网络请求"),
    HEALTH_CONNECT("健康数据"),
    PHOTOS("读取照片"),
    NOTIFICATIONS("系统通知")
}

enum class PluginSlot {
    FEATURE_MODULE,   // Toggleable feature modules (nutrition, body, supplements, tools, health_connect)
    HOME_CARD,        // Home dashboard card contributors
    FOOD_ENGINE,      // Food recognition & analysis engines
    DATA_EXPORTER,    // Backup / CSV / custom exporters
    PLAN_IMPORTER     // Training plan importers (JSON / Strong CSV / Hevy CSV)
}

data class PluginManifest(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val summary: String,
    val slot: PluginSlot,
    val permissions: Set<PluginPermission> = emptySet(),
    val core: Boolean = false
)

interface FitPlugin {
    val manifest: PluginManifest
    fun onLoad() {}
    fun onUnload() {}
}

data class BuiltinPlugin(
    override val manifest: PluginManifest
) : FitPlugin

/** Lightweight event/signal bus for cross-plugin decoupling (no direct state mutation by plugins). */
class PluginEventBus {
    private val listeners = mutableMapOf<String, MutableList<(Any?) -> Unit>>()

    @Synchronized
    fun subscribe(event: String, listener: (Any?) -> Unit) {
        listeners.getOrPut(event) { mutableListOf() }.add(listener)
    }

    @Synchronized
    fun unsubscribe(event: String, listener: (Any?) -> Unit) {
        listeners[event]?.remove(listener)
    }

    fun publish(event: String, payload: Any? = null) {
        val copy = synchronized(this) { listeners[event]?.toList().orEmpty() }
        copy.forEach { runCatching { it(payload) } }
    }
}

object PluginRegistry {
    val eventBus = PluginEventBus()

    private val builtinPlugins: List<PluginManifest> = listOf(
        PluginManifest("nutrition", "饮食与热量追踪", "1.0.0", "FitLog 官方", "首页热量环、三大营养素、喝水打卡与常吃记餐", PluginSlot.FEATURE_MODULE),
        PluginManifest("body", "体测与围度档案", "1.0.0", "FitLog 官方", "体测指标概览、趋势曲线与体态照片对比", PluginSlot.FEATURE_MODULE, setOf(PluginPermission.PHOTOS)),
        PluginManifest("supplements", "肌酸补剂打卡", "1.0.0", "FitLog 官方", "首页肌酸打卡与饮水目标联动", PluginSlot.FEATURE_MODULE),
        PluginManifest("tools", "训练工具箱", "1.0.0", "FitLog 官方", "1RM 极限估算与杠铃挂片计算器", PluginSlot.FEATURE_MODULE),
        PluginManifest("health_connect", "多品牌手表与 Health Connect", "1.0.0", "FitLog 官方", "读取各品牌手表步数/消耗/睡眠/心率、回写训练记录", PluginSlot.FEATURE_MODULE, setOf(PluginPermission.HEALTH_CONNECT)),
        PluginManifest("coach_checkin", "教练汇报与海报引擎", "1.0.0", "FitLog 官方", "打卡时间线、点评聚合与海报渲染（核心模块）", PluginSlot.FEATURE_MODULE, core = true),
        PluginManifest("food_baidu_llm", "百度+文字AI识菜引擎", "1.0.0", "FitLog 官方", "百度中餐识别库 + 主模型营养拆解", PluginSlot.FOOD_ENGINE, setOf(PluginPermission.NETWORK, PluginPermission.PHOTOS)),
        PluginManifest("food_vision_llm", "视觉大模型看图识菜引擎", "1.0.0", "FitLog 官方", "GLM-4V / Qwen-VL / Gemini 等直接看图分析", PluginSlot.FOOD_ENGINE, setOf(PluginPermission.NETWORK, PluginPermission.PHOTOS)),
        PluginManifest("food_text_llm", "纯文字营养分析引擎", "1.0.0", "FitLog 官方", "文字描述直接估算热量与三大营养素", PluginSlot.FOOD_ENGINE, setOf(PluginPermission.NETWORK)),
        PluginManifest("exporter_zip", "全量 ZIP 备份与恢复", "1.0.0", "FitLog 官方", "含照片全量备份、脱敏导出、安全快照回滚", PluginSlot.DATA_EXPORTER, core = true),
        PluginManifest("exporter_csv", "表格 CSV 导出器", "1.0.0", "FitLog 官方", "训练与体测明细导出 Excel 可读 CSV", PluginSlot.DATA_EXPORTER),
        PluginManifest("importer_json_csv", "计划导入解析器", "1.0.0", "FitLog 官方", "支持 JSON / Strong / Hevy CSV 课表导入", PluginSlot.PLAN_IMPORTER)
    )

    /** In the future, dynamically loaded marketplace plugins will be appended here after signature & permission verification. */
    private val dynamicPlugins = mutableListOf<FitPlugin>()

    fun allManifests(): List<PluginManifest> = builtinPlugins + dynamicPlugins.map { it.manifest }

    fun manifestsInSlot(slot: PluginSlot): List<PluginManifest> = allManifests().filter { it.slot == slot }

    private val toggleOrder = listOf("nutrition", "body", "supplements", "health_connect")
    fun toggleableModules(): List<PluginManifest> =
        toggleOrder.mapNotNull { id -> builtinPlugins.firstOrNull { it.id == id } }

    /** Unified enablement check bridging legacy V1/V2 settings booleans so upgrades never lose user choices. */
    fun isEnabled(settings: AppSettings, pluginId: String): Boolean {
        if (builtinPlugins.firstOrNull { it.id == pluginId }?.core == true) return true
        settings.enabledPlugins[pluginId]?.let { return it }
        return when (pluginId) {
            "nutrition" -> settings.moduleNutrition
            "body" -> settings.moduleBody
            "supplements" -> settings.moduleSupplements
            else -> true
        }
    }

    fun isEnabled(state: AppState, pluginId: String): Boolean = isEnabled(state.settings, pluginId)
}
