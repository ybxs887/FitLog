package com.personal.fitlog.core

import com.personal.fitlog.model.*
import java.time.LocalDateTime
import java.time.ZoneId

object SeedData {

    fun defaultMealSlots() = listOf(
        MealSlot("breakfast", "08:00 早餐", "2个水煮蛋 + 250ml牛奶/无糖豆浆 + 1拳主食（全麦/燕麦/红薯）+ 少量果蔬（目标蛋白 20~30g）"),
        MealSlot("lunch", "12:00 午餐", "3.5~4成瘦肉 : 3~3.5成主食碳水 : 3成深绿蔬菜（目标蛋白 35~45g）"),
        MealSlot("pre_workout", "16:00 练前加餐", "距训练 1~1.5 小时：香蕉 1 根 + 半勺~1勺乳清（或吐司/酸奶，乳糖不耐受把奶挪到练后）"),
        MealSlot("dinner", "19:00 晚餐", "练后正餐：1拳主食 + 150g瘦肉/鱼虾/豆腐 + 大份蔬菜（训练后保留碳水帮助恢复）"),
        MealSlot("other", "其他 / 补剂加餐", "控盐控糖；睡前饿可补无糖酸奶或水煮蛋，少喝奶茶酒精")
    )

    fun defaultMealPresets() = listOf(
        MealPreset("pre_b1", "breakfast", "水煮蛋2个 + 无糖豆浆300ml + 全麦面包2片", 410.0, 25.0, 42.0, 14.0),
        MealPreset("pre_b2", "breakfast", "牛奶燕麦碗（250ml奶+50g燕麦）+ 水煮蛋1个 + 香蕉半根", 430.0, 22.0, 56.0, 11.0),
        MealPreset("pre_b3", "breakfast", "菜肉包2个 + 茶叶蛋2个 + 无糖酸奶1杯", 520.0, 26.0, 58.0, 20.0),
        MealPreset("pre1", "lunch", "均衡午餐（1拳米饭 + 150g瘦鸡/牛 + 1蛋 + 3成深绿菜）", 690.0, 44.0, 88.0, 18.0),
        MealPreset("pre2", "pre_workout", "乳清 1 勺 + 香蕉 1 根（胃敏感可改半勺或挪练后）", 225.0, 25.0, 27.0, 2.0),
        MealPreset("pre3", "pre_workout", "高蛋白奶 250ml / 无糖酸奶 + 香蕉 1 根", 240.0, 16.0, 30.0, 6.0),
        MealPreset("pre4", "pre_workout", "即食鸡胸肉 1 袋（100g）+ 香蕉 1 根", 235.0, 28.0, 24.0, 3.0),
        MealPreset("pre5", "dinner", "练后增肌晚餐（1拳半米饭/红薯 + 150g鱼/鸡 + 蔬菜）", 730.0, 46.0, 92.0, 20.0),
        MealPreset("pre6", "other", "清汤麻辣烫（多点肉蛋豆菜、不喝汤、少麻酱）", 525.0, 38.0, 52.0, 18.0)
    )

    fun defaultSettings() = AppSettings(mealSlots = defaultMealSlots())

    fun initialBodyScan(): BodyScan = BodyScan(
        id = "sample_scan",
        date = "2026-01-01",
        source = "SAMPLE",
        updatedAt = 0L,
        weightKg = 70.0,
        waistCm = null,
        bmi = 22.9,
        bodyFatPct = 18.0,
        bodyFatKg = 12.6,
        skeletalMuscleKg = 30.0,
        muscleMassKg = 32.0,
        fatFreeMassKg = 57.4,
        visceralFat = 5.0,
        bodyWaterKg = 40.0,
        inorganicSaltKg = 2.8,
        proteinKg = 15.0,
        bmrKcal = 1600.0,
        whr = 0.82,
        healthScore = 80,
        physicalAge = 25,
        notes = "示例体测数据（非真实个人，仅用于演示图表与单位）"
    )

