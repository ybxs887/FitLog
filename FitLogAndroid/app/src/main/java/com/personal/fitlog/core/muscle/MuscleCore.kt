package com.personal.fitlog.core.muscle

import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.LibraryExercise
import kotlinx.serialization.json.*
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/** Pure-JVM muscle & equipment metadata + session builder logic (zero Android dependencies -> unit-testable). */

data class MuscleDef(
    val slug: String,
    val name: String,
    val short: String,
    val group: String,
    val desc: String
)

data class MuscleGroupDef(
    val id: String,
    val name: String,
    val slugs: List<String>
)

data class EquipmentInfo(
    val key: String,
    val name: String,
    val icon: String,
    val desc: String,
    val tips: List<String>,
    val why: String,
    val caution: String
)

data class ExerciseMuscleInfo(
    val weights: Map<String, Float>,
    val prim: List<String>,
    val sec: List<String>,
    val pText: String,
    val sText: String,
    val equipmentKey: String
)

data class MuscleCatalogData(
    val muscles: List<MuscleDef>,
    val groups: List<MuscleGroupDef>,
    val equipment: Map<String, EquipmentInfo>,
    val exerciseMap: Map<String, ExerciseMuscleInfo>
) {
    val muscleBySlug: Map<String, MuscleDef> = muscles.associateBy { it.slug }
    val groupById: Map<String, MuscleGroupDef> = groups.associateBy { it.id }

    fun infoForExercise(ex: LibraryExercise): ExerciseMuscleInfo {
        exerciseMap[ex.id]?.let { return it }
        // Fallback for user custom exercises: map by pattern & Chinese muscles list
        val slugs = mutableListOf<String>()
        for (m in ex.muscles) {
            val mapped = when {
                m.contains("前束") -> "front-delts"
                m.contains("中束") -> "side-delts"
                m.contains("后束") || m.contains("肩后") -> "rear-delts"
                m.contains("背阔") || m.contains("大圆") -> "lats"
                m.contains("菱形") || m.contains("上背") -> "upper-back"
                m.contains("斜方") -> "trapezius"
                m.contains("下背") || m.contains("竖脊") -> "lower-back"
                m.contains("三头") -> "triceps"
                m.contains("二头") || m.contains("肱肌") -> "biceps"
                m.contains("前臂") -> "forearm"
                m.contains("腹斜") -> "obliques"
                m.contains("腹") || m.contains("核心") -> "abs"
                m.contains("股四") -> "quadriceps"
                m.contains("腘绳") -> "hamstring"
                m.contains("臀") || m.contains("梨状") -> "gluteal"
                m.contains("小腿") -> "calves"
                m.contains("内收") -> "adductors"
                m.contains("髋") -> "hip-flexors"
                m.contains("胸") -> "chest"
                else -> null
            }
            if (mapped != null && mapped !in slugs) slugs.add(mapped)
        }
        if (slugs.isEmpty()) {
            slugs += when (ex.pattern) {
                "push" -> listOf("chest", "front-delts", "triceps")
                "pull" -> listOf("lats", "upper-back", "biceps")
                "legs" -> listOf("quadriceps", "gluteal", "hamstring")
                "core" -> listOf("abs", "obliques")
                else -> listOf("abs")
            }
        }
        val prim = slugs.take(2)
        val sec = slugs.drop(2)
        val weights = LinkedHashMap<String, Float>()
        prim.forEach { weights[it] = 1.0f }
        sec.forEach { weights[it] = 0.4f }
        val pText = prim.joinToString("、") { muscleBySlug[it]?.name ?: it }
        val sText = sec.joinToString("、") { muscleBySlug[it]?.name ?: it }
        return ExerciseMuscleInfo(weights, prim, sec, pText, sText, if (ex.equipment.isNotBlank()) "custom_${ex.equipment}" else "bodyweight")
    }

    fun equipmentFor(ex: LibraryExercise): EquipmentInfo {
        val key = infoForExercise(ex).equipmentKey
        equipment[key]?.let { return it }
        // Map raw equipment label on custom exercises to a curated guide when available
        val eq = ex.equipment
        val aliasKey = when {
            "哑铃" in eq -> "dumbbell"
            "史密斯" in eq -> "smith"
            "杠铃" in eq -> "barbell"
            "绳索" in eq || "龙门" in eq -> "cable"
            "弹力带" in eq -> "band"
            "泡沫轴" in eq -> "foam_roller"
            "固定" in eq || "器械" in eq -> "leverage_generic"
            else -> null
        }
        if (aliasKey != null && equipment[aliasKey] != null) return equipment[aliasKey]!!
        val tips = listOf("开始前确认装备摆放稳固无松动", "从轻负荷或低阻力开始熟悉动作轨迹", "全程保持核心收紧，控制动作节奏不借力甩动")
        return EquipmentInfo(key, ex.equipment.ifBlank { "通用训练装备" }, "body_mat",
            "${ex.equipment.ifBlank { "自定义装备" }}对应的训练动作（${ex.name}）。", tips,
            "通过外部负荷或自重对目标肌群施加刺激，促进力量与肌肉适应。", "如出现关节锐痛或不适请立即停止动作。")
    }

    /** Resolve muscle filter terms (slugs or "group:xxx") to concrete slugs in canonical head-to-toe order. */
    fun shownMuscles(terms: Collection<String>, taxonomy: MuscleTaxonomyData? = null): List<String> {
        val wanted = mutableSetOf<String>()
        for (t in terms) {
            if (t.startsWith(MuscleTaxonomyData.TAX_PREFIX)) {
                taxonomy?.expandTaxonomyTerm(t)?.let { wanted.addAll(it) }
            } else if (t.startsWith("group:")) {
                groupById[t.removePrefix("group:")]?.slugs?.let { wanted.addAll(it) }
            } else if (t in muscleBySlug) {
                wanted.add(t)
            }
        }
        return muscles.map { it.slug }.filter { it in wanted }
    }

    fun termLabel(term: String, taxonomy: MuscleTaxonomyData? = null): String {
        if (term.startsWith(MuscleTaxonomyData.TAX_PREFIX)) {
            return taxonomy?.labelOfTerm(term) ?: term.removePrefix(MuscleTaxonomyData.TAX_PREFIX)
        }
        if (term.startsWith("group:")) return groupById[term.removePrefix("group:")]?.name ?: term
        return muscleBySlug[term]?.short ?: muscleBySlug[term]?.name ?: term
    }

    /** Legacy-compatible slug expansion that also understands taxonomy terms ("tax:<nodeId>"). */
    fun expandTerms(terms: Collection<String>, taxonomy: MuscleTaxonomyData? = null): List<String> {
        val out = LinkedHashSet<String>()
        for (t in terms) {
            when {
                t.startsWith(MuscleTaxonomyData.TAX_PREFIX) -> taxonomy?.expandTaxonomyTerm(t)?.let { out.addAll(it) }
                t.startsWith("group:") -> groupById[t.removePrefix("group:")]?.slugs?.let { out.addAll(it) }
                t in muscleBySlug -> out.add(t)
            }
        }
        return out.toList()
    }

    /** Aggregates muscle load weights across a list of plan exercises (primary contributes 1.0, secondary up to 0.4-0.5). */
    fun weightsForPlanExercises(exercises: List<com.personal.fitlog.model.PlanExercise>, resolveLib: (com.personal.fitlog.model.PlanExercise) -> LibraryExercise?): Map<String, Float> {
        val out = HashMap<String, Float>()
        for (pe in exercises) {
            val lib = resolveLib(pe) ?: continue
            val info = infoForExercise(lib)
            for ((k, v) in info.weights) {
                val w = if (k in info.prim) 1.0f else min(0.45f, v)
                val cur = out[k] ?: 0f
                if (w > cur) out[k] = w
            }
        }
        return out
    }
}

