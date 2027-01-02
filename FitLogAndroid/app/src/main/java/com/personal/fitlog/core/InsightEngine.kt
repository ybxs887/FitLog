package com.personal.fitlog.core

import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.WorkoutSession
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * V2.4 规则版「你的数据洞察」引擎（纯 JVM、离线、可测）。
 *
 * 取代写死的个人纠偏清单：基于当前用户近 28 天真实训练/饮食/体测数据生成 3~5 条带证据的洞察，
 * 每条包含：数据依据（evidence）、可执行建议（suggestion）与深链动作（去饮食 / 去训练日 / 问私教）。
 * 训练记录少于 2 次时返回引导卡文案，不展示通用固定内容。
 */
object InsightEngine {
    const val ACTION_DIET = "diet"
    const val ACTION_PLANS = "plans"
    const val ACTION_COACH = "coach"

    const val KIND_PUSH_PULL = "push_pull"
    const val KIND_PROTEIN = "protein"
    const val KIND_FREQUENCY = "frequency"
    const val KIND_VOLUME = "volume_trend"
    const val KIND_MUSCLE_GAP = "muscle_gap"
    const val KIND_STRENGTH = "strength"
    const val KIND_WEIGHT = "weight"
    const val KIND_RHYTHM = "rhythm"

    data class RuleInsight(
        val id: String,
        val kind: String,
        val label: String,
        val title: String,
        val evidence: String,
        val suggestion: String,
        val actionLabel: String = "",
        val actionType: String = "",
        val actionTarget: String = ""
    )

    data class InsightReport(
        val hasEnoughData: Boolean,
        val sessionsConsidered: Int,
        val guidance: String,
        val insights: List<RuleInsight>
    )

    private fun parseDate(s: String): LocalDate? = runCatching { LocalDate.parse(s.trim()) }.getOrNull()

    private fun fmt1(v: Double): String = Engine.formatNum(v, 1)