    private fun pe(
        id: String, libId: String, name: String, sets: Int, minR: Int, maxR: Int,
        kg: Double, step: Double = 2.5, rest: Int = 90, dur: Boolean = false,
        bw: Boolean = false, pattern: String = "push", notes: String = "", optional: Boolean = false, perSide: Boolean = false
    ) = PlanExercise(
        id = id, name = name, libId = libId, sets = sets, minReps = minR, maxReps = maxR,
        weightKg = kg, stepKg = step, restSec = rest, isDuration = dur, isBodyweight = bw || kg == 0.0,
        pattern = pattern, notes = notes, optional = optional, perSide = perSide
    )

    fun defaultPlans(): List<WorkoutPlan> = listOf(
        // ==================== 阶段一 P1 (第1~4周 稳定耐力期 15-20次) ====================
        WorkoutPlan(
            id = "p1a", name = "A 背+后束+核心", phase = "P1", code = "A",
            note = "热身：伟大的拉伸每侧 5 次×2 + 泡沫轴松背 5min ｜ 练后：爬坡快走 20~25 分钟（速约 4.5、坡 6~10，以能说话不能唱歌的体感为准）",
            exercises = listOf(
                pe("p1a1", "2291", "高位下拉", 4, 15, 20, 20.0, 2.5, 90, pattern = "pull", notes = "拉到锁骨上方不后仰借力；满 4 组上限后按双进阶加最小配重档（配重片 5kg 一档时先试 12~15 次稳住躯干）"),
                pe("p1a2", "0861", "坐姿绳索划船", 4, 15, 20, 15.0, 2.5, 90, pattern = "pull", notes = "挺胸沉肩拉到肚脐位置；若用胸垫贴靠固定器械可换「坐姿器械划船」"),
                pe("p1a3", "5609", "绳索面拉", 3, 15, 20, 7.5, 1.0, 60, pattern = "pull", notes = "肩后束小肌群宁轻勿耸肩：7.5~10kg 起步拉到眉心外旋；器械被占可换蝴蝶机反向飞鸟"),
                pe("p1a4", "0274", "卷腹", 4, 15, 15, 0.0, 0.0, 60, bw = true, pattern = "core", notes = "手轻放耳侧不拉脖子，肩胛离地即可；腰痛换「仰卧死虫式」")
            )
        ),
        WorkoutPlan(
            id = "p1b", name = "B 腿（前+后+臀）", phase = "P1", code = "B",
            note = "热身：伟大的拉伸每侧 5 次×2 + 青蛙趴拉伸每侧 8~10 次 + 手臂绕环 15 次 ｜ 练后：泡沫轴滚臀腿 + 椭圆机/爬坡 15~20 分钟（能说话不能唱歌）",
            exercises = listOf(
                pe("p1b1", "1760", "哑铃高脚杯深蹲", 4, 15, 20, 7.5, 2.5, 90, pattern = "legs", notes = "哑铃竖抱胸前，膝盖对准脚尖；满 4×20 后加 2.5kg"),
                pe("p1b2", "0599", "坐姿腿弯举（补大腿后侧）", 4, 15, 20, 15.0, 2.5, 90, pattern = "legs", notes = "补齐大腿后侧链！固定好大腿压垫，脚尖微勾往后下方勾腿"),
                pe("p1b3", "2368", "徒手分腿蹲", 3, 12, 15, 0.0, 2.5, 60, bw = true, pattern = "legs", perSide = true, notes = "每侧 12~15 次（次数栏填每侧次数），躯干挺直稳核心护膝"),
                pe("p1b4", "0597", "器械髋外展", 3, 15, 20, 15.0, 5.0, 60, pattern = "legs", notes = "改善臀中肌无力与膝内扣；臀桥为徒手替代动作")
            )
        ),
        WorkoutPlan(
            id = "p1c", name = "C 胸+肩中束", phase = "P1", code = "C",
            note = "热身：伟大拉伸×2 + 猫式伸展 10 次 + 手臂绕环 15 次 ｜ 练后：爬坡快走 20~25 分钟（速约 4.5、坡 6~10），保留恢复给增肌",
            exercises = listOf(
                pe("p1c1", "0748", "史密斯平板卧推", 4, 15, 20, 12.5, 2.5, 90, pattern = "push", notes = "确认卡扣锁好；重量口径保持统一（记总重或净挂片重，前后一致即可）"),
                pe("p1c2", "0757", "史密斯上斜卧推", 4, 15, 20, 7.5, 2.5, 90, pattern = "push", notes = "凳角 30° 左右，下放至上胸上方"),
                pe("p1c3", "1030", "蝴蝶机夹胸", 3, 15, 20, 15.0, 2.5, 60, pattern = "push", notes = "顶峰停顿 1 秒，肘微屈固定"),
                pe("p1c4", "0334", "哑铃侧平举（补肩中束）", 3, 15, 20, 3.0, 1.0, 60, pattern = "push", perSide = true, notes = "小肌群宁轻勿耸肩：每只 3kg 起步，举到肩高即可")
            )
        ),
        WorkoutPlan(
            id = "p1d", name = "D 护肩体能循环+核心", phase = "P1", code = "D",
            note = "⚠️ 双向间隔红线：体能/HIIT（D）与胸肩推日（C）前后都要间隔满 48 小时！推荐固定周排：一A背、二B腿、三休、四C胸、五休、六D体能、日休（或隔天练按 A→B→C→D 循环）。高血压未控制或膝踝伤病跳过跳跃动作。热身：跑步机慢走 6~8 分钟（微热即可）｜ 练后：慢走放松 10 分钟即可，无需再叠加长有氧",
            exercises = listOf(
                pe("p1d1", "3094", "开合跳", 3, 30, 30, 0.0, 0.0, 20, dur = true, bw = true, pattern = "cardio", notes = "循环第 1 站：30 秒；做完休 15~20 秒换下一个动作（循环间隙不按组间大休计时，一轮做完再休 60~90 秒）"),
                pe("p1d2", "1354", "药球斜下方下砸（护肩版）", 3, 12, 12, 3.0, 1.0, 20, pattern = "core", notes = "循环第 2 站：12 次。举球不过眉、朝斜前下方地面下砸（非过顶猛甩），用不弹跳软药球"),
                pe("p1d3", "1197", "徒手深蹲", 3, 15, 15, 0.0, 0.0, 90, bw = true, pattern = "legs", notes = "循环第 3 站：15 次（替代登山跑减少手腕撑地压力），做完这一站休息 60~90 秒再开始下一轮，共 3 轮"),
                pe("p1d4", "0463", "平板支撑", 3, 45, 60, 0.0, 0.0, 60, dur = true, bw = true, pattern = "core", notes = "核心收紧不塌腰，下腰一酸就停")
            )
        ),

        // ==================== 阶段二 P2 (第5~10周 力量耐力/增肌期 10-12 / 12-15) ====================
        WorkoutPlan(
            id = "p2a", name = "A 背+后束+二头（P2）", phase = "P2", code = "A",
            note = "阶段二主项双进阶 10~12 次（组间休 90~120s），孤立 12~15 次 ｜ 练后：爬坡 15~20 分钟",
            exercises = listOf(
                pe("p2a1", "2291", "高位下拉", 4, 10, 12, 25.0, 2.5, 120, pattern = "pull"),
                pe("p2a2", "2393", "单臂哑铃划船", 4, 10, 12, 10.0, 2.0, 90, pattern = "pull", perSide = true, notes = "每只 10kg 起步，每侧 10~12 次"),
                pe("p2a3", "0861", "坐姿绳索划船", 3, 12, 15, 20.0, 2.5, 90, pattern = "pull"),
                pe("p2a4", "5609", "绳索面拉", 3, 12, 15, 10.0, 1.0, 60, pattern = "pull"),
                pe("p2a5", "0294", "哑铃二头弯举", 3, 12, 15, 6.0, 1.0, 60, pattern = "pull", perSide = true, notes = "手臂孤立组，不并入背部拉力组数")
            )
        ),
        WorkoutPlan(
            id = "p2b", name = "B 腿+臀后链（P2）", phase = "P2", code = "B",
            note = "阶段二下肢后链强化：腿举 + 哑铃罗马尼亚硬拉 ｜ 练后：椭圆机 15~20 分钟",
            exercises = listOf(
                pe("p2b1", "2267", "坐姿腿举", 4, 10, 12, 30.0, 5.0, 120, pattern = "legs", notes = "插片式坐姿腿举按插销重量记；若换 45° 挂片倒蹬需注意雪橇自重口径不同"),
                pe("p2b2", "1459", "哑铃罗马尼亚硬拉", 3, 10, 12, 10.0, 2.0, 120, pattern = "legs", perSide = true, notes = "每只 10kg 起步（双手各一只），屁股后推不弓腰，技术复合动作组间休满 120 秒"),
                pe("p2b3", "2960", "哑铃分腿蹲", 3, 10, 12, 5.0, 2.5, 90, pattern = "legs", perSide = true, notes = "每只手持 5kg 起，每侧 10~12 次"),
                pe("p2b4", "0599", "坐姿腿弯举", 3, 12, 15, 20.0, 2.5, 60, pattern = "legs"),
                pe("p2b5", "0597", "器械髋外展", 2, 12, 15, 20.0, 5.0, 60, pattern = "legs", optional = true, notes = "可选收尾项，累了可不做")
            )
        ),
        WorkoutPlan(
            id = "p2c", name = "C 胸+肩后束平衡+三头（P2）", phase = "P2", code = "C",
            note = "控制推类总组数、补面拉平衡圆肩 ｜ 练后：爬坡快走 15~20 分钟",
            exercises = listOf(
                pe("p2c1", "0289", "哑铃平板卧推", 4, 10, 12, 10.0, 2.0, 120, pattern = "push", perSide = true, notes = "每只 10kg 起步"),
                pe("p2c2", "0314", "上斜哑铃卧推", 3, 10, 12, 8.0, 2.0, 90, pattern = "push", perSide = true, notes = "每只 8kg 起步；用史密斯需换成史密斯上斜并重新核对总重"),
                pe("p2c3", "1030", "蝴蝶机夹胸", 3, 12, 15, 15.0, 2.5, 60, pattern = "push", notes = "替代器械推肩减少肩前束过度堆量"),
                pe("p2c4", "0334", "哑铃侧平举", 3, 12, 15, 3.0, 1.0, 60, pattern = "push", perSide = true, notes = "每只 3kg 起"),
                pe("p2c5", "5609", "绳索面拉", 3, 12, 15, 10.0, 1.0, 60, pattern = "pull", notes = "补强肩后束平衡圆肩体态"),
                pe("p2c6", "0201", "绳索三头下压", 3, 12, 15, 12.5, 2.5, 60, pattern = "push")
            )
        ),
        WorkoutPlan(
            id = "p2d", name = "D 划船间歇+核心（P2）", phase = "P2", code = "D",
            note = "⚠️ 与 C 胸日间隔满 48 小时（绝不紧挨胸日练）。划船机间歇：快划 1 分钟（8 成力 RPE 8）+ 慢划 1 分钟（很轻恢复划 RPE 2~3）共 6 轮。D 日总时长约 25~30 分钟即可，无需再额外加 20 分钟爬坡（想放松最多加 10 分钟慢走）。高血压未控制/心肺不适者改平稳中等强度划船 20 分钟。",
            exercises = listOf(
                pe("p2d1", "1161", "划船机间歇（快1分慢1分）", 6, 60, 60, 0.0, 0.0, 60, dur = true, bw = true, pattern = "cardio", notes = "每组计时 60 秒为「快划」（RPE 8），计时器随后的 60 秒休息用来做「慢划恢复」（RPE 2~3，手不停持续慢划）；共 6 组，适应 2 周后可手动加组到 7~8 组"),
                pe("p2d2", "1354", "药球斜下方下砸（护肩版）", 3, 10, 12, 3.0, 1.0, 60, pattern = "core", notes = "举球不过眉、斜前下方下砸，3kg 软药球即可"),
                pe("p2d3", "1452", "卷腹机", 3, 12, 15, 10.0, 2.5, 60, bw = false, pattern = "core", notes = "用腹肌卷曲带动而非手臂拽把手；核心进阶后可把备注改为悬垂举膝（屈膝版）3×10，新手暂不做直腿悬垂举腿"),
                pe("p2d4", "0463", "平板支撑", 3, 45, 60, 0.0, 0.0, 60, dur = true, bw = true, pattern = "core")
            )
        )
    )

