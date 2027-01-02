package com.personal.fitlog.core.coach

import com.personal.fitlog.core.LogicV2
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.BodyScan
import com.personal.fitlog.model.UserProfile
import kotlin.math.roundToInt

/**
 * V2.12.0: explainable AI-profile-based nutrition target suggestion (pure JVM, offline-friendly).
 * Uses the structured AI self-assessment + latest complete body scan + weekly training days + meal rhythm.
 * UI must show a before/after preview and require explicit user confirmation before writing AppSettings.
 */
object AiTargetAdvisor {
    data class TargetSuggestion(
        val trainKcal: Int,
        val restKcal: Int,
        val trainProteinG: Int,
        val restProteinG: Int,
        val bmr: Double,
        val tdee: Double,
        val activityFactor: Double,
        val bmrSource: String,
        val weightKg: Double,
        val weightSource: String,
        val goalLabel: String,
        val goalAdjustDesc: String,
        val proteinFactor: Double,
        val basis: List<String>,
        val mealDistribution: String,
        val safetyNote: String
    )

    private fun latest(scans: List<BodyScan>): BodyScan? =
        scans.sortedWith(compareBy<BodyScan> { it.date }.thenBy { it.updatedAt }).lastOrNull()

    /**
     * V2.14.0: returns human-readable missing inputs before an AI target suggestion may be shown.
     * UI MUST NOT display estimated calories/protein while this list is non-empty (avoids showing guesses from defaults
     * before the user finishes the assessment).
     */
    fun missingInputs(state: AppState): List<String> {
        val p: UserProfile = state.userProfile
        val scan = latest(state.bodyScans)
        val out = mutableListOf<String>()
        val goals = (if (p.goalTypes.isNotEmpty()) p.goalTypes else p.goalType.split("、", "+", ",", "，").map { it.trim() })
            .map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (goals.isEmpty()) out += "主要目标"
        if (p.trainingLevel.isBlank()) out += "训练经验"
        if (p.injuryNote.isBlank()) out += "伤病/不适（没有也请选「无」）"
        if (p.dietPreference.isBlank()) out += "饮食偏好（没有也请选「无」）"
        if (p.eveningSnack.isBlank()) out += "晚间/夜宵习惯"
        if (p.dailyActivity.isBlank()) out += "日常活动量"
        if (p.sleepQuality.isBlank()) out += "睡眠质量"
        if (p.dietContext.isBlank()) out += "饮食场景"
        if (scan?.weightKg == null || scan.weightKg !in 30.0..300.0) out += "体重（到「身体数据与体测」记录一次）"
        if (p.heightCm !in 120.0..230.0) out += "身高（到「个人资料」补充）"
        if (p.age !in 12..100) out += "年龄（到「个人资料」补充）"
        return out
    }

    private fun round50(v: Double): Int = ((v / 50.0).roundToInt() * 50).coerceAtLeast(1000)

