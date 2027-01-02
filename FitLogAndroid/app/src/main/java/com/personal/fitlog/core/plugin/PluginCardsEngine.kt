package com.personal.fitlog.core.plugin

import com.personal.fitlog.core.CycleTrackerEngine
import com.personal.fitlog.core.HabitTrackerEngine
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.PluginCardSpec
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * V2.15.0 (G4.2): official Tier-1 home_card / report_block host engine.
 * Cards are declarative metadata (metric binding + target/style); the host computes read-only aggregate values
 * from local AppState. No writes, no network, no raw sensitive dates exposed; absent data hides the card.
 */
object PluginCardsEngine {
    const val MAX_HOME_CARDS = 4
    const val MAX_REPORT_BLOCKS = 6
    const val KIND_HOME = "home_card"
    const val KIND_REPORT = "report_block"
    val STYLES = setOf("standard", "compact", "progress")
    val HOME_METRICS = setOf("steps", "water", "workout_today", "habit_today", "cycle_phase", "weight", "protein_today", "calories_today", "weekly_sets")
    val REPORT_METRICS = setOf("weekly_sets", "weekly_workouts", "weight_trend", "weight", "bodyfat", "protein_days_7d", "habit_week", "habit_today", "workout_today")
    private val ID_RE = Regex("^[a-z0-9_]{2,40}$")

    data class CardValue(val valueText: String, val detail: String, val progress: Float? = null)

    data class RenderedCard(
        val pluginId: String,
        val pluginName: String,
        val spec: PluginCardSpec,
        val value: CardValue
    )

    /** Metadata validation for a single card/block. Empty list = valid. */
    fun validateCard(spec: PluginCardSpec, report: Boolean): List<String> {
        val errors = ArrayList<String>()
        val kindLabel = if (report) "汇报块" else "首页卡片"
        if (!ID_RE.matches(spec.id)) errors += "${kindLabel} ID 格式不合法：${spec.id}（仅小写字母/数字/下划线 2~40 位）"
        if (spec.title.isBlank() || spec.title.length > 24) errors += "${kindLabel}「${spec.title.ifBlank { spec.id }}」标题须为 1~24 字"
        val allowed = if (report) REPORT_METRICS else HOME_METRICS
        if (spec.metric !in allowed) errors += "${kindLabel}「${spec.title}」不支持的数据指标：${spec.metric}"
        if (spec.subtitle.length > 40) errors += "${kindLabel}「${spec.title}」副标题不能超过 40 字"
        if (spec.unit.length > 10) errors += "${kindLabel}「${spec.title}」单位不能超过 10 字"
        if (spec.target != null && (!spec.target.isFinite() || spec.target < 0.0 || spec.target > 1_000_000.0)) errors += "${kindLabel}「${spec.title}」目标值不合理"
        if (spec.style !in STYLES) errors += "${kindLabel}「${spec.title}」样式不合法：${spec.style}"
        if (spec.note.length > 120) errors += "${kindLabel}「${spec.title}」备注不能超过 120 字"
        return errors
    }

    fun homeCards(state: AppState, today: LocalDate): List<RenderedCard> = collect(state, today, report = false)

    fun reportBlocks(state: AppState, today: LocalDate): List<RenderedCard> = collect(state, today, report = true)

    private fun collect(state: AppState, today: LocalDate, report: Boolean): List<RenderedCard> {
        val kind = if (report) KIND_REPORT else KIND_HOME
        val limit = if (report) MAX_REPORT_BLOCKS else MAX_HOME_CARDS
        val out = ArrayList<RenderedCard>()
        val seen = HashSet<String>()
        for (p in state.installedPlugins) {
            if (!p.enabled || p.kind != kind) continue
            val cards = if (report) p.reportBlocks else p.homeCards
            for (spec in cards) {
                if (!seen.add("${p.id}:${spec.id}")) continue
                val v = computeCard(spec, state, today, report) ?: continue
                out += RenderedCard(p.id, p.name, spec, v)
                if (out.size >= limit) return out
            }
        }
        return out
    }