    /** Clean, generic A/B/C beginner rotation templates for fresh installs / friends (no personal history attached). */
    fun genericStarterPlans(): List<WorkoutPlan> = listOf(
        WorkoutPlan(
            id = "gen_push", name = "A 上肢推（胸+肩）", phase = "P1", code = "A",
            note = "首次重量仅为参考占位：先空载/最低档试 1 组，以能标准完成次数且留 3 次余力（RIR 3）为准，再按双进阶加重 ｜ 组间休 60~90 秒，练后中等强度有氧 15~20 分钟",
            exercises = listOf(
                pe("gp1", "0577", "坐姿器械推胸", 3, 12, 15, 10.0, 2.5, 90, pattern = "push"),
                pe("gp2", "0603", "器械推肩", 3, 12, 15, 7.5, 2.5, 90, pattern = "push"),
                pe("gp3", "1030", "蝴蝶机夹胸", 3, 12, 15, 10.0, 2.5, 60, pattern = "push"),
                pe("gp4", "0334", "哑铃侧平举", 3, 12, 15, 2.5, 1.0, 60, pattern = "push", perSide = true)
            )
        ),
        WorkoutPlan(
            id = "gen_pull", name = "B 上肢拉（背+后束）", phase = "P1", code = "B",
            note = "练背先沉肩找背部发力感，重量以留 3 次余力为准再逐步加重 ｜ 练后快走 15~20 分钟",
            exercises = listOf(
                pe("gl1", "2291", "高位下拉（宽握）", 4, 12, 15, 15.0, 2.5, 90, pattern = "pull"),
                pe("gl2", "0861", "坐姿绳索划船", 4, 12, 15, 12.5, 2.5, 90, pattern = "pull"),
                pe("gl3", "5609", "绳索面拉", 3, 12, 15, 7.5, 1.0, 60, pattern = "pull")
            )
        ),
        WorkoutPlan(
            id = "gen_legs", name = "C 下肢腿臀+核心", phase = "P1", code = "C",
            note = "练腿注意膝盖与脚尖同向，重量从轻起步留 3 次余力 ｜ 练后充分静态拉伸腿部 20~30 秒/部位",
            exercises = listOf(
                pe("gg1", "2267", "坐姿腿举", 3, 12, 15, 20.0, 5.0, 90, pattern = "legs"),
                pe("gg2", "0599", "坐姿腿弯举", 3, 12, 15, 12.5, 2.5, 90, pattern = "legs"),
                pe("gg3", "0145", "徒手臀桥", 3, 15, 15, 0.0, 0.0, 60, bw = true, pattern = "legs"),
                pe("gg4", "0463", "平板支撑", 3, 30, 45, 0.0, 0.0, 60, dur = true, bw = true, pattern = "core")
            )
        )
    )

