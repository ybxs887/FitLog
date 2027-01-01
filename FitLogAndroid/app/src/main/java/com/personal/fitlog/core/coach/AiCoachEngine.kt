package com.personal.fitlog.core.coach

import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.LogicV2
import com.personal.fitlog.core.PlanStandards
import com.personal.fitlog.core.muscle.MuscleCatalogData
import com.personal.fitlog.core.muscle.MuscleSessionBuilder
import com.personal.fitlog.model.*
import kotlinx.serialization.Serializable
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * Pure-JVM AI Personal Coach engine (OpenAI/DeepSeek compatible chat output -> strict local validator).
 * Design principles (original Kotlin implementation):
 *  - Field allowlist context: NEVER sends nickname, API keys, reminder settings, photo paths or other users' data.
 *  - Closed set of change types ("add_plans", "replace_plans"), resolved 100% against the real exercise library.
 *  - Every change must carry a non-blank `why` rationale; strict numeric bounds.
 *  - At most ONE repair round (caller passes validation errors back once; never an infinite retry loop).
 *  - All application happens locally, all-or-nothing, with an undo snapshot and explicit user confirmation.
 */
object AiCoachEngine {

    val ALLOWED_CHANGE_TYPES = setOf("add_plans", "replace_plans", "update_plans")

    // V2.4: AI 输出粒度标签（单日课表 / 多日方案 / 阶段计划）
    const val LEVEL_DAY = "day"
    const val LEVEL_PROGRAM = "program"
    const val LEVEL_PHASE = "phase"

    @Serializable
    data class CoachChange(
        val type: String, // add_plans | replace_plans
        val title: String,
        val why: String,
        val plans: List<WorkoutPlan>,
        val targetPlanId: String = "", // update_plans: resolved existing plan id to replace (other templates untouched)
        val level: String = "" // V2.4 appended (optional): "" auto | day | program | phase
    ) {
        val resolvedLevel: String get() = inferLevel(level, type, plans)
        val levelLabel: String get() = levelLabelFor(level, type, plans)
    }

    /** Normalizes AI-provided level aliases; blank/unknown values fall back to plans count + phases. */
    fun inferLevel(raw: String, type: String = "add_plans", plans: List<WorkoutPlan> = emptyList()): String {
        if (type == "update_plans") return LEVEL_DAY
        when (raw.trim().lowercase()) {
            LEVEL_DAY, "single_day", "single-day", "单日课表", "单日" -> return LEVEL_DAY
            LEVEL_PROGRAM, "multi_day", "multi-day", "多日方案", "多日" -> return LEVEL_PROGRAM
            LEVEL_PHASE, "phase_plan", "阶段计划", "阶段方案" -> return LEVEL_PHASE
        }
        if (plans.size <= 1) return LEVEL_DAY
        val phases = plans.map { it.phase.trim().uppercase() }.filter { it.isNotBlank() }.distinct()
        return if (phases.size > 1) LEVEL_PHASE else LEVEL_PROGRAM
    }

    fun levelLabelFor(raw: String, type: String = "add_plans", plans: List<WorkoutPlan> = emptyList()): String =
        when (inferLevel(raw, type, plans)) {
            LEVEL_DAY -> "单日课表"
            LEVEL_PHASE -> "阶段计划"
            else -> "多日方案"
        }

    @Serializable
    data class CoachProposal(
        val summary: String,
        val analysis: String,
        val changes: List<CoachChange>,
        val nutritionTips: List<String>,
        val rawText: String
    ) {
        val hasPlanChanges: Boolean get() = changes.isNotEmpty()
    }

    data class ParseOutcome(
        val proposal: CoachProposal?,
        val errors: List<String>,
        val plainTextFallback: String = ""
    ) {
        val ok: Boolean get() = proposal != null
    }

    /** Extracts the first balanced JSON object substring (quote- and escape-aware). */
    fun extractJsonObject(raw: String): String? {
        val s = raw.trim()
        var start = -1
        var depth = 0
        var inStr = false
        var esc = false
        for (i in s.indices) {
            val c = s[i]
            if (inStr) {
                if (esc) esc = false else if (c == '\\') esc = true else if (c == '"') inStr = false
                continue
            }
            when (c) {
                '"' -> inStr = true
                '{' -> {
                    if (depth == 0) start = i
                    depth++
                }
                '}' -> {
                    if (depth > 0) {
                        depth--
                        if (depth == 0 && start >= 0) return s.substring(start, i + 1)
                    }
                }
            }
        }
        return null
    }

