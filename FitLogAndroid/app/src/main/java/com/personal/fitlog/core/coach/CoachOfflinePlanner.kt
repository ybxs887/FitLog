package com.personal.fitlog.core.coach

import com.personal.fitlog.core.Engine
import com.personal.fitlog.core.PlanStandards
import com.personal.fitlog.model.LibraryExercise
import com.personal.fitlog.model.PlanExercise
import com.personal.fitlog.model.UserProfile
import com.personal.fitlog.model.WorkoutPlan

/**
 * Pure-JVM helpers for:
 *  1) Offline / zero-API plan generation from a user's free-text request (returns real library libIds, ready for add_plans).
 *  2) Local bracket-completion for truncated AI Coach JSON shells (still fed through strict parseAndValidate afterwards!).
 *  3) Preparing `add_plans` for direct local insertion with standardized names, source/batch metadata and content-aware dedupe.
 */
object CoachOfflinePlanner {

    /** One add_plans item decision: original (changeIndex, planIndex) -> saved planId or duplicate skip. */
    data class AutoAddEntry(
        val changeIndex: Int,
        val planIndex: Int,
        val planId: String,
        val finalName: String,
        val skippedDuplicate: Boolean
    )

    /** V2.3.3 detailed auto-add result (UI uses entries to map preview cards to the exact saved plans). */
    data class AutoAddOutcome(
        val added: List<WorkoutPlan>,
        val skippedDuplicates: Int,
        val entries: List<AutoAddEntry>
    )

    private fun goalsText(p: UserProfile?): String =
        (p?.goalTypes?.joinToString("、").orEmpty() + " " + (p?.goalType ?: "")).trim()

    private fun isHomePlace(place: String): Boolean =
        listOf("居家", "徒手", "宿舍", "无器械", "在家", "自重").any { place.contains(it) }

    private fun isBeginner(p: UserProfile?): Boolean {
        val lv = p?.trainingLevel.orEmpty()
        return listOf("新手", "初学", "零基础", "beginner").any { lv.contains(it, ignoreCase = true) }
    }

    /** Parse "一周三练 / 一周3次 / 一周两练" from free text; null when not specified. */
    private fun parseWeeklyDays(q: String): Int? {
        val m = Regex("""一周\s*([1-7一二两三四五六七])\s*[练次]""").find(q) ?: return null
        return when (m.groupValues[1]) {
            "一" -> 1; "二", "两" -> 2; "三" -> 3; "四" -> 4; "五" -> 5; "六" -> 6; "七" -> 7
            else -> m.groupValues[1].toIntOrNull()
        }
    }

    private fun effectiveHomeOnly(q: String, p: UserProfile?): Boolean {
        val qHome = listOf("徒手", "无器械", "宿舍", "居家", "在家", "自重", "弹力带").any { q.contains(it) }
        val qGym = listOf("健身房", "器械", "杠铃").any { q.contains(it) }
        return qHome || (isHomePlace(p?.trainingPlace.orEmpty()) && !qGym)
    }