    /** Ready-to-apply starter template sets for beginners / empty plans (pure templates, zero personal history). */
    data class StarterTemplateOption(
        val key: String,
        val title: String,
        val badge: String,
        val desc: String,
        val preview: String,
        val plans: List<WorkoutPlan>
    )

    fun starterTemplateOptions(): List<StarterTemplateOption> = listOf(
        StarterTemplateOption(
            key = "starter_abc",
            title = "新手推拉腿 A/B/C",
            badge = "3 个训练日 · 纯新手首选",
            desc = "健身房固定器械为主，每次 3~4 个动作，从轻重量留 3 次余力起步，适合刚接触力量训练建立动作模式。",
            preview = "坐姿推胸/器械推肩 · 高位下拉/划船 · 腿举/臀桥/平板",
            plans = genericStarterPlans()
        ),
        StarterTemplateOption(
            key = "classic_abcd",
            title = "经典四分化 A/B/C/D（两阶段）",
            badge = "8 个训练日 · P1/P2 各 A–D",
            desc = "背+后束、腿、胸+肩、体能核心分开练，包含阶段一与阶段二进阶两套课表，适合每周练 3~5 次。",
            preview = "高位下拉/划船 · 深蹲/腿弯举 · 卧推/夹胸 · 核心体能",
            plans = defaultPlans()
        ),
        StarterTemplateOption(
            key = "home_bodyweight",
            title = "居家徒手 A/B",
            badge = "2 个训练日 · 无器械",
            desc = "一张瑜伽垫就能练的全身组合，深蹲/俯卧撑/臀桥与核心燃脂搭配，出差或在家随时开练。",
            preview = "徒手深蹲/上斜俯卧撑 · 死虫式/分腿蹲/开合跳",
            plans = homeBodyweightStarterPlans()
        )
    )

