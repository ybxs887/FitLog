package com.personal.fitlog.model

import com.personal.fitlog.core.plugin.SduiScreen
import kotlinx.serialization.Serializable

@Serializable
data class LibraryExercise(
    val id: String,
    val name: String,
    val ogName: String = "",
    val enName: String = "",
    val equipment: String = "",
    val ogEquipment: String = "",
    val category: String = "",
    val pattern: String = "push",
    val muscles: List<String> = emptyList(),
    val target: String = "",
    val restSec: Int = 90,
    val isDuration: Boolean = false,
    val description: String = "",
    val steps: List<String> = emptyList(),
    val tip: String = "",
    val aliases: List<String> = emptyList(),
    val img0: String = "",
    val img1: String = "",
    val trainingType: String = "strength", // strength | cardio | hiit | stretch
    val defaultWeightKg: Double = 5.0,
    val imageKind: String = "exact", // exact | ref (similar reference) | schematic (original diagram)
    val imageSource: String = "", // open_dataset | google_flow_nano_banana3 | manual
    val imagePromptVersion: String = "",
    val imageReviewed: Boolean = false,
    val imageReviewedAt: String = ""
)

@Serializable
data class PlanExercise(
    val id: String,
    val name: String,
    val libId: String = "",
    val sets: Int = 3,
    val minReps: Int = 12,
    val maxReps: Int = 15,
    val weightKg: Double = 0.0,
    val stepKg: Double = 2.5,
    val restSec: Int = 90,
    val isDuration: Boolean = false,
    val isBodyweight: Boolean = false,
    val pattern: String = "push",
    val notes: String = "",
    val optional: Boolean = false,
    val perSide: Boolean = false,
    val metricType: String = "", // weight_reps | bodyweight_reps | assist_reps | duration_sec | cardio_dist_time (empty = auto)
    val targetMinutes: Int = 0,
    val targetDistanceKm: Double = 0.0,
    // V2.14.0 appended: modality-specific cardio targets (treadmill speed/incline, machine resistance/cadence)
    val targetSpeedKmh: Double = 0.0,
    val targetInclinePct: Double = 0.0,
    val targetResistanceLevel: Int = 0,
    val targetCadence: Int = 0
)

@Serializable
data class WorkoutPlan(
    val id: String,
    val name: String,
    val phase: String = "P1",
    val code: String = "A",
    val note: String = "",
    val exercises: List<PlanExercise> = emptyList(),
    val isCustom: Boolean = false,
    val originPluginId: String = "",
    val userModified: Boolean = false,
    // V2.3.3 plan standardization metadata — appended at the end with defaults for old JSON compatibility.
    val source: String = "",       // "" legacy | manual | draft | muscle | ai | ai_offline | plugin | starter
    val batchTitle: String = "",   // scheme / batch name (AI plan title, starter pack title, plugin name, body part…)
    val createdAtMs: Long = 0L     // when the plan was added/generated (0 = unknown legacy data)
)

@Serializable
data class SetEntry(
    val kg: Double = 0.0,
    val reps: Int = 12,
    val warmup: Boolean = false,
    val done: Boolean = false,
    val distanceKm: Double = 0.0,
    val minutes: Double = 0.0,
    val rir: Int? = null // 0..5 (5 = 5+ 次余力), null = 未记录（兼容旧数据）
)

@Serializable
data class DraftExercise(
    val planExId: String,
    val name: String,
    val libId: String = "",
    val pattern: String = "push",
    val targetSets: Int,
    val minReps: Int,
    val maxReps: Int,
    val stepKg: Double,
    val restSec: Int,
    val isDuration: Boolean = false,
    val isBodyweight: Boolean = false,
    val notes: String = "",
    val sets: List<SetEntry>,
    val perSide: Boolean = false,
    val metricType: String = "",
    val targetMinutes: Int = 0,
    val targetDistanceKm: Double = 0.0,
    // V2.14.0 appended: mirrors PlanExercise cardio targets for runtime hints / prefilled logging
    val targetSpeedKmh: Double = 0.0,
    val targetInclinePct: Double = 0.0,
    val targetResistanceLevel: Int = 0,
    val targetCadence: Int = 0
)

