package com.personal.fitlog.core.ai

import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.InsightEngine
import com.personal.fitlog.core.LogicV2
import com.personal.fitlog.model.AiBlock
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.DayNutrition
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * V2.15.0 (G2.2 AI-2): deterministic, offline "local rules first" proactive insight cards.
 * - At most ONE card per page (HOME / TRAIN / DIET / REVIEW).
 * - Every card carries explicit evidence + a model/source label ("本地规则 · 离线可用").
 * - Never invents data: unlogged meals are not treated as 0 intake; insufficient history shows guidance.
 * - Pure JVM, testable; UI only renders [AiBlock] / [ProactiveInsight].
 */
data class ProactiveInsight(
    val id: String,
    val page: String,
    val type: String, // insight | meal_gap | recovery | weekly_review | guidance
    val title: String,
    val body: String,
    val evidence: List<String>,
    val modelLabel: String = ProactiveInsightEngine.MODEL_LOCAL,
    val actionLabel: String = "",
    val actionType: String = ProactiveInsightEngine.ACTION_NONE,
    val actionTarget: String = ""
) {
    /** Primary block for host rendering. */
    fun toAiBlock(): AiBlock = AiBlock.insightCard(
        id = id, title = title, body = body, evidence = evidence, modelLabel = modelLabel,
        actionLabel = actionLabel, actionType = actionType, actionTarget = actionTarget
    )

    /** Insight card + standalone evidence block (for AiBlock-capable hosts / future coach message blocks). */
    fun toBlocks(): List<AiBlock> = listOf(
        toAiBlock(),
        AiBlock.evidence(evidence, title = "依据", modelLabel = modelLabel)
    )
}

object ProactiveInsightEngine {
    const val MODEL_LOCAL = "本地规则 · 离线可用"
    const val PAGE_HOME = "home"
    const val PAGE_TRAIN = "train"
    const val PAGE_DIET = "diet"
    const val PAGE_REVIEW = "review"

    const val ACTION_NONE = "none"
    const val ACTION_DIET = "diet"
    const val ACTION_TRAIN = "train"
    const val ACTION_PLANS = "plans"
    const val ACTION_COACH = "coach"
    const val ACTION_PICK_PLAN = "pick_plan"
    const val ACTION_LOG_FIRST_MEAL = "log_first_meal"
    const val ACTION_LOG_MEAL = "log_meal"
    const val ACTION_REVIEW = "review"

    private fun parseDate(s: String): LocalDate? = runCatching { LocalDate.parse(s.trim()) }.getOrNull()

    // V2.19.x fix: "基线导入" sessions (legacy fromSeed=true) are real training history imported from older
    // versions and are listed under 全部记录; excluding them made the weekly insight show 2 sessions while the
    // list, weekly summary poster, home cards and AI context counted 4. All history records now count.
    private fun realHistory(state: AppState, today: LocalDate): List<Pair<LocalDate, com.personal.fitlog.model.WorkoutSession>> =
        state.history.mapNotNull { s -> parseDate(s.date)?.takeIf { !it.isAfter(today) }?.let { d -> d to s } }

    private fun nutritionToday(state: AppState, today: LocalDate): Triple<DayNutrition, com.personal.fitlog.core.NutritionSummary, Boolean> {
        val todayStr = today.toString()
        val day = state.nutritionDays[todayStr] ?: DayNutrition(todayStr, mode = "auto")
        val hasWorkout = state.history.any { it.date == todayStr && it.totalSets > 0 }
        val bmr = LogicV2.effectiveBmr(state.bodyScans, state.userProfile)
        val summary = Engine.computeNutrition(day, state.healthDaily[todayStr], bmr, state.settings, hasWorkout)
        return Triple(day, summary, hasWorkout)
    }

    /** One optional card for the requested page; disabled globally via settings.aiProactiveCardsEnabled. */
    fun buildForPage(state: AppState, page: String, today: LocalDate = LocalDate.now()): ProactiveInsight? {
        if (!state.settings.aiProactiveCardsEnabled) return null
        return when (page) {
            PAGE_HOME -> buildHome(state, today)
            PAGE_TRAIN -> buildTrain(state, today)
            PAGE_DIET -> buildDiet(state, today)
            PAGE_REVIEW -> buildReview(state, today)
            else -> null
        }
    }