    fun homeBodyweightStarterPlans(): List<WorkoutPlan> = listOf(
        WorkoutPlan(
            id = "bw_starter_a", name = "徒手全身 A（推+腿+核心）", phase = "CUSTOM", code = "徒A", isCustom = true,
            note = "动作间休 45~60 秒，每个动作做到还能再做 3 次的程度；自重动作按动作质量优先。",
            exercises = listOf(
                pe("bwa1", "1197", "徒手深蹲", 3, 12, 15, 0.0, 0.0, 60, bw = true, pattern = "legs"),
                pe("bwa2", "0493", "上斜俯卧撑", 3, 10, 15, 0.0, 0.0, 60, bw = true, pattern = "push", notes = "手撑稳固桌子或窗台"),
                pe("bwa3", "0145", "徒手臀桥", 3, 15, 20, 0.0, 0.0, 45, bw = true, pattern = "legs"),
                pe("bwa4", "0463", "平板支撑", 3, 30, 40, 0.0, 0.0, 45, dur = true, bw = true, pattern = "core")
            )
        ),
        WorkoutPlan(
            id = "bw_starter_b", name = "徒手全身 B（腿臀+核心燃脂）", phase = "CUSTOM", code = "徒B", isCustom = true,
            note = "核心收紧不塌腰，开合跳落地轻缓冲；膝关节不适者把开合跳换成原地踏步。",
            exercises = listOf(
                pe("bwb1", "2368", "徒手分腿蹲", 3, 10, 12, 0.0, 0.0, 60, bw = true, pattern = "legs", perSide = true),
                pe("bwb2", "0276", "仰卧死虫式", 3, 10, 12, 0.0, 0.0, 45, bw = true, pattern = "core"),
                pe("bwb3", "3094", "开合跳", 4, 30, 30, 0.0, 0.0, 40, dur = true, bw = true, pattern = "cardio"),
                pe("bwb4", "0630", "登山跑", 3, 30, 30, 0.0, 0.0, 45, dur = true, bw = true, pattern = "cardio")
            )
        )
    )
    fun seedHistory(): List<WorkoutSession> = emptyList()