    /** Parses and strictly validates a coach reply. Never throws on bad model output — returns errors for repair round. */
    fun parseAndValidate(raw: String, library: List<LibraryExercise>, nowMs: Long = System.currentTimeMillis(), existingPlans: List<WorkoutPlan> = emptyList()): ParseOutcome {
        val jsonStr = extractJsonObject(raw)
        if (jsonStr != null) {
            val obj = runCatching { JSONObject(jsonStr) }.getOrNull()
            if (obj != null) return validateCoachRoot(obj, library, nowMs, existingPlans, raw)
        }
        // Truncated / unclosed JSON shell: local bracket completion first, STILL validated by the exact same strict business validator!
        val completions = CoachOfflinePlanner.coachJsonCompletionCandidates(raw)
        val intendedChangesNonEmpty = Regex("\"changes\"\\s*:\\s*\\[\\s*\\{").containsMatchIn(raw)
        var firstBizFailure: ParseOutcome? = null
        for (cand in completions) {
            val obj = runCatching { JSONObject(cand) }.getOrNull() ?: continue
            val out = runCatching { validateCoachRoot(obj, library, nowMs, existingPlans, raw) }.getOrNull() ?: continue
            if (out.ok && (!intendedChangesNonEmpty || (out.proposal?.changes?.isNotEmpty() == true))) return out
            if (firstBizFailure == null && out.errors.isNotEmpty()) firstBizFailure = out
        }
        if (firstBizFailure != null) return firstBizFailure
        return ParseOutcome(null, listOf("回复的 JSON 对象未闭合或结构不完整（可能被截断）"), plainTextFallback = raw.trim().take(1800))
    }