@Serializable
data class WorkoutDraft(
    val planId: String,
    val planName: String,
    val phase: String,
    val code: String = "",
    val date: String,
    val startEpochMs: Long,
    val exercises: List<DraftExercise>,
    val cardioNote: String = "",
    val startedAtMs: Long? = null,
    val notes: String = ""
)

@Serializable
data class SetRecord(
    val kg: Double = 0.0,
    val reps: Int = 0,
    val warmup: Boolean = false,
    val distanceKm: Double = 0.0,
    val minutes: Double = 0.0,
    val rir: Int? = null
)

@Serializable
data class ExerciseRecord(
    val name: String,
    val libId: String = "",
    val pattern: String = "push",
    val isDuration: Boolean = false,
    val sets: List<SetRecord> = emptyList(),
    val metricType: String = ""
)

@Serializable
data class WorkoutSession(
    val id: String,
    val date: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val durationSec: Int,
    val planId: String = "",
    val planName: String,
    val phase: String = "",
    val code: String = "",
    val volumeKg: Double = 0.0,
    val totalSets: Int = 0,
    val records: List<ExerciseRecord> = emptyList(),
    val cardioNote: String = "",
    val notes: String = "",
    val fromSeed: Boolean = false,
    val hcRecordId: String = "",
    val avgHeartRate: Int? = null
)

@Serializable
data class MealSlot(
    val id: String,
    val label: String,
    val guide: String = ""
)

@Serializable
data class MealAiItem(
    val food: String,
    val portion: String = "",
    val kcal: Int = 0
)

/** 识图营养分析快照：随餐食记录一起存档，确保事后查看与保存前的分析信息一致。 */
@Serializable
data class MealAiDetail(
    val score: Int = 0,
    val engineLabel: String = "",
    val items: List<MealAiItem> = emptyList(),
    val tags: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val advice: String = ""
)

@Serializable
data class MealItem(
    val id: String,
    val slotId: String,
    val name: String,
    val kcal: Double = 0.0,
    val proteinG: Double = 0.0,
    val carbG: Double = 0.0,
    val fatG: Double = 0.0,
    val timeMs: Long = 0L,
    val photoNames: List<String> = emptyList(),
    val note: String = "",
    val aiDetail: MealAiDetail? = null
)

@Serializable
data class MealPreset(
    val id: String,
    val slotId: String,
    val name: String,
    val kcal: Double,
    val proteinG: Double,
    val carbG: Double = 0.0,
    val fatG: Double = 0.0,
    val originPluginId: String = ""
)

@Serializable
data class DayNutrition(
    val date: String,
    val mode: String = "auto",
    val waterMl: Int = 0,
    val creatine: Boolean = false,
    val manualActiveKcal: Double? = null,
    val manualSteps: Int? = null,
    val manualSleepHours: Double? = null,
    val meals: List<MealItem> = emptyList(),
    val sensorSteps: Int? = null
)

@Serializable
data class BodyScan(
    val id: String,
    val date: String,
    val source: String = "T6100",
    val updatedAt: Long = 0L,
    val weightKg: Double? = null,
    val waistCm: Double? = null,
    val bmi: Double? = null,
    val bodyFatPct: Double? = null,
    val bodyFatKg: Double? = null,
    val skeletalMuscleKg: Double? = null,
    val muscleMassKg: Double? = null,
    val fatFreeMassKg: Double? = null,
    val visceralFat: Double? = null,
    val bodyWaterKg: Double? = null,
    val inorganicSaltKg: Double? = null,
    val proteinKg: Double? = null,
    val bmrKcal: Double? = null,
    val whr: Double? = null,
    val healthScore: Int? = null,
    val physicalAge: Int? = null,
    val notes: String = "",
    val chestCm: Double? = null,
    val armCm: Double? = null,
    val hipCm: Double? = null
)