    val FIXES = listOf(
        Triple("fix1", "规律恢复：每周 3~4 练，给肌肉留生长时间", "尽量隔天训练或每周休 2~3 天。胸肩推日（C）与体能间歇日（D）前后都要间隔满 48 小时，切勿练完胸第二天就做支撑/过顶类 HIIT。"),
        Triple("fix2", "有氧适量 + 背部拉力与肩后束平衡", "力量后稳态爬坡/椭圆机 20~25 分钟即可，不必追求大汗淋漓；课表按背部拉力与肩后束（面拉/反向飞鸟）平衡配平胸部推类，避免圆肩加重。"),
        Triple("fix3", "餐盘比例：多蔬菜、掌心瘦肉、一拳主食", "深绿蔬菜补膳食纤维和钾镁（有助于平衡高盐饮食的钠潴留），瘦肉鱼虾蛋补优质蛋白；训练日晚餐保留适量主食帮助恢复，不用水果代餐。"),
        Triple("fix4", "补剂理性选：肌酸可选（非必需）、乳清按需", "仅肾功能正常、无肾病史的健康成人可选一水肌酸每天 3~5g（休息日也吃、无需冲击期），前两周体重微涨 0.5~1kg 是细胞内正常储水。⚠️ 吃肌酸期间体检血肌酐可能轻度升高，抽血前请主动告诉医生；肌酐偏高未查明原因、肾病或需长期服布洛芬等止痛药者请先问医生。乳清只作蛋白补充，不买高糖增肌粉。")
    )
}