    /** Batch/scheme title for offline generated plans (goal + equipment + split/focus), e.g. "减脂推拉腿三练". */
    fun offlineBatchTitle(question: String, profile: UserProfile? = null): String {
        val q = question.trim()
        val homeOnly = effectiveHomeOnly(q, profile)
        val qFat = q.contains("减脂") || q.contains("减肥") || q.contains("燃脂") || q.contains("瘦")
        val qMuscle = q.contains("增肌") || q.contains("增重") || q.contains("练壮") || q.contains("力量") || q.contains("胸肌")
        val pg = goalsText(profile)
        val pFat = listOf("减脂", "减肥", "瘦").any { pg.contains(it) }
        val pMuscle = listOf("增肌", "增重", "塑形", "力量").any { pg.contains(it) }
        // Query intent wins; profile goal fills in only when the user did not mention a goal in this message.
        val fatLoss = qFat || (!qMuscle && !q.contains("增肌") && pFat)
        val muscleGain = !qFat && (qMuscle || pMuscle)
        val goal = when { fatLoss -> "减脂"; muscleGain -> "增肌"; else -> "" }
        val single = when {
            (q.contains("练胸") || q.contains("胸部计划") || q.contains("胸肌计划")) && !q.contains("推") -> "胸部专项"
            (q.contains("练背") || q.contains("背部计划") || q.contains("背部课表")) && !q.contains("拉") -> "背部专项"
            (q.contains("练腿") || q.contains("腿部计划") || q.contains("臀腿计划") || q.contains("练臀")) && !q.contains("推") -> "臀腿专项"
            else -> ""
        }
        val explicit4 = q.contains("四分化") || q.contains("一周4练") || q.contains("一周四练") || (q.contains("4天") && q.contains("练"))
        val explicit2 = (q.contains("上肢") && q.contains("下肢")) || q.contains("二分化") || q.contains("一周2练") || q.contains("一周两练") || q.contains("一周2次")
        val explicitFull = q.contains("全身") && !q.contains("推拉腿") && !q.contains("三分化")
        val explicitPpl = q.contains("推拉腿") || q.contains("三分化") || q.contains("一周3练") || q.contains("一周三练")
        val days = parseWeeklyDays(q) ?: profile?.weeklyDays?.takeIf { it in 1..7 }
        val split = if (single.isNotBlank()) single else when {
            explicit4 -> "四分化"
            explicit2 -> "二分化"
            explicitFull -> "全身训练"
            explicitPpl -> "推拉腿三练"
            days != null && days >= 5 -> "推拉腿轮换"
            days == 4 -> "四分化"
            days == 3 -> if (isBeginner(profile)) "全身训练" else "推拉腿三练"
            days != null && days <= 2 -> "全身训练"
            else -> "推拉腿三练"
        }
        val equip = if (homeOnly) "徒手" else ""
        return (goal + equip + split).ifBlank { "AI 定制" }.take(12)
    }

    /** True when user is asking to create/build a training plan (not just meal/diet plans). */
    fun isTrainingPlanRequest(question: String): Boolean {
        val q = question.trim()
        if (q.isEmpty()) return false
        val hasTrainWord = q.contains("训练") || q.contains("健身") || q.contains("课表") || q.contains("力量") || q.contains("器械") ||
            q.contains("增肌") || q.contains("练") || q.contains("分化") || q.contains("撸铁")
        if (!hasTrainWord) return false
        // Pure diet/meal plan ("给我个减脂餐计划/饮食计划") should NOT become a workout plan
        val dietOnly = (q.contains("饮食计划") || q.contains("减脂餐") || q.contains("食谱") || q.contains("怎么吃")) &&
            !q.contains("训练") && !q.contains("课表") && !q.contains("力量") && !q.contains("健身")
        if (dietOnly) return false
        return q.contains("计划") || q.contains("课表") || q.contains("制定") || q.contains("生成") || q.contains("帮我排") ||
            q.contains("排个") || q.contains("排一") || q.contains("安排一下") || Regex("""一周.*[1-7一二两三四五六七]练""").containsMatchIn(q) ||
            q.contains("分化") || q.contains("新手") || q.contains("给我来一套")
    }