@Serializable
data class HealthDailyCache(
    val date: String,
    val activeKcal: Double? = null,
    val steps: Int? = null,
    val sleepHours: Double? = null,
    val weightKg: Double? = null,
    val syncedAtMs: Long = 0L,
    // V2.4.3 appended (all optional default null for old JSON compatibility): 手表/Health Connect 当日扩展指标
    val totalKcal: Double? = null,
    val distanceKm: Double? = null,
    val exerciseMin: Int? = null,
    val heartRateAvg: Int? = null,
    val heartRateMin: Int? = null,
    val heartRateMax: Int? = null,
    val restingHeartRate: Int? = null,
    val hrvRmssd: Double? = null,
    val spo2Avg: Double? = null,
    val bodyFatPct: Double? = null,
    val source: String = "health_connect"
)

@Serializable
data class AppSettings(
    val moduleNutrition: Boolean = true,
    val moduleBody: Boolean = true,
    val moduleSupplements: Boolean = true,
    val darkTheme: String = "light",
    val autoWriteHealthConnect: Boolean = true,
    val autoReadHealthConnect: Boolean = true,
    val dailyDeficitKcal: Int = 250,
    val trainDayTargetKcal: Int = 2100,
    val restDayTargetKcal: Int = 1850,
    val trainDayProteinG: Int = 110,
    val restDayProteinG: Int = 100,
    val waterTargetMl: Int = 2500,
    val waterCreatineTargetMl: Int = 2800,
    val sleepTargetH: Double = 7.5,
    val mealSlots: List<MealSlot> = emptyList(),
    val aiUrl: String = "https://api.deepseek.com/v1/chat/completions",
    val aiModel: String = "deepseek-flash",
    val aiKey: String = "",
    val aiVisionModel: String = "glm-4v-flash",
    val themeSkin: String = "cream",
    val reminders: ReminderConfig = ReminderConfig(),
    val aiVisionUrl: String = "https://open.bigmodel.cn/api/paas/v4/chat/completions",
    val aiVisionKey: String = "",
    val foodRecogMode: String = "vision_llm", // vision_llm (AI直接看图,默认) | baidu_plus_llm (百度标签参考+看图) | text_llm (纯文字)
    val baiduApiKey: String = "",
    val baiduSecretKey: String = "",
    val enabledPlugins: Map<String, Boolean> = emptyMap(),
    val hapticFeedback: Boolean = true,
    val soundFeedback: Boolean = true,
    val marketRepoUrl: String = "",
    val healthProviderPref: String = "auto", // auto | samsung | xiaomi | huawei | garmin | manual
    val breakfastPresetsSeeded: Boolean = false,
    val aiCoachConsentHost: String = "",
    val visionChannel: String = "main", // main (主模型看图，默认——适配支持看图的主模型) | auto (主模型优先，Key不全回退专用) | dedicated (专用视觉模型)
    val coachBubbleEnabled: Boolean = true, // App 内左边缘 AI 私教悬浮小把手（仅应用内显示，不需跨应用悬浮窗权限）
    // V2.5.0 appended: 公共 API 试用额度模式（经作者服务器网关转发，每设备 ¥0.50；V2.7.0 起默认开启）
    val aiTrialMode: Boolean = true,
    val aiTrialUrl: String = "https://ybxs887.cn/ai-gateway",
    val aiTrialInstallId: String = "",
    val aiTrialRemainingFen: Double = 0.5,
    // V2.7.0 appended: 用户是否主动关闭过公共试用（避免升级迁移再次自动打开）；公共百度识菜剩余次数
    val aiTrialExplicitOff: Boolean = false,
    val aiTrialBaiduRemaining: Int = -1,
    val aiTrialBaiduLimit: Int = 30,
    // V2.8.0 appended: selected poster style (built-in or poster_theme plugin id), shared by Settings and Report poster picker
    val posterThemeId: String = "",
    // V2.14.0 appended: self-provided API usage meter (public trial quota shows remaining ¥; own key shows tokens/cost)
    val aiUsageCalls: Int = 0,
    val aiUsagePromptTokens: Long = 0L,
    val aiUsageCompletionTokens: Long = 0L,
    val aiUsageLastAtMs: Long = 0L,
    val aiUsageLastModel: String = "",
    val aiUsageLastHadUsage: Boolean = false,
    val aiPriceInputYuanPerM: Double = 0.0,
    val aiPriceOutputYuanPerM: Double = 0.0,
    val aiOwnBalanceYuan: Double? = null,
    val aiOwnBalanceCurrency: String = "CNY",
    val aiOwnBalanceAtMs: Long = 0L,
    // V2.15.0 appended: local proactive insight cards (offline rules, max 1 per page, collapsible/dismissible)
    val aiProactiveCardsEnabled: Boolean = true
)

