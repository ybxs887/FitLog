package com.personal.fitlog.core

import com.personal.fitlog.core.coach.AiCoachEngine
import com.personal.fitlog.core.coach.CoachOfflinePlanner
import com.personal.fitlog.model.LibraryExercise
import com.personal.fitlog.model.PlanExercise
import com.personal.fitlog.model.WorkoutPlan
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class PlanStandardsTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun pe(
        id: String = "e1", name: String = "坐姿器械推胸", libId: String = "0577",
        sets: Int = 3, minReps: Int = 10, maxReps: Int = 12, weightKg: Double = 15.0,
        metricType: String = "weight_reps", isDuration: Boolean = false,
        targetMinutes: Int = 0, targetDistanceKm: Double = 0.0
    ) = PlanExercise(
        id = id, name = name, libId = libId, sets = sets, minReps = minReps, maxReps = maxReps,
        weightKg = weightKg, metricType = metricType, isDuration = isDuration,
        targetMinutes = targetMinutes, targetDistanceKm = targetDistanceKm
    )

    private fun plan(
        id: String = "p1", name: String = "A 上肢推", exercises: List<PlanExercise> = listOf(pe()),
        source: String = "", batchTitle: String = "", createdAtMs: Long = 0L,
        originPluginId: String = ""
    ) = WorkoutPlan(id = id, name = name, exercises = exercises, source = source, batchTitle = batchTitle, createdAtMs = createdAtMs, originPluginId = originPluginId)

    // ---------------- composeName ----------------

    @Test
    fun composeName_joinsBatchAndDayWithin30Chars() {
        assertEquals("减脂三练 · A 上肢推", PlanStandards.composeName("A 上肢推", "减脂三练"))
        // already prefixed / already contains separator -> never double prefix
        assertEquals("减脂三练 · A 上肢推", PlanStandards.composeName("减脂三练 · A 上肢推", "减脂三练"))
        assertEquals("其他方案 · B 拉", PlanStandards.composeName("其他方案 · B 拉", "减脂三练"))
        // blank batch -> unchanged (capped)
        assertEquals("A 上肢推", PlanStandards.composeName("A 上肢推", ""))
        assertEquals("A 上肢推", PlanStandards.composeName("A 上肢推", "   "))
        // whitespace collapsed and total <= 30
        val long = PlanStandards.composeName("A 上肢推（胸+肩+三头）超长训练日名称测试", "减脂推拉腿三练超级长")
        assertTrue(long.length <= PlanStandards.MAX_NAME_LEN)
        assertTrue(long.startsWith("减脂推拉腿三练超级长 · "))
        // long batch is capped to 12 chars, so even a long batch still composes cleanly within 30
        val tiny = PlanStandards.composeName("A 上肢推", "一二三四五六七八九十十一十二十三")
        assertTrue(tiny.length <= PlanStandards.MAX_NAME_LEN)
        assertEquals("一二三四五六七八九十十一 · A 上肢推", tiny)
        // over-long name is shortened to fit the 12-char batch prefix within 30
        val veryLongName = "A 上肢推胸肩三头超级详细训练日安排" // 18 chars
        val shortenedLong = PlanStandards.composeName(veryLongName, "一二三四五六七八九十十一")
        assertTrue(shortenedLong.startsWith("一二三四五六七八九十十一 · "))
        assertEquals(PlanStandards.MAX_NAME_LEN, shortenedLong.length)
        // a short batch + long name still fits under 30 without truncation (4 + 3 + 18 = 25)
        val shortened = PlanStandards.composeName(veryLongName, "减脂三练")
        assertEquals("减脂三练 · $veryLongName", shortened)
        assertEquals(25, shortened.length)
        // blank name -> falls back to batch
        assertEquals("减脂三练", PlanStandards.composeName("   ", "减脂三练"))
    }

    // ---------------- source labels / legacy inference ----------------

    @Test
    fun sourceLabel_mapsAllSourcesAndInfersLegacyWithoutMigration() {
        assertEquals("自建", PlanStandards.sourceLabel(plan(source = PlanStandards.SRC_MANUAL)))
        assertEquals("自由训练", PlanStandards.sourceLabel(plan(source = PlanStandards.SRC_DRAFT)))
        assertEquals("肌肉地图", PlanStandards.sourceLabel(plan(source = PlanStandards.SRC_MUSCLE)))
        assertEquals("AI 定制", PlanStandards.sourceLabel(plan(source = PlanStandards.SRC_AI)))
        assertEquals("AI 定制", PlanStandards.sourceLabel(plan(source = PlanStandards.SRC_AI_OFFLINE)))
        assertEquals("插件包", PlanStandards.sourceLabel(plan(source = PlanStandards.SRC_PLUGIN)))
        assertEquals("示例模板", PlanStandards.sourceLabel(plan(source = PlanStandards.SRC_STARTER)))
        // legacy inference
        assertEquals("插件包", PlanStandards.sourceLabel(plan(id = "foo_p0", originPluginId = "foo")))
        assertEquals("AI 定制", PlanStandards.sourceLabel(plan(id = "ai_coach_123_0")))
        assertEquals("AI 定制", PlanStandards.sourceLabel(plan(id = "off_123_A")))
        assertEquals("示例模板", PlanStandards.sourceLabel(plan(id = "tpl_newbie_0_123")))
        assertEquals("肌肉地图", PlanStandards.sourceLabel(plan(id = "muscle_plan_123")))
        // legacy built-in / unknown plan stays untagged (never mislabeled as manual)
        assertEquals("", PlanStandards.sourceLabel(plan(id = "plan_123")))
        assertEquals(PlanStandards.SRC_LEGACY, PlanStandards.inferSource(plan(id = "plan_123")))
    }

    // ---------------- content signature / dedupe ----------------

    @Test
    fun contentSignature_isOrderSensitiveAndCoversDoseFields() {
        val a = plan(exercises = listOf(pe(), pe(id = "e2", name = "高位下拉", libId = "0238", weightKg = 25.0)))
        val same = plan(id = "p2", name = "不同名字", exercises = listOf(pe(), pe(id = "e9", name = "高位下拉", libId = "0238", weightKg = 25.00)))
        assertEquals(PlanStandards.contentSignature(a), PlanStandards.contentSignature(same))

        val reordered = plan(exercises = listOf(pe(id = "e2", name = "高位下拉", libId = "0238", weightKg = 25.0), pe()))
        assertNotEquals(PlanStandards.contentSignature(a), PlanStandards.contentSignature(reordered))

        val moreSets = plan(exercises = listOf(pe(sets = 4), pe(id = "e2", name = "高位下拉", libId = "0238", weightKg = 25.0)))
        assertNotEquals(PlanStandards.contentSignature(a), PlanStandards.contentSignature(moreSets))

        val heavier = plan(exercises = listOf(pe(weightKg = 17.5), pe(id = "e2", name = "高位下拉", libId = "0238", weightKg = 25.0)))
        assertNotEquals(PlanStandards.contentSignature(a), PlanStandards.contentSignature(heavier))

        val repsChanged = plan(exercises = listOf(pe(maxReps = 15), pe(id = "e2", name = "高位下拉", libId = "0238", weightKg = 25.0)))
        assertNotEquals(PlanStandards.contentSignature(a), PlanStandards.contentSignature(repsChanged))

        // cardio dose fields matter; libId falls back to trimmed name when blank
        val cardio1 = plan(exercises = listOf(pe(libId = "", name = "快走", sets = 1, metricType = "cardio_dist_time", targetMinutes = 20, targetDistanceKm = 2.0)))
        val cardio2 = plan(exercises = listOf(pe(libId = "", name = " 快走 ", sets = 1, metricType = "cardio_dist_time", targetMinutes = 25, targetDistanceKm = 2.0)))
        assertNotEquals(PlanStandards.contentSignature(cardio1), PlanStandards.contentSignature(cardio2))
        // NaN / Infinity must never crash the pure signature
        val weird = plan(exercises = listOf(pe(weightKg = Double.NaN)))
        assertTrue(PlanStandards.contentSignature(weird).isNotEmpty())
    }

    @Test
    fun resolveUniqueName_skipsOnlySameNameSameContent_elseSuffixesWithin30Chars() {
        val old = plan(id = "old", name = "减脂三练 · A 上肢推", exercises = listOf(pe(sets = 3)))
        val existing = listOf(old)

        // same name + identical content => exact duplicate -> skip
        val (n1, dup1) = PlanStandards.resolveUniqueName("减脂三练 · A 上肢推", PlanStandards.contentSignature(plan(exercises = listOf(pe(sets = 3)))), existing)
        assertEquals("减脂三练 · A 上肢推", n1)
        assertTrue(dup1)

        // same name + different content => keep, suffixed （2）
        val sigDifferent = PlanStandards.contentSignature(plan(exercises = listOf(pe(sets = 4))))
        val (n2, dup2) = PlanStandards.resolveUniqueName("减脂三练 · A 上肢推", sigDifferent, existing)
        assertEquals("减脂三练 · A 上肢推（2）", n2)
        assertFalse(dup2)

        // when （2） exists with yet another content, a new distinct variant gets （3）
        val withTwo = existing + plan(id = "p2", name = "减脂三练 · A 上肢推（2）", exercises = listOf(pe(sets = 5)))
        val (n3, dup3) = PlanStandards.resolveUniqueName("减脂三练 · A 上肢推", sigDifferent, withTwo)
        assertEquals("减脂三练 · A 上肢推（3）", n3)
        assertFalse(dup3)
        // once that variant is saved as （3）, re-adding the same content is detected as duplicate of （3）
        val withThree = withTwo + plan(id = "p3", name = "减脂三练 · A 上肢推（3）", exercises = listOf(pe(sets = 4)))
        val (n3bis, dup3bis) = PlanStandards.resolveUniqueName("减脂三练 · A 上肢推", sigDifferent, withThree)
        assertEquals("减脂三练 · A 上肢推（3）", n3bis)
        assertTrue(dup3bis)
        // a brand-new distinct variant (sets=6) would get （4）
        val (n4, dup4) = PlanStandards.resolveUniqueName("减脂三练 · A 上肢推", PlanStandards.contentSignature(plan(exercises = listOf(pe(sets = 6)))), withThree)
        assertEquals("减脂三练 · A 上肢推（4）", n4)
        assertFalse(dup4)

        // suffixing never exceeds 30 chars
        val longBase = "减脂推拉腿三练 · A 上肢推（胸+肩+三头）" // 23 chars
        val longExisting = listOf(plan(id = "L", name = longBase, exercises = listOf(pe(sets = 3))))
        val (longName, longDup) = PlanStandards.resolveUniqueName(longBase, sigDifferent, longExisting)
        assertFalse(longDup)
        assertTrue(longName.length <= PlanStandards.MAX_NAME_LEN)
        assertTrue(longName.endsWith("（2）"))

        // 30-char base is truncated by exactly the suffix width so the result stays at 30 chars
        val base30 = "减".repeat(30)
        val (shortened, shortenedDup) = PlanStandards.resolveUniqueName(base30, sigDifferent, listOf(plan(id = "L30", name = base30, exercises = listOf(pe(sets = 3)))))
        assertFalse(shortenedDup)
        assertEquals(PlanStandards.MAX_NAME_LEN, shortened.length)
        assertEquals("减".repeat(27) + "（2）", shortened)
    }

    @Test
    fun uniqueName_and_duplicateNameIn_helpers() {
        val existing = listOf("A 上肢推", "A 上肢推（2）")
        assertEquals("全新计划", PlanStandards.uniqueName(" 全新计划 ", existing))
        assertEquals("A 上肢推（3）", PlanStandards.uniqueName(" A 上肢推 ", existing))
        assertEquals("全新计划", PlanStandards.uniqueName("全新计划", existing))
        assertNotNull(PlanStandards.duplicateNameIn(listOf(plan(id = "p1", name = "胸日")), " 胸日 ", exceptId = "p2"))
        assertNull(PlanStandards.duplicateNameIn(listOf(plan(id = "p1", name = "胸日")), "胸日", exceptId = "p1"))
        assertNull(PlanStandards.duplicateNameIn(listOf(plan(id = "p1", name = "胸日")), "背日"))
    }

    // ---------------- same-batch handling ----------------

    @Test
    fun prepareAutoAddPlansDetailed_sameBatchDuplicatesAndVariants() {
        val changes = listOf(
            AiCoachEngine.CoachChange(
                "add_plans", "减脂三练", "理由", listOf(
                    plan(id = "x0", name = "A 上肢推", exercises = listOf(pe(sets = 3))),
                    plan(id = "x1", name = "A 上肢推", exercises = listOf(pe(sets = 4))), // same name, different content -> （2）
                    plan(id = "x2", name = "A 上肢推", exercises = listOf(pe(sets = 3)))  // identical to first in same batch -> skip
                )
            )
        )
        val outcome = CoachOfflinePlanner.prepareAutoAddPlansDetailed(changes, emptyList(), nowMs = 777L)
        assertEquals(2, outcome.added.size)
        assertEquals(listOf("减脂三练 · A 上肢推", "减脂三练 · A 上肢推（2）"), outcome.added.map { it.name })
        assertEquals(1, outcome.skippedDuplicates)
        assertEquals(3, outcome.entries.size)
        assertTrue(outcome.entries[2].skippedDuplicate)
        assertEquals("减脂三练 · A 上肢推", outcome.entries[2].finalName)
        // all added plans carry standardized metadata and distinct ids
        assertEquals(2, outcome.added.map { it.id }.distinct().size)
        outcome.added.forEach {
            assertEquals(PlanStandards.SRC_AI, it.source)
            assertEquals("减脂三练", it.batchTitle)
            assertEquals(777L, it.createdAtMs)
            assertEquals("CUSTOM", it.phase)
            assertTrue(it.isCustom && it.userModified)
            assertTrue(it.name.length <= PlanStandards.MAX_NAME_LEN)
        }
    }

    @Test
    fun prepareAutoAddPlansDetailed_skippedFirstPlanKeepsRefsAligned() {
        // Regression for the V2.3.2 bug: plan A skipped as duplicate, plan B added.
        // Entries must make it impossible to map A's "练这套" button onto B.
        val existing = listOf(plan(id = "oldA", name = "新手推拉 · A 上肢推", exercises = listOf(pe(sets = 3))))
        val changes = listOf(
            AiCoachEngine.CoachChange("replace_plans", "忽略", "理由", listOf(plan(id = "r", name = "X"))),
            AiCoachEngine.CoachChange(
                "add_plans", "新手推拉", "理由", listOf(
                    plan(id = "a", name = "A 上肢推", exercises = listOf(pe(sets = 3))),      // duplicate -> skip
                    plan(id = "b", name = "B 上肢拉", exercises = listOf(pe(libId = "0238", name = "高位下拉"))) // added
                )
            )
        )
        val outcome = CoachOfflinePlanner.prepareAutoAddPlansDetailed(changes, existing, nowMs = 888L)
        assertEquals(1, outcome.added.size)
        assertEquals("新手推拉 · B 上肢拉", outcome.added[0].name)
        assertEquals(1, outcome.skippedDuplicates)
        assertEquals(2, outcome.entries.size)
        // changeIndex preserves original change index (1), planIndex preserves original plan index
        val eA = outcome.entries[0]
        val eB = outcome.entries[1]
        assertEquals(1, eA.changeIndex); assertEquals(0, eA.planIndex); assertTrue(eA.skippedDuplicate); assertEquals("", eA.planId)
        assertEquals(1, eB.changeIndex); assertEquals(1, eB.planIndex); assertFalse(eB.skippedDuplicate); assertEquals(outcome.added[0].id, eB.planId)
    }

    // ---------------- offline planner standardization ----------------

    @Test
    fun offlineBatchTitle_reflectsGoalEquipmentAndSplit() {
        assertEquals("减脂推拉腿三练", CoachOfflinePlanner.offlineBatchTitle("帮我制定一个新手减脂一周三练计划"))
        assertTrue(CoachOfflinePlanner.offlineBatchTitle("宿舍徒手怎么练？帮我生成训练计划").contains("徒手"))
        assertTrue(CoachOfflinePlanner.offlineBatchTitle("宿舍徒手怎么练？帮我生成训练计划").contains("推拉腿三练"))
        assertEquals("增肌四分化", CoachOfflinePlanner.offlineBatchTitle("增肌四分化计划"))
        assertEquals("增肌二分化", CoachOfflinePlanner.offlineBatchTitle("增肌上肢下肢二分化"))
        assertEquals("减脂徒手全身训练", CoachOfflinePlanner.offlineBatchTitle("居家徒手减脂全身训练计划"))
        assertTrue(CoachOfflinePlanner.offlineBatchTitle("帮我制定练胸计划").endsWith("胸部专项"))
        assertTrue(CoachOfflinePlanner.offlineBatchTitle("帮我制定练背计划").endsWith("背部专项"))
        assertTrue(CoachOfflinePlanner.offlineBatchTitle("帮我制定臀腿计划").endsWith("臀腿专项"))
        assertTrue(CoachOfflinePlanner.offlineBatchTitle("帮我排个计划").isNotBlank())
        assertTrue(CoachOfflinePlanner.offlineBatchTitle("帮我排个计划").length <= 12)
    }

    private fun lib(): List<LibraryExercise> = listOf(
        LibraryExercise("0577", "坐姿器械推胸", equipment = "器械", pattern = "push", trainingType = "strength", defaultWeightKg = 20.0),
        LibraryExercise("0664", "上斜哑铃卧推", equipment = "哑铃", pattern = "push", trainingType = "strength", defaultWeightKg = 12.0),
        LibraryExercise("0201", "坐姿哑铃推举", equipment = "哑铃", pattern = "push", trainingType = "strength", defaultWeightKg = 8.0),
        LibraryExercise("0334", "器械夹胸飞鸟", equipment = "器械", pattern = "push", trainingType = "strength", defaultWeightKg = 12.0),
        LibraryExercise("0123", "绳索下压", equipment = "绳索", pattern = "push", trainingType = "strength", defaultWeightKg = 10.0),
        LibraryExercise("0238", "高位下拉", equipment = "绳索", pattern = "pull", trainingType = "strength", defaultWeightKg = 25.0),
        LibraryExercise("1320", "坐姿绳索划船", equipment = "绳索", pattern = "pull", trainingType = "strength", defaultWeightKg = 20.0),
        LibraryExercise("0313", "单臂哑铃划船", equipment = "哑铃", pattern = "pull", trainingType = "strength", defaultWeightKg = 10.0),
        LibraryExercise("0198", "反向飞鸟面拉", equipment = "绳索", pattern = "pull", trainingType = "strength", defaultWeightKg = 10.0),
        LibraryExercise("0294", "哑铃弯举", equipment = "哑铃", pattern = "pull", trainingType = "strength", defaultWeightKg = 6.0),
        LibraryExercise("0274", "坐姿腿举", equipment = "器械", pattern = "legs", trainingType = "strength", defaultWeightKg = 40.0),
        LibraryExercise("0043", "杠铃深蹲", equipment = "杠铃", pattern = "legs", trainingType = "strength", defaultWeightKg = 30.0),
        LibraryExercise("0032", "杠铃臀推", equipment = "杠铃", pattern = "legs", trainingType = "strength", defaultWeightKg = 20.0),
        LibraryExercise("0585", "坐姿腿弯举", equipment = "器械", pattern = "legs", trainingType = "strength", defaultWeightKg = 15.0),
        LibraryExercise("0215", "哑铃箭步蹲", equipment = "哑铃", pattern = "legs", trainingType = "strength", defaultWeightKg = 6.0),
        LibraryExercise("0663", "俯卧撑", equipment = "自重", pattern = "push", trainingType = "strength", defaultWeightKg = 0.0),
        LibraryExercise("1471", "徒手深蹲", equipment = "自重", pattern = "legs", trainingType = "strength", defaultWeightKg = 0.0),
        LibraryExercise("0503", "自重臀桥", equipment = "自重", pattern = "legs", trainingType = "strength", defaultWeightKg = 0.0),
        LibraryExercise("0234", "卷腹", equipment = "自重", pattern = "core", trainingType = "strength", isDuration = false, defaultWeightKg = 0.0),
        LibraryExercise("0643", "平板支撑", equipment = "自重", pattern = "core", trainingType = "stretch", isDuration = true, defaultWeightKg = 0.0),
        LibraryExercise("3664", "快走", equipment = "跑步机", pattern = "cardio", trainingType = "cardio", defaultWeightKg = 0.0)
    )

    @Test
    fun offlinePlans_useUnifiedNamingBatchSourceAndMetadata() {
        val q = "帮我制定一个新手减脂一周三练计划"
        val batch = CoachOfflinePlanner.offlineBatchTitle(q)
        val plans = CoachOfflinePlanner.buildPlansFromQuestion(q, lib(), 100000L)!!
        assertEquals(3, plans.size)
        assertEquals(batch, plans.first().batchTitle)
        plans.forEach {
            assertEquals(PlanStandards.SRC_AI_OFFLINE, it.source)
            assertEquals(batch, it.batchTitle)
            assertEquals(100000L, it.createdAtMs)
            assertTrue("name should follow '<batch> · <day>': ${it.name}", it.name.startsWith("$batch · "))
            assertTrue(it.name.length <= PlanStandards.MAX_NAME_LEN)
            assertEquals("CUSTOM", it.phase)
            assertTrue(it.isCustom && it.userModified)
        }
        assertEquals(3, plans.map { it.name }.distinct().size)
        assertEquals("AI 定制", PlanStandards.sourceLabel(plans.first()))
    }

    @Test
    fun offlineProposal_isTruthfulAndUsesBatchAsChangeTitle() {
        val state = com.personal.fitlog.model.AppState()
        val proposal = AiCoachEngine.offlineProposal(state, lib(), "帮我制定一个新手减脂一周三练计划")
        val ch = proposal.changes.first()
        assertEquals("add_plans", ch.type)
        assertEquals("减脂推拉腿三练", ch.title)
        assertEquals("减脂推拉腿三练", ch.plans.first().batchTitle)
        ch.plans.forEach { assertTrue(it.name.startsWith("减脂推拉腿三练 · ")) }
        // must NOT falsely claim the plans are already added / one tap straight into training
        assertFalse(proposal.summary.contains("并加入本地"))
        assertFalse(proposal.analysis.contains("已直接放进"))
        assertFalse(proposal.analysis.contains("直接开练"))
        assertFalse(proposal.analysis.contains("自动放进"))
        assertTrue(proposal.analysis.contains("确认加入"))
        assertTrue(proposal.analysis.contains("（2）"))
    }

    // ---------------- parseAndValidate standardization ----------------

    @Test
    fun parseAndValidate_standardizesAddAndReplacePlanNamesWithTitleAndStampsMetadata() {
        val library = lib().filter { it.id in setOf("0577", "0201", "0238", "1320") }
        val raw = """{"summary":"s","analysis":"① 安排：推拉分化。","changes":[
            {"type":"add_plans","title":"新手推拉入门","why":"新手友好，覆盖推拉两大类动作","plans":[
                {"name":"A 上肢推","code":"A","exercises":[{"libId":"0577","sets":3,"minReps":10,"maxReps":12,"weightKg":15},{"libId":"0201","sets":3,"minReps":10,"maxReps":12,"weightKg":8}]},
                {"name":"新手推拉入门 · B 上肢拉","code":"B","exercises":[{"libId":"0238","sets":3,"minReps":10,"maxReps":12,"weightKg":20},{"libId":"1320","sets":3,"minReps":10,"maxReps":12,"weightKg":15}]}
            ]}
        ]}"""
        val out = AiCoachEngine.parseAndValidate(raw, library, nowMs = 4242L, existingPlans = emptyList())
        assertTrue("errors=${out.errors}", out.ok)
        val ch = out.proposal!!.changes.first()
        assertEquals("新手推拉入门", ch.title)
        assertEquals(listOf("新手推拉入门 · A 上肢推", "新手推拉入门 · B 上肢拉"), ch.plans.map { it.name })
        ch.plans.forEach {
            assertEquals(PlanStandards.SRC_AI, it.source)
            assertEquals("新手推拉入门", it.batchTitle)
            assertEquals(4242L, it.createdAtMs)
            assertTrue(it.name.length <= PlanStandards.MAX_NAME_LEN)
        }
        // auto-add then keeps names unchanged (idempotent prefixing) and adds both
        val outcome = CoachOfflinePlanner.prepareAutoAddPlansDetailed(out.proposal.changes, emptyList(), nowMs = 4242L)
        assertEquals(listOf("新手推拉入门 · A 上肢推", "新手推拉入门 · B 上肢拉"), outcome.added.map { it.name })
        assertEquals(0, outcome.skippedDuplicates)

        // re-adding the exact same batch later -> all skipped (same name + identical content)
        val again = CoachOfflinePlanner.prepareAutoAddPlansDetailed(out.proposal.changes, outcome.added, nowMs = 9999L)
        assertTrue(again.added.isEmpty())
        assertEquals(2, again.skippedDuplicates)
    }

    @Test
    fun parseAndValidate_updatePlan_preservesSourceAndBatchAndComposesRenamedTitle() {
        val library = lib().take(4)
        val exJson = """[{"libId":"0577","sets":3,"minReps":10,"maxReps":12,"weightKg":15},{"libId":"0201","sets":3,"minReps":10,"maxReps":12,"weightKg":8}]"""
        val existing = listOf(
            WorkoutPlan(
                id = "plan_A_id", name = "减脂三练 · A 上肢推", phase = "P1", code = "A",
                exercises = listOf(pe()), isCustom = false,
                source = PlanStandards.SRC_AI, batchTitle = "减脂三练", createdAtMs = 111L
            )
        )
        val raw = """{"summary":"s","analysis":"① 调整：加量。","changes":[
            {"type":"update_plans","targetPlanId":"plan_A_id","title":"修改 A 上肢推","why":"增加推类容量","plans":[
                {"name":"A 上肢推","exercises":$exJson}
            ]}
        ]}"""
        val out = AiCoachEngine.parseAndValidate(raw, library, nowMs = 9000L, existingPlans = existing)
        assertTrue("errors=${out.errors}", out.ok)
        val updated = out.proposal!!.changes.first().plans.first()
        assertEquals("plan_A_id", updated.id)
        assertEquals("P1", updated.phase)
        assertEquals("A", updated.code)
        assertEquals("减脂三练 · A 上肢推", updated.name) // normalized under preserved batchTitle
        assertEquals(PlanStandards.SRC_AI, updated.source)
        assertEquals("减脂三练", updated.batchTitle)
        assertEquals(111L, updated.createdAtMs)
    }

    // ---------------- old JSON compatibility ----------------

    @Test
    fun workoutPlan_oldJsonWithoutNewFields_usesDefaultsAndRoundTripsNewFields() {
        val oldJson = """{"id":"plan_1","name":"旧课表","phase":"P1","code":"A","note":"n","exercises":[{"id":"e1","name":"卧推","libId":"0577","sets":3,"minReps":10,"maxReps":12,"weightKg":15.0}],"isCustom":false,"originPluginId":"","userModified":false}"""
        val old = json.decodeFromString(WorkoutPlan.serializer(), oldJson)
        assertEquals("旧课表", old.name)
        assertEquals("", old.source)
        assertEquals("", old.batchTitle)
        assertEquals(0L, old.createdAtMs)
        assertEquals("", PlanStandards.sourceLabel(old)) // legacy plan stays untagged

        val newPlan = old.copy(source = PlanStandards.SRC_AI_OFFLINE, batchTitle = "减脂三练", createdAtMs = 123456L)
        val rt = json.decodeFromString(WorkoutPlan.serializer(), json.encodeToString(WorkoutPlan.serializer(), newPlan))
        assertEquals(PlanStandards.SRC_AI_OFFLINE, rt.source)
        assertEquals("减脂三练", rt.batchTitle)
        assertEquals(123456L, rt.createdAtMs)
        assertEquals("AI 定制", PlanStandards.sourceLabel(rt))
    }
}