    private fun buildHome(state: AppState, today: LocalDate): ProactiveInsight {
        val real = realHistory(state, today)
        val todayStr = today.toString()
        val (day, summary, hasWorkoutToday) = nutritionToday(state, today)
        val mealsCount = day.meals.size

        // 1) Today's protein gap — only when actual meals are logged today; never treats unlogged meals as 0.
        if (mealsCount > 0 && summary.proteinG < summary.proteinTargetG * 0.7) {
            val gap = (summary.proteinTargetG - summary.proteinG).roundToInt().coerceAtLeast(1)
            return ProactiveInsight(
                id = "home_protein_$todayStr",
                page = PAGE_HOME, type = "meal_gap",
                title = "今天蛋白还差约 ${gap}g",
                body = "今天已记录 ${mealsCount} 餐，蛋白 ${summary.proteinG.roundToInt()} / ${summary.proteinTargetG}g。下一餐补 25~35g 优质蛋白（鸡蛋、奶、鸡胸、鱼或豆制品）即可，不用一次硬塞。",
                evidence = listOf(
                    "今日已记录 ${mealsCount} 餐：热量 ${summary.consumedKcal} / ${summary.targetKcal} kcal，蛋白 ${summary.proteinG.roundToInt()} / ${summary.proteinTargetG}g",
                    "只按今天已记录的餐次统计，未记录部分不当作 0 摄入判断",
                    "目标来源：每日营养目标（训练日/休息日自动切换）"
                ),
                actionLabel = "去记一餐", actionType = ACTION_DIET
            )
        }

        // 2) Training suggestion / recovery
        val nextPlan = Engine.nextRotationPlan(state)
        val last = real.lastOrNull()?.second
        val lastDate = real.lastOrNull()?.first
        val cutoff14 = today.minusDays(13)
        val bal = Engine.muscleBalance(state.history, 14, today)
        val push = bal["推(胸/肩/三头)"] ?: 0
        val pull = bal["拉(背/后束/二头)"] ?: 0
        val legs = bal["腿臀"] ?: 0
        val balanceLine = "近 14 天正式组：推 $push / 拉 $pull / 腿臀 $legs"

        if (hasWorkoutToday) {
            val todaySessions = real.filter { it.first == today }.map { it.second }
            val sets = todaySessions.sumOf { it.totalSets }
            val minutes = todaySessions.sumOf { it.durationSec } / 60
            return ProactiveInsight(
                id = "home_recovery_$todayStr",
                page = PAGE_HOME, type = "recovery",
                title = "今天已训练，接下来把恢复做好",
                body = "已完成 $sets 个正式组、约 $minutes 分钟训练。训练后 1~2 小时内吃一餐含 20~35g 蛋白的正餐，今晚优先保证睡眠，同一肌群 48 小时内不重复大强度练。",
                evidence = listOf(
                    "今日训练 ${todaySessions.size} 次 · 正式组 $sets · 用时约 $minutes 分钟",
                    balanceLine,
                    if (mealsCount > 0) "今日饮食已记录 ${mealsCount} 餐 · 蛋白 ${summary.proteinG.roundToInt()} / ${summary.proteinTargetG}g" else "今日尚未记餐（未记录不当作 0 摄入）"
                ),
                actionLabel = "看训练记录", actionType = ACTION_REVIEW
            )
        }

        if (last == null) {
            return ProactiveInsight(
                id = "home_guidance_no_history",
                page = PAGE_HOME, type = "guidance",
                title = if (nextPlan != null) "从「${nextPlan.name}」开始第一次训练" else "先建立你的训练日模板",
                body = "还没有正式训练记录。第一次训练以熟悉动作和记录组次为主，完成 20~30 分钟即可；记录 2 次训练后会生成推拉平衡与恢复建议。",
                evidence = listOf("真实训练记录：0 次", "当前可用训练日：${state.plans.size} 套", "建议不来自演示假数据，只基于你的本机记录"),
                actionLabel = "去训练", actionType = ACTION_TRAIN
            )
        }

        val gapDays = lastDate?.let { ChronoUnit.DAYS.between(it, today).toInt() } ?: 0
        if (gapDays >= 5) {
            return ProactiveInsight(
                id = "home_restart_$todayStr",
                page = PAGE_HOME, type = "insight",
                title = "已间隔 ${gapDays} 天没训练，今天先找回节奏",
                body = "下一课建议从「${nextPlan?.name ?: last.planName}」开始：重量可先降一档，完成 20~30 分钟、每组留 2~3 次余力，比一次练到力竭更利于恢复。",
                evidence = listOf("上次训练：${last.date} ${last.planName} · ${last.totalSets} 组", balanceLine, "停练后前 1~2 次以动作质量与习惯恢复为主"),
                actionLabel = "去训练", actionType = ACTION_TRAIN
            )
        }

        val title = if (nextPlan != null && nextPlan.id != state.selectedPlanId) "下一课建议：${nextPlan.name}" else "今天按计划推进「${nextPlan?.name ?: last.planName}」"
        val body = if (push > pull * 1.5 && push >= 8) {
            "近两周推力明显多于拉力，今天优先划船/下拉/面拉等背部动作，让推拉组数接近 1:1。"
        } else {
            "上次训练是 ${last.date.takeLast(5)}「${last.planName}」。热身 8 分钟后按计划完成今天课表，每组留 1~3 次余力。"
        }
        return ProactiveInsight(
            id = "home_training_$todayStr",
            page = PAGE_HOME, type = "insight",
            title = title, body = body,
            evidence = listOf("上次训练：${last.date} ${last.planName} · ${last.totalSets} 组", balanceLine, "已选训练日：${state.plans.firstOrNull { it.id == state.selectedPlanId }?.name ?: "未选择"}"),
            actionLabel = "去训练", actionType = ACTION_TRAIN
        )
    }