data class BodyViewGeom(
    val vb: FloatArray, // [x, y, w, h]
    val muscles: Map<String, List<FloatArray>>, // slug -> list of flat [x1,y1,x2,y2...] polygons
    val inert: List<FloatArray>,
    val blend: Map<String, List<String>>
)

object MuscleJsonParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseCatalog(text: String): MuscleCatalogData {
        val root = json.parseToJsonElement(text).jsonObject
        val muscles = root["muscles"]!!.jsonArray.map { el ->
            val o = el.jsonObject
            MuscleDef(
                o.getValue("slug").jsonPrimitive.content,
                o.getValue("name").jsonPrimitive.content,
                o.getValue("short").jsonPrimitive.content,
                o.getValue("group").jsonPrimitive.content,
                o.getValue("desc").jsonPrimitive.content
            )
        }
        val groups = root["groups"]!!.jsonArray.map { el ->
            val o = el.jsonObject
            MuscleGroupDef(
                o.getValue("id").jsonPrimitive.content,
                o.getValue("name").jsonPrimitive.content,
                o.getValue("muscles")!!.jsonArray.map { it.jsonPrimitive.content }
            )
        }
        val equipment = root["equipment"]!!.jsonArray.associate { el ->
            val o = el.jsonObject
            val key = o.getValue("key").jsonPrimitive.content
            key to EquipmentInfo(
                key = key,
                name = o.getValue("name").jsonPrimitive.content,
                icon = o.getValue("icon").jsonPrimitive.content,
                desc = o.getValue("desc").jsonPrimitive.content,
                tips = o.getValue("tips")!!.jsonArray.map { it.jsonPrimitive.content },
                why = o.getValue("why").jsonPrimitive.content,
                caution = o.getValue("caution").jsonPrimitive.content
            )
        }
        val exMap = root["exercises"]!!.jsonObject.mapValues { (_, v) ->
            val o = v.jsonObject
            ExerciseMuscleInfo(
                weights = o.getValue("weights").jsonObject.mapValues { it.value.jsonPrimitive.double.toFloat() },
                prim = o.getValue("prim")!!.jsonArray.map { it.jsonPrimitive.content },
                sec = o.getValue("sec")!!.jsonArray.map { it.jsonPrimitive.content },
                pText = o.getValue("pText").jsonPrimitive.content,
                sText = o.getValue("sText").jsonPrimitive.content,
                equipmentKey = o.getValue("eq").jsonPrimitive.content
            )
        }
        return MuscleCatalogData(muscles, groups, equipment, exMap)
    }

    fun parseTaxonomy(text: String): MuscleTaxonomyData {
        val root = json.parseToJsonElement(text).jsonObject
        val nodes = root["nodes"]!!.jsonArray.map { el ->
            val o = el.jsonObject
            MuscleTaxonomyNode(
                id = o.getValue("id").jsonPrimitive.content,
                name = o["name"]?.jsonPrimitive?.content ?: "",
                latin = o["latin"]?.jsonPrimitive?.content ?: "",
                english = o["english"]?.jsonPrimitive?.content ?: "",
                level = o["level"]?.jsonPrimitive?.content ?: "",
                parentId = o["parentId"]?.jsonPrimitive?.content ?: "",
                legacySlugs = o["legacySlugs"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                aliases = o["aliases"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                artRequirement = o["artRequirement"]?.jsonPrimitive?.content ?: ""
            )
        }
        return MuscleTaxonomyData(
            schema = root["schema"]?.jsonPrimitive?.content ?: "fitlog.muscle.taxonomy/v1",
            version = root["version"]?.jsonPrimitive?.int ?: 1,
            updatedAt = root["updatedAt"]?.jsonPrimitive?.content ?: "",
            reference = root["reference"]?.jsonPrimitive?.content ?: "",
            artStatus = root["artStatus"]?.jsonPrimitive?.content ?: "",
            nodes = nodes
        )
    }

    fun parseBodyMap(text: String): Map<String, Map<String, BodyViewGeom>> {
        val root = json.parseToJsonElement(text).jsonObject
        val out = LinkedHashMap<String, Map<String, BodyViewGeom>>()
        for ((bodyKey, bodyEl) in root) {
            val bodyObj = bodyEl.jsonObject
            val views = LinkedHashMap<String, BodyViewGeom>()
            for ((sideKey, sideEl) in bodyObj) {
                val s = sideEl.jsonObject
                val vb = s.getValue("vb").jsonArray.map { it.jsonPrimitive.float }.toFloatArray()
                val p = LinkedHashMap<String, List<FloatArray>>()
                for ((slug, arrEl) in s.getValue("p").jsonObject) {
                    p[slug] = arrEl.jsonArray.map { polyEl ->
                        polyEl.jsonArray.map { it.jsonPrimitive.float }.toFloatArray()
                    }
                }
                val inert = s.getValue("inert").jsonArray.map { polyEl ->
                    polyEl.jsonArray.map { it.jsonPrimitive.float }.toFloatArray()
                }
                val blend = s["blend"]?.jsonObject?.mapValues { (_, v) -> v.jsonArray.map { it.jsonPrimitive.content } } ?: emptyMap()
                views[sideKey] = BodyViewGeom(vb, p, inert, blend)
            }
            out[bodyKey] = views
        }
        return out
    }

    /** Mirrors openGym regionLevel: own level or max of blended slugs (so side-delts lights front & back heads). */
    fun regionLevel(weights: Map<String, Float>, slug: String, view: BodyViewGeom): Float {
        val own = weights[slug] ?: 0f
        val deps = view.blend[slug]
        if (deps.isNullOrEmpty()) return own
        var m = own
        for (d in deps) m = max(m, weights[d] ?: 0f)
        return m
    }

    fun matchesTerms(weights: Map<String, Float>, terms: Collection<String>, catalog: MuscleCatalogData): Boolean {
        if (terms.isEmpty()) return false
        for (t in terms) {
            val slugs = if (t.startsWith("group:")) catalog.groupById[t.removePrefix("group:")]?.slugs.orEmpty() else listOf(t)
            if (slugs.any { (weights[it] ?: 0f) > 0f }) return true
        }
        return false
    }
}

/** Pure session builder modelled on openGym session-builder.js (20/40/60 min, round-robin muscles, recovery & familiarity). */
object MuscleSessionBuilder {
    val DURATIONS = listOf(20, 40, 60)
    const val MAX_PICKS = 9

    data class SessionPick(
        val exercise: LibraryExercise,
        val sets: Int,
        val minReps: Int,
        val maxReps: Int,
        val weightKg: Double,
        val restSec: Int,
        val isDuration: Boolean,
        val mainSlugs: List<String>,
        val isCompound: Boolean,
        val why: String
    )

    data class BuiltSession(
        val picks: List<SessionPick>,
        val estMinutes: Int,
        val tiredSlugs: List<String>,
        val allTired: Boolean,
        val targetSlugs: List<String>
    )

    private val BIG = setOf("chest", "lats", "upper-back", "quadriceps", "gluteal", "hamstring")
    private val MINOR = setOf("hip-flexors", "tibialis", "adductors", "serratus", "forearm")
    private val COMPOUND_RE = Regex("press|row|squat|deadlift|lunge|pull|chin|dip|thrust|推|拉|划船|深蹲|硬拉|箭步|臀推|臀桥|下拉|推举|卧推", RegexOption.IGNORE_CASE)
    private val KIT_WORDS = listOf("史密斯机", "史密斯", "杠铃", "哑铃", "绳索", "器械", "固定", "坐姿", "站姿", "仰卧", "俯身", "上斜", "下斜", "窄握", "宽握", "单臂", "单手")

    private fun movementKey(name: String): String {
        var s = name.replace(Regex("\\(.*?\\)|（.*?）"), "").trim()
        for (w in KIT_WORDS) s = s.replace(w, " ")
        return s.replace(Regex("\\s+"), "").trim()
    }

    private fun isCompound(ex: LibraryExercise, mainCount: Int): Boolean =
        COMPOUND_RE.containsMatchIn(ex.enName.ifBlank { ex.name }) || COMPOUND_RE.containsMatchIn(ex.name) || mainCount >= 2

    fun capOf(m: String, alone: Boolean): Int = when {
        alone -> 4
        m in BIG -> 3
        else -> 2
    }

    fun estimateMinutes(picks: List<SessionPick>): Int {
        var sec = 0L
        for (p in picks) {
            val sets = max(1, p.sets)
            val work = if (p.isDuration) max(20, p.minReps) else max(35, p.minReps * 4)
            sec += sets * work + (sets - 1) * p.restSec + 90
        }
        return ((sec + 30) / 60).toInt().coerceAtLeast(1)
    }

    private fun pickConfig(ex: LibraryExercise, compound: Boolean): SessionPick {
        return if (ex.isDuration) {
            SessionPick(ex, 3, 30, 40, 0.0, 60, true, emptyList(), compound, "")
        } else {
            val bw = ex.defaultWeightKg <= 0.0 || ex.isDuration
            val repsLo = if (compound && !bw) 8 else if (bw) 10 else 12
            val repsHi = if (compound && !bw) 10 else if (bw) 12 else 15
            val rest = if (compound && !bw) 120 else (ex.restSec.coerceIn(45, 120)).let { if (compound) max(it, 90) else minOf(it, 90) }
            SessionPick(ex, 3, repsLo, repsHi, ex.defaultWeightKg.coerceIn(0.0, 200.0), rest, false, emptyList(), compound, "")
        }
    }

    /** Simple 36h muscle fatigue estimate (sets per primary slug in last 36h >= 10 -> recovering). */
    fun computeFatiguedSlugs(state: AppState, catalog: MuscleCatalogData, nowMs: Long = System.currentTimeMillis(), exById: Map<String, LibraryExercise>, exByName: Map<String, LibraryExercise>): Set<String> {
        val setCounts = HashMap<String, Int>()
        val cutoff = nowMs - 36L * 3600_000L
        for (s in state.history) {
            if (s.endEpochMs < cutoff) continue
            for (rec in s.records) {
                val working = rec.sets.count { !it.warmup }
                if (working <= 0) continue
                val lib = (if (rec.libId.isNotBlank()) exById[rec.libId] else null) ?: exByName[rec.name]
                val prim = if (lib != null) catalog.infoForExercise(lib).prim else emptyList()
                for (sl in prim) setCounts[sl] = (setCounts[sl] ?: 0) + working
            }
        }
        return setCounts.filterValues { it >= 10 }.keys
    }

    fun buildSession(
        state: AppState,
        catalog: MuscleCatalogData,
        exercises: List<LibraryExercise>,
        terms: List<String>,
        minutes: Int = 40,
        seed: Int = 1,
        excludeIds: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
        taxonomy: MuscleTaxonomyData? = null
    ): BuiltSession {
        // V2.15.0 (G3): "tax:<nodeId>" terms expand to legacy slugs for planning and optionally restrict the pool
        // to fine-selection matches (direct tags first, legacy-slot fallback), so a 上胸 session picks upper-chest work.
        val taxNodeIds = if (taxonomy != null) terms.mapNotNull { t ->
            if (t.startsWith(MuscleTaxonomyData.TAX_PREFIX)) taxonomy.byId[t.removePrefix(MuscleTaxonomyData.TAX_PREFIX)]?.id else null
        } else emptyList()
        val normalizedTerms = LinkedHashSet<String>()
        for (t in terms) {
            if (t.startsWith(MuscleTaxonomyData.TAX_PREFIX)) {
                taxonomy?.expandTaxonomyTerm(t)?.forEach { if (it.isNotBlank()) normalizedTerms.add(it) }
            } else normalizedTerms.add(t)
        }
        val namedSlugs = normalizedTerms.filter { !it.startsWith("group:") }.toSet()
        val shown = catalog.shownMuscles(normalizedTerms)
        val rawTargets = shown.filter { it in namedSlugs || it !in MINOR }.ifEmpty { shown }
        if (rawTargets.isEmpty()) return BuiltSession(emptyList(), 0, emptyList(), false, emptyList())

        val exById = exercises.associateBy { it.id }
        val exByName = exercises.associateBy { it.name }
        val fatigued = computeFatiguedSlugs(state, catalog, nowMs, exById, exByName)
        val tiredInTargets = rawTargets.filter { it in fatigued }
        val allTired = tiredInTargets.size == rawTargets.size && rawTargets.isNotEmpty()
        val fresh = if (allTired) rawTargets else rawTargets.filter { it !in tiredInTargets }
        val tiredSet = if (allTired) emptySet() else tiredInTargets.toSet()

        // History familiarity by libId or name
        val histCount = HashMap<String, Int>()
        val histLastMs = HashMap<String, Long>()
        for (s in state.history) {
            for (r in s.records) {
                val lib = (if (r.libId.isNotBlank()) exById[r.libId] else null) ?: exByName[r.name]
                if (lib != null) {
                    histCount[lib.id] = (histCount[lib.id] ?: 0) + 1
                    histLastMs[lib.id] = max(histLastMs[lib.id] ?: 0L, s.endEpochMs)
                }
            }
        }
        val recentCut = nowMs - 2L * 86400_000L
        val rand = Random(seed * 7919 + terms.joinToString(",").hashCode())

        data class Cand(val ex: LibraryExercise, val main: List<String>, val score: Double, val compound: Boolean, val why: String)
        val pool = ArrayList<Cand>()
        for (ex in exercises) {
            if (ex.id in excludeIds) continue
            if (ex.trainingType != "strength") continue // strength session uses real lifts, not stretches/foam roller/cardio
            if (taxNodeIds.isNotEmpty() && taxonomy != null && taxNodeIds.none { taxonomy.matchScore(ex, catalog, it, exercises) > 0 }) continue
            val info = catalog.infoForExercise(ex)
            val main = fresh.filter { m -> (info.weights[m] ?: 0f) >= 0.99f }
            if (main.isEmpty()) continue
            if (main.any { it in tiredSet }) continue // avoid heavy loading of tired target muscle when alternatives exist
            val helperTired = info.weights.count { (k, v) -> v > 0f && v < 0.99f && k in tiredSet }
            val n = histCount[ex.id] ?: 0
            val recent = (histLastMs[ex.id] ?: 0L) >= recentCut
            val compound = isCompound(ex, main.size)
            val baseScore = (if (n > 0) 18 + min(6, n) * 3 else 0) + (if (compound) 12 else 6) + (main.size - 1) * 2 - helperTired * 3 - (if (recent) 6 else 0) + rand.nextDouble() * 4
            val why = when {
                n > 0 -> "你最近练过 $n 次，动作熟悉"
                compound -> "经典复合动作 · 主练${catalog.muscleBySlug[main.first()]?.short ?: ""}"
                else -> "精准针对${catalog.muscleBySlug[main.first()]?.short ?: "目标肌群"}"
            }
            pool.add(Cand(ex, main, baseScore, compound, why))
        }
        pool.sortByDescending { it.score }

        val taken = HashSet<String>()
        val moves = HashSet<String>()
        val hits = HashMap<String, Int>().apply { fresh.forEach { put(it, 0) } }
        val picks = ArrayList<SessionPick>()
        val timeLimit = minutes.coerceIn(10, 120)

        for (guard in 0 until 50) {
            if (picks.size >= MAX_PICKS) break
            if (picks.isNotEmpty() && estimateMinutes(picks) >= timeLimit - 3) break
            val open = fresh.filter { (hits[it] ?: 0) < capOf(it, fresh.size == 1) }
            if (open.isEmpty()) break
            val m = open.sortedWith(compareBy({ hits[it] ?: 0 }, { fresh.indexOf(it) })).first()
            val cand = pool.firstOrNull { c -> c.ex.id !in taken && movementKey(c.ex.name) !in moves && m in c.main }
            if (cand == null) {
                hits[m] = capOf(m, fresh.size == 1)
                continue
            }
            val baseCfg = pickConfig(cand.ex, cand.compound)
            if (picks.size >= 2 && estimateMinutes(picks + baseCfg) > timeLimit + 5) break
            taken.add(cand.ex.id)
            moves.add(movementKey(cand.ex.name))
            for (mm in cand.main) hits[mm] = (hits[mm] ?: 0) + 1
            picks.add(baseCfg.copy(mainSlugs = cand.main, why = cand.why))
        }
        // Add extra sets if time budget remains
        for (round in 0 until 2) {
            if (picks.isEmpty()) break
            val order = picks.indices.sortedByDescending { if (picks[it].isCompound) 1 else 0 }
            for (idx in order) {
                if (estimateMinutes(picks) >= timeLimit - 3) break
                val p = picks[idx]
                val capSets = if (p.isCompound) 5 else 4
                if (p.sets >= capSets) continue
                val updated = picks.toMutableList().also { it[idx] = p.copy(sets = p.sets + 1) }
                if (estimateMinutes(updated) <= timeLimit + 3) picks[idx] = p.copy(sets = p.sets + 1)
            }
        }
        val sorted = picks.sortedByDescending { if (it.isCompound) 1 else 0 }
        return BuiltSession(sorted, estimateMinutes(sorted), if (allTired) emptyList() else tiredInTargets, allTired, rawTargets)
    }

    /** Swap one pick for the next best alternative targeting the same main muscles. */
    fun swapPick(
        state: AppState,
        catalog: MuscleCatalogData,
        exercises: List<LibraryExercise>,
        session: BuiltSession,
        index: Int,
        seed: Int
    ): BuiltSession {
        if (index !in session.picks.indices) return session
        val victim = session.picks[index]
        val othersIds = session.picks.filterIndexed { i, _ -> i != index }.map { it.exercise.id }.toSet()
        val alt = buildSession(state, catalog, exercises, victim.mainSlugs, minutes = 10, seed = seed, excludeIds = othersIds + victim.exercise.id)
        val repl = alt.picks.firstOrNull { p -> victim.mainSlugs.any { m -> (catalog.infoForExercise(p.exercise).weights[m] ?: 0f) >= 0.99f } } ?: return session
        val newP = repl.copy(sets = victim.sets, mainSlugs = victim.mainSlugs, why = repl.why.ifBlank { "同肌群替代动作" })
        val newList = session.picks.toMutableList().also { it[index] = newP }
        return session.copy(picks = newList, estMinutes = estimateMinutes(newList))
    }

    /** Pure mapping into a reusable WorkoutPlan template (JVM unit-testable, zero Android dependency). */
    fun toWorkoutPlan(session: BuiltSession, title: String, termLabel: String): com.personal.fitlog.model.WorkoutPlan {
        val ts = System.currentTimeMillis()
        return com.personal.fitlog.model.WorkoutPlan(
            id = "muscle_plan_$ts",
            name = title.take(30),
            phase = "CUSTOM",
            code = "专",
            note = "肌肉地图按部位组课生成（针对：$termLabel）。起步重量仅为参考，请从轻试做后按双进阶加重。",
            exercises = session.picks.mapIndexed { idx, p ->
                com.personal.fitlog.model.PlanExercise(
                    id = "ms_${ts}_${idx}", name = p.exercise.name, libId = p.exercise.id,
                    sets = p.sets, minReps = p.minReps, maxReps = p.maxReps,
                    weightKg = p.weightKg, stepKg = if (p.weightKg in 0.1..3.5) 1.0 else 2.5,
                    restSec = p.restSec, isDuration = p.isDuration, isBodyweight = p.weightKg <= 0.0,
                    pattern = p.exercise.pattern, notes = p.why.take(60)
                )
            },
            isCustom = true,
            source = com.personal.fitlog.core.PlanStandards.SRC_MUSCLE,
            batchTitle = termLabel.trim().take(30),
            createdAtMs = ts
        )
    }
}