    private fun validateCoachRoot(root: JSONObject, library: List<LibraryExercise>, nowMs: Long, existingPlans: List<WorkoutPlan>, raw: String): ParseOutcome {
        val errors = mutableListOf<String>()

        val summary = root.optString("summary", "").trim().take(160)
        val analysis = root.optString("analysis", "").trim().take(900)
        if (summary.isBlank() && analysis.isBlank()) errors.add("summary 与 analysis 不能同时为空，必须给用户提供具体分析与说明")

        val libById = library.associateBy { it.id }
        val libByName = library.associateBy { it.name }
        val changes = mutableListOf<CoachChange>()

        val arr = root.optJSONArray("changes")
        if (arr != null) {
            if (arr.length() > 2) errors.add("changes 最多允许 2 项变更")
            for (i in 0 until minOf(arr.length(), 2)) {
                val co = arr.optJSONObject(i)
                if (co == null) { errors.add("changes[$i] 不是 JSON 对象"); continue }
                val type = co.optString("type", "").trim()
                if (type !in ALLOWED_CHANGE_TYPES) {
                    errors.add("变更类型「$type」不在允许范围内（只允许 add_plans、update_plans 或 replace_plans）")
                    continue
                }
                val why = co.optString("why", "").trim()
                if (why.isBlank()) errors.add("第 ${i + 1} 项变更缺少 why（必须说明调整理由）")
                val pArr = co.optJSONArray("plans")
                val targetPlanIdRaw = co.optString("targetPlanId", "").trim()
                val pFirstNameRaw = if (pArr != null && pArr.length() > 0) pArr.optJSONObject(0)?.optString("name", "")?.trim().orEmpty() else ""
                var resolvedTarget: WorkoutPlan? = null
                if (type == "update_plans") {
                    if (pArr == null || pArr.length() != 1) {
                        errors.add("update_plans 每次只精准修改一套现有课表（当前 plans 有 ${pArr?.length() ?: 0} 套）")
                        continue
                    }
                    // Strict fail-closed: explicit non-blank targetPlanId must exist (never fall back to editing a different plan by name)
                    val byId = if (targetPlanIdRaw.isNotBlank()) existingPlans.firstOrNull { it.id == targetPlanIdRaw } else null
                    val byName = if (targetPlanIdRaw.isBlank() && pFirstNameRaw.isNotBlank()) existingPlans.firstOrNull { it.name.trim() == pFirstNameRaw } else null
                    resolvedTarget = if (targetPlanIdRaw.isNotBlank()) byId else byName
                    if (resolvedTarget == null) {
                        errors.add("update_plans 的目标课表（targetPlanId='$targetPlanIdRaw', name='$pFirstNameRaw'）在现有课表中找不到；请用 currentPlans 里的真实 id 或完全一致课表名")
                        continue
                    }
                }
                val title = co.optString("title", "").trim().take(40).ifBlank {
                    when (type) {
                        "replace_plans" -> "AI 调整课表"
                        "update_plans" -> "修改「${resolvedTarget?.name ?: pFirstNameRaw}」"
                        else -> "AI 推荐课表"
                    }
                }
                if (pArr == null || pArr.length() == 0) { errors.add("变更「$title」的 plans 为空"); continue }
                if (pArr.length() > 4) errors.add("单次变更最多 4 套课表（「$title」有 ${pArr.length()} 套）")
                val plans = mutableListOf<WorkoutPlan>()
                val planIds = mutableSetOf<String>()
                for (pIdx in 0 until minOf(pArr.length(), 4)) {
                    val po = pArr.optJSONObject(pIdx)
                    if (po == null) { errors.add("plans[$pIdx] 不是对象"); continue }
                    val pname = po.optString("name", "").trim().take(30)
                    if (pname.isBlank()) { errors.add("第 ${pIdx + 1} 套课表缺少 name"); continue }
                    val code = po.optString("code", "").trim().take(6).ifBlank { ('A' + pIdx).toString() }
                    val exArr = po.optJSONArray("exercises")
                    if (exArr == null || exArr.length() < 2 || exArr.length() > 16) {
                        errors.add("课表「$pname」动作数须在 2~16 个之间（当前 ${exArr?.length() ?: 0} 个）")
                        continue
                    }
                    val peList = mutableListOf<PlanExercise>()
                    for (eIdx in 0 until minOf(exArr.length(), 16)) {
                        val eo = exArr.optJSONObject(eIdx)
                        if (eo == null) { errors.add("「$pname」exercises[$eIdx] 格式错误"); continue }
                        val libIdRaw = eo.optString("libId", "").trim()
                        val nameRaw = eo.optString("name", "").trim()
                        val lib = (if (libIdRaw.isNotBlank()) libById[libIdRaw] else null) ?: (if (nameRaw.isNotBlank()) libByName[nameRaw] else null)
                        if (lib == null) {
                            errors.add("动作「${libIdRaw.ifBlank { nameRaw }}」不在 FitLog 动作库清单内，必须改用清单中的真实 libId")
                            continue
                        }
                        val mt = when {
                            lib.trainingType == "cardio" || lib.category.contains("有氧") || lib.name.contains("跑步") || lib.name.contains("椭圆") || lib.name.contains("单车") -> "cardio_dist_time"
                            lib.isDuration || lib.trainingType == "stretch" -> "duration_sec"
                            else -> Engine.inferMetricType(lib.name, lib.pattern, lib.isDuration, lib.defaultWeightKg <= 0.0)
                        }
                        val isDur = mt == "duration_sec"
                        val sets = eo.optInt("sets", 3).coerceIn(1, 6)
                        val (mnDef, mxDef) = when (mt) {
                            "cardio_dist_time" -> Pair(eo.optInt("targetMinutes", 20).coerceIn(5, 90), eo.optInt("targetMinutes", 20).coerceIn(5, 90))
                            "duration_sec" -> Pair(eo.optInt("minReps", 30).coerceIn(10, 300), eo.optInt("maxReps", 30).coerceIn(10, 300))
                            else -> Pair(eo.optInt("minReps", 10).coerceIn(1, 40), eo.optInt("maxReps", 12).coerceIn(1, 50))
                        }
                        val mn = minOf(mnDef, mxDef)
                        val mx = maxOf(mnDef, mxDef)
                        val kg = if (mt in setOf("cardio_dist_time", "duration_sec") && lib.trainingType != "strength") 0.0
                        else eo.optDouble("weightKg", lib.defaultWeightKg).let { if (it.isFinite()) it.coerceIn(0.0, 300.0) else 0.0 }
                        val rest = eo.optInt("restSec", lib.restSec).coerceIn(15, 300)
                        peList.add(
                            PlanExercise(
                                id = "${type}_${nowMs}_${i}_${pIdx}_e$eIdx",
                                name = lib.name, libId = lib.id,
                                sets = if (mt == "cardio_dist_time") 1 else sets,
                                minReps = if (mt == "cardio_dist_time") mn else mn,
                                maxReps = if (mt == "cardio_dist_time") mx else mx,
                                weightKg = kg, stepKg = if (kg <= 3.5) 1.0 else 2.5, restSec = rest,
                                isDuration = isDur, isBodyweight = kg <= 0.0, pattern = if (lib.pattern in setOf("push", "pull", "legs", "core", "cardio", "mobility")) lib.pattern else Engine.guessPattern(lib.name),
                                metricType = mt, targetMinutes = if (mt == "cardio_dist_time") mn else 0,
                                targetDistanceKm = if (mt == "cardio_dist_time") eo.optDouble("targetDistanceKm", 3.0).coerceIn(0.3, 30.0) else 0.0,
                                notes = "AI私教配课"
                            )
                        )
                    }
                    if (peList.size >= 2) {
                        val pid = "ai_coach_${nowMs}_${i}_${pIdx}"
                        if (planIds.add(pid)) {
                            val tgt = resolvedTarget
                            if (type == "update_plans" && tgt != null) {
                                // Preserve exact original id, phase & rotation code so only this single template is replaced!
                                val updatedName = if (pname.isBlank()) tgt.name else PlanStandards.composeName(pname, tgt.batchTitle)
                                plans.add(
                                    tgt.copy(
                                        name = updatedName,
                                        note = why.take(180),
                                        exercises = peList,
                                        isCustom = true,
                                        userModified = true
                                    )
                                )
                            } else {
                                // add_plans / replace_plans: V2.3.3 standard "<title> · <name>" + source/batch metadata
                                plans.add(
                                    WorkoutPlan(
                                        id = pid, name = PlanStandards.composeName(pname, title), phase = "CUSTOM", code = code,
                                        note = why.take(180), exercises = peList, isCustom = true,
                                        source = PlanStandards.SRC_AI,
                                        batchTitle = PlanStandards.cleanName(title),
                                        createdAtMs = nowMs
                                    )
                                )
                            }
                        }
                    }
                }
                if (plans.isEmpty()) errors.add("变更「$title」没有一套有效课表（所有动作都无法映射到动作库）")
                else changes.add(
                    CoachChange(
                        type = type, title = title, why = why.take(240), plans = plans,
                        targetPlanId = resolvedTarget?.id.orEmpty(),
                        level = inferLevel(co.optString("level", ""), type, plans)
                    )
                )
            }
        }

        val tips = mutableListOf<String>()
        root.optJSONArray("nutritionTips")?.let { ta ->
            for (k in 0 until minOf(ta.length(), 4)) {
                val s = ta.optString(k, "").trim().take(120)
                if (s.isNotEmpty()) tips.add(s)
            }
        }

        if (errors.isNotEmpty()) {
            // If only `why` was missing we could be lenient, but openGym rule (why required) is kept strict for plan changes.
            return ParseOutcome(null, errors.distinct().take(8), plainTextFallback = analysis.ifBlank { raw.trim().take(1500) })
        }
        return ParseOutcome(CoachProposal(summary.ifBlank { "已为你整理如下建议" }, analysis.ifBlank { summary }, changes, tips, raw), emptyList())
    }