    private fun buildTrain(state: AppState, today: LocalDate): ProactiveInsight {
        val exs = state.draft?.exercises ?: emptyList()
        val totalSets = exs.sumOf { e -> e.sets.count { !it.warmup } }
        val doneSets = exs.sumOf { e -> e.sets.count { it.done && !it.warmup } }
        if (doneSets > 0) {
            val remaining = (totalSets - doneSets).coerceAtLeast(0)
            val vol = exs.sumOf { e -> e.sets.filter { it.done && !it.warmup }.sumOf { it.kg * it.reps } }.roundToInt()
            return ProactiveInsight(
                id = "train_progress_${state.draft?.planId ?: "draft"}",
                page = PAGE_TRAIN, type = "insight",
                title = if (remaining > 0) "本次训练已完成 $doneSets/$totalSets 组" else "本次训练 $totalSets 组已全部勾完",
                body = if (remaining > 0) "还剩 $remaining 组。组间休息 60~120 秒，按动作质量完成；如果某组明显掉力，下一组降重 5%~10%。" else "检查动作备注后点「完成训练」归档；训练后补 20~35g 蛋白并记录，方便复盘。",
                evidence = listOf("已勾正式组 $doneSets / 总计 $totalSets 组 · 已记录容量约 $vol kg", "当前草稿：${state.draft?.planName ?: "未命名"}", "正式组不含热身组"),
                actionLabel = if (remaining > 0) "继续训练" else "", actionType = ACTION_NONE
            )
        }

        val real = realHistory(state, today)
        val last = real.lastOrNull()?.second
        val lastDate = real.lastOrNull()?.first
        val nextPlan = Engine.nextRotationPlan(state)
        val currentPlan = state.plans.firstOrNull { it.id == state.selectedPlanId }
        val recent7 = real.count { !it.first.isBefore(today.minusDays(6)) }
        val bal = Engine.muscleBalance(state.history, 14, today)
        val push = bal["推(胸/肩/三头)"] ?: 0
        val pull = bal["拉(背/后束/二头)"] ?: 0
        val legs = bal["腿臀"] ?: 0
        val balanceLine = "近 14 天正式组：推 $push / 拉 $pull / 腿臀 $legs"

        if (last == null) {
            return ProactiveInsight(
                id = "train_guidance_first",
                page = PAGE_TRAIN, type = "guidance",
                title = if (currentPlan != null) "从「${currentPlan.name}」开始第一课" else "先选一套训练日模板",
                body = "还没有正式训练记录。先完成今天课表的 20~30 分钟，勾选完成的组并归档；有 2 次记录后会给出轮换与推拉平衡建议。",
                evidence = listOf("真实训练记录：0 次", "当前训练日：${currentPlan?.name ?: state.plans.firstOrNull()?.name ?: "未选择"}", "训练日模板共 ${state.plans.size} 套"),
                actionLabel = "选择训练日", actionType = ACTION_PICK_PLAN
            )
        }

        if (recent7 == 0) {
            return ProactiveInsight(
                id = "train_restart_$today",
                page = PAGE_TRAIN, type = "insight",
                title = "近 7 天还没有训练记录",
                body = "上次训练是 ${last.date.takeLast(5)}「${last.planName}」。今天从「${nextPlan?.name ?: last.planName}」开始恢复，重量先降一档，完成 20~30 分钟即可，不必补练到力竭。",
                evidence = listOf("上次训练：${last.date} ${last.planName} · ${last.totalSets} 组", "近 7 天训练 0 次；近 28 天 ${real.count { !it.first.isBefore(today.minusDays(27)) }} 次", balanceLine),
                actionLabel = "选择训练日", actionType = ACTION_PICK_PLAN
            )
        }

        if (nextPlan != null && currentPlan != null && currentPlan.id != nextPlan.id) {
            return ProactiveInsight(
                id = "train_next_$today",
                page = PAGE_TRAIN, type = "insight",
                title = "下一课建议：${nextPlan.name}",
                body = if (push > pull * 1.5 && push >= 8) "近两周推 $push 组明显多于拉 $pull 组，优先练这套/补背部拉力动作，让推拉更均衡。" else "按轮换与恢复规则，下一课优先这一套；若今天睡眠不足或肌肉仍酸痛，可改成 20 分钟轻量或拉伸。",
                evidence = listOf("上次训练：${last.date} ${last.planName} · ${last.totalSets} 组", balanceLine, "当前计划：${currentPlan.name}；建议下一课：${nextPlan.name}"),
                actionLabel = "切换/查看训练日", actionType = ACTION_PICK_PLAN
            )
        }

        return ProactiveInsight(
            id = "train_ready_$today",
            page = PAGE_TRAIN, type = "insight",
            title = "今天按「${currentPlan?.name ?: last.planName}」开始",
            body = "近 7 天已训练 $recent7 次，节奏保持得不错。先做 8 分钟热身，再按课表完成；每组留 1~3 次余力，动作质量优先。",
            evidence = listOf("近 7 天训练 $recent7 次 · 上次 ${last.date} ${last.planName}", balanceLine, "当前训练日：${currentPlan?.name ?: "未选择"}"),
            actionLabel = "选择训练日", actionType = ACTION_PICK_PLAN
        )
    }