    /** Pure-JVM computation of a card's display value. Returns null when there is no meaningful data (card hidden). */
    fun computeCard(spec: PluginCardSpec, state: AppState, today: LocalDate, report: Boolean = false): CardValue? {
        val todayStr = today.toString()
        val day = state.nutritionDays[todayStr]
        val hc = state.healthDaily[todayStr]
        val hasWorkoutToday = state.history.any { it.date == todayStr && it.totalSets > 0 }
        val settings = state.settings
        val last7 = (0..6).map { today.minusDays(it.toLong()).toString() }
        val last7Set = last7.toSet()
        val last7Sessions = state.history.filter { it.date in last7Set }
        return when (spec.metric) {
            "steps" -> {
                val steps = hc?.steps ?: day?.manualSteps ?: day?.sensorSteps ?: return null
                val target = spec.target?.takeIf { it > 0.0 } ?: 8000.0
                val pct = (steps / target).toFloat().coerceIn(0f, 1f)
                CardValue(
                    valueText = "${formatInt(steps.toDouble())} ${spec.unit.ifBlank { "步" }}",
                    detail = "目标 ${formatInt(target)} 步 · " + if (pct >= 1f) "已达标" else "${(pct * 100).roundToInt()}%",
                    progress = pct
                )
            }
            "water" -> {
                val ml = day?.waterMl ?: 0
                val target = spec.target?.takeIf { it > 0.0 } ?: settings.waterTargetMl.toDouble()
                val pct = if (target > 0) (ml / target).toFloat().coerceIn(0f, 1f) else null
                CardValue(
                    valueText = "$ml ${spec.unit.ifBlank { "ml" }}",
                    detail = "目标 ${formatInt(target)} ml" + if (pct != null && pct >= 1f) " · 已达标" else "",
                    progress = pct
                )
            }
            "workout_today" -> {
                val sessions = state.history.filter { it.date == todayStr && it.totalSets > 0 }
                val sets = sessions.sumOf { it.totalSets }
                val pct = spec.target?.takeIf { it > 0.0 }?.let { (sets / it).toFloat().coerceIn(0f, 1f) }
                CardValue(
                    valueText = if (sets > 0) "已练 $sets ${spec.unit.ifBlank { "组" }}" else "今天还没练",
                    detail = if (sets > 0) "已完成 ${sessions.size} 次训练" else "点「今日训练」开始",
                    progress = pct
                )
            }
            "habit_today" -> {
                val habits = state.habitTracker.habits
                if (habits.isEmpty()) return null
                val hit = habits.count { HabitTrackerEngine.countFor(state.habitTracker, it.id, todayStr) >= it.targetPerDay }
                val pct = hit.toFloat() / habits.size
                CardValue(
                    valueText = "$hit / ${habits.size} ${spec.unit.ifBlank { "个达标" }}",
                    detail = "今日习惯打卡" + if (hit >= habits.size) " · 全部完成" else "",
                    progress = pct
                )
            }
            "cycle_phase" -> {
                if (state.installedPlugins.none { it.id == "cycle_tracker" && it.enabled }) return null
                val s = CycleTrackerEngine.summarize(state.cycleTracker, today) ?: return null
                CardValue(
                    valueText = "周期第 ${s.cycleDay} 天",
                    detail = "${s.phase}（估算，仅供参考，不用于诊断/避孕）"
                )
            }
            "weight" -> {
                val latest = state.bodyScans.filter { it.weightKg != null }.maxByOrNull { it.date } ?: return null
                CardValue(valueText = "${fmt(latest.weightKg!!)} ${spec.unit.ifBlank { "kg" }}", detail = "最近体测 ${latest.date}")
            }
            "bodyfat" -> {
                val latest = state.bodyScans.filter { it.bodyFatPct != null }.maxByOrNull { it.date } ?: return null
                CardValue(valueText = "${fmt(latest.bodyFatPct!!)}${spec.unit.ifBlank { "%" }}", detail = "最近体测 ${latest.date}")
            }
            "protein_today" -> {
                val protein = day?.meals?.sumOf { it.proteinG } ?: 0.0
                val target = (if (hasWorkoutToday) settings.trainDayProteinG else settings.restDayProteinG).coerceAtLeast(1)
                val pct = (protein / target).toFloat().coerceIn(0f, 1f)
                CardValue(
                    valueText = "${formatInt(protein)} / $target ${spec.unit.ifBlank { "g" }}",
                    detail = "今日蛋白目标 $target g · ${(pct * 100).roundToInt()}%",
                    progress = pct
                )
            }
            "calories_today" -> {
                val kcal = day?.meals?.sumOf { it.kcal } ?: 0.0
                val target = (if (hasWorkoutToday) settings.trainDayTargetKcal else settings.restDayTargetKcal).coerceAtLeast(1)
                val pct = (kcal / target).toFloat().coerceIn(0f, 1f)
                CardValue(
                    valueText = "${formatInt(kcal)} / $target ${spec.unit.ifBlank { "kcal" }}",
                    detail = "今日热量目标 $target kcal · ${(pct * 100).roundToInt()}%",
                    progress = pct
                )
            }
            "weekly_sets" -> {
                val sets = last7Sessions.sumOf { it.totalSets }
                val pct = spec.target?.takeIf { it > 0.0 }?.let { (sets / it).toFloat().coerceIn(0f, 1f) }
                CardValue(valueText = "$sets ${spec.unit.ifBlank { "组" }}", detail = "近 7 天 · ${last7Sessions.size} 次训练", progress = pct)
            }
            "weekly_workouts" -> {
                val count = last7Sessions.size
                val pct = spec.target?.takeIf { it > 0.0 }?.let { (count / it).toFloat().coerceIn(0f, 1f) }
                CardValue(valueText = "$count ${spec.unit.ifBlank { "次" }}", detail = "近 7 天已记录的正式训练", progress = pct)
            }
            "weight_trend" -> {
                val scans = state.bodyScans.filter { it.weightKg != null }.sortedBy { it.date }
                val latest = scans.lastOrNull() ?: return null
                val cutoff = today.minusDays(30).toString()
                val earlier = scans.filter { it.date < latest.date && it.date >= cutoff }.firstOrNull()
                val detail = if (earlier != null) {
                    val delta = latest.weightKg!! - earlier.weightKg!!
                    "较 ${earlier.date} " + (if (delta >= 0) "+" else "") + fmt(delta) + " kg"
                } else "最近体测 ${latest.date}（暂无 30 天内对比）"
                CardValue(valueText = "${fmt(latest.weightKg!!)} ${spec.unit.ifBlank { "kg" }}", detail = detail)
            }
            "protein_days_7d" -> {
                var hit = 0
                for (d in last7) {
                    val dayN = state.nutritionDays[d]
                    val protein = dayN?.meals?.sumOf { it.proteinG } ?: 0.0
                    val trained = state.history.any { it.date == d && it.totalSets > 0 }
                    val target = if (trained) settings.trainDayProteinG else settings.restDayProteinG
                    if (protein > 0.0 && target > 0 && protein >= target) hit++
                }
                CardValue(valueText = "$hit / 7 ${spec.unit.ifBlank { "天" }}", detail = "近 7 天蛋白达标天数", progress = hit / 7f)
            }
            "habit_week" -> {
                val habits = state.habitTracker.habits
                if (habits.isEmpty()) return null
                var hit = 0
                for (d in last7) for (h in habits) {
                    if (HabitTrackerEngine.countFor(state.habitTracker, h.id, d) >= h.targetPerDay) hit++
                }
                val total = habits.size * 7
                val pct = hit.toFloat() / total.coerceAtLeast(1)
                CardValue(valueText = "${(pct * 100).roundToInt()}%", detail = "近 7 天习惯达标率（$hit / $total 格）", progress = pct)
            }
            else -> null
        }
    }

    private fun formatInt(v: Double): String = v.roundToInt().toString()
    private fun fmt(v: Double): String {
        val r = (v * 10).roundToInt() / 10.0
        return if (abs(r - r.roundToInt()) < 0.05) r.roundToInt().toString() else String.format(java.util.Locale.US, "%.1f", r)
    }
}