    /**
     * Formats AI analysis into clean separate lines so inline ①... ②... or "1. ... 2. ..." never render as a wall of text.
     * Never splits decimals like 2.5kg. Pure JVM and unit-testable.
     */
    fun structureAnalysisLines(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        var s = raw.replace("\r\n", "\n").replace("**", "").replace("`", "").trim()
        // Break before circled digits when not already at line start
        s = s.replace(Regex("(?<=[^\\n])\\s*([①②③④⑤⑥⑦⑧⑨⑩⑪⑫])"), "\n$1")
        // Break before numbered items like "。 1. " or "\n2、" — lookahead forbids digit so decimals (1.5kg) never split
        s = s.replace(Regex("(?<=[\\n。；;])\\s*(\\d{1,2}[、．.)])\\s*(?=[^\\d\\s])"), "\n$1 ")
        // Ensure "2、标题" attached right after Chinese colon/semicolon also breaks
        s = s.replace(Regex("([：；])\\s*(?=\\d{1,2}、)"), "$1\n")
        return s.split("\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(8)
            .map { it.take(320) }
    }

    private fun doseShort(pe: PlanExercise): String {
        val mt = Engine.metricTypeOf(pe)
        return when (mt) {
            "cardio_dist_time" -> "${if (pe.targetMinutes > 0) pe.targetMinutes else pe.minReps}分钟"
            "duration_sec" -> "${pe.sets}组×${pe.minReps}秒"
            else -> "${pe.sets}组×${if (pe.minReps == pe.maxReps) "${pe.minReps}" else "${pe.minReps}~${pe.maxReps}"}次" + (if (pe.weightKg > 0) " @${Engine.formatKg(pe.weightKg)}kg" else "")
        }
    }

    /** Concise before/after diff summary for update_plans preview so user knows exactly what changes before approving. */
    fun diffPlanLines(old: WorkoutPlan, new: WorkoutPlan): List<String> {
        fun keyOf(p: PlanExercise) = if (p.libId.isNotBlank()) "L:${p.libId}" else "N:${p.name}"
        val oldKeys = old.exercises.map { keyOf(it) }.toSet()
        val newKeys = new.exercises.map { keyOf(it) }.toSet()
        val out = mutableListOf<String>()
        old.exercises.filter { keyOf(it) !in newKeys }.forEach { out.add("− 移除：${it.name}") }
        new.exercises.filter { keyOf(it) !in oldKeys }.forEach { out.add("+ 新增：${it.name}（${doseShort(it)}）") }
        new.exercises.filter { keyOf(it) in oldKeys }.forEach { npe ->
            val ope = old.exercises.first { keyOf(it) == keyOf(npe) }
            if (ope.sets != npe.sets || ope.minReps != npe.minReps || ope.maxReps != npe.maxReps || Math.abs(ope.weightKg - npe.weightKg) > 0.01 || ope.restSec != npe.restSec) {
                out.add("~ 调整：${npe.name} ${doseShort(ope)} → ${doseShort(npe)}")
            }
        }
        return if (out.isEmpty()) listOf("动作与组次保持不变（仅课表名称/说明微调）") else out.take(8) + if (out.size > 8) listOf("…另有 ${out.size - 8} 处微调") else emptyList()
    }

    fun buildRepairPrompt(errors: List<String>): String {
        return "你上一条回复的 JSON 变更校验没有通过，错误如下：\n" + errors.joinToString("\n") { "- $it" } +
            "\n请只修正这些结构或动作 libId 错误，严格按之前约定的 JSON 代码块格式重新输出完整 JSON（动作 libId 只能从动作库清单选，每个变更必须写 why）。" +
            "\n附动作库清单（仅列 ID 与名称供修正）："
    }

    /** Compact field-allowlist context (max ~12k chars) + 192-exercise library catalog for AI grounding. */
    fun buildExerciseCatalogPrompt(exercises: List<LibraryExercise>): String {
        val sb = StringBuilder("【FitLog 动作库清单】（格式：libId 名称 | 类型/器械；你只能从这里选 libId）\n")
        for (e in exercises.take(220)) {
            val tag = when {
                e.trainingType == "cardio" -> "有氧(用targetMinutes/targetDistanceKm)"
                e.trainingType == "stretch" || e.isDuration -> "静态/时长(秒)"
                e.trainingType == "hiit" -> "HIIT"
                else -> "力量"
            }
            sb.append(e.id).append(' ').append(e.name).append(" | ").append(tag).append('/').append(e.equipment).append('\n')
        }
        return sb.toString()
    }

    fun buildContextSummary(state: AppState, catalog: MuscleCatalogData?, nowMs: Long = System.currentTimeMillis()): String {
        val root = JSONObject()
        // 1) Profile allowlist (NO nickname, NO keys)
        val p = state.userProfile
        val profileObj = JSONObject()
            .put("gender", p.gender)
            .put("age", p.age)
            .put("heightCm", p.heightCm)
            .put("goal", p.bioGoal)
            .put("wakeTime", p.wakeTime)
            .put("bedTime", p.bedTime)
            .put("workoutTime", p.workoutTime)
            .put("sleepWindow", "${p.bedTime} 入睡 ~ ${p.wakeTime} 起床")
            .put("mealCount", p.mealCount)
            .put("goalType", p.goalType)
            .put("goalTypes", org.json.JSONArray((if (p.goalTypes.isNotEmpty()) p.goalTypes else p.goalType.split("、").map { it.trim() }).filter { it.isNotBlank() }))
            .put("trainingLevel", p.trainingLevel)
            .put("weeklyDays", p.weeklyDays)
            .put("trainingPlace", p.trainingPlace)
            .put("assessmentDone", p.assessmentDone)
        if (p.dailyActivity.isNotBlank()) profileObj.put("dailyActivity", p.dailyActivity.take(20))
        if (p.sleepQuality.isNotBlank()) profileObj.put("sleepQuality", p.sleepQuality.take(20))
        if (p.dietContext.isNotBlank()) profileObj.put("dietContext", p.dietContext.take(20))
        p.targetWeightKg?.let { profileObj.put("targetWeightKg", it) }
        if (p.trainingNote.isNotBlank()) profileObj.put("trainingNote", p.trainingNote.take(160))
        if (p.injuryNote.isNotBlank()) profileObj.put("injuryNote", p.injuryNote.take(120))
        if (p.dietPreference.isNotBlank()) profileObj.put("dietPreference", p.dietPreference.take(120))
        if (p.mealRhythmNote.isNotBlank()) profileObj.put("mealRhythmNote", p.mealRhythmNote.take(160))
        if (p.eveningSnack.isNotBlank()) profileObj.put("eveningSnack", p.eveningSnack)
        val slotLabels = state.settings.mealSlots.joinToString("、") { it.label.take(18) }
        if (slotLabels.isNotBlank()) profileObj.put("appMealSlots", slotLabels.take(120))
        root.put("profile", profileObj)

        // 2) Bodyweight / body composition trend
        val scans = state.bodyScans.sortedBy { it.date }.takeLast(8)
        val bodyArr = JSONArray()
        scans.forEach { s ->
            bodyArr.put(JSONObject()
                .put("date", s.date)
                .put("weightKg", s.weightKg ?: JSONObject.NULL)
                .put("bmi", s.bmi ?: JSONObject.NULL)
                .put("bodyFatPct", s.bodyFatPct ?: JSONObject.NULL)
                .put("bodyFatKg", s.bodyFatKg ?: JSONObject.NULL)
                .put("waistCm", s.waistCm ?: JSONObject.NULL)
                .put("skeletalMuscleKg", s.skeletalMuscleKg ?: JSONObject.NULL)
                .put("muscleMassKg", s.muscleMassKg ?: JSONObject.NULL)
                .put("fatFreeMassKg", s.fatFreeMassKg ?: JSONObject.NULL)
                .put("visceralFat", s.visceralFat ?: JSONObject.NULL)
                .put("bodyWaterKg", s.bodyWaterKg ?: JSONObject.NULL)
                .put("inorganicSaltKg", s.inorganicSaltKg ?: JSONObject.NULL)
                .put("proteinKg", s.proteinKg ?: JSONObject.NULL)
                .put("bmrKcal", s.bmrKcal ?: JSONObject.NULL)
                .put("whr", s.whr ?: JSONObject.NULL)
                .put("healthScore", s.healthScore ?: JSONObject.NULL)
                .put("physicalAge", s.physicalAge ?: JSONObject.NULL)
                .put("source", s.source))
        }
        root.put("recentBodyScans", bodyArr)
        val latestW = scans.lastOrNull { it.weightKg != null }?.weightKg
        val prevW = scans.dropLast(1).lastOrNull { it.weightKg != null }?.weightKg
        if (latestW != null && prevW != null) root.put("weightChangeVsPrevKg", Engine.formatNum(latestW - prevW, 2))

        // 3) Training window (cap 28 days / 24 sessions)
        val today = LocalDate.now()
        val since = today.minusDays(28)
        val recent = state.history.filter {
            runCatching { !LocalDate.parse(it.date).isBefore(since) }.getOrDefault(false)
        }.sortedByDescending { it.endEpochMs }.take(24)
        val hArr = JSONArray()
        recent.forEach { s ->
            val topLifts = s.records.filter { !it.isDuration && it.sets.any { st -> st.kg > 0 } }.take(5).map { r ->
                val best = r.sets.filter { !it.warmup }.maxByOrNull { it.kg * it.reps } ?: r.sets.first()
                "${r.name}:${Engine.formatNum(best.kg, 1)}kg×${best.reps}次"
            }
            hArr.put(JSONObject()
                .put("date", s.date)
                .put("name", s.planName)
                .put("durationMin", (s.durationSec / 60))
                .put("volumeKg", s.volumeKg.toInt())
                .put("sets", s.totalSets)
                .put("topLifts", topLifts.joinToString("、")))
        }
        root.put("recentWorkouts28d", hArr)
        val weeks = (0 until 4).map { w ->
            val ws = today.minusDays(((w + 1) * 7 - 1).toLong())
            val we = today.minusDays((w * 7).toLong())
            val cnt = state.history.count { runCatching { val d = LocalDate.parse(it.date); !d.isBefore(ws) && !d.isAfter(we) }.getOrDefault(false) }
            "前${w + 1}周:$cnt" + "次"
        }
        root.put("weeklyFrequencyLast4Weeks", weeks.joinToString(", "))
        val pushSets = recent.sumOf { s -> s.records.filter { it.pattern == "push" }.sumOf { r -> r.sets.count { st -> !st.warmup } } }
        val pullSets = recent.sumOf { s -> s.records.filter { it.pattern == "pull" }.sumOf { r -> r.sets.count { st -> !st.warmup } } }
        root.put("pushVsPullSets28d", "推 $pushSets 组 / 拉 $pullSets 组")

        root.put("noteOnFatigue", "近36~48小时大容量部位需要恢复")

        // 5) Nutrition 7d averages
        val last7 = (0 until 7).map { today.minusDays(it.toLong()).toString() }.mapNotNull { state.nutritionDays[it] }
        if (last7.isNotEmpty()) {
            val avgKcal = last7.sumOf { d -> d.meals.sumOf { it.kcal } } / last7.size
            val avgP = last7.sumOf { d -> d.meals.sumOf { it.proteinG } } / last7.size
            root.put("nutrition7d", JSONObject().put("loggedDays", last7.size).put("avgKcal", avgKcal.toInt()).put("avgProteinG", avgP.toInt()))
        }
        root.put("targetKcal", state.settings.trainDayTargetKcal)
        root.put("targetProteinG", state.settings.trainDayProteinG)

        // 5.5) Today's watch / Health Connect data (stored in healthDaily cache; also manual overrides) for AI analysis
        val todayStr = today.toString()
        val hc = state.healthDaily[todayStr]
        val dn = state.nutritionDays[todayStr]
        if (hc != null || dn != null) {
            val h = JSONObject()
            (dn?.manualSteps ?: hc?.steps ?: dn?.sensorSteps)?.let { h.put("steps", it) }
            (dn?.manualActiveKcal ?: hc?.activeKcal)?.let { h.put("activeKcal", it.toInt()) }
            (dn?.manualSleepHours ?: hc?.sleepHours)?.let { h.put("sleepHours", it) }
            hc?.totalKcal?.let { h.put("totalKcal", it.toInt()) }
            hc?.distanceKm?.let { h.put("distanceKm", it) }
            hc?.exerciseMin?.let { h.put("exerciseMin", it) }
            hc?.heartRateAvg?.let { h.put("heartRateAvg", it) }
            hc?.heartRateMin?.let { h.put("heartRateMin", it) }
            hc?.heartRateMax?.let { h.put("heartRateMax", it) }
            hc?.restingHeartRate?.let { h.put("restingHeartRate", it) }
            hc?.hrvRmssd?.let { h.put("hrvRmssdMs", it) }
            hc?.spo2Avg?.let { h.put("spo2Avg", it) }
            hc?.weightKg?.let { h.put("weightKg", it) }
            hc?.bodyFatPct?.let { h.put("bodyFatPct", it) }
            if (hc != null) h.put("source", hc.source)
            if (h.length() > 0) root.put("todayHealthWatch", h)
        }

        // 6) Existing plans summary
        val plansArr = JSONArray()
        state.plans.take(12).forEach { pl ->
            val exDetail = pl.exercises.take(16).joinToString(";") { pe ->
                val mt = Engine.metricTypeOf(pe)
                when (mt) {
                    "cardio_dist_time" -> "${pe.libId} ${pe.name}[有氧${if (pe.targetMinutes > 0) pe.targetMinutes else pe.minReps}分]"
                    "duration_sec" -> "${pe.libId} ${pe.name}[${pe.sets}组x${pe.minReps}秒]"
                    else -> "${pe.libId} ${pe.name}[${pe.sets}组x${pe.minReps}-${pe.maxReps}次@${Engine.formatKg(pe.weightKg)}kg]"
                }
            }
            plansArr.put(JSONObject().put("id", pl.id).put("name", pl.name).put("code", pl.code).put("phase", pl.phase)
                .put("exercisesDetail", exDetail.take(500))
                .put("exercises", pl.exercises.joinToString("、") { "${it.name}(${it.sets}组)" }.take(120)))
        }
        root.put("currentPlans", plansArr)
        return root.toString()
    }

    /** Builds a prompt suffix combining skill prompt, crowd knowledge and library catalog. */
    fun buildSystemPrompt(skillAssetText: String): String {
        return skillAssetText.trim() + "\n\n【个人节律使用规则（最高优先级之一，必须遵守）】\n" +
            "上下文 profile 中的 bedTime（入睡）、wakeTime（起床）、workoutTime（通常训练时间）、mealCount（每日正餐次数）、mealRhythmNote（进餐时间/加餐习惯）、eveningSnack（晚间/夜宵习惯）是用户真实生活节律。\n" +
            "1) 涉及训练安排、餐次分配、蛋白质分配、加餐/夜宵、恢复或睡眠建议时，必须优先按用户的真实节律安排：例如用户 02:00 睡、11:00 起、只吃午餐和晚餐、晚间吃水果或少量零食，就不要硬套“早睡早起/一日三餐/早餐必须吃/晚上不能吃水果”；可建议把晚间水果/少量零食纳入全天热量与蛋白安排，或把训练放在用户通常训练时间附近并避开临睡前大强度。\n" +
            "2) 回答开头或要点中必须明确写一句「参考了你的节律：……」并引用 1~2 个具体字段（如 02:00 入睡 / 11:00 起床 / 每日 2 餐 / 晚间水果或少量零食），让用户知道 AI 确实参考了这些信息；不确定或缺失的字段先问用户，不要自行假设。\n" +
            "3) 若用户节律与健康建议冲突（如长期睡眠不足或临睡前高强度训练影响睡眠），先尊重用户现实节律给出可执行的小调整，再温和说明原因，不要指责或强行改作息。\n" +
            "4) 【个人画像使用规则】必须参考 profile 中的 goalType/goalTypes（目标可多选；若同时含「减脂」和「增肌」= 身体重组：按接近维持热量 + 高蛋白 + 力量训练处理，不套用大幅减脂缺口或大幅增肌盈余，并说明进度较慢、重点看腰围/体脂/力量趋势）、trainingLevel（新手/有基础/进阶）、weeklyDays（每周可练天数）、trainingPlace（健身房/居家哑铃/居家徒手/混合）、injuryNote（伤病/不适）、dietPreference（饮食偏好/限制）、dailyActivity（久坐/轻度/站立/体力）、sleepQuality（睡眠质量）、dietContext（自己做饭/食堂/外卖/混合）、targetWeightKg（目标体重）、trainingNote（训练偏好）以及 recentBodyScans（完整身体状态表：体重/体脂/骨骼肌/肌肉量/内脏脂肪/水分/BMR/腰臀比等）。制定或修改训练计划时按训练场地选可用动作、按每周天数组课、避开伤病禁忌；饮食建议避开饮食限制并结合饮食场景给出可执行选择。回答开头/要点里写一句「参考了你的画像：……」并引用 2~3 个具体点（如 增肌·新手·每周3练·居家哑铃·右膝不适·乳糖不耐）。涉及目标热量/蛋白质时，按上述画像和体测解释 BMR/TDEE/蛋白系数，并提示可在「设置中心 → 每日营养目标」或「AI 个人评估」查看 AI 建议目标（需用户确认应用）。若画像未填写或缺失，先给通用建议并提示用户到「我的 → AI 个人评估」完善。\n\n" +
            "【知识库 RAG 引用规则（必须遵守）】用户消息若包含【FitLog 离线知识库 RAG 检索结果】，只能基于这些片段和用户数据给出科普性结论，并用 [条目标题] 或 [chunkId] 标注参考；不得编造未提供的来源、URL或结论；片段证据不足或相互冲突时明确说明依据不足/存在差异，并建议咨询医生或专业人士，不要硬编。开源动作库条目（free-exercise-db）为未逐条人工审核的英文数据，只作动作参考，不当作医疗/营养处方依据。\n\n" +
            "## 四、内置人群与动作替换参考知识库（运动科学共识，无需联网抓取）\n" + CROWD_KNOWLEDGE
    }

    val CROWD_KNOWLEDGE = """
【人群参考库 · 通用运动科学共识】
- 久坐办公/圆肩含胸：胸椎灵活性受限、胸小肌紧、下斜方与前锯肌弱。优先动作：坐姿划船、面拉、反向飞鸟、开书式胸椎旋转；少做过高次数颈后下拉与超重平板卧推。参考「推:拉 组数约 1:1~1:1.3」。
- 新手动作学习顺序：先固定器械/史密斯轨迹建立稳定性（坐姿推胸、固定高位下拉、腿举），2~4 周后再引入自由杠铃/哑铃自由重量。每周每部位 8~12 组即可见效。
- 膝痛/大体重友好下肢替代：腿举（脚位略高、膝不超过脚尖过多）、坐姿腿弯举、臀桥/臀推替代高冲击深蹲跳与波比；有氧用快走、单车、椭圆机 20~30 分钟（记录分钟与公里）。
- 上肢推肩不适：避免颈后推举与过宽握距卧推；改用哑铃上斜推举（对握中立位）、地雷管推举；肩后束用面拉补充。
- 下背敏感人群核心训练：避免大负重早安式与力竭仰卧起坐，优先死虫式、鸟狗式、侧平板、麦吉尔卷腹类抗伸展动作（按秒或次数）。
- 睡眠与恢复：连续两天睡眠不足 6 小时或静息心率明显升高时，建议主动降重 10~15% 或做减量课（deload），宁可少练一次不要硬顶。
""".trimIndent()

    /** Deterministic offline coach advice (no API key needed) so AI 私教页永远可用、永不为空白。 */
    fun offlineProposal(state: AppState, library: List<LibraryExercise>, question: String = "", nowMs: Long = System.currentTimeMillis()): CoachProposal {
        val ctx = buildContextSummary(state, null, nowMs)
        val root = JSONObject(ctx)
        val recentCount = root.getJSONArray("recentWorkouts28d").length()
        val bodyArr = root.getJSONArray("recentBodyScans")
        val lastW = if (bodyArr.length() > 0) bodyArr.getJSONObject(bodyArr.length() - 1).optDouble("weightKg", 0.0) else 0.0
        val wText = if (lastW > 0) "最新体重约 ${Engine.formatNum(lastW, 1)}kg" else "尚未记录体测体重"

        val freqAdvice = when {
            recentCount == 0 -> "近 28 天还没有训练记录，最适合从每周 3 练的「新手推拉腿 A/B/C」开始，先建立动作习惯。"
            recentCount < 6 -> "近 28 天训练 $recentCount 次（偏少），建议固定每周 3 次规律训练，比单次练狠更重要。"
            recentCount <= 14 -> "近 28 天训练 $recentCount 次（节奏不错，约每周 ${(recentCount / 4.0).let { Engine.formatNum(it, 1) }} 次），注意给同一部位留 48 小时恢复。"
            else -> "近 28 天训练 $recentCount 次（频率较高！），留意睡眠与关节感受，每 6~8 周安排一周减量 deload（重量降 15%）。"
        }
        val nutObj = root.optJSONObject("nutrition7d")
        val nutAdvice = if (nutObj != null) {
            val p = nutObj.getInt("avgProteinG")
            val target = state.settings.trainDayProteinG
            if (p < target * 0.85) "近 7 天平均蛋白 ${p}g，低于目标 ${target}g，建议每天加 1~2 份鸡蛋/牛奶/鸡胸或乳清（约补 20~40g 蛋白）。"
            else "近 7 天平均蛋白 ${p}g，基本达到目标 ${target}g，继续保持分餐摄入。"
        } else "还没有饮食记账数据，记录 3 天以上饮食后就能帮你评估热量缺口与蛋白是否吃够。"

        // When user asks to build a training plan and no API key is available, generate real library-backed plans locally (auto-added by UI)!
        if (CoachOfflinePlanner.isTrainingPlanRequest(question)) {
            val built = CoachOfflinePlanner.buildPlansFromQuestion(question, library, nowMs)
            if (!built.isNullOrEmpty()) {
                val batch = built.firstOrNull()?.batchTitle?.ifBlank { null } ?: "AI 定制"
                val names = built.joinToString("、") { it.name }
                return CoachProposal(
                    summary = "已为你生成 ${built.size} 套训练计划（方案：$batch）",
                    analysis = "① 计划安排：根据你的要求（${question.take(24)}），为你排好了 ${built.size} 套课表（方案「$batch」）：$names。\n② 强度原则：每套 4~7 个动作、新手友好的组次区间，参考重量先轻重量试做并留 2~3 次余力，别第一组就力竭。\n③ 加入与查重：这些课表会自动放进「训练 → 训练日」（分组：自定义/AI/插件包），只追加不覆盖旧课表；同名且动作组次重量完全相同才会跳过，同名但内容不同会另存为「（2）」新版本；不想要可点「撤销新增」。",
                    changes = listOf(
                        CoachChange(
                            type = "add_plans",
                            title = batch,
                            why = "按你发来的需求（${question.take(40)}）由本机规则引擎生成，使用动作库真实动作",
                            plans = built,
                            level = inferLevel("", "add_plans", built)
                        )
                    ),
                    nutritionTips = listOf("练前 5~8 分钟动态热身，练后补 20~35g 蛋白质", "同一肌群两次训练间隔至少 48 小时"),
                    rawText = ""
                )
            }
        }

        val prof = state.userProfile
        val rhythmBits = buildList {
            add("${prof.bedTime} 入睡 / ${prof.wakeTime} 起床")
            add("每日约 ${prof.mealCount} 顿正餐")
            if (prof.workoutTime.isNotBlank()) add("通常 ${prof.workoutTime} 训练")
            if (prof.mealRhythmNote.isNotBlank()) add(prof.mealRhythmNote.take(40))
            if (prof.eveningSnack.isNotBlank()) add("晚间习惯：${prof.eveningSnack}")
        }.joinToString("，")
        val snackTip = if (prof.eveningSnack.isNotBlank() && prof.eveningSnack != "不吃夜宵") {
            "按你的晚间习惯（${prof.eveningSnack.take(12)}）优先水果/无糖酸奶/水煮蛋，纳入全天热量与蛋白"
        } else "训练前 1~1.5 小时补充适量碳水，训练后正常进餐帮助恢复"
        return CoachProposal(
            summary = "离线速评（参考了你的节律：$rhythmBits）：$wText，近 28 天训练 $recentCount 次",
            analysis = "（当前未连接主模型 API 或你选择了本地速评，以下由内置规则引擎生成）\n• 参考了你的节律：$rhythmBits；下方建议已按你的作息与 ${prof.mealCount} 餐节奏调整，不硬套早睡早起或一日三餐。\n• $freqAdvice\n• $nutAdvice\n• 推拉与恢复：久坐人群建议拉力动作（划船/下拉/面拉）组数不少于推类动作；练后做 8 分钟静态拉伸。\n• 想让我直接给你排一套能练的训练计划？直接对我说「帮我制定一个新手一周三练计划」或「给我排个徒手减脂计划」，就算不联网配 Key 我也能直接生成并加进你的「训练日」！",
            changes = emptyList(),
            nutritionTips = listOf("按你的 ${prof.mealCount} 餐节奏把蛋白质分到各餐（每餐约 25~35g，按体重调整）", snackTip),
            rawText = ""
        )
    }
}