@Serializable
data class ReminderConfig(
    val enabled: Boolean = false,
    val wakeWater: Boolean = true,
    val wakeWaterTime: String = "11:15",
    val preWorkoutMeal: Boolean = true,
    val preWorkoutMealTime: String = "15:40",
    val eveningProtein: Boolean = false,
    val eveningProteinTime: String = "20:30"
)

@Serializable
data class RecipeIngredient(
    val name: String = "",
    val amount: String = ""
)

@Serializable
data class RecipeSpec(
    val id: String = "",
    val name: String = "",
    val slotId: String = "lunch", // breakfast | lunch | pre_workout | dinner | other
    val servings: Int = 1, // total servings yielded by the listed macros
    val kcal: Double = 0.0,
    val proteinG: Double = 0.0,
    val carbG: Double = 0.0,
    val fatG: Double = 0.0,
    val minutes: Int = 15,
    val tags: List<String> = emptyList(),
    val allergens: List<String> = emptyList(),
    val ingredients: List<RecipeIngredient> = emptyList(),
    val steps: List<String> = emptyList(),
    val tips: String = ""
)

@Serializable
data class RecoveryStep(
    val exercise: String = "",
    val durationSec: Int = 60,
    val cue: String = "",
    val side: String = "" // "" | "左" | "右" | "左右" | "双侧"
)

@Serializable
data class RecoveryFlow(
    val id: String = "",
    val title: String = "",
    val target: String = "", // 肩颈 | 下背 | 睡前 | 训练后 | 久坐 etc.
    val minutes: Int = 8,
    val steps: List<RecoveryStep> = emptyList(),
    val redFlags: List<String> = emptyList(),
    val note: String = ""
)

@Serializable
data class HabitItem(
    val id: String = "",
    val name: String = "",
    val unit: String = "次",
    val targetPerDay: Int = 1,
    val createdAtMs: Long = 0L
)

@Serializable
data class HabitLog(
    val habitId: String = "",
    val date: String = "", // YYYY-MM-DD
    val count: Int = 0
)

@Serializable
data class HabitTrackerData(
    val habits: List<HabitItem> = emptyList(),
    val logs: List<HabitLog> = emptyList()
)

@Serializable
data class CyclePeriodLog(
    val startDate: String = "",
    val endDate: String = "",
    val flow: String = "",
    val symptoms: List<String> = emptyList(),
    val temperatureC: Double? = null,
    val medication: String = "",
    val notes: String = ""
)

@Serializable
data class CycleTrackerData(
    val lastPeriodStart: String = "", // YYYY-MM-DD (local only)
    val periodLengthDays: Int = 5,
    val cycleLengthDays: Int = 28,
    val sharePhaseWithAi: Boolean = false, // opt-in: share only cycle day/phase aggregate with AI, never raw dates/notes
    val history: List<String> = emptyList(), // past period start dates, newest first, max 24
    // V2.22 cycle 2.0: optional richer per-period logging (all local only, never shared with AI/plugins)
    val periodEndDate: String = "", // empty = no end recorded yet
    val isOngoing: Boolean = false, // currently on period
    val flow: String = "", // 轻 | 中 | 重 | 很多
    val symptoms: List<String> = emptyList(), // 痛经 | 腰酸 | 头痛 | 乏力 | 胸胀 | 情绪波动
    val temperatureC: Double? = null, // basal body temperature (optional)
    val medication: String = "",
    val notes: String = "",
    val periodLogs: List<CyclePeriodLog> = emptyList() // per-period archived records (start-anchored, newest first, max 24)
)