    /** Builds 1~4 complete, valid WorkoutPlans strictly using library items. Returns null if library has too few strength moves. */
    fun buildPlansFromQuestion(
        question: String,
        library: List<LibraryExercise>,
        nowMs: Long = System.currentTimeMillis(),
        profile: UserProfile? = null
    ): List<WorkoutPlan>? {
        val q = question.trim()
        val strengths = library.filter { it.trainingType == "strength" && !it.isDuration }
        if (strengths.size < 8) return null
        val batchTitle = offlineBatchTitle(q, profile)

        // V2.20.x: profile (weeklyDays / trainingPlace / goal / trainingLevel / injuryNote) now drives the deterministic
        // offline planner just like an online coach would; explicit words in the question still take precedence.
        val homeOnly = effectiveHomeOnly(q, profile)
        val qFat = q.contains("减脂") || q.contains("减肥") || q.contains("燃脂") || q.contains("瘦")
        val qMuscle = q.contains("增肌") || q.contains("增重") || q.contains("练壮") || q.contains("力量") || q.contains("胸肌")
        val pg = goalsText(profile)
        val fatLoss = qFat || (!qMuscle && listOf("减脂", "减肥", "瘦").any { pg.contains(it) })
        val muscleGain = !qFat && (qMuscle || listOf("增肌", "增重", "塑形", "力量").any { pg.contains(it) })
        val daysInQ = parseWeeklyDays(q)
        val days = daysInQ ?: profile?.weeklyDays?.takeIf { it in 1..7 }
        val injury = profile?.injuryNote.orEmpty().trim()
        val hasInjury = injury.isNotBlank() && !listOf("无", "没有", "none", "无伤病", "无不适").any { injury.equals(it, ignoreCase = true) || injury.contains(it) && injury.length <= 4 }
        val injuryAvoid: List<String> = when {
            !hasInjury -> emptyList()
            listOf("膝", "半月板", "髌骨").any { injury.contains(it) } -> listOf("深蹲", "箭步", "跳", "波比", "腿举", "哈克")
            listOf("腰", "下背", "腰椎", "椎间盘").any { injury.contains(it) } -> listOf("硬拉", "俯身", "早安", "山羊", "划船（俯身")
            listOf("肩", "肩袖", "肱二").any { injury.contains(it) } -> listOf("推举", "过顶", "侧平举", "卧推")
            listOf("腕", "手腕").any { injury.contains(it) } -> listOf("俯卧撑", "卧推", "弯举")
            else -> emptyList()
        }

        val minR = if (fatLoss) 12 else if (muscleGain) 8 else 10
        val maxR = if (fatLoss) 15 else if (muscleGain) 12 else 12
        val baseSets = if (fatLoss) 3 else if (muscleGain) 4 else 3

        val pool = if (homeOnly) {
            val hp = strengths.filter { l ->
                l.equipment.contains("自重") || l.equipment.contains("徒手") || l.equipment.contains("弹力带") || l.equipment.contains("哑铃") ||
                    l.name.contains("俯卧撑") || l.name.contains("徒手") || l.name.contains("深蹲") || l.name.contains("臀桥") || l.name.contains("箭步蹲")
            }
            if (hp.size >= 6) hp else strengths
        } else strengths

        val used = mutableSetOf<String>()
        fun pick(pattern: String, prefer: List<String>, count: Int, avoid: List<String> = emptyList()): List<LibraryExercise> {
            val cand = pool.filter { l ->
                l.id !in used && (l.pattern == pattern || (pattern == "core" && l.pattern == "core")) &&
                    avoid.none { a -> l.name.contains(a) } && injuryAvoid.none { a -> l.name.contains(a) }
            }
            val sorted = cand.sortedByDescending { l ->
                var score = 0
                prefer.forEachIndexed { idx, kw -> if (l.name.contains(kw)) score += (prefer.size - idx) * 3 }
                if (!homeOnly && (l.name.contains("器械") || l.name.contains("史密斯") || l.equipment.contains("杠铃"))) score += 2
                score
            }
            val chosen = mutableListOf<LibraryExercise>()
            // Avoid too many near-identical variants (e.g. 3 different 卧推)
            val seenPrefix = mutableSetOf<String>()
            for (l in sorted) {
                if (chosen.size >= count) break
                val prefix = l.name.take(4)
                if (prefix in seenPrefix && l.name.length >= 4) continue
                seenPrefix.add(prefix)
                chosen.add(l)
            }
            for (l in sorted) { // fill if dedup by prefix was too strict
                if (chosen.size >= count) break
                if (l !in chosen) chosen.add(l)
            }
            chosen.forEach { used.add(it.id) }
            return chosen.take(count)
        }

        fun toPE(l: LibraryExercise, sets: Int, mn: Int, mx: Int): PlanExercise {
            val kg = when {
                homeOnly && (l.equipment.contains("自重") || l.equipment.contains("徒手") || l.name.contains("俯卧撑")) -> 0.0
                l.defaultWeightKg > 0 -> l.defaultWeightKg.coerceIn(2.0, 30.0)
                else -> 0.0
            }
            val mt = Engine.inferMetricType(l.name, l.pattern, l.isDuration, kg <= 0.0 && l.defaultWeightKg <= 0.0)
            return PlanExercise(
                id = "pe_${nowMs}_${l.id}",
                name = l.name, libId = l.id, sets = sets, minReps = mn, maxReps = mx,
                weightKg = kg, stepKg = if (kg <= 3.5) 1.0 else 2.5,
                restSec = l.restSec.coerceIn(0, 150),
                isDuration = false, isBodyweight = kg <= 0.0 && mt != "weight_reps",
                pattern = l.pattern, notes = "参考重量先轻试，留2~3次余力", metricType = mt
            )
        }

        val cardioEx: PlanExercise? = if (fatLoss) {
            val c = library.firstOrNull { it.trainingType == "cardio" && (it.name.contains("快走") || it.name.contains("跑步") || it.name.contains("椭圆") || it.name.contains("爬坡")) }
                ?: library.firstOrNull { it.trainingType == "cardio" }
            c?.let {
                PlanExercise(
                    id = "cardio_${nowMs}", name = it.name, libId = it.id, sets = 1, minReps = 20, maxReps = 20, weightKg = 0.0,
                    restSec = 30, pattern = "cardio", notes = "练后低强度有氧，微微喘气能说话为准", metricType = "cardio_dist_time", targetMinutes = 20
                )
            }
        } else null

        fun peList(list: List<LibraryExercise>, sets: Int = baseSets, mn: Int = minR, mx: Int = maxR): List<PlanExercise> =
            list.map { toPE(it, sets, mn, mx) }

        val profileNote = buildString {
            if (days != null && days >= 5) append(" 你每周可练 $days 天：建议用这 4 套课表循环（如 A/B/C/D 轮换），每 6~8 周安排一周减量。")
            else if (days != null && days > 0 && days < 4) append(" 按你每周 $days 天的节奏安排；其余日子散步或轻度活动即可。")
            if (hasInjury) append(" 你备注了「${injury.take(20)}」：涉及该部位的动作请先咨询医生或康复师，出现疼痛立即停止，不要硬练。")
        }
        fun assemble(name: String, code: String, exs: List<PlanExercise>): WorkoutPlan {
            val tail = if (cardioEx != null) exs + cardioEx else exs
            return WorkoutPlan(
                id = "off_${nowMs}_$code",
                name = PlanStandards.composeName(name, batchTitle), phase = "CUSTOM", code = code,
                note = "AI 私教为你定制（方案：$batchTitle）：首次重量仅为参考占位，先轻重量试 1 组找到发力感并留 2~3 次余力（RIR 2~3），动作标准后再每次小幅加 1~2.5kg；组间休息按卡片提示。$profileNote",
                exercises = tail, isCustom = true, userModified = true,
                source = PlanStandards.SRC_AI_OFFLINE, batchTitle = batchTitle, createdAtMs = nowMs
            )
        }

        fun pushDay(label: String, code: String): WorkoutPlan = assemble(
            label, code,
            peList(pick("push", listOf("推胸", "卧推", "胸"), 3, avoid = listOf("面拉"))) +
                peList(pick("push", listOf("肩", "推举"), 1, avoid = listOf("推胸", "卧推"))) +
                peList(pick("push", listOf("飞鸟"), 1)) +
                (peList(pick("push", listOf("臂屈伸", "三头"), 1)).ifEmpty { emptyList() }) +
                peList(pick("core", listOf("卷腹", "平板"), 1))
        ).let { it.copy(exercises = it.exercises.distinctBy { p -> p.libId }) }

        fun pullDay(label: String, code: String): WorkoutPlan = assemble(
            label, code,
            peList(pick("pull", listOf("下拉"), 2)) +
                peList(pick("pull", listOf("划船"), 2)) +
                peList(pick("pull", listOf("面拉", "飞鸟"), 1)) +
                peList(pick("pull", listOf("弯举"), 1)) +
                peList(pick("core", listOf("平板", "卷腹"), 1))
        ).let { it.copy(exercises = it.exercises.distinctBy { p -> p.libId }.take(7)) }

        fun legDay(label: String, code: String): WorkoutPlan = assemble(
            label, code,
            peList(pick("legs", listOf("腿举", "深蹲", "哈克"), 2, avoid = listOf("提踵"))) +
                peList(pick("legs", listOf("臀推", "臀桥", "罗马尼亚"), 1)) +
                peList(pick("legs", listOf("腿弯举", "腿屈伸"), 1)) +
                peList(pick("core", listOf("卷腹", "平板"), 1))
        ).let { it.copy(exercises = it.exercises.distinctBy { p -> p.libId }.take(7)) }

        fun fullBody(label: String, code: String, variant: Int): WorkoutPlan = assemble(
            label, code,
            (if (variant % 2 == 0) peList(pick("legs", listOf("深蹲", "腿举"), 1, avoid = listOf("提踵"))) else peList(pick("legs", listOf("腿举", "臀推"), 1, avoid = listOf("提踵")))) +
                peList(pick("push", listOf("推胸", "卧推"), 2, avoid = listOf("飞鸟"))) +
                peList(pick("pull", listOf("划船", "下拉"), 2)) +
                peList(pick("pull", listOf("面拉"), 1)) +
                peList(pick("core", listOf("平板", "卷腹"), 1))
        ).let { it.copy(exercises = it.exercises.distinctBy { p -> p.libId }.take(7)) }

        // Single muscle-specific request (not general split): only when clearly naming ONE muscle and 1 session or no split word
        val singleFocus: Pair<String, String>? = when {
            (q.contains("练胸") || q.contains("胸部计划") || q.contains("胸肌计划")) && !q.contains("推") -> Pair("胸部训练（胸+三头）", "推")
            (q.contains("练背") || q.contains("背部计划") || q.contains("背部课表")) && !q.contains("拉") -> Pair("背部训练（背+二头）", "拉")
            (q.contains("练腿") || q.contains("腿部计划") || q.contains("臀腿计划") || q.contains("练臀")) && !q.contains("推") -> Pair("下肢臀腿训练", "腿")
            else -> null
        }

        val explicit4 = q.contains("四分化") || q.contains("一周4练") || q.contains("一周四练") || (q.contains("4天") && q.contains("练"))
        val explicit2 = (q.contains("上肢") && q.contains("下肢")) || q.contains("二分化") || q.contains("一周2练") || q.contains("一周两练") || q.contains("一周2次")
        val explicitFull = q.contains("全身") && !q.contains("推拉腿") && !q.contains("三分化")
        val explicitPpl = q.contains("推拉腿") || q.contains("三分化") || q.contains("一周3练") || q.contains("一周三练")
        val beginner = isBeginner(profile)
        fun template4() = listOf(
            pushDay("A 上肢推（胸+肩+三头）", "A"),
            pullDay("B 上肢拉（背+后束+二头）", "B"),
            legDay("C 下肢腿臀+核心", "C"),
            fullBody("D 全身弱项强化与核心", "D", 1)
        )
        fun template2() = listOf(
            fullBody("A 全身训练（一）", "A", 0),
            fullBody("B 全身训练（二）", "B", 1)
        )
        fun template3Full() = listOf(
            fullBody("A 全身训练（一）", "A", 0),
            fullBody("B 全身训练（二）", "B", 1),
            fullBody("C 全身训练（三）", "C", 2)
        )
        fun templatePpl() = listOf(
            pushDay("A 上肢推（胸+肩+三头）", "A"),
            pullDay("B 上肢拉（背+后束+二头）", "B"),
            legDay("C 下肢腿臀+核心", "C")
        )
        fun templatePplPlus() = templatePpl() + listOf(
            fullBody("D 全身循环（一）", "D", 0),
            fullBody("E 全身循环（二）", "E", 1)
        )
        val plans: List<WorkoutPlan> = when {
            singleFocus != null -> {
                val p = when (singleFocus.second) {
                    "推" -> pushDay(singleFocus.first, "A")
                    "拉" -> pullDay(singleFocus.first, "A")
                    else -> legDay(singleFocus.first, "A")
                }
                listOf(p)
            }
            // Explicit words in the question always win over the profile.
            explicit4 -> template4()
            explicit2 || explicitFull -> template2()
            explicitPpl -> templatePpl()
            // Otherwise derive the split from the user's weekly availability (profile.weeklyDays).
            days != null && days >= 5 -> templatePplPlus()
            days == 4 -> template4()
            days == 3 -> if (beginner) template3Full() else templatePpl()
            daysInQ != null && daysInQ <= 1 -> listOf(fullBody("A 全身训练（一）", "A", 0))
            days != null && days <= 2 -> template2()
            else -> templatePpl()
        }.filter { it.exercises.size >= 2 }.distinctBy { it.name }

        return plans.take(4).ifEmpty { null }
    }

