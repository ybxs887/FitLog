package com.personal.fitlog.core

/**
 * V2.25: pure-JVM scoring for the official 练前状态自检 plugin (sdui_precheck).
 * Inputs are 3 quick subjective answers + optional discomfort / menstrual status; output is a transparent 0-10 readiness
 * score, a 4-level action category and concrete, conservative training advice. Not a medical diagnosis.
 */
data class PrecheckResult(
    val score: Int,
    val level: String, // good | moderate | low | stop
    val title: String,
    val summary: String,
    val advice: List<String>
)

object PrecheckEngine {
    /**
     * V2.31.1 fix: the UI lists the best option first (chip index 0 = best: ≥7h / 无 / 充足), while scoring and the
     * stored [PrecheckLog] use the ascending convention 0 = worst .. 2 = best. Convert UI chip index -> score value.
     */
    fun fromUiChoice(uiIndex: Int): Int = 2 - uiIndex.coerceIn(0, 2)

    const val LEVEL_GOOD = "good"
    const val LEVEL_MODERATE = "moderate"
    const val LEVEL_LOW = "low"
    const val LEVEL_STOP = "stop"

    fun evaluate(sleep: Int, soreness: Int, energy: Int, discomfort: Int = 0, menstrual: Int = 0): PrecheckResult {
        val s = sleep.coerceIn(0, 2)
        val so = soreness.coerceIn(0, 2)
        val e = energy.coerceIn(0, 2)
        val d = discomfort.coerceIn(0, 2)
        val m = menstrual.coerceIn(0, 2)

        if (d == 2) {
            return PrecheckResult(
                score = 0, level = LEVEL_STOP,
                title = "今天不建议训练",
                summary = "你勾选了发热、胸闷/胸痛、头晕晕厥或关节锐痛等需要警惕的信号。这时训练收益很低，风险却明显增加。",
                advice = listOf(
                    "先停止训练、休息并补充水分；发热时监测体温。",
                    "胸痛/胸闷、晕厥、明显麻木无力、剧烈或持续疼痛请及时就医，不要带痛硬练。",
                    "症状完全缓解后 1~2 周内，先从原训练量的 60%~70% 重新适应，再逐步恢复。",
                    "如正在经期且出血量异常增多、剧痛或头晕明显，也请及时妇科就医。"
                )
            )
        }

        val mildPenalty = if (d == 1) 1 else 0
        val raw = (s + so + e - mildPenalty - m).coerceIn(0, 6)
        val score = kotlin.math.round(raw * 10.0 / 6.0).toInt().coerceIn(0, 10)
        val menstrualHeavy = m >= 2
        val level = when {
            raw >= 5 && !menstrualHeavy -> LEVEL_GOOD
            raw >= 3 || (raw >= 4) -> LEVEL_MODERATE
            else -> LEVEL_LOW
        }
        return when (level) {
            LEVEL_GOOD -> PrecheckResult(
                score = score, level = LEVEL_GOOD,
                title = "状态良好 · 可按计划训练",
                summary = "睡眠、酸痛与精力都不错，今天可以按当前课表正常训练，重点放在动作质量与渐进超负荷。",
                advice = listOf(
                    "先做 5~8 分钟动态热身（轻有氧 + 肩髋踝活动 + 主项 2 组递增热身）。",
                    "按计划重量与组次训练，主项组间休 2~3 分钟，每组仍留 1~2 次余力。",
                    "训练中如出现头晕、胸闷或关节锐痛，立即停止并休息。",
                    "正常吃训练餐并补水约 2~3L；今晚保证 7~9 小时睡眠帮助恢复。"
                )
            )
            LEVEL_MODERATE -> PrecheckResult(
                score = score, level = LEVEL_MODERATE,
                title = "状态一般 · 建议今天降量 20%~30%",
                summary = "有一些睡眠不足、酸痛、精力一般或经期不适，今天可以练，但更适合把强度与容量收一收，避免力竭。",
                advice = listOf(
                    "训练量降低 20%~30%：每个动作少做 1 组，或主项重量降 10%~20%。",
                    "每组留 3 次余力（RIR 3），不做力竭组、不冲 PR；时长控制在 30~40 分钟。",
                    "优先 4~5 个复合动作 + 核心，减少孤立动作；充分热身并延长组间休息。",
                    if (menstrualHeavy) "经期痛经明显或量多：以休息、热敷、散步和轻柔拉伸为主，可暂停高强度训练；症状明显或持续加重请就医。"
                    else "补水并按时吃饭；如只是轻微鼻塞或疲劳，训练中随时根据体感再降一档。"
                )
            )
            else -> PrecheckResult(
                score = score, level = LEVEL_LOW,
                title = "状态较差 · 今天优先轻量恢复",
                summary = "睡眠不足、明显酸痛或精力很差叠加时，硬练更容易受伤和掉状态。今天把恢复当成训练的一部分。",
                advice = listOf(
                    "改为 20~30 分钟快走、轻柔拉伸、泡沫轴或呼吸放松，不按原计划冲强度。",
                    "补充水分与正常进餐，不要空腹硬练或用大量咖啡因硬顶；今晚尽量早睡。",
                    "若只是短期疲劳，明天可从上次训练量的 60%~70% 重新开始，再逐步恢复。",
                    "若持续 1 周以上乏力、失眠、月经紊乱或体重下降，建议就医排查（如贫血、甲状腺或能量不足 RED-S）。"
                )
            )
        }
    }
}