@Serializable
data class AiMemoryItem(
    val id: String = "",
    val text: String = "",
    val tag: String = "", // 饮食 | 训练 | 作息 | 偏好 | 其他
    val createdAtMs: Long = 0L
)

@Serializable
data class CoachFeedback(
    val id: String,
    val text: String,
    val timeMs: Long = 0L,
    val resolved: Boolean = false,
    val author: String = "教练"
)

@Serializable
data class CheckInItem(
    val id: String,
    val type: String = "meal", // meal | workout | body | daily
    val date: String,
    val timeMs: Long = 0L,
    val title: String,
    val note: String = "",
    val photoNames: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val kcal: Int? = null,
    val proteinG: Int? = null,
    val slotId: String? = null,
    val volumeKg: Int? = null,
    val durationSec: Int? = null,
    val setsDone: Int? = null,
    val weightKg: Double? = null,
    val waistCm: Double? = null,
    val linkedMealId: String? = null,
    val linkedSessionId: String? = null,
    val coachFeedback: List<CoachFeedback> = emptyList(),
    val starred: Boolean = false,
    val aiDetail: MealAiDetail? = null
)

@Serializable
data class TutorialLink(
    val title: String,
    val url: String
)

@Serializable
data class UserProfile(
    val nickname: String = "朋友",
    val gender: String = "male",
    val heightCm: Double = 170.0,
    val age: Int = 25,
    val avatarPhotoName: String = "",
    val bioGoal: String = "科学增肌 · 健康减脂",
    val wakeTime: String = "11:00",
    val workoutTime: String = "17:30",
    // V2.10.0 appended: 个人节律档案（AI 规划/饮食分析必须参考，不硬套三餐早睡早起）
    val bedTime: String = "02:00",
    val mealCount: Int = 3,
    val mealRhythmNote: String = "",
    val eveningSnack: String = "",
    // V2.10.0: AI 初始自我评估画像（目标/经验/频率/场地/伤病/饮食偏好）
    val goalType: String = "",
    val trainingLevel: String = "",
    val weeklyDays: Int = 3,
    val trainingPlace: String = "健身房",
    val injuryNote: String = "",
    val dietPreference: String = "",
    // V2.10.0: standalone AI self-assessment completion state
    val assessmentDone: Boolean = false,
    val assessmentUpdatedAtMs: Long = 0L,
    // V2.12.0: richer self-assessment for AI target advice (all optional)
    val dailyActivity: String = "",
    val sleepQuality: String = "",
    val dietContext: String = "",
    val targetWeightKg: Double? = null,
    val trainingNote: String = "",
    // V2.12.1: multi-select goals (e.g. ["减脂","增肌"] = body recomposition); goalType keeps joined legacy display string
    val goalTypes: List<String> = emptyList()
)