    /**
     * V2.3.3 standardized auto-add for `add_plans`:
     * - Names follow "<batchTitle> · <plan name>" via PlanStandards.composeName (idempotent when already prefixed).
     * - Same name + identical exercise content as an existing plan (or an earlier plan accepted in this batch) => skip.
     * - Same name + different content => keep and suffix （2）/（3）… so regenerated/updated plans are never silently dropped.
     * - Stamps phase=CUSTOM, isCustom=true, userModified=true, source, batchTitle and createdAtMs.
     */
    fun prepareAutoAddPlansDetailed(
        changes: List<AiCoachEngine.CoachChange>,
        existing: List<WorkoutPlan>,
        nowMs: Long = System.currentTimeMillis()
    ): AutoAddOutcome {
        val working = existing.toMutableList()
        val existingIds = existing.map { it.id }.toMutableSet()
        val out = mutableListOf<WorkoutPlan>()
        val entries = mutableListOf<AutoAddEntry>()
        var skipped = 0
        var idx = 0
        changes.forEachIndexed { changeIndex, ch ->
            if (ch.type != "add_plans") return@forEachIndexed
            val batchTitle = ch.title.trim().take(30).ifBlank { "AI 定制" }
            ch.plans.forEachIndexed { planIndex, p ->
                val rawName = p.name.trim().ifBlank { "AI 定制课表" }
                val planBatch = p.batchTitle.trim().ifBlank { batchTitle }.take(30)
                val baseName = PlanStandards.composeName(rawName, planBatch)
                val signature = PlanStandards.contentSignature(p)
                val (finalName, isDup) = PlanStandards.resolveUniqueName(baseName, signature, working)
                if (isDup) {
                    skipped++
                    entries.add(AutoAddEntry(changeIndex, planIndex, "", finalName, skippedDuplicate = true))
                    return@forEachIndexed
                }
                var newId = "ai_coach_${nowMs}_$idx"
                while (newId in existingIds) {
                    idx++
                    newId = "ai_coach_${nowMs}_$idx"
                }
                existingIds.add(newId)
                val added = p.copy(
                    id = newId,
                    name = finalName,
                    phase = "CUSTOM",
                    isCustom = true,
                    originPluginId = "",
                    userModified = true,
                    source = p.source.ifBlank { PlanStandards.SRC_AI },
                    batchTitle = planBatch,
                    createdAtMs = if (p.createdAtMs > 0L) p.createdAtMs else nowMs
                )
                out.add(added)
                working.add(added)
                entries.add(AutoAddEntry(changeIndex, planIndex, newId, finalName, skippedDuplicate = false))
                idx++
            }
        }
        return AutoAddOutcome(out, skipped, entries)
    }

