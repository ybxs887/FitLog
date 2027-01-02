package com.personal.fitlog.core

import com.personal.fitlog.model.CycleTrackerData
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * V2.15.0 (G4): official Tier-1 plugin cycle_tracker pure-JVM logic.
 * Host-controlled sensitive data: stored locally in AppState.cycleTracker, never exposed to third-party plugin packages.
 * AI context is opt-in (sharePhaseWithAi) and aggregate-only (cycle day + phase + cycle length), never raw dates/history/notes.
 * Estimates only — not for diagnosis, contraception or medical decisions.
 *
 * V2.21.0: history-based average cycle length + variability / irregular flag.
 * V2.22.0 (cycle 2.0): period end date / ongoing period, flow / symptoms / temperature / medication / notes (local only),
 * prediction as a date range from recorded cycle intervals, confidence level, and weaker wording when < 3 cycles exist.
 */
data class CycleSummary(
    val cycleDay: Int,
    val phase: String,
    val cycleLengthDays: Int,
    val periodLengthDays: Int,
    val nextPeriodDate: String,
    val isEstimate: Boolean = true,
    val note: String = "周期阶段为按最近一次经期开始日与平均周期长度估算，仅供参考；异常出血、停经或持续疼痛请就医。",
    val predictedFromHistory: Boolean = false,
    val cyclesUsed: Int = 0,
    val cycleVariabilityDays: Int = 0,
    val isIrregular: Boolean = false,
    val nextPeriodEarliest: String = nextPeriodDate,
    val nextPeriodLatest: String = nextPeriodDate,
    val confidence: String = "low", // low | medium | high
    val effectivePeriodLengthDays: Int = periodLengthDays,
    val periodOngoing: Boolean = false
)

object CycleTrackerEngine {
    fun parseDate(raw: String): LocalDate? = runCatching { LocalDate.parse(raw.trim()) }.getOrNull()

    private val FLOW_OPTIONS = setOf("点滴", "少", "中", "多", "量大", "轻", "重", "很多") // new 5-level + legacy values for backward compatibility
    private val SYMPTOM_OPTIONS = listOf("痛经", "腰酸", "头痛", "乏力", "胸胀", "情绪波动", "乳房胀痛", "腹胀", "食欲变化", "失眠", "情绪低落", "便秘", "腹泻")

    fun sanitize(input: CycleTrackerData): CycleTrackerData {
        val cycleLen = input.cycleLengthDays.coerceIn(21, 45)
        val periodLen = input.periodLengthDays.coerceIn(2, 10)
        val validHistory = (input.history + input.lastPeriodStart)
            .mapNotNull { parseDate(it)?.toString() }
            .distinct()
            .sortedDescending()
            .take(24)
        val last = parseDate(input.lastPeriodStart)?.toString() ?: validHistory.firstOrNull().orEmpty()
        val lastDate = parseDate(last)
        val endDate = parseDate(input.periodEndDate)?.toString()?.takeIf { e ->
            val ed = parseDate(e); lastDate != null && ed != null && !ed.isBefore(lastDate)
        }.orEmpty()
        val cleanLogs = input.periodLogs.mapNotNull { log ->
            val sd = parseDate(log.startDate) ?: return@mapNotNull null
            val ed = parseDate(log.endDate)?.takeIf { !it.isBefore(sd) }?.toString().orEmpty()
            log.copy(
                startDate = sd.toString(), endDate = ed,
                flow = if (log.flow in FLOW_OPTIONS) log.flow else "",
                symptoms = log.symptoms.map { it.trim() }.filter { it in SYMPTOM_OPTIONS }.distinct().take(6),
                temperatureC = log.temperatureC?.takeIf { it.isFinite() && it in 34.0..42.0 },
                medication = log.medication.trim().take(80),
                notes = log.notes.trim().take(160)
            )
        }.distinctBy { it.startDate }.sortedByDescending { it.startDate }.take(24)
        return input.copy(
            lastPeriodStart = last,
            cycleLengthDays = cycleLen,
            periodLengthDays = periodLen,
            history = validHistory,
            periodEndDate = endDate,
            isOngoing = input.isOngoing && endDate.isBlank(),
            flow = if (input.flow in FLOW_OPTIONS) input.flow else "",
            symptoms = input.symptoms.map { it.trim() }.filter { it in SYMPTOM_OPTIONS }.distinct().take(6),
            temperatureC = input.temperatureC?.takeIf { it.isFinite() && it in 34.0..42.0 },
            medication = input.medication.trim().take(80),
            notes = input.notes.trim().take(160),
            periodLogs = cleanLogs
        )
    }