    private fun buildDiet(state: AppState, today: LocalDate): ProactiveInsight {
        val todayStr = today.toString()
        val (day, summary, _) = nutritionToday(state, today)
        val mealsCount = day.meals.size
        if (mealsCount == 0) {
            return ProactiveInsight(
                id = "diet_empty_$todayStr",
                page = PAGE_DIET, type = "guidance",
                title = "今天还没有记餐",
                body = "记第一餐后会按“已记录餐次”给出今天的蛋白与热量进度建议；未记录的部分不会当作 0 摄入来判断摄入不足。",
                evidence = listOf("今日已记录 0 餐", "目标参考：热量 ${summary.targetKcal} kcal / 蛋白 ${summary.proteinTargetG}g", "未记录的餐次不按 0 摄入判断，不推断摄入不足"),
                actionLabel = "记第一餐", actionType = ACTION_LOG_FIRST_MEAL
            )
        }

        val mealsLine = "今日已记录 $mealsCount 餐：热量 ${summary.consumedKcal} / ${summary.targetKcal} kcal，蛋白 ${summary.proteinG.roundToInt()} / ${summary.proteinTargetG}g"
        val coverageNote = "仅按今天已记录餐次统计；如果还有餐没记，实际摄入可能更高"

        if (summary.proteinG < summary.proteinTargetG * 0.7) {
            val gap = (summary.proteinTargetG - summary.proteinG).roundToInt().coerceAtLeast(1)
            return ProactiveInsight(
                id = "diet_protein_$todayStr",
                page = PAGE_DIET, type = "meal_gap",
                title = "今天蛋白还差约 ${gap}g",
                body = "下一餐补 25~35g 优质蛋白即可（鸡蛋、无糖酸奶/牛奶、鸡胸/鱼虾或豆腐豆干）。不需要一次吃很撑，把剩余蛋白分到下一餐或晚间加餐更稳。",
                evidence = listOf(mealsLine, coverageNote, "蛋白目标来自当前每日营养目标（训练日/休息日自动切换）"),
                actionLabel = "记下一餐", actionType = ACTION_LOG_MEAL
            )
        }

        if (summary.remainingKcal < -100) {
            val over = abs(summary.remainingKcal)
            return ProactiveInsight(
                id = "diet_over_$todayStr",
                page = PAGE_DIET, type = "insight",
                title = "今日热量已超出约 ${over} kcal",
                body = "偶尔超出不用极端节食或跳过下一餐来补偿。下一餐以蔬菜 + 优质蛋白为主、少油少糖，明天回到正常目标继续即可。",
                evidence = listOf(mealsLine, coverageNote, "超出部分按当前目标 ${summary.targetKcal} kcal 计算"),
                actionLabel = ""
            )
        }

        if (summary.proteinG >= summary.proteinTargetG * 0.8) {
            val left = summary.remainingKcal.coerceAtLeast(0)
            return ProactiveInsight(
                id = "diet_on_track_$todayStr",
                page = PAGE_DIET, type = "insight",
                title = "今天营养进度不错",
                body = "蛋白已达到目标约 ${((summary.proteinG / summary.proteinTargetG.coerceAtLeast(1).toDouble()) * 100).roundToInt().coerceAtMost(120)}%。还可摄入约 $left kcal，优先补蔬菜与适量主食，不必硬塞。",
                evidence = listOf(mealsLine, "剩余热量约 $left kcal（基于当前目标）", coverageNote),
                actionLabel = "记下一餐", actionType = ACTION_LOG_MEAL
            )
        }

        return ProactiveInsight(
            id = "diet_summary_$todayStr",
            page = PAGE_DIET, type = "insight",
            title = "今天已记 $mealsCount 餐，继续按节奏吃",
            body = "蛋白 ${summary.proteinG.roundToInt()} / ${summary.proteinTargetG}g，还可摄入约 ${summary.remainingKcal.coerceAtLeast(0)} kcal。下一餐把蛋白和蔬菜补上，按你的真实餐次节奏安排即可。",
            evidence = listOf(mealsLine, coverageNote, "未记录日/未记录餐次不按 0 摄入平均"),
            actionLabel = "记下一餐", actionType = ACTION_LOG_MEAL
        )
    }