    /** Backwards-compatible wrapper (returns only the plans to insert). */
    fun prepareAutoAddPlans(changes: List<AiCoachEngine.CoachChange>, existing: List<WorkoutPlan>, nowMs: Long = System.currentTimeMillis()): List<WorkoutPlan> =
        prepareAutoAddPlansDetailed(changes, existing, nowMs).added

    /** Completion candidates for truncated AI Coach JSON shell (least modification first). Business validation still runs afterwards. */
    fun coachJsonCompletionCandidates(raw: String): List<String> {
        val start = raw.indexOf('{')
        if (start < 0) return emptyList()
        val cand = raw.substring(start)
        val cuts = (listOf(cand.length) + safeCutPoints(cand).asReversed()).distinct().take(70)
        val out = LinkedHashSet<String>()
        for (cut in cuts) {
            var prefix = cand.substring(0, cut.coerceIn(0, cand.length)).trimEnd()
            while (prefix.endsWith(",")) prefix = prefix.dropLast(1).trimEnd()
            if (prefix.isEmpty() || prefix.endsWith(":") || !prefix.startsWith("{")) continue
            val (stack, inStr, esc) = scanStack(prefix)
            val sb = StringBuilder(prefix)
            if (inStr) {
                if (esc) sb.append('\\')
                sb.append('"')
            }
            for (open in stack.asReversed()) sb.append(if (open == '{') '}' else ']')
            out.add(sb.toString())
        }
        return out.toList()
    }