@Serializable
data class AppState(
    val schemaVersion: Int = 2,
    val activePhase: String = "P1",
    val selectedPlanId: String = "p1a",
    val plans: List<WorkoutPlan> = emptyList(),
    val draft: WorkoutDraft? = null,
    val history: List<WorkoutSession> = emptyList(),
    val nutritionDays: Map<String, DayNutrition> = emptyMap(),
    val mealPresets: List<MealPreset> = emptyList(),
    val bodyScans: List<BodyScan> = emptyList(),
    val healthDaily: Map<String, HealthDailyCache> = emptyMap(),
    val settings: AppSettings = AppSettings(),
    val fixesDone: List<String> = emptyList(),
    val customExercises: List<LibraryExercise> = emptyList(),
    val customMedia: Map<String, String> = emptyMap(),
    val seededBaseline: Boolean = false,
    val checkIns: List<CheckInItem> = emptyList(),
    val userProfile: UserProfile = UserProfile(),
    val onboardingDone: Boolean = true,
    val lastAppVersionCode: Int = 1,
    val customTutorials: Map<String, List<TutorialLink>> = emptyMap(),
    val learnedLessons: List<String> = emptyList(),
    val bodyPhotoRecords: List<BodyPhotoRecord> = emptyList(),
    val installedPlugins: List<PluginPackage> = emptyList(),
    val defaultPluginsSeeded: Boolean = false,
    // V2.4 appended: 用户搜索动作库无结果时本地记录的缺失词（去重，最多 100 条，未来随手/知识包上报）
    val exerciseSearchFeedback: List<String> = emptyList(),
    // V2.14.0 appended: 最近一次 AI 课表变更的持久化撤销快照（跨页面/重启保留，确认应用后才写入）
    val lastAiUndo: AiUndoRecord? = null,
    // V2.14.0 appended: recently applied AI change keys (idempotency across undo / manual edits / restarts, max 50)
    val appliedAiKeys: List<String> = emptyList(),
    // V2.15.0 appended (AI-3): user-managed local AI memories (free-form long-term preferences/notes; never keys/passwords)
    val aiMemories: List<AiMemoryItem> = emptyList(),
    // V2.15.0 appended (G4): official Tier-1 cycle_tracker host-controlled local data (opt-in aggregate AI context only)
    val cycleTracker: CycleTrackerData = CycleTrackerData(),
    // V2.15.0 appended (G4.2): official Tier-1 habit_tracker local habit definitions + daily logs (no network)
    val habitTracker: HabitTrackerData = HabitTrackerData(),
    // V2.16.0 (G4.3): market-pushed plugin revocations (block/warn) and one previous package snapshot per plugin for rollback
    val pluginRevocations: List<PluginRevocationEntry> = emptyList(),
    val pluginRollbacks: Map<String, PluginPackage> = emptyMap(),
    // V2.16.0 (G4.3): local-only plugin reports (complaints); never auto-uploaded, copyable for manual submission
    val pluginReports: List<PluginReportEntry> = emptyList(),
    // V2.25.0: local daily pre-workout readiness self-check logs (sdui_precheck plugin; newest first, max 30, never uploaded)
    val precheckLogs: List<PrecheckLog> = emptyList()
)

@Serializable
data class PrecheckLog(
    val date: String = "",
    val sleep: Int = 1,      // 0 <5h | 1 5~7h | 2 >=7h
    val soreness: Int = 1,   // 0 明显 | 1 轻微 | 2 无
    val energy: Int = 1,     // 0 很差 | 1 一般 | 2 充足
    val discomfort: Int = 0, // 0 无 | 1 轻微鼻塞/疲劳 | 2 发热/胸闷/头晕/锐痛
    val menstrual: Int = 0,  // 0 非经期/无影响 | 1 经期轻微不适 | 2 经期痛经明显或量多
    val score: Int = 0,      // 0..10
    val level: String = "good", // good | moderate | low | stop
    val savedAtMs: Long = 0L
)

/** V2.14.0: persistent undo record for AI-authored plan changes (plans/draft/phase pointers). */
@Serializable
data class AiUndoRecord(
    val id: String = "",
    val label: String = "",
    val applyKey: String = "",
    val createdAtMs: Long = 0L,
    val plans: List<WorkoutPlan> = emptyList(),
    val draft: WorkoutDraft? = null,
    val selectedPlanId: String = "",
    val activePhase: String = "",
    // V2.15.0: non-null only for SDUI/AI meal preview-confirm writes (restores nutritionDays on undo)
    val nutritionDays: Map<String, DayNutrition>? = null
)

@Serializable
data class BodyPhotoRecord(
    val id: String,
    val date: String,
    val photoName: String,
    val label: String = "正面",
    val note: String = ""
)

@Serializable
data class ToolFieldSpec(
    val key: String,
    val label: String,
    val defaultValue: String = "65",
    val minValue: Double = 0.0,
    val maxValue: Double = 10000.0
)