    private fun buildReview(state: AppState, today: LocalDate): ProactiveInsight {
        val real = realHistory(state, today)
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val lastWeekStart = weekStart.minusWeeks(1)
        val lastWeekEnd = weekStart.minusDays(1)
        val thisWeek = real.filter { !it.first.isBefore(weekStart) && !it.first.isAfter(today) }
        val lastWeek = real.filter { !it.first.isBefore(lastWeekStart) && !it.first.isAfter(lastWeekEnd) }
        val volThis = thisWeek.sumOf { it.second.volumeKg }
        val volLast = lastWeek.sumOf { it.second.volumeKg }
        val dietDaysThisWeek = state.nutritionDays.values.filter { d ->
            val dt = parseDate(d.date) ?: return@filter false
            d.meals.isNotEmpty() && !dt.isBefore(weekStart) && !dt.isAfter(today)
        }
        val avgP = if (dietDaysThisWeek.isEmpty()) null else dietDaysThisWeek.sumOf { d -> d.meals.sumOf { it.proteinG } } / dietDaysThisWeek.size
        val evidence = mutableListOf<String>()
        evidence += "本周（$weekStart~$today）训练 ${thisWeek.size} 次 · 总容量 ${volThis.roundToInt()} kg"
        evidence += if (lastWeek.isEmpty()) "上周没有训练记录" else "上周训练 ${lastWeek.size} 次 · 容量 ${volLast.roundToInt()} kg"
        evidence += if (dietDaysThisWeek.isEmpty()) "本周暂无饮食记录（未记录不按 0 摄入评估）" else "本周有饮食记录 ${dietDaysThisWeek.size} 天 · 有记录日日均蛋白 ${avgP?.roundToInt()}g"
        evidence += "周统计从周一开始，按本机训练历史全部记录统计（含基线导入；上方「排除基线导入」仅筛选列表）"

        if (real.isEmpty()) {
            return ProactiveInsight(
                id = "review_guidance_$weekStart",
                page = PAGE_REVIEW, type = "guidance",
                title = "还没有可复盘的训练记录",
                body = "完成并归档 1~2 次训练后，这里会按周汇总训练频率、容量变化与饮食记录；也可以现在让私教帮你安排第一周计划。",
                evidence = evidence,
                actionLabel = "让私教排第一周", actionType = ACTION_COACH,
                actionTarget = "我是新手，请结合我的画像帮我安排第一周的训练和饮食节奏，不要改我的历史记录。"
            )
        }

        if (thisWeek.isEmpty()) {
            return ProactiveInsight(
                id = "review_empty_week_$weekStart",
                page = PAGE_REVIEW, type = "weekly_review",
                title = "本周还没有训练记录",
                body = "如果只是忙碌或恢复期，不用补练到力竭；先安排 1~2 次 20~30 分钟的轻量训练找回节奏，或者让私教结合你的近期状态重新排一周。",
                evidence = evidence,
                actionLabel = "让私教帮我排本周", actionType = ACTION_COACH,
                actionTarget = "请根据我的真实训练与饮食记录，帮我安排本周 2~3 次可执行的训练，并说明如何逐步恢复。"
            )
        }

        val deltaPct = if (volLast > 0) ((volThis - volLast) / volLast * 100.0) else null
        val trendText = when {
            deltaPct == null -> "本周恢复训练，暂时没有上周容量可直接比较"
            deltaPct >= 10 -> "容量较上周提升约 ${deltaPct.roundToInt()}%，进步明显；下周增量控制在 5%~10% 更稳，避免一次跳太多。"
            deltaPct <= -20 -> "容量较上周下降约 ${abs(deltaPct).roundToInt()}%；若是疲劳、睡眠不足或忙碌，先恢复规律比硬追容量更重要。"
            else -> "容量与上周基本持平，训练节奏稳定；可以继续渐进增加重量或次数。"
        }
        val proteinText = if (avgP == null) "" else " 本周有记录的 ${dietDaysThisWeek.size} 天日均蛋白约 ${avgP.roundToInt()}g（未记录日不计入平均）。"
        return ProactiveInsight(
            id = "review_week_$weekStart",
            page = PAGE_REVIEW, type = "weekly_review",
            title = "本周已训练 ${thisWeek.size} 次 · 容量 ${volThis.roundToInt()} kg",
            body = "$trendText$proteinText 想要结合体测与饮食做更细的调整，可让私教做完整复盘。",
            evidence = evidence,
            actionLabel = "让私教详细复盘", actionType = ACTION_COACH,
            actionTarget = "请复盘我近 4 周的训练频率、容量趋势、推拉平衡与饮食蛋白记录，指出最值得改的一点，不要改课表。"
        )
    }
}