    fun build(state: AppState, today: LocalDate = LocalDate.now()): InsightReport {
        // V2.19.x: baseline-imported (fromSeed) records are real imported history and must count here too.
        val real = state.history
            .filter { s -> parseDate(s.date)?.let { !it.isAfter(today) } ?: false }
            .sortedWith(compareBy({ parseDate(it.date) ?: LocalDate.MIN }, { it.endEpochMs }))

        if (real.size < 2) {
            val remaining = (2 - real.size).coerceAtLeast(1)
            val guidance = if (real.isEmpty()) {
                "记录 2 次训练后，这里会生成只属于你的复盘洞察（推拉平衡、蛋白摄入、训练频率与容量趋势）。"
            } else {
                "再记录 $remaining 次训练即可生成你的专属复盘洞察；当前先看下方基础统计与科普。"
            }
            return InsightReport(hasEnoughData = false, sessionsConsidered = real.size, guidance = guidance, insights = emptyList())
        }

        val cutoff7 = today.minusDays(6)
        val cutoff14 = today.minusDays(13)
        val cutoff28 = today.minusDays(27)
        val in28 = real.filter { s -> parseDate(s.date)?.let { !it.isBefore(cutoff28) } ?: false }
        val in7 = real.filter { s -> parseDate(s.date)?.let { !it.isBefore(cutoff7) } ?: false }

        val balance = Engine.muscleBalance(real.filter { s ->
            parseDate(s.date)?.let { !it.isBefore(cutoff14) } ?: false
        }, 14, today)
        val push = balance["推(胸/肩/三头)"] ?: 0
        val pull = balance["拉(背/后束/二头)"] ?: 0
        val legs = balance["腿臀"] ?: 0
        val nextPlan = Engine.nextRotationPlan(state)
        val pullPlan = state.plans.maxByOrNull { p -> p.exercises.count { it.pattern == "pull" } }
            ?.takeIf { p -> p.exercises.count { it.pattern == "pull" } >= 2 }
        val legPlan = state.plans.firstOrNull { p -> p.exercises.any { it.pattern == "legs" } }

        val insights = mutableListOf<RuleInsight>()

        // 1) 推拉平衡（近 14 天）
        if (push + pull == 0) {
            insights.add(
                RuleInsight(
                    id = "push_pull_none",
                    kind = KIND_PUSH_PULL,
                    label = "推拉平衡",
                    title = "近 14 天暂无推 / 拉正式组记录",
                    evidence = "推 0 组 · 拉 0 组（腿臀 $legs 组）；正式组按未标记热身的已完成组统计",
                    suggestion = if (nextPlan != null) "下一次可从「${nextPlan.name}」开始，把推拉动作都记上几组。" else "在「训练日」选一套推拉模板开始记录。",
                    actionLabel = "去训练日",
                    actionType = ACTION_PLANS,
                    actionTarget = nextPlan?.id.orEmpty()
                )
            )
        } else if (push > pull * 1.5 && push >= 8) {
            val ratio = push.toDouble() / pull.coerceAtLeast(1).toDouble()
            insights.add(
                RuleInsight(
                    id = "push_pull_imbalance",
                    kind = KIND_PUSH_PULL,
                    label = "推拉平衡",
                    title = "近 14 天推 $push 组 vs 拉 $pull 组（约 ${fmt1(ratio)} : 1）",
                    evidence = "推（胸/肩/三头）$push 组、拉（背/后束/二头）$pull 组；久坐人群建议拉 ≥ 推",
                    suggestion = if (pullPlan != null) "下一练优先安排「${pullPlan.name}」补背部拉力，推拉比接近 1 : 1 更利于体态。" else "下一练优先安排划船/下拉/面拉等背部拉力动作，推拉比接近 1 : 1~1 : 1.5 更稳。",
                    actionLabel = "去训练日",
                    actionType = ACTION_PLANS,
                    actionTarget = pullPlan?.id.orEmpty()
                )
            )
        } else if (push > 0 && pull >= push * 0.8) {
            insights.add(
                RuleInsight(
                    id = "push_pull_balanced",
                    kind = KIND_PUSH_PULL,
                    label = "推拉平衡",
                    title = "近 14 天推 $push / 拉 $pull 组，比例为 $push : $pull",
                    evidence = "正式组统计口径：推（胸/肩/三头） vs 拉（背/后束/二头）",
                    suggestion = "推拉比例较均衡，继续保持；同时兼顾腿臀与核心，避免只练上肢。",
                    actionLabel = "去训练日",
                    actionType = ACTION_PLANS,
                    actionTarget = nextPlan?.id.orEmpty()
                )
            )
        } else if (pull >= push) {
            insights.add(
                RuleInsight(
                    id = "push_pull_pull_dominant",
                    kind = KIND_PUSH_PULL,
                    label = "推拉平衡",
                    title = "近 14 天拉 $pull 组 ≥ 推 $push 组，背部拉力充足",
                    evidence = "推（胸/肩/三头）$push 组、拉（背/后束/二头）$pull 组",
                    suggestion = "拉力安排充足，下一练可正常安排推类或腿臀，保持动作质量与渐进超负荷。",
                    actionLabel = "去训练日",
                    actionType = ACTION_PLANS,
                    actionTarget = nextPlan?.id.orEmpty()
                )
            )
        } else {
            val ratio = push.toDouble() / pull.coerceAtLeast(1).toDouble()
            insights.add(
                RuleInsight(
                    id = "push_pull_slight",
                    kind = KIND_PUSH_PULL,
                    label = "推拉平衡",
                    title = "近 14 天推 $push 组 / 拉 $pull 组（约 ${fmt1(ratio)} : 1）",
                    evidence = "推类正式组略多于拉类，目前总量不大，及时调整即可",
                    suggestion = "接下来每练一次推，就搭配 1 次划船/下拉/面拉，把拉类组数补到接近推类。",
                    actionLabel = "去训练日",
                    actionType = ACTION_PLANS,
                    actionTarget = pullPlan?.id.orEmpty()
                )
            )
        }

        // 2) 近 7 天蛋白摄入（营养联动）
        val proteinDays = state.nutritionDays.values
            .filter { dn ->
                val d = parseDate(dn.date)
                dn.meals.isNotEmpty() && d != null && !d.isBefore(cutoff7) && !d.isAfter(today)
            }
            .map { dn -> dn.meals.sumOf { it.proteinG } }
        val hasTrainIn7 = in7.isNotEmpty()
        val proteinTarget = if (hasTrainIn7) state.settings.trainDayProteinG else state.settings.restDayProteinG
        if (proteinDays.isEmpty()) {
            insights.add(
                RuleInsight(
                    id = "protein_nodata",
                    kind = KIND_PROTEIN,
                    label = "蛋白摄入",
                    title = "近 7 天还没有饮食记录",
                    evidence = "记录餐食后可按你的训练日/休息日蛋白目标自动评估缺口（当前目标 ${state.settings.restDayProteinG}~${state.settings.trainDayProteinG} g）",
                    suggestion = "先记 2~3 天餐食或拍一张照，这里会生成蛋白达标率与补足建议。",
                    actionLabel = "去记饮食",
                    actionType = ACTION_DIET
                )
            )
        } else {
            val avg = proteinDays.average()
            val pct = if (proteinTarget > 0) (avg / proteinTarget * 100.0).roundToInt() else 0
            if (avg < proteinTarget * 0.85) {
                val gap = (proteinTarget - avg).coerceAtLeast(0.0)
                insights.add(
                    RuleInsight(
                        id = "protein_low",
                        kind = KIND_PROTEIN,
                        label = "蛋白摄入",
                        title = "近 7 天蛋白日均 ${avg.roundToInt()}g，低于目标 ${proteinTarget}g",
                        evidence = "${proteinDays.size} 天有饮食记录，日均缺口约 ${gap.roundToInt()}g（目标区间 ${state.settings.restDayProteinG}~${state.settings.trainDayProteinG} g）",
                        suggestion = "每天补 1~2 份鸡蛋/牛奶/鸡胸或 1 勺乳清（约 20~40g 蛋白），优先放在早餐与练后。",
                        actionLabel = "去饮食看目标",
                        actionType = ACTION_DIET
                    )
                )
            } else {
                insights.add(
                    RuleInsight(
                        id = "protein_ok",
                        kind = KIND_PROTEIN,
                        label = "蛋白摄入",
                        title = "近 7 天蛋白日均 ${avg.roundToInt()}g，达到目标 ${proteinTarget}g 的 $pct%",
                        evidence = "${proteinDays.size} 天有饮食记录；目标口径 ${proteinTarget}g（${if (hasTrainIn7) "近 7 天有训练，按训练日" else "近 7 天无训练，按休息日"}）",
                        suggestion = "继续保持分餐摄入，每餐 25~35g 优质蛋白吸收更稳。",
                        actionLabel = "去饮食看目标",
                        actionType = ACTION_DIET
                    )
                )
            }
        }

        // 3) 本周频率（近 7 天）
        val weekCount = in7.mapNotNull { parseDate(it.date) }.distinct().size
        val weekSets = in7.sumOf { s -> s.records.sumOf { r -> r.sets.count { !it.warmup && !Engine.isStretchExercise(r.name, r.pattern) } } }
        val weekRange = "${cutoff7.toString().takeLast(5)} ~ ${today.toString().takeLast(5)}"
        if (weekCount < 3) {
            insights.add(
                RuleInsight(
                    id = "frequency_low",
                    kind = KIND_FREQUENCY,
                    label = "训练频率",
                    title = "本周已训练 $weekCount 次，低于每周 3 次的目标",
                    evidence = "近 7 天（$weekRange）完成 $weekCount 次训练、$weekSets 个正式组",
                    suggestion = if (nextPlan != null) "接下来一周挑 1~2 天安排「${nextPlan.name}」，先把频率稳定下来。" else "接下来一周挑 1~2 天安排下一次训练，先把频率稳定下来。",
                    actionLabel = "去训练日",
                    actionType = ACTION_PLANS,
                    actionTarget = nextPlan?.id.orEmpty()
                )
            )
        } else {
            insights.add(
                RuleInsight(
                    id = "frequency_ok",
                    kind = KIND_FREQUENCY,
                    label = "训练频率",
                    title = "本周已训练 $weekCount 次，达到每周 3 次目标",
                    evidence = "近 7 天（$weekRange）累计 $weekSets 个正式组",
                    suggestion = "节奏不错，注意同一肌群间隔 48 小时，并保持渐进超负荷。",
                    actionLabel = "去训练日",
                    actionType = ACTION_PLANS,
                    actionTarget = nextPlan?.id.orEmpty()
                )
            )
        }

        // 4) 容量趋势（同一训练日最近 3 次 vs 前 3 次，至少 6 次记录；无则看整体最近 3 次 vs 前 3 次）
        data class VolTrend(val name: String, val prevAvg: Double, val recAvg: Double, val deltaPct: Double, val recent: List<WorkoutSession>, val planId: String)
        fun trendOf(label: String, planId: String, sessions: List<WorkoutSession>): VolTrend? {
            if (sessions.size < 6) return null
            val recent = sessions.takeLast(3)
            val previous = sessions.dropLast(3).takeLast(3)
            val prevAvg = previous.map { it.volumeKg }.average()
            val recAvg = recent.map { it.volumeKg }.average()
            if (prevAvg <= 0.0) return null
            val delta = (recAvg - prevAvg) / prevAvg * 100.0
            return VolTrend(label, prevAvg, recAvg, delta, recent, planId)
        }
        val byPlan = in28.groupBy { it.planId.ifBlank { it.planName } }
        val planTrends = byPlan.values.mapNotNull { list ->
            val first = list.first()
            trendOf(first.planName.ifBlank { "当前训练日" }, first.planId, list)
        }
        val overallTrend = trendOf("全部训练", "", in28)
        val bestTrend = (planTrends.ifEmpty { listOfNotNull(overallTrend) })
            .filter { abs(it.deltaPct) >= 8.0 }
            .maxByOrNull { abs(it.deltaPct) }
            ?: planTrends.maxByOrNull { abs(it.deltaPct) }
        if (bestTrend != null) {
            val down = bestTrend.deltaPct < 0
            val absPct = abs(bestTrend.deltaPct).roundToInt()
            insights.add(
                RuleInsight(
                    id = if (down) "volume_down" else "volume_up",
                    kind = KIND_VOLUME,
                    label = "容量趋势",
                    title = "「${bestTrend.name.take(14)}」最近 3 次平均容量较前 3 次${if (down) "下降" else "提升"} $absPct%",
                    evidence = "前 3 次均量 ${bestTrend.prevAvg.roundToInt()} kg → 最近 3 次 ${bestTrend.recAvg.roundToInt()} kg（${bestTrend.recent.first().date.takeLast(5)} ~ ${bestTrend.recent.last().date.takeLast(5)}）",
                    suggestion = if (down) "先排查睡眠与恢复；下次可减 1 组或降 5~10% 重量做减载，别硬顶同重量。" else "状态在上升，保持动作质量，状态好时再加 1~2 次或小幅加重。",
                    actionLabel = "问私教",
                    actionType = ACTION_COACH,
                    actionTarget = if (down) "「${bestTrend.name.take(20)}」最近 3 次容量下降 $absPct%，请结合我的训练与恢复情况分析原因，并给出下一次训练的调整建议。" else "「${bestTrend.name.take(20)}」最近 3 次容量提升 $absPct%，请帮我判断下一步如何稳妥加重或加组。"
                )
            )
        }

        // 5) 肌群缺口（腿臀 14 天 0 组但上肢已有量）
        if (legs == 0 && push + pull >= 8) {
            insights.add(
                RuleInsight(
                    id = "muscle_legs_gap",
                    kind = KIND_MUSCLE_GAP,
                    label = "部位均衡",
                    title = "近 14 天腿臀 0 组，上下肢训练量失衡",
                    evidence = "近 14 天正式组：推 $push / 拉 $pull / 腿臀 $legs",
                    suggestion = if (legPlan != null) "下一次安排「${legPlan.name}」，或加入深蹲/硬拉/腿举等腿部动作 6~10 组。" else "下一次加入深蹲/箭步蹲/腿举等腿部动作 6~10 组，或新建一套腿部训练日。",
                    actionLabel = "去训练日",
                    actionType = ACTION_PLANS,
                    actionTarget = legPlan?.id.orEmpty()
                )
            )
        }

        // 6) 力量趋势（代表动作 e1RM，至少 2 次记录）
        val evidenceBoard = TrainingInsights.buildCoachEvidence(state, today)
        val liftName = evidenceBoard.liftName
        val liftDelta = evidenceBoard.liftE1rmDeltaPct
        val liftNow = evidenceBoard.liftE1rmNow
        if (liftName != null && liftDelta != null && liftNow != null) {
            val absDelta = abs(liftDelta)
            val stable = absDelta < 1.0
            val up = liftDelta >= 0
            insights.add(
                RuleInsight(
                    id = if (stable) "strength_stable" else "strength_trend",
                    kind = KIND_STRENGTH,
                    label = "力量趋势",
                    title = if (stable) "「$liftName」估算 1RM 保持稳定（当前 ${fmt1(liftNow)} kg）"
                            else "「$liftName」估算 1RM ${if (up) "提升" else "下降"} ${fmt1(absDelta)}%（当前 ${fmt1(liftNow)} kg）",
                    evidence = "按该动作至少 2 次记录中的最佳正式组，用 Epley 公式估算",
                    suggestion = if (stable) "重量维持稳定时，可尝试同重量多做 1 次，做到次数上限后再小幅加重。" else if (up) "保持当前动作与组次安排，下一次可尝试同重量多做 1 次再考虑加重。" else "先检查动作质量与恢复，下一次可退回上一个稳定重量，做满目标次数再进阶。",
                    actionLabel = "问私教",
                    actionType = ACTION_COACH,
                    actionTarget = "「$liftName」估算 1RM 近期变化 ${fmt1(liftDelta)}%（当前 ${fmt1(liftNow)} kg），请帮我分析并给出下一次训练的组次重量建议。"
                )
            )
        }

        // 7) 体重趋势（至少 2 次体测且间隔 ≥ 7 天）
        val scans = state.bodyScans
            .filter { it.weightKg != null && it.weightKg!! > 0 }
            .filter { parseDate(it.date)?.let { d -> !d.isAfter(today) } ?: false }
            .sortedBy { parseDate(it.date) ?: LocalDate.MIN }
        val latestScan = scans.lastOrNull()
        if (latestScan != null && scans.size >= 2) {
            val latestDate = parseDate(latestScan.date) ?: today
            val ref = scans.dropLast(1).lastOrNull { s ->
                parseDate(s.date)?.let { d -> !d.isAfter(latestDate.minusDays(7)) } ?: false
            }
            if (ref != null) {
                val delta = latestScan.weightKg!! - ref.weightKg!!
                if (abs(delta) >= 0.3) {
                    val up = delta > 0
                    insights.add(
                        RuleInsight(
                            id = "weight_trend",
                            kind = KIND_WEIGHT,
                            label = "体重趋势",
                            title = "体重较 ${ref.date.takeLast(5)} ${if (up) "增加" else "下降"} ${fmt1(abs(delta))} kg（当前 ${fmt1(latestScan.weightKg!!)} kg）",
                            evidence = "对比 ${ref.date}（${fmt1(ref.weightKg!!)} kg）与 ${latestScan.date}（${fmt1(latestScan.weightKg!!)} kg）两次体测",
                            suggestion = "若在减脂期，每周下降 0.25%~0.75% 体重较稳；若体重连续两周不动，再微调热量或活动量。",
                            actionLabel = "去饮食看目标",
                            actionType = ACTION_DIET
                        )
                    )
                }
            }
        }

        // 8) 训练节奏（距离上次训练天数）
        val lastSession = real.lastOrNull { parseDate(it.date) != null }
        if (lastSession != null) {
            val lastDate = parseDate(lastSession.date)!!
            val daysSince = ChronoUnit.DAYS.between(lastDate, today).toInt()
            val lastLabel = "上次训练：${lastSession.date.takeLast(5)}「${lastSession.planName.ifBlank { "训练" }.take(14)}」"
            when {
                daysSince <= 1 -> insights.add(
                    RuleInsight(
                        id = "rhythm_recent",
                        kind = KIND_RHYTHM,
                        label = "训练节奏",
                        title = "最近一次训练在${if (daysSince == 0) "今天" else "昨天"}，近 28 天共 ${in28.size} 次",
                        evidence = "$lastLabel，累计 ${lastSession.totalSets} 组 / ${lastSession.volumeKg.roundToInt()} kg",
                        suggestion = if (nextPlan != null) "恢复期保证睡眠与蛋白质，下一次可安排「${nextPlan.name}」。" else "恢复期保证睡眠与蛋白质，再安排下一次训练。",
                        actionLabel = "去训练日",
                        actionType = ACTION_PLANS,
                        actionTarget = nextPlan?.id.orEmpty()
                    )
                )
                daysSince <= 3 -> insights.add(
                    RuleInsight(
                        id = "rhythm_normal",
                        kind = KIND_RHYTHM,
                        label = "训练节奏",
                        title = "距离上次训练 $daysSince 天，恢复间隔合理",
                        evidence = "$lastLabel；近 28 天共 ${in28.size} 次训练",
                        suggestion = if (nextPlan != null) "可按计划进行下一次「${nextPlan.name}」，注意同一肌群间隔 48 小时。" else "可按计划进行下一次训练，注意同一肌群间隔 48 小时。",
                        actionLabel = "去训练日",
                        actionType = ACTION_PLANS,
                        actionTarget = nextPlan?.id.orEmpty()
                    )
                )
                else -> insights.add(
                    RuleInsight(
                        id = "rhythm_gap",
                        kind = KIND_RHYTHM,
                        label = "训练节奏",
                        title = "距离上次训练已 $daysSince 天",
                        evidence = "$lastLabel；近 28 天共 ${in28.size} 次训练",
                        suggestion = "如果只是主动休息可忽略；若停练较久，先回到每周 2~3 练并把重量降 10% 找感觉。",
                        actionLabel = "去训练日",
                        actionType = ACTION_PLANS,
                        actionTarget = nextPlan?.id.orEmpty()
                    )
                )
            }
        }

        val priority = listOf(
            KIND_PUSH_PULL, KIND_PROTEIN, KIND_FREQUENCY, KIND_VOLUME,
            KIND_MUSCLE_GAP, KIND_STRENGTH, KIND_WEIGHT, KIND_RHYTHM
        )
        val picked = insights
            .distinctBy { it.kind }
            .sortedBy { priority.indexOf(it.kind).let { idx -> if (idx < 0) 99 else idx } }
            .take(5)
        val guidance = "基于近 28 天 ${in28.size} 次真实训练、${state.nutritionDays.size} 天饮食与 ${state.bodyScans.size} 次体测记录生成"
        return InsightReport(hasEnoughData = true, sessionsConsidered = in28.size, guidance = guidance, insights = picked)
    }
}