@Serializable
data class ToolResultSpec(
    val label: String,
    val formula: String,
    val unit: String = "",
    val decimals: Int = 0,
    val note: String = ""
)

@Serializable
data class PluginRevocationEntry(
    val pluginId: String = "",
    val versions: List<String> = emptyList(), // empty = all versions
    val severity: String = "block", // block | warn
    val reason: String = "",
    val message: String = "",
    val revokedAt: String = "",
    val rollbackToVersion: String = ""
)

@Serializable
data class PluginRevocationList(
    val schema: String = "fitlog.plugin.revocations/v1",
    val updatedAt: String = "",
    val entries: List<PluginRevocationEntry> = emptyList()
)

@Serializable
data class PluginSubmission(
    val schema: String = "fitlog.plugin.submission/v1",
    val submissionId: String = "",
    val pluginId: String = "",
    val name: String = "",
    val version: String = "",
    val kind: String = "",
    val author: String = "",
    val packageSha256: String = "",
    val platforms: List<String> = listOf("android"),
    val reviewLevel: String = "", // verified | manual_review | blocked
    val reviewHeadline: String = "",
    val checks: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val submittedAtMs: Long = 0L,
    val packageJson: String = ""
)

@Serializable
data class PluginReportEntry(
    val id: String = "",
    val pluginId: String = "",
    val pluginName: String = "",
    val version: String = "",
    val kind: String = "",
    val packageSha256: String = "",
    val reason: String = "",
    val detail: String = "",
    val createdAtMs: Long = 0L,
    val source: String = "local"
)

@Serializable
data class PluginCardSpec(
    val id: String = "",
    val title: String = "",
    val metric: String = "", // steps | water | workout_today | habit_today | cycle_phase | weight | bodyfat | protein_today | calories_today | weekly_sets | weekly_workouts | weight_trend | protein_days_7d | habit_week
    val subtitle: String = "",
    val unit: String = "",
    val target: Double? = null,
    val style: String = "standard", // standard | compact | progress
    val note: String = ""
)

@Serializable
data class PluginPackage(
    val id: String,
    val name: String,
    val version: String = "1.0.0",
    val author: String = "FitLog 官方",
    val summary: String = "",
    val kind: String, // calculator | plan_pack | meal_preset_pack | poster_theme | ai_prompt_pack
    val enabled: Boolean = true,
    val installedAt: Long = 0L,
    val tags: List<String> = emptyList(),
    val inputs: List<ToolFieldSpec> = emptyList(),
    val results: List<ToolResultSpec> = emptyList(),
    val specialRenderer: String = "", // e.g. "plates" for interactive barbell plate visualizer
    val notes: List<String> = emptyList(),
    val plans: List<WorkoutPlan> = emptyList(),
    val presets: List<MealPreset> = emptyList(),
    val posterColors: Map<String, String> = emptyMap(),
    val promptAddition: String = "",
    val importedRefIds: List<String> = emptyList(),
    val themeColors: Map<String, String> = emptyMap(), // used by kind == "theme_pack"
    // V2.15.0 (G4.1): optional trust envelope (official ECDSA / source / hash / minAppVersion / permissions)
    val envelope: PluginEnvelope? = null,
    // V2.15.0 (G4.2): declarative SDUI screen (kind == "sdui_screen"); rendered by host-only component catalog
    val sduiScreen: SduiScreen? = null,
    // V2.15.0 (G4.2): official Tier-1 recipe_pack declarative recipes (estimated macros/allergens/ingredients/steps)
    val recipes: List<RecipeSpec> = emptyList(),
    // V2.15.0 (G4.2): official Tier-1 recovery_pack guided stretch/mobility flows (with red-flag safety notes)
    val recoveryFlows: List<RecoveryFlow> = emptyList(),
    // V2.15.0 (G4.2): official Tier-1 home_card declarative read-only home cards
    val homeCards: List<PluginCardSpec> = emptyList(),
    // V2.15.0 (G4.2): official Tier-1 report_block declarative read-only report blocks
    val reportBlocks: List<PluginCardSpec> = emptyList()
)
