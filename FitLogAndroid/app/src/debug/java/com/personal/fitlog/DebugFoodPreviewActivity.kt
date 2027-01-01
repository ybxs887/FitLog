package com.personal.fitlog

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.personal.fitlog.ai.FoodItemEstimate
import com.personal.fitlog.ai.MealAnalysis
import com.personal.fitlog.ai.MealMathCalibrator
import com.personal.fitlog.core.coach.AiCoachEngine
import com.personal.fitlog.core.coach.CoachHistoryManager
import com.personal.fitlog.core.coach.SavedCoachMsg
import com.personal.fitlog.ui.coach.AiCoachScreen
import com.personal.fitlog.ui.home.SmartAiMealDialog
import com.personal.fitlog.ui.theme.FitLogTheme
import java.io.File

/**
 * DEBUG-only preview Activity (lives ONLY in debug source set, never packaged into release APK).
 * Launch modes via intent extra:
 *   --es mode result           real SmartAiMealDialog pre-populated with a realistic meal result
 *   --es mode input            real SmartAiMealDialog in fresh input state
 *   --es mode coach            real AiCoachScreen rendering structured analysis (①②③) + update_plans diff card
 *                              using an isolated temp CoachHistoryManager (restored on destroy, real history untouched).
 */
class DebugFoodPreviewActivity : ComponentActivity() {
    private var originalCoachHistory: CoachHistoryManager? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mode = intent.getStringExtra("mode") ?: "result"

        val sampleResult = MealMathCalibrator.reconcile(
            MealAnalysis(
                name = "杂粮饭红薯鸡腿蛋餐（两份主食）",
                kcal = 687.0, proteinG = 37.0, carbG = 74.0, fatG = 22.0, score = 72,
                items = listOf(
                    FoodItemEstimate("黑米饭（杂粮饭）", "约150g", 180),
                    FoodItemEstimate("蒸红薯", "约140g", 130),
                    FoodItemEstimate("水煮蛋 1个", "约50g", 72),
                    FoodItemEstimate("煎烤鸡腿肉（带酱汁）", "约90g", 200),
                    FoodItemEstimate("卷心菜炒西兰花", "约140g", 105)
                ),
                tags = listOf("含主食", "含优质蛋白", "含蔬菜", "粗粮主食"),
                warnings = listOf("分量为 AI 假设估算（误差 ±20%~30%）", "酱汁偏咸偏甜，注意钠摄入"),
                advice = "这盘结构不错：鸡蛋加鸡肉能提供约37g蛋白，蔬菜量也够。黑米饭和红薯算双主食，碳水偏足，减脂期可以把米饭减半、红薯照吃。鸡皮和酱汁是热量和钠的大头，撕掉鸡皮能省下不少。"
            )
        )

        val app = application as FitApplication
        if (mode == "coach") {
            originalCoachHistory = app.coachHistory
            val tmpFile = File(cacheDir, "debug_coach_preview_${System.currentTimeMillis()}.json")
            val tmpHist = CoachHistoryManager(tmpFile)
            tmpHist.clearAll()
            tmpHist.appendMessage(SavedCoachMsg(role = "user", text = "最近推完肩前束有点紧，帮我把 A 上肢推微调一下，别动其它课表", isOffline = false))
            val stateNow = app.repo.state.value
            val basePlan = stateNow.plans.firstOrNull()
            if (basePlan != null) {
                val newExs = basePlan.exercises.mapIndexed { idx, pe ->
                    if (idx == 0) pe.copy(sets = (pe.sets - 1).coerceAtLeast(2), weightKg = (pe.weightKg - 2.5).coerceAtLeast(0.0)) else pe
                }
                val newPlan = basePlan.copy(exercises = newExs, userModified = true)
                val proposal = AiCoachEngine.CoachProposal(
                    summary = "只微调「${basePlan.name}」第一课：首动作减 1 组并降 2.5kg，其它课表原样保留",
                    analysis = "调整思路：① **减量原因**：你推完肩前束紧，首动作减 1 组并降 2.5kg 能降低肩关节压力，胸大肌刺激仍够。② 恢复安排：组间休息保持 90~120 秒，强度控制在 1.5 倍体重以下循序渐进；③ 观察信号：如果连续 2 次训练肩前束仍酸紧，再减 1 组飞鸟或侧平举，不用一次全砍。",
                    changes = listOf(
                        AiCoachEngine.CoachChange(
                            type = "update_plans",
                            title = "微调现有模板「${basePlan.name}」",
                            why = "精准修改这一套课表（保留原模板 ID），不会新增重复课表，也不会动其它计划",
                            plans = listOf(newPlan),
                            targetPlanId = basePlan.id
                        )
                    ),
                    nutritionTips = listOf("练后 2 小时内补 25~35g 蛋白质", "睡眠尽量保证 7.5 小时以上"),
                    rawText = ""
                )
                tmpHist.appendMessage(SavedCoachMsg(role = "coach", text = proposal.summary, proposal = proposal, isOffline = false))
            }
            app.coachHistory = tmpHist
        }

        setContent {
            FitLogTheme(themeSkin = "cream") {
                Surface(modifier = Modifier.fillMaxSize().then(if (mode == "coach") Modifier.systemBarsPadding() else Modifier)) {
                    if (mode == "coach") {
                        AiCoachScreen(
                            state = app.repo.state.value,
                            app = app,
                            onBack = { finish() },
                            onOpenAiConfig = {},
                            toast = { android.widget.Toast.makeText(this, it, android.widget.Toast.LENGTH_SHORT).show() },
                            isFloating = false,
                            isActive = true
                        )
                    } else {
                        SmartAiMealDialog(
                            state = app.repo.state.value,
                            slots = app.repo.state.value.settings.mealSlots.ifEmpty {
                                listOf(
                                    com.personal.fitlog.model.MealSlot("breakfast", "早餐", ""),
                                    com.personal.fitlog.model.MealSlot("lunch", "午餐", ""),
                                    com.personal.fitlog.model.MealSlot("pre_workout", "练前加餐", ""),
                                    com.personal.fitlog.model.MealSlot("dinner", "晚餐", ""),
                                    com.personal.fitlog.model.MealSlot("other", "其他", "")
                                )
                            },
                            initialResult = if (mode == "input") null else sampleResult,
                            onDismiss = { finish() },
                            onOpenAiConfig = {},
                            onSaved = { _, _, _, _, _, _, _, _ -> finish() }
                        )
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        originalCoachHistory?.let { orig ->
            val app = application as FitApplication
            if (app.coachHistory !== orig) app.coachHistory = orig
        }
        originalCoachHistory = null
        super.onDestroy()
    }
}
