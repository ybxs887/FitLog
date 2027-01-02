package com.personal.fitlog.core

import com.personal.fitlog.model.RecoveryFlow
import com.personal.fitlog.model.RecoveryStep

/**
 * V2.15.0 (G4.2): official Tier-1 recovery_pack pure-JVM logic.
 * Guided stretch / mobility / wind-down flows with a deterministic elapsed -> step snapshot state machine.
 * Not medical advice: every flow must carry red-flag guidance telling users when to stop and seek care.
 */
object RecoveryPackEngine {
    const val MAX_FLOWS = 10
    const val MAX_STEPS = 12
    val SIDE_VALUES = setOf("", "左", "右", "左右", "双侧")
    val TARGET_FILTERS = listOf("全部", "肩颈", "下背", "睡前", "训练后", "久坐")
    private val ID_RE = Regex("^[a-z0-9_]{2,40}$")

    data class Snapshot(
        val stepIndex: Int,
        val totalSteps: Int,
        val remainingSec: Int,
        val elapsedSec: Int,
        val totalSec: Int,
        val progress: Float,
        val done: Boolean
    )

    fun stepDuration(step: RecoveryStep): Int = step.durationSec.coerceIn(10, 600)

    fun totalSec(flow: RecoveryFlow): Int = flow.steps.sumOf { stepDuration(it) }

    fun estimatedMinutes(flow: RecoveryFlow): Int = ((totalSec(flow) + 59) / 60).coerceAtLeast(1)

    fun snapshot(flow: RecoveryFlow, elapsedSec: Int): Snapshot {
        val steps = flow.steps
        val total = totalSec(flow)
        if (steps.isEmpty() || total <= 0) return Snapshot(0, steps.size, 0, 0, 0, 1f, true)
        val t = elapsedSec.coerceIn(0, total)
        if (t >= total) return Snapshot(steps.lastIndex, steps.size, 0, total, total, 1f, true)
        var acc = 0
        for ((i, s) in steps.withIndex()) {
            val d = stepDuration(s)
            if (t < acc + d) {
                return Snapshot(i, steps.size, acc + d - t, t, total, t.toFloat() / total.toFloat(), false)
            }
            acc += d
        }
        return Snapshot(steps.lastIndex, steps.size, 0, total, total, 1f, true)
    }

    fun filter(flows: List<RecoveryFlow>, query: String, target: String): List<RecoveryFlow> {
        val q = query.trim().lowercase()
        return flows.filter { f ->
            val tOk = target.isBlank() || target == "全部" || f.target == target
            val qOk = q.isEmpty() || f.title.lowercase().contains(q) || f.target.lowercase().contains(q) ||
                f.steps.any { it.exercise.lowercase().contains(q) || it.cue.lowercase().contains(q) }
            tOk && qOk
        }
    }

    fun summaryLine(flow: RecoveryFlow): String =
        "${flow.steps.size} 个动作 · 约 ${estimatedMinutes(flow)} 分钟" + (if (flow.target.isNotBlank()) " · ${flow.target}" else "")

    /** Metadata validation for a single flow. Empty list = valid. */
    fun validateFlow(f: RecoveryFlow): List<String> {
        val errors = ArrayList<String>()
        if (!ID_RE.matches(f.id)) errors += "流程 ID 格式不合法：${f.id}（仅小写字母/数字/下划线 2~40 位）"
        if (f.title.isBlank() || f.title.length > 40) errors += "流程「${f.title.ifBlank { f.id }}」标题须为 1~40 字"
        if (f.target.isBlank() || f.target.length > 20) errors += "流程「${f.title}」适用场景须为 1~20 字"
        if (f.minutes !in 1..60) errors += "流程「${f.title}」预计分钟须为 1~60"
        if (f.steps.size !in 2..MAX_STEPS) errors += "流程「${f.title}」动作步骤须为 2~$MAX_STEPS 步"
        var total = 0
        for ((i, s) in f.steps.withIndex()) {
            if (s.exercise.isBlank() || s.exercise.length > 30) errors += "流程「${f.title}」第 ${i + 1} 步动作名称不合法（1~30 字）"
            if (s.durationSec !in 10..600) errors += "流程「${f.title}」第 ${i + 1} 步时长须为 10~600 秒"
            if (s.cue.length > 120) errors += "流程「${f.title}」第 ${i + 1} 步提示不能超过 120 字"
            if (s.side !in SIDE_VALUES) errors += "流程「${f.title}」第 ${i + 1} 步侧别不合法：${s.side}"
            total += s.durationSec.coerceIn(10, 600)
        }
        if (f.steps.isNotEmpty() && (total < 30 || total > 3600)) errors += "流程「${f.title}」总时长须在 30 秒~60 分钟之间（当前 ${total} 秒）"
        if (f.redFlags.isEmpty() || f.redFlags.size > 5) errors += "流程「${f.title}」须包含 1~5 条红旗症状/停止提示"
        if (f.redFlags.any { it.isBlank() || it.length > 160 }) errors += "流程「${f.title}」红旗提示须为 1~160 字"
        if (f.note.length > 200) errors += "流程「${f.title}」备注不能超过 200 字"
        return errors
    }
}