    fun suggest(state: AppState): TargetSuggestion {
        val p: UserProfile = state.userProfile
        val scan = latest(state.bodyScans)
        // Weight: latest scan weight > target? no; fallback to BMI 22 reference weight from height
        val refWeight = (22.0 * (p.heightCm / 100.0) * (p.heightCm / 100.0)).coerceIn(42.0, 110.0)
        val scanWeight = scan?.weightKg?.takeIf { it in 30.0..300.0 }
        val weight = scanWeight ?: refWeight
        val weightSource = if (scanWeight != null) "最近体测（${scan?.date ?: "已记录"}）" else "按身高 BMI 22 估算（尚未记录体重）"

        val scanBmr = scan?.bmrKcal?.takeIf { it in 800.0..5000.0 }
        val bmr = scanBmr ?: LogicV2.estimateBmr(p, weight)
        val bmrSource = if (scanBmr != null) "最近体测报告 BMR" else "Mifflin-St Jeor 公式估算"

        // Activity factor: prefer self-assessed daily activity; fallback to weekly training days.
        val dailyAct = p.dailyActivity.trim()
        val activityFromDaily = when {
            dailyAct.contains("久坐") -> 1.25
            dailyAct.contains("轻度") -> 1.35
            dailyAct.contains("站立") || dailyAct.contains("经常走动") -> 1.45
            dailyAct.contains("体力") -> 1.60
            else -> null
        }
        val activityFromDays = when {
            p.weeklyDays <= 1 -> 1.20
            p.weeklyDays == 2 -> 1.28
            p.weeklyDays == 3 -> 1.38
            p.weeklyDays == 4 -> 1.46
            else -> 1.54
        }
        var factor = activityFromDaily ?: activityFromDays
        if (activityFromDaily != null && p.weeklyDays >= 4) factor = (factor + 0.04).coerceAtMost(1.68)
        if (activityFromDaily == null && dailyAct.isNotBlank()) factor = activityFromDays
        // Very light daily activity + many training days: keep plausible range
        factor = factor.coerceIn(1.15, 1.70)
        val tdee = bmr * factor

        val goalList = (if (p.goalTypes.isNotEmpty()) p.goalTypes else p.goalType.split("、", "+", ",", "，").map { it.trim() })
            .map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val goal = goalList.joinToString("、")
        val isRecomp = goalList.contains("减脂") && goalList.contains("增肌")
        val (goalLabel, rawTrain, adjustDesc) = when {
            isRecomp -> Triple("减脂+增肌（身体重组）", tdee * 0.95, "身体重组：接近维持热量（约95%TDEE）+ 高蛋白 + 力量训练，不做大幅缺口或大幅盈余")
            goal.contains("减脂") -> Triple(goal, tdee * 0.82, "热量缺口约 18%TDEE（不低于 BMR 保底）")
            goal.contains("增肌") -> Triple(goal, tdee * 1.10, "热量盈余约 10%TDEE，支持训练恢复与肌肉合成")
            goal.contains("塑形") -> Triple(goal, tdee * 0.93, "轻微热量缺口约 7%TDEE，兼顾减脂与训练表现")
            goal.contains("力量") -> Triple(goal, tdee * 1.05, "小幅盈余约 5%TDEE，优先保证训练强度")
            goal.contains("体态") -> Triple(goal, tdee * 0.98, "接近维持热量，配合力量训练改善体态")
            goal.contains("健康") -> Triple(goal, tdee * 1.0, "维持热量，均衡饮食与规律活动")
            else -> Triple("未选择目标（按健康维持）", tdee * 1.0, "未选择目标类型，暂按维持热量估算")
        }
        val floorKcal = maxOf(bmr * 1.05, if (p.gender == "female") 1200.0 else 1400.0)
        val trainKcal = round50(maxOf(rawTrain, floorKcal))
        val restCut = when {
            isRecomp -> 100
            goal.contains("减脂") -> 250
            goal.contains("增肌") -> 150
            goal.contains("塑形") -> 150
            goal.contains("力量") -> 100
            else -> 100
        }
        val restKcal = round50(maxOf(trainKcal - restCut.toDouble(), floorKcal))

        val proteinFactor = when {
            isRecomp -> 2.0
            goal.contains("减脂") -> 2.0
            goal.contains("增肌") -> 1.8
            goal.contains("塑形") -> 1.9
            goal.contains("力量") -> 1.7
            goal.contains("健康") || goal.contains("体态") -> 1.4
            else -> 1.6
        }
        val trainProtein = (weight * proteinFactor).roundToInt().coerceIn(60, 220)
        val restProtein = (trainProtein - 8).coerceIn(55, 220)

        val mealCount = p.mealCount.coerceIn(1, 6)
        val snack = p.eveningSnack.trim()
        val snackNote = if (snack.isNotBlank() && snack != "不吃夜宵") {
            "；晚间「$snack」可安排 100~150 kcal 并补 10~15g 蛋白（如无糖酸奶/水煮蛋/豆浆），计入全天总量"
        } else ""
        val mealDistribution = if (mealCount == 2) {
            "按你每日 2 餐的节律：两顿正餐各分配约 ${(trainProtein / 2.0).roundToInt()}~${(trainProtein / 2.0).roundToInt() + 5}g 蛋白$snackNote"
        } else {
            "每日 $mealCount 餐：每餐约 ${(trainProtein.toDouble() / mealCount).roundToInt()}g 蛋白$snackNote"
        }

        val basis = buildList {
            add("体重 ${String.format(java.util.Locale.US, "%.1f", weight)}kg（$weightSource）")
            add("BMR 约 ${bmr.roundToInt()} kcal（$bmrSource）")
            add("活动系数 ${String.format(java.util.Locale.US, "%.2f", factor)}（${if (dailyAct.isNotBlank()) "日常活动：$dailyAct" else "按每周 ${p.weeklyDays} 练估算"}）→ TDEE 约 ${tdee.roundToInt()} kcal")
            add("目标：$goalLabel → $adjustDesc")
            add("蛋白质系数 ${String.format(java.util.Locale.US, "%.1f", proteinFactor)} g/kg × ${String.format(java.util.Locale.US, "%.1f", weight)}kg")
            if (goalList.size > 1) add("多目标组合：$goal（按优先级/身体重组规则处理）")
            if (p.sleepQuality.isNotBlank()) add("睡眠质量：${p.sleepQuality}${if (p.bedTime.isNotBlank()) "（${p.bedTime} 入睡 / ${p.wakeTime} 起床）" else ""}")
            add("数值按 50 kcal 取整，并保底不低于 BMR × 1.05；训练日与休息日蛋白质相差约 8g")
        }
        val safety = when {
            isRecomp -> "身体重组（同时减脂增肌）进度比单纯减脂/增肌慢：重点看腰围、体脂率与力量趋势，建议每 2~4 周复盘一次；不要同时追求大幅热量缺口和大重量增长。"
            goal.contains("减脂") -> "减脂目标已做保底，不建议低于 BMR 极端节食；每 2~4 周按体重与腰围趋势微调。"
            else -> "以上为基于画像与体测的参考估算，不是医疗处方；如有肾病、糖尿病、孕期等请先咨询医生/营养师。"
        }
        return TargetSuggestion(
            trainKcal = trainKcal, restKcal = restKcal,
            trainProteinG = trainProtein, restProteinG = restProtein,
            bmr = bmr, tdee = tdee, activityFactor = factor, bmrSource = bmrSource,
            weightKg = weight, weightSource = weightSource,
            goalLabel = goalLabel, goalAdjustDesc = adjustDesc, proteinFactor = proteinFactor,
            basis = basis, mealDistribution = mealDistribution, safetyNote = safety
        )
    }
}