    /** Sorted intervals (days) between consecutive recorded period start dates, ignoring implausible gaps. */
    fun cycleIntervals(data: CycleTrackerData): List<Int> {
        val starts = (data.history + data.lastPeriodStart)
            .mapNotNull { parseDate(it) }
            .distinct()
            .sorted()
        if (starts.size < 2) return emptyList()
        return starts.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toInt() }
            .filter { it in 15..60 }
    }

    /** Effective bleeding length: recorded start→end wins; ongoing period expands with elapsed days; else manual setting. */
    fun effectivePeriodLength(data: CycleTrackerData, today: LocalDate): Int {
        val start = parseDate(data.lastPeriodStart) ?: return data.periodLengthDays.coerceIn(2, 10)
        val end = parseDate(data.periodEndDate)
        if (end != null && !end.isBefore(start)) {
            return (ChronoUnit.DAYS.between(start, end).toInt() + 1).coerceIn(1, 15)
        }
        if (data.isOngoing && !start.isAfter(today)) {
            val elapsed = ChronoUnit.DAYS.between(start, today).toInt() + 1
            return elapsed.coerceIn(1, 15)
        }
        return data.periodLengthDays.coerceIn(2, 10)
    }

    fun summarize(data: CycleTrackerData, today: LocalDate = LocalDate.now()): CycleSummary? {
        val start = parseDate(data.lastPeriodStart) ?: return null
        if (start.isAfter(today)) return null
        val clean = sanitize(data)
        val intervals = cycleIntervals(clean)
        val manualLen = clean.cycleLengthDays.coerceIn(21, 45)
        val predictedFromHistory = intervals.isNotEmpty()
        val cycleLen = if (predictedFromHistory) intervals.average().roundToInt().coerceIn(21, 45) else manualLen
        val variability = if (intervals.size >= 2) (intervals.max() - intervals.min()) else 0
        // A range of >= 9 days between cycles (or any interval outside 21..45) is commonly treated as irregular.
        val irregular = intervals.size >= 2 && (variability >= 9 || intervals.any { it !in 21..45 })
        val periodLen = effectivePeriodLength(clean, today)
        val ongoing = clean.isOngoing && parseDate(clean.periodEndDate) == null &&
            ChronoUnit.DAYS.between(start, today).toInt() + 1 <= 15
        val diff = ChronoUnit.DAYS.between(start, today).toInt()
        val cyclesPassed = diff / cycleLen
        val cycleStart = start.plusDays((cyclesPassed * cycleLen).toLong())
        val day = diff % cycleLen + 1
        val nextBase = cycleStart.plusDays(cycleLen.toLong())

        // Prediction range: use the observed min/max interval when we have >= 2 intervals; otherwise a ±3~4 day band.
        val (earliest, latest) = when {
            intervals.size >= 2 -> nextBase.plusDays((intervals.min() - cycleLen).toLong()) to nextBase.plusDays((intervals.max() - cycleLen).toLong())
            intervals.size == 1 -> nextBase.minusDays(3) to nextBase.plusDays(3)
            else -> nextBase.minusDays(4) to nextBase.plusDays(4)
        }
        val confidence = when {
            irregular -> "low"
            intervals.size >= 3 -> "high"
            intervals.size == 2 -> "medium"
            else -> "low"
        }
        val ovDay = (cycleLen - 14).coerceIn(8, cycleLen - 6)
        val phase = when {
            ongoing || day <= periodLen -> "月经期"
            day in (ovDay - 1)..(ovDay + 1) -> "排卵期（估算）" // 3-day estimated ovulation window; timeline separately shows 排卵日 + 易孕期
            day < ovDay - 1 -> "卵泡期"
            else -> "黄体期"
        }
        val note = when {
            irregular -> "你最近 ${intervals.size} 个周期的长度在 ${intervals.min()}~${intervals.max()} 天之间（波动约 $variability 天），属于偏不规律：这里仅按平均 $cycleLen 天粗略估计，可靠性较低，不建议用于避孕或重要安排；若持续不规律、经期过长或明显不适，建议咨询妇科医生。"
            predictedFromHistory && intervals.size >= 2 -> "按你最近 ${intervals.size} 个周期的平均长度 $cycleLen 天估算（波动约 $variability 天，下次来潮预测范围 $earliest ~ $latest）；排卵期与易孕期均为估算，不用于避孕或诊断。"
            predictedFromHistory -> "目前只有 1 个周期间隔（$cycleLen 天），预测较粗略（已给出 ±3 天范围）；继续记录满 2~3 个周期后会自动更新为你的平均周期与范围。排卵期与易孕期均为估算，不用于避孕或诊断。"
            else -> "还没有历史周期可参考：当前按你设置的 $cycleLen 天周期估算（±4 天）；连续记录 2~3 个周期的开始日后会自动改用你的平均周期。排卵期与易孕期均为估算，不用于避孕或诊断。"
        }
        return CycleSummary(
            cycleDay = day, phase = phase, cycleLengthDays = cycleLen, periodLengthDays = periodLen,
            nextPeriodDate = nextBase.toString(), note = note, predictedFromHistory = predictedFromHistory,
            cyclesUsed = intervals.size, cycleVariabilityDays = variability, isIrregular = irregular,
            nextPeriodEarliest = earliest.toString(), nextPeriodLatest = latest.toString(),
            confidence = confidence, effectivePeriodLengthDays = periodLen, periodOngoing = ongoing
        )
    }

    /** Aggregate summary line for UI / optional AI context; contains no raw dates besides next period estimate. */
    fun uiSummary(data: CycleTrackerData, today: LocalDate = LocalDate.now()): String {
        val s = summarize(data, today) ?: return "尚未记录经期开始日；填写后显示周期第几天与阶段估算"
        val basis = when {
            s.isIrregular -> "按历史平均 ${s.cycleLengthDays} 天估算，周期波动约 ${s.cycleVariabilityDays} 天，偏不规律仅供参考"
            s.predictedFromHistory -> "按近 ${s.cyclesUsed} 个周期平均 ${s.cycleLengthDays} 天估算"
            else -> "按设置 ${s.cycleLengthDays} 天估算"
        }
        val range = if (s.nextPeriodEarliest == s.nextPeriodLatest) s.nextPeriodEarliest else "${s.nextPeriodEarliest} ~ ${s.nextPeriodLatest}"
        return "周期第 ${s.cycleDay} 天 · ${s.phase} · 预计下次经期 $range（$basis）"
    }

    /** Advice for the current phase, adjusted by recorded flow/symptoms (gentler when cramping/heavy flow). */
    fun phaseAdvice(summary: CycleSummary, data: CycleTrackerData): String {
        val heavy = data.flow in setOf("重", "很多", "多", "量大")
        val cramping = data.symptoms.any { it == "痛经" || it == "乏力" || it == "头痛" || it == "腰酸" }
        return when {
            summary.phase.contains("月经") && (heavy || cramping) ->
                "经量偏多或痛经/乏力明显时，以休息、热敷、散步和轻柔拉伸为主，可暂停高强度训练；症状明显减轻后再逐步恢复。持续剧痛、量异常增多或头晕请及时就医。"
            summary.phase.contains("月经") -> "经期以轻量活动、拉伸和充足睡眠为主，训练强度听身体的感受；如出现痛经或经量明显增多，改为休息与热敷。"
            summary.phase.contains("排卵") -> "状态通常不错，可安排力量或强度课，记得充分热身与补水；排卵期仅为估算。"
            summary.phase.contains("卵泡") -> "精力逐步回升，适合渐进超负荷，可以适当提高一点训练量。"
            else -> "黄体期注意休息与补水，训练量可适度收敛，保证睡眠质量；如经前不适明显可降低强度。"
        }
    }
}