    private fun scanStack(text: String): Triple<MutableList<Char>, Boolean, Boolean> {
        val stack = mutableListOf<Char>()
        var inStr = false; var esc = false
        for (ch in text) {
            if (inStr) {
                if (esc) esc = false else if (ch == '\\') esc = true else if (ch == '"') inStr = false
            } else {
                when (ch) {
                    '"' -> { inStr = true; esc = false }
                    '{', '[' -> stack.add(ch)
                    '}' -> if (stack.lastOrNull() == '{') stack.removeAt(stack.size - 1)
                    ']' -> if (stack.lastOrNull() == '[') stack.removeAt(stack.size - 1)
                }
            }
        }
        return Triple(stack, inStr, esc)
    }

    private fun safeCutPoints(text: String): List<Int> {
        val cuts = mutableSetOf<Int>()
        var inStr = false; var esc = false
        for (i in text.indices) {
            val ch = text[i]
            if (inStr) {
                if (esc) esc = false else if (ch == '\\') esc = true else if (ch == '"') {
                    inStr = false
                    cuts.add(i + 1)
                }
            } else {
                when (ch) {
                    '"' -> { inStr = true; esc = false }
                    '}', ']' -> cuts.add(i + 1)
                    ',' -> cuts.add(i)
                }
            }
        }
        return cuts.sorted()
    }
}
