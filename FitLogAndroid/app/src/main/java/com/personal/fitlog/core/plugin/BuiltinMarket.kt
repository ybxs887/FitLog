package com.personal.fitlog.core.plugin

import com.personal.fitlog.model.*

/** Official offline marketplace catalog bundled with the APK — 100% browsable & installable offline. */
object BuiltinMarket {

    private fun pe(id: String, lib: String, name: String, sets: Int, minR: Int, maxR: Int, kg: Double, rest: Int = 90, dur: Boolean = false, bw: Boolean = false, pattern: String = "push", notes: String = "") =
        PlanExercise(id = id, libId = lib, name = name, sets = sets, minReps = minR, maxReps = maxR, weightKg = kg, stepKg = if (kg <= 3.5) 1.0 else 2.5, restSec = rest, isDuration = dur, isBodyweight = bw || kg <= 0.0, pattern = pattern, notes = notes)

    val all: List<PluginPackage> by lazy {
        val precheckPlanJson = """{"title":"新手全身基础两练","why":"覆盖推拉腿核心动作，适合练前自检后按状态选择","plans":[{"name":"A 全身推拉腿","code":"A","exercises":[{"id":"a1","name":"坐姿器械推胸","libId":"0577","sets":3,"minReps":8,"maxReps":12,"weightKg":20,"restSec":90},{"id":"a2","name":"高位下拉（宽握）","libId":"2291","sets":3,"minReps":8,"maxReps":12,"weightKg":25,"restSec":90},{"id":"a3","name":"徒手深蹲","libId":"1197","sets":3,"minReps":12,"maxReps":15,"weightKg":0,"restSec":60}]},{"name":"B 全身推拉腿 2","code":"B","exercises":[{"id":"b1","name":"上斜哑铃卧推","libId":"0314","sets":3,"minReps":8,"maxReps":12,"weightKg":10,"restSec":90},{"id":"b2","name":"坐姿绳索划船","libId":"0861","sets":3,"minReps":10,"maxReps":12,"weightKg":20,"restSec":90},{"id":"b3","name":"俯卧撑","libId":"0662","sets":3,"minReps":8,"maxReps":15,"weightKg":0,"restSec":60}]}]}"""
        listOf(
        // ================= 0. 官方 Tier-1 功能插件 =================
        PluginPackage(
            id = "sdui_precheck", name = "练前状态自检", version = "1.0.0", author = "FitLog 官方",
            summary = "20 秒完成睡眠 / 酸痛 / 精力 / 不适与经期状态自检，给出 0~10 分与 4 档可执行训练建议；仅本机保存每日记录，不自动改课表",
            kind = "sdui_screen", tags = listOf("自检", "恢复", "SDUI"),
            sduiScreen = SduiScreen(
                id = "precheck", title = "练前状态自检",
                components = listOf(
                    SduiComponent(type = "section", id = "s1", text = "快速判断今天怎么练"),
                    SduiComponent(type = "quote", id = "q1", text = "睡眠不足或明显酸痛时，优先降量 20%~30% 或改轻量恢复；持续疼痛、胸闷头晕请就医。"),
                    SduiComponent(type = "chips", id = "sleep", label = "昨晚睡眠", options = listOf("≥7小时", "5~7小时", "<5小时")),
                    SduiComponent(type = "chips", id = "sore", label = "肌肉酸痛", options = listOf("无", "轻微", "明显")),
                    SduiComponent(type = "chips", id = "energy", label = "今天精力", options = listOf("充足", "一般", "很差")),
                    SduiComponent(type = "text", id = "tip", text = "状态一般：按课表练但每组留 2~3 次余力；状态很差：改为 20 分钟快走/拉伸，不硬顶。"),
                    SduiComponent(type = "button", id = "btn_preview", actionType = "preview_add_plans", actionLabel = "预览加入：新手全身基础两练", actionTarget = precheckPlanJson),
                    SduiComponent(type = "button", id = "btn_tips", actionType = "toast", actionLabel = "查看恢复提醒", actionTarget = "睡眠<5小时或明显酸痛：今天减量 20%~30% 或只做轻量活动；症状持续或加重请就医。")
                )
            ),
            notes = listOf(
                "宿主渲染并校验自检数据，不运行外部代码、不联网。",
                "每日自检结果只保存在本机（最多 30 条），不会自动修改课表；建议仅作一般训练参考，不替代医疗诊断。"
            )
        ),
        PluginPackage(
            id = "habit_tracker", name = "习惯打卡", version = "1.0.0", author = "FitLog 官方",
            summary = "本地每日小习惯打卡（喝水/咖啡因上限/补剂/拉伸等），支持自定义目标与最近 7 天达标统计，不联网",
            kind = "habit_tracker", tags = listOf("习惯", "打卡", "恢复"),
            notes = listOf(
                "习惯与打卡记录只保存在本机 AppState，不联网、不进入 AI 上下文、不随分享/海报导出。",
                "最多 20 个习惯，每日目标 1~50；可在「已安装」中打开习惯打卡页。"
            )
        ),
        PluginPackage(
            id = "interval_timer", name = "间歇计时器", version = "1.0.0", author = "FitLog 官方",
            summary = "HIIT / 循环训练工作-休息轮次计时（准备/训练/休息/轮数可调），纯本机运行",
            kind = "interval_timer", tags = listOf("HIIT", "计时", "有氧"),
            notes = listOf(
                "纯本地计时器，不读取或修改训练/饮食数据；离开页面即停止。",
                "新手每周 1~2 次高强度间歇即可；心血管病、高血压、关节伤病者先咨询医生并从低冲击开始。"
            )
        ),
        PluginPackage(
            id = "cycle_tracker", name = "经期与周期记录", version = "1.0.0", author = "FitLog 官方",
            summary = "本地经期与周期跟踪：动态周期环、阶段时间轴、下次经期预测、历史记录与可选 AI 阶段共享；数据仅存本机，默认不共享 AI",
            kind = "cycle_tracker", tags = listOf("经期", "周期", "恢复"),
            notes = listOf(
                "数据只保存在本机，由 FitLog 宿主统一管控；第三方插件无法读取。",
                "提供周期环动画、四阶段时间轴、下次经期预测、历史开始日与阶段小建议。",
                "AI 共享默认关闭；开启后最多只发送周期第几天与阶段（不含原始日期、备注或历史记录）。",
                "仅作训练强度与恢复参考，不用于诊断、避孕或医疗决策；异常出血、停经或持续疼痛请就医。"
            )
        ),
        PluginPackage(
            id = "recipe_pack", name = "食谱与便当包", version = "1.0.0", author = "FitLog 官方",
            summary = "7 道高蛋白/低卡/素食/快手食谱：含食材用量、步骤、估算热量与过敏原提示；可调整份量后记入今日饮食",
            kind = "recipe_pack", tags = listOf("食谱", "饮食", "便当"),
            recipes = listOf(
                RecipeSpec(
                    id = "chicken_bento", name = "高蛋白鸡胸便当", slotId = "lunch", servings = 1,
                    kcal = 550.0, proteinG = 45.0, carbG = 55.0, fatG = 15.0, minutes = 25,
                    tags = listOf("高蛋白", "便当", "减脂"), allergens = listOf("大豆"),
                    ingredients = listOf(
                        RecipeIngredient("鸡胸肉", "150g"), RecipeIngredient("熟糙米饭", "150g"),
                        RecipeIngredient("西兰花", "150g"), RecipeIngredient("胡萝卜", "50g"), RecipeIngredient("生抽", "10ml")
                    ),
                    steps = listOf(
                        "鸡胸肉切块，用少量生抽和黑胡椒腌 10 分钟",
                        "平底锅少油中火煎熟鸡胸肉，西兰花与胡萝卜焯水",
                        "糙米饭装盒，码入鸡胸肉和蔬菜即可"
                    ),
                    tips = "外带建议米饭与菜分开装、酱汁另放；训练日可加半份米饭补碳水。"
                ),
                RecipeSpec(
                    id = "tomato_tofu_egg", name = "番茄豆腐鸡蛋煲", slotId = "dinner", servings = 1,
                    kcal = 380.0, proteinG = 28.0, carbG = 22.0, fatG = 18.0, minutes = 20,
                    tags = listOf("素食", "低卡", "高蛋白"), allergens = listOf("鸡蛋", "大豆"),
                    ingredients = listOf(
                        RecipeIngredient("北豆腐", "200g"), RecipeIngredient("番茄", "2个"),
                        RecipeIngredient("鸡蛋", "1个"), RecipeIngredient("葱花", "少许"), RecipeIngredient("食用油", "5g")
                    ),
                    steps = listOf(
                        "番茄切块炒出汁，加适量清水煮开",
                        "放入切块豆腐小火煮 5 分钟",
                        "淋入打散的鸡蛋液，凝固后撒葱花调味即可"
                    ),
                    tips = "素食蛋白来源；可搭配半碗米饭补碳水。"
                ),
                RecipeSpec(
                    id = "oats_yogurt_cup", name = "燕麦酸奶蛋白杯", slotId = "breakfast", servings = 1,
                    kcal = 420.0, proteinG = 30.0, carbG = 50.0, fatG = 10.0, minutes = 5,
                    tags = listOf("高蛋白", "快手", "素食"), allergens = listOf("乳制品", "麸质"),
                    ingredients = listOf(
                        RecipeIngredient("无糖希腊酸奶", "200g"), RecipeIngredient("即食燕麦", "50g"),
                        RecipeIngredient("乳清蛋白粉", "15g"), RecipeIngredient("蓝莓", "50g"), RecipeIngredient("奇亚籽", "5g")
                    ),
                    steps = listOf(
                        "燕麦用少量热水或牛奶泡软",
                        "拌入酸奶与蛋白粉至顺滑",
                        "铺上蓝莓与奇亚籽即可"
                    ),
                    tips = "乳糖不耐受可换无乳糖酸奶或植物蛋白粉。"
                ),
                RecipeSpec(
                    id = "salmon_quinoa_salad", name = "三文鱼藜麦沙拉", slotId = "dinner", servings = 1,
                    kcal = 520.0, proteinG = 35.0, carbG = 40.0, fatG = 22.0, minutes = 20,
                    tags = listOf("高蛋白", "低卡", "便当"), allergens = listOf("鱼类"),
                    ingredients = listOf(
                        RecipeIngredient("三文鱼", "120g"), RecipeIngredient("熟藜麦", "120g"),
                        RecipeIngredient("生菜", "100g"), RecipeIngredient("小番茄", "80g"),
                        RecipeIngredient("橄榄油", "5g"), RecipeIngredient("柠檬汁", "少许")
                    ),
                    steps = listOf(
                        "三文鱼用少许盐和黑胡椒调味，煎熟或烤熟",
                        "藜麦、生菜、小番茄装碗，放上三文鱼",
                        "淋橄榄油与柠檬汁拌匀即可"
                    ),
                    tips = "三文鱼务必完全熟透；便当携带时沙拉汁另放。"
                ),
                RecipeSpec(
                    id = "chickpea_veg_bowl", name = "鹰嘴豆蔬菜碗", slotId = "lunch", servings = 1,
                    kcal = 480.0, proteinG = 20.0, carbG = 65.0, fatG = 15.0, minutes = 15,
                    tags = listOf("素食", "高纤维", "便当"), allergens = listOf("豆类"),
                    ingredients = listOf(
                        RecipeIngredient("熟鹰嘴豆", "150g"), RecipeIngredient("熟糙米饭", "100g"),
                        RecipeIngredient("彩椒", "80g"), RecipeIngredient("黄瓜", "80g"),
                        RecipeIngredient("紫甘蓝", "60g"), RecipeIngredient("橄榄油", "5g")
                    ),
                    steps = listOf(
                        "鹰嘴豆沥干，彩椒切条",
                        "少油快炒鹰嘴豆与彩椒，撒孜然或黑胡椒调味",
                        "与糙米饭、黄瓜、紫甘蓝装碗"
                    ),
                    tips = "可一次煮 3 天份鹰嘴豆冷藏分装。"
                ),
                RecipeSpec(
                    id = "beef_pepper_rice", name = "牛肉彩椒快手炒饭", slotId = "lunch", servings = 1,
                    kcal = 620.0, proteinG = 38.0, carbG = 70.0, fatG = 18.0, minutes = 15,
                    tags = listOf("高蛋白", "快手"), allergens = listOf("大豆", "鸡蛋"),
                    ingredients = listOf(
                        RecipeIngredient("瘦牛肉", "120g"), RecipeIngredient("隔夜米饭", "180g"),
                        RecipeIngredient("彩椒", "100g"), RecipeIngredient("鸡蛋", "1个"), RecipeIngredient("生抽", "10ml")
                    ),
                    steps = listOf(
                        "牛肉切薄片用少量生抽抓匀，彩椒切丁",
                        "少油炒散鸡蛋盛出，再快炒牛肉至变色",
                        "加入米饭与彩椒翻炒，最后拌入鸡蛋即可"
                    ),
                    tips = "少油快炒，牛肉变色即熟；控盐可少放生抽。"
                ),
                RecipeSpec(
                    id = "pre_banana_toast", name = "练前香蕉花生吐司", slotId = "pre_workout", servings = 1,
                    kcal = 250.0, proteinG = 18.0, carbG = 35.0, fatG = 5.0, minutes = 5,
                    tags = listOf("快手", "练前"), allergens = listOf("花生", "麸质", "乳制品"),
                    ingredients = listOf(
                        RecipeIngredient("全麦吐司", "1片"), RecipeIngredient("香蕉", "1根"),
                        RecipeIngredient("花生酱", "8g"), RecipeIngredient("无糖酸奶", "100g")
                    ),
                    steps = listOf("吐司烤热后抹花生酱", "铺上香蕉片，配无糖酸奶一起吃"),
                    tips = "训练前 60~90 分钟吃；胃肠敏感可减半。"
                )
            ),
            notes = listOf(
                "食谱热量与营养为估算值，实际以食材份量与包装标签为准；如有食物过敏请先核对配料。",
                "食谱只随插件保存在本机；记入饮食需你在食谱详情中确认，不会自动修改饮食记录或保存为搭配。"
            )
        ),
        PluginPackage(
            id = "recovery_pack", name = "拉伸与放松流程", version = "1.0.0", author = "FitLog 官方",
            summary = "5 套引导式拉伸/放松流程：训练后全身、久坐肩颈、下背舒缓、睡前放松、跑后小腿；逐步计时并附红旗就医提示",
            kind = "recovery_pack", tags = listOf("恢复", "拉伸", "放松"),
            recoveryFlows = listOf(
                RecoveryFlow(
                    id = "post_workout_full", title = "训练后全身拉伸", target = "训练后", minutes = 6,
                    steps = listOf(
                        RecoveryStep("门框胸大肌拉伸", 60, "前臂贴门框，身体缓慢前移，感受胸部轻拉感，不塌腰", "左右"),
                        RecoveryStep("站姿股四头肌拉伸", 60, "扶墙站稳，脚跟贴臀，膝盖朝向地面，不弓腰", "左右"),
                        RecoveryStep("坐姿腘绳肌拉伸", 60, "一腿伸直，背部挺直向前折叠，膝盖不要锁死", "左右"),
                        RecoveryStep("猫牛式", 60, "四点支撑，吸气塌腰抬头，呼气含胸拱背，缓慢流动", ""),
                        RecoveryStep("婴儿式放松呼吸", 90, "臀部坐向脚跟，额头贴地，缓慢深呼吸让背部放松", "")
                    ),
                    redFlags = listOf(
                        "出现胸痛、胸闷、头晕、晕厥或明显心悸请立即停止并就医",
                        "关节锐痛、麻木或症状加重时不要继续拉伸，必要时就医",
                        "骨折未愈、术后恢复期、急性扭伤肿胀期先咨询医生或康复师"
                    ),
                    note = "训练后做低强度静态拉伸即可，每个动作以轻微牵拉感为度，不要弹震。"
                ),
                RecoveryFlow(
                    id = "desk_neck_shoulder", title = "久坐肩颈放松", target = "肩颈", minutes = 5,
                    steps = listOf(
                        RecoveryStep("颈部侧屈拉伸", 60, "肩膀下沉，头缓慢向一侧倾斜，感受颈侧拉伸，不耸肩", "左右"),
                        RecoveryStep("斜方肌上束拉伸", 60, "一手扶椅面固定肩膀，另一手轻扶头侧倾，幅度小而温和", "左右"),
                        RecoveryStep("胸小肌门框拉伸", 60, "前臂贴门框、肘略低于肩，身体前移，不耸肩", "左右"),
                        RecoveryStep("肩胛后缩", 45, "沉肩，两侧肩胛骨向后下方轻夹，停 2 秒再放松", ""),
                        RecoveryStep("猫牛式", 60, "四点支撑，缓慢活动胸椎，避免脖子过度后仰", "")
                    ),
                    redFlags = listOf(
                        "颈部或手臂出现放射性麻木、无力或持续头痛请停止并就医",
                        "头晕、胸闷、恶心或明显心悸请立即停止并就医",
                        "颈椎伤病急性期、术后或骨质疏松者先咨询医生或康复师"
                    ),
                    note = "久坐每小时起来活动 2~3 分钟；拉伸动作缓慢温和，不追求大幅度。"
                ),
                RecoveryFlow(
                    id = "low_back_soothe", title = "下背舒缓流程", target = "下背", minutes = 6,
                    steps = listOf(
                        RecoveryStep("猫牛式", 60, "四点支撑，缓慢拱背与塌腰交替，配合呼吸", ""),
                        RecoveryStep("仰卧抱膝", 60, "仰卧双手抱膝贴向胸口，下背放松，肩颈不紧张", ""),
                        RecoveryStep("仰卧4字梨状肌拉伸", 90, "一腿搭成 4 字，双手抱支撑腿后侧轻拉，臀部贴地", "左右"),
                        RecoveryStep("婴儿式放松呼吸", 90, "臀部坐向脚跟，手臂前伸，额头贴地深呼吸", ""),
                        RecoveryStep("鸟狗式", 60, "四点支撑，对侧手脚缓慢伸展，收紧核心不塌腰", "左右")
                    ),
                    redFlags = listOf(
                        "下肢麻木、放射痛、大小便异常或外伤后腰背剧痛请立即就医",
                        "动作中出现锐痛或疼痛向腿部扩散请停止，不要勉强",
                        "腰椎间盘突出急性期、骨折或术后先咨询医生或康复师"
                    ),
                    note = "动作缓慢、不憋气；以舒适牵拉感为度，不追求幅度。"
                ),
                RecoveryFlow(
                    id = "sleep_wind_down", title = "睡前放松流程", target = "睡前", minutes = 8,
                    steps = listOf(
                        RecoveryStep("腹式呼吸", 180, "仰卧，一手放腹部，吸气 4 秒腹部隆起，呼气 6 秒缓慢吐尽", ""),
                        RecoveryStep("婴儿式放松呼吸", 90, "臀部坐向脚跟，额头贴地，缓慢深呼吸", ""),
                        RecoveryStep("仰卧4字梨状肌拉伸", 90, "一腿搭 4 字，双手抱支撑腿轻拉，保持自然呼吸", "左右"),
                        RecoveryStep("靠墙抬腿", 120, "臀部靠近墙根，双腿轻搭墙面，膝盖微屈，自然呼吸", "")
                    ),
                    redFlags = listOf(
                        "腿部出现麻木、刺痛或发冷请及时放下并活动，不要长时间保持",
                        "头晕、胸闷或明显不适请停止并就医",
                        "孕期、严重静脉曲张或心血管疾病者先咨询医生"
                    ),
                    note = "睡前 30~60 分钟进行，灯光调暗，以放松为主，不做疼痛拉伸。"
                ),
                RecoveryFlow(
                    id = "runner_calf", title = "跑后小腿放松", target = "训练后", minutes = 5,
                    steps = listOf(
                        RecoveryStep("靠墙小腿拉伸", 60, "后脚脚跟踩实地面、脚尖朝前，后腿伸直，慢慢把重心前移", "左右"),
                        RecoveryStep("泡沫轴小腿放松", 90, "坐姿把小腿搭在泡沫轴上缓慢前后滚动，酸痛点停留 15~20 秒，不滚关节", ""),
                        RecoveryStep("站姿股四头肌拉伸", 60, "扶墙站稳，脚跟贴臀，膝盖朝向地面，不弓腰", "左右"),
                        RecoveryStep("弓步髂腰肌拉伸", 60, "弓步下压，后腿膝盖轻触地，收紧腹部、骨盆略后倾，不要塌腰", "左右")
                    ),
                    redFlags = listOf(
                        "小腿单侧突然肿胀、发热、发红或剧痛请勿按摩拉伸，尽快就医",
                        "跟腱或足底出现晨起第一步剧痛、持续不缓解时停止并就医",
                        "关节锐痛、麻木或头晕胸闷请立即停止"
                    ),
                    note = "跑后先补水，再做低强度放松；泡沫轴疼痛明显时减轻压力。"
                )
            ),
            notes = listOf(
                "流程仅作健身放松引导，不替代医疗诊断或康复治疗；如有伤病、术后或持续疼痛请先咨询医生或康复师。",
                "每个流程都显示红旗症状停止提示；出现胸痛、胸闷、头晕、晕厥、麻木或锐痛请立即停止并就医。",
                "纯本机引导计时，不自动写入训练/健康数据，不联网。"
            )
        ),
        PluginPackage(
            id = "home_card", name = "首页今日速览卡", version = "1.0.0", author = "FitLog 官方",
            summary = "在首页显示今日步数、饮水、训练、习惯与周期速览卡（最多 4 张，只读本地聚合；可随时停用）",
            kind = "home_card", tags = listOf("首页", "速览", "习惯"),
            homeCards = listOf(
                PluginCardSpec(id = "home_steps", title = "今日步数", metric = "steps", target = 8000.0, style = "progress", note = "读取本机健康缓存或手动步数"),
                PluginCardSpec(id = "home_water", title = "今日饮水", metric = "water", style = "progress"),
                PluginCardSpec(id = "home_workout", title = "今日训练", metric = "workout_today"),
                PluginCardSpec(id = "home_habit", title = "习惯打卡", metric = "habit_today", style = "progress"),
                PluginCardSpec(id = "home_cycle", title = "周期阶段", metric = "cycle_phase", subtitle = "仅经期插件启用且已记录时显示", style = "compact")
            ),
            notes = listOf(
                "仅读取本机 AppState 做只读聚合，不联网、不写入数据、不进入 AI 上下文。",
                "首页最多展示 4 张卡（按顺序且无数据自动隐藏）；周期卡仅在经期与周期记录插件启用且已记录时显示，且不展示原始日期。",
                "安装后自动在首页显示；在插件市场停用/卸载即从首页移除，原有数据不受影响。"
            )
        ),
        PluginPackage(
            id = "report_block", name = "周报聚合复盘块", version = "1.0.0", author = "FitLog 官方",
            summary = "在汇报页显示近 7 天训练组数/次数、蛋白达标天数、体重趋势与习惯达标率聚合卡片，只读本机数据",
            kind = "report_block", tags = listOf("汇报", "周报", "复盘"),
            reportBlocks = listOf(
                PluginCardSpec(id = "report_sets", title = "近 7 天训练组数", metric = "weekly_sets"),
                PluginCardSpec(id = "report_workouts", title = "近 7 天训练次数", metric = "weekly_workouts"),
                PluginCardSpec(id = "report_protein_days", title = "蛋白达标天数", metric = "protein_days_7d", style = "progress"),
                PluginCardSpec(id = "report_weight_trend", title = "体重趋势", metric = "weight_trend"),
                PluginCardSpec(id = "report_habit_week", title = "习惯达标率", metric = "habit_week", style = "progress")
            ),
            notes = listOf(
                "只读聚合本机近 7 天训练/饮食/体测/习惯数据，不联网、不上传、不进入 AI 上下文。",
                "无数据的块会自动隐藏（例如没有记录习惯时隐藏习惯达标率，没有体重记录时隐藏体重趋势）。",
                "安装后自动在汇报页显示；在插件市场停用/卸载即移除。"
            )
        ),
        // ================= 1. 工具箱计算插件 (7) =================
        PluginPackage(
            id = "calc_tdee", name = "TDEE 热量与减脂建议", version = "1.0.0", author = "FitLog 官方",
            summary = "算基础代谢、全天维持热量与温和减脂摄入（自动保底不低于 BMR）",
            kind = "calculator", tags = listOf("减脂", "饮食", "热量"),
            inputs = listOf(
                ToolFieldSpec("w", "体重 (kg)", "65", 25.0, 200.0),
                ToolFieldSpec("h", "身高 (cm)", "170", 120.0, 230.0),
                ToolFieldSpec("age", "年龄", "26", 12.0, 90.0),
                ToolFieldSpec("male", "性别 (男填1 / 女填0)", "1", 0.0, 1.0),
                ToolFieldSpec("act", "活动系数", "1.4", 1.0, 2.2)
            ),
            results = listOf(
                ToolResultSpec("基础代谢 BMR", "10*w + 6.25*h - 5*age - 161 + male*166", "kcal", 0, "身体维持基本生命活动的消耗"),
                ToolResultSpec("全天维持热量 TDEE", "(10*w + 6.25*h - 5*age - 161 + male*166)*act", "kcal", 0, "吃喝和运动消耗相抵的参考值"),
                ToolResultSpec("温和减脂摄入", "max(1200,max(10*w+6.25*h-5*age-161+male*166,(10*w+6.25*h-5*age-161+male*166)*act-300))", "kcal", 0, "约 300kcal 温和缺口，不低于 BMR 且保底 1200kcal"),
                ToolResultSpec("每日蛋白质参考", "w * 1.6", "g", 0, "按 1.6g/kg 体重估算")
            ),
            notes = listOf("活动系数参考：久坐少动 1.2 / 每周轻运动 1.4 / 中度规律运动 1.6 / 高活动量 1.8。", "采用 Mifflin-St Jeor 公式估算，减脂摄入保底不低于 BMR 与 1200kcal 健康下限；极小体型若仍觉偏低请咨询专业人士。")
        ),
        PluginPackage(
            id = "calc_navy_bf", name = "Navy 围度体脂估算", version = "1.0.0", author = "FitLog 官方",
            summary = "不用体测仪，用腰围颈围和身高估算体脂率与去脂体重",
            kind = "calculator", tags = listOf("体脂", "工具"),
            inputs = listOf(
                ToolFieldSpec("w", "体重 (kg)", "65", 25.0, 200.0),
                ToolFieldSpec("waist", "肚脐腰围 (cm)", "82", 45.0, 200.0),
                ToolFieldSpec("neck", "颈围 (cm)", "37", 25.0, 70.0),
                ToolFieldSpec("hip", "臀围 (cm，女生用)", "95", 60.0, 200.0),
                ToolFieldSpec("h", "身高 (cm)", "170", 120.0, 230.0),
                ToolFieldSpec("male", "性别 (男1 女0)", "1", 0.0, 1.0)
            ),
            results = listOf(
                ToolResultSpec("估算体脂率", "select(male,clamp(495/(1.0324-0.19077*log10(max(waist-neck,10))+0.15456*log10(h))-450,3,55),clamp(495/(1.29579-0.35004*log10(max(waist+hip-neck,10))+0.221*log10(h))-450,10,60))", "%", 1, "美国海军围度公式估算（已按生理区间钳制）"),
                ToolResultSpec("去脂体重 (瘦体重)", "w*(1-(select(male,clamp(495/(1.0324-0.19077*log10(max(waist-neck,10))+0.15456*log10(h))-450,3,55),clamp(495/(1.29579-0.35004*log10(max(waist+hip-neck,10))+0.221*log10(h))-450,10,60)))/100)", "kg", 1, "由钳制后体脂率计算，保证不超过体重")
            ),
            notes = listOf("量腰围保持自然呼气末，别刻意吸肚子；早晨空腹测量更准。", "当腰围与颈围差过小时原始公式会外推失真，结果已自动按男 3~55%、女 10~60% 生理区间钳制，仅供参考。")
        ),
        PluginPackage(
            id = "calc_macro", name = "三大营养素分配器", version = "1.0.0", author = "FitLog 官方",
            summary = "给定目标热量和蛋白，自动分配脂肪与碳水的克数",
            kind = "calculator", tags = listOf("饮食", "增肌减脂"),
            inputs = listOf(
                ToolFieldSpec("kcal", "每日目标热量 (kcal)", "2100", 1000.0, 4000.0),
                ToolFieldSpec("pro", "每日目标蛋白 (g)", "120", 30.0, 350.0)
            ),
            results = listOf(
                ToolResultSpec("蛋白质", "pro", "g", 0, "约占 4 kcal/g"),
                ToolResultSpec("脂肪（优先25%预算）", "max(0,min(round(kcal*0.25/9),(kcal-pro*4)/9))", "g", 0, "按 9 kcal/g 计，不超剩余热量预算"),
                ToolResultSpec("碳水（剩余热量）", "max(0,(kcal-pro*4-(max(0,min(round(kcal*0.25/9),(kcal-pro*4)/9)))*9)/4)", "g", 0, "训练燃料，按 4 kcal/g 计"),
                ToolResultSpec("配平后实际总热量", "pro*4+(max(0,min(round(kcal*0.25/9),(kcal-pro*4)/9)))*9+(max(0,(kcal-pro*4-(max(0,min(round(kcal*0.25/9),(kcal-pro*4)/9)))*9)/4))*4", "kcal", 0, "若高于目标热量说明蛋白目标超过预算")
            ),
            notes = listOf("脂肪优先按 25% 预算但不超过扣除蛋白后的余额；若「配平后实际总热量」高于目标热量，说明蛋白目标本身已超过热量预算，请调低蛋白或提高热量。")
        ),
        PluginPackage(
            id = "calc_hr", name = "运动心率区间参考", version = "1.0.0", author = "FitLog 官方",
            summary = "按年龄算最大心率与燃脂、有氧心率参考范围",
            kind = "calculator", tags = listOf("有氧", "手表"),
            inputs = listOf(ToolFieldSpec("age", "年龄", "26", 12.0, 85.0)),
            results = listOf(
                ToolResultSpec("最大心率参考", "220 - age", "bpm", 0),
                ToolResultSpec("热身恢复心率 (50%)", "round((220 - age)*0.5)", "bpm", 0),
                ToolResultSpec("温和燃脂心率 (60%)", "round((220 - age)*0.6)", "bpm", 0),
                ToolResultSpec("中强度有氧心率 (75%)", "round((220 - age)*0.75)", "bpm", 0)
            ),
            notes = listOf("公式只是粗略参考，体感「能完整说话不能唱歌」往往比盯心率数字更准；高血压患者遵医嘱。")
        ),
        PluginPackage(
            id = "calc_pct_1rm", name = "1RM 百分比配重表", version = "1.0.0", author = "FitLog 官方",
            summary = "按你的极限重量算出 5 档训练强度重量（已圆整到 2.5kg）",
            kind = "calculator", tags = listOf("力量", "配重"),
            inputs = listOf(ToolFieldSpec("rm", "估算或实测 1RM (kg)", "60", 10.0, 500.0)),
            results = listOf(
                ToolResultSpec("60% 热身激活", "round(rm*0.6/2.5)*2.5", "kg", 1),
                ToolResultSpec("70% 肌耐力组", "round(rm*0.7/2.5)*2.5", "kg", 1),
                ToolResultSpec("80% 增肌主项", "round(rm*0.8/2.5)*2.5", "kg", 1),
                ToolResultSpec("85% 力量强化", "round(rm*0.85/2.5)*2.5", "kg", 1),
                ToolResultSpec("90% 高强度冲击", "round(rm*0.9/2.5)*2.5", "kg", 1)
            ),
            notes = listOf("结果已圆整到 2.5kg 方便直接挂片；大重量试举务必有人保护。")
        ),
        PluginPackage(
            id = "calc_whtr", name = "BMI 与腰高比自测", version = "1.0.0", author = "FitLog 官方",
            summary = "BMI、腰高比与 BMI=22 参考体重一算便知",
            kind = "calculator", tags = listOf("健康", "体测"),
            inputs = listOf(
                ToolFieldSpec("w", "体重 (kg)", "65", 25.0, 200.0),
                ToolFieldSpec("h", "身高 (cm)", "170", 120.0, 230.0),
                ToolFieldSpec("waist", "腰围 (cm)", "80", 40.0, 200.0)
            ),
            results = listOf(
                ToolResultSpec("BMI", "w / ((h/100)*(h/100))", "", 1, "通用参考 18.5~23.9"),
                ToolResultSpec("腰高比 (腰围/身高)", "waist / h", "", 2, "通用健康参考：< 0.5 更理想"),
                ToolResultSpec("BMI 22 对应体重", "22 * (h/100) * (h/100)", "kg", 1, "仅作参考锚点，不看肌肉量差异")
            )
        ),
        PluginPackage(
            id = "calc_goal_bf", name = "目标体脂体重推演", version = "1.0.0", author = "FitLog 官方",
            summary = "假设肌肉量不变，推演降到目标体脂率时体重大约是多少",
            kind = "calculator", tags = listOf("减脂", "目标"),
            inputs = listOf(
                ToolFieldSpec("w", "当前体重 (kg)", "65", 30.0, 200.0),
                ToolFieldSpec("bf", "当前体脂率 (%)", "20", 4.0, 60.0),
                ToolFieldSpec("tbf", "目标体脂率 (%)", "15", 4.0, 50.0)
            ),
            results = listOf(
                ToolResultSpec("目标体重（保肌肉）", "(w*(1 - bf/100)) / (1 - tbf/100)", "kg", 1),
                ToolResultSpec("需减脂肪（最低为0）", "max(0, w - (w*(1 - bf/100)) / (1 - tbf/100))", "kg", 1),
                ToolResultSpec("按每周减 0.25kg 脂肪估算周数", "max(0, (w - (w*(1 - bf/100)) / (1 - tbf/100)) / 0.25)", "周", 0)
            ),
            notes = listOf("假设减掉的主要是脂肪、肌肉量基本保住（需配合力量训练与充足蛋白）；若目标体脂不低于当前体脂，需减脂肪与周数均显示 0（目标体重更高属增重推演）。")
        ),

        // ================= 2. 训练课表包插件 (4) =================
        PluginPackage(
            id = "pack_ppl6w", name = "新手三分化 推拉腿 6 周", version = "1.0.0", author = "FitLog 官方",
            summary = "推 / 拉 / 腿 3 套课表循环，适合每周练 3~6 次的系统新手",
            kind = "plan_pack", tags = listOf("新手", "推拉腿", "器械"),
            plans = listOf(
                WorkoutPlan(id = "tmp1", name = "推日 Push（胸+肩+三头）", code = "推", note = "热身 5~8 分钟，组间休 60~90 秒；首次重量以能标准做 12 次且留 3 次余力为准", exercises = listOf(
                    pe("pp1", "0577", "坐姿器械推胸", 4, 10, 15, 10.0, 90, pattern = "push"),
                    pe("pp2", "0603", "器械推肩", 3, 10, 15, 7.5, 90, pattern = "push"),
                    pe("pp3", "1030", "蝴蝶机夹胸", 3, 12, 15, 10.0, 60, pattern = "push"),
                    pe("pp4", "0334", "哑铃侧平举", 3, 12, 15, 2.5, 60, pattern = "push"),
                    pe("pp5", "0201", "绳索三头下压", 3, 12, 15, 7.5, 60, pattern = "push")
                )),
                WorkoutPlan(id = "tmp2", name = "拉日 Pull（背+后束+二头）", code = "拉", note = "先沉肩再发力，拉向肚脐；组间休 60~90 秒", exercises = listOf(
                    pe("pl1", "2291", "高位下拉（宽握）", 4, 10, 15, 15.0, 90, pattern = "pull"),
                    pe("pl2", "0861", "坐姿绳索划船", 4, 10, 15, 12.5, 90, pattern = "pull"),
                    pe("pl3", "5609", "绳索面拉", 3, 12, 15, 7.5, 60, pattern = "pull"),
                    pe("pl4", "0294", "哑铃弯举", 3, 10, 15, 5.0, 60, pattern = "pull")
                )),
                WorkoutPlan(id = "tmp3", name = "腿日 Legs（腿臀+核心）", code = "腿", note = "膝盖与脚尖同向，练后静态拉伸大腿前后侧各 30 秒", exercises = listOf(
                    pe("lg1", "2267", "坐姿腿举", 4, 10, 15, 20.0, 120, pattern = "legs"),
                    pe("lg2", "1760", "哑铃高脚杯深蹲", 3, 10, 15, 5.0, 90, pattern = "legs"),
                    pe("lg3", "0599", "坐姿腿弯举", 4, 10, 15, 12.5, 90, pattern = "legs"),
                    pe("lg4", "0597", "器械髋外展", 3, 12, 20, 15.0, 60, pattern = "legs"),
                    pe("lg5", "0463", "平板支撑", 3, 30, 45, 0.0, 60, dur = true, bw = true, pattern = "core")
                ))
            )
        ),
        PluginPackage(
            id = "pack_glute_core", name = "臀腿塑形与核心强化包", version = "1.0.0", author = "FitLog 官方",
            summary = "强化臀肌、腿后侧与核心的 4 课循环模板",
            kind = "plan_pack", tags = listOf("臀腿", "塑形"),
            plans = listOf(
                WorkoutPlan(id = "gl1", name = "臀腿 A（后链+臀中肌）", code = "臀A", note = "屈髋屁股后推不弓腰，组间休 90 秒", exercises = listOf(
                    pe("ga1", "1760", "哑铃高脚杯深蹲", 4, 10, 15, 5.0, 90, pattern = "legs"),
                    pe("ga2", "0599", "坐姿腿弯举", 4, 12, 15, 12.5, 90, pattern = "legs"),
                    pe("ga3", "0145", "徒手臀桥", 4, 15, 20, 0.0, 60, bw = true, pattern = "legs"),
                    pe("ga4", "0597", "器械髋外展", 4, 15, 20, 15.0, 60, pattern = "legs")
                )),
                WorkoutPlan(id = "gl2", name = "腿与核心 B（前侧+核心）", code = "腿B", note = "稳定膝盖轨迹，核心收紧不憋气", exercises = listOf(
                    pe("gb1", "2267", "坐姿腿举", 4, 10, 15, 20.0, 120, pattern = "legs"),
                    pe("gb2", "2368", "徒手分腿蹲", 3, 10, 12, 0.0, 60, bw = true, pattern = "legs"),
                    pe("gb3", "0599", "坐姿腿弯举", 3, 12, 15, 12.5, 60, pattern = "legs"),
                    pe("gb4", "1452", "卷腹机", 3, 12, 15, 5.0, 60, pattern = "core"),
                    pe("gb5", "0463", "平板支撑", 3, 30, 45, 0.0, 60, dur = true, bw = true, pattern = "core")
                ))
            )
        ),
        PluginPackage(
            id = "pack_home_bw", name = "居家无器械徒手训练包", version = "1.0.0", author = "FitLog 官方",
            summary = "不用任何器械，在家一张瑜伽垫就能练的 3 套课表",
            kind = "plan_pack", tags = listOf("徒手", "居家", "无器械"),
            plans = listOf(
                WorkoutPlan(id = "bw1", name = "徒手全身基础 A", code = "徒A", note = "按动作做组次，动作间休 45~60 秒，做 3 轮", exercises = listOf(
                    pe("bw1a", "1197", "徒手深蹲", 3, 15, 15, 0.0, 60, bw = true, pattern = "legs"),
                    pe("bw1b", "0493", "上斜俯卧撑", 3, 10, 15, 0.0, 60, bw = true, pattern = "push", notes = "手撑稳固桌子或窗台"),
                    pe("bw1c", "0145", "徒手臀桥", 3, 15, 15, 0.0, 60, bw = true, pattern = "legs"),
                    pe("bw1d", "0463", "平板支撑", 3, 30, 40, 0.0, 45, dur = true, bw = true, pattern = "core")
                )),
                WorkoutPlan(id = "bw2", name = "核心与体能徒手 B", code = "徒B", note = "动作节奏可控，下腰发酸就停", exercises = listOf(
                    pe("bw2a", "0276", "仰卧死虫式", 3, 10, 12, 0.0, 45, bw = true, pattern = "core"),
                    pe("bw2b", "3094", "开合跳", 4, 30, 30, 0.0, 40, dur = true, bw = true, pattern = "cardio"),
                    pe("bw2c", "2368", "徒手分腿蹲", 3, 12, 12, 0.0, 60, bw = true, pattern = "legs"),
                    pe("bw2d", "0630", "登山跑", 4, 30, 30, 0.0, 45, dur = true, bw = true, pattern = "cardio")
                ))
            )
        ),
        PluginPackage(
            id = "pack_morning_mob", name = "晨间舒展与肩颈唤醒包", version = "1.0.0", author = "FitLog 官方",
            summary = "15 分钟全身活动度与静态拉伸流程，适合起床后或久坐午休",
            kind = "plan_pack", tags = listOf("拉伸", "放松", "热身"),
            plans = listOf(
                WorkoutPlan(id = "mob1", name = "15 分钟晨间舒展流程", code = "舒展", note = "先动态热身唤醒关节，再做静态拉伸保持；全程自然呼吸不憋气", exercises = listOf(
                    pe("m1", "3905", "手臂绕环", 2, 15, 15, 0.0, 20, bw = true, pattern = "mobility"),
                    pe("m2", "1051", "猫式伸展（动态猫牛）", 2, 10, 10, 0.0, 20, bw = true, pattern = "mobility"),
                    pe("m3", "4633", "伟大的拉伸（World's Greatest Stretch）", 2, 5, 5, 0.0, 20, bw = true, pattern = "mobility"),
                    pe("m4", "7553", "门框胸小肌拉伸", 2, 25, 25, 0.0, 15, dur = true, bw = true, pattern = "mobility"),
                    pe("m5", "4601", "开书式胸椎旋转拉伸", 2, 25, 25, 0.0, 15, dur = true, bw = true, pattern = "mobility"),
                    pe("m6", "0560", "跪姿髂腰肌拉伸", 2, 30, 30, 0.0, 15, dur = true, bw = true, pattern = "mobility"),
                    pe("m7", "1059", "站姿股四头肌拉伸", 2, 25, 25, 0.0, 15, dur = true, bw = true, pattern = "mobility"),
                    pe("m8", "10462", "坐姿体前屈（拉腿后侧）", 2, 30, 30, 0.0, 15, dur = true, bw = true, pattern = "mobility")
                ))
            )
        ),

        // ================= 3. 饮食搭配包插件 (3) =================
        PluginPackage(
            id = "meal_takeout", name = "外卖减脂安心点单包", version = "1.0.0", author = "FitLog 官方",
            summary = "6 款常见外卖的估算热量与蛋白预设，装进「一键记餐」",
            kind = "meal_preset_pack", tags = listOf("外卖", "饮食"),
            presets = listOf(
                MealPreset("tmp", "lunch", "沙县鸡腿饭（去皮+青菜+1拳半饭）", 620.0, 42.0, 78.0, 14.0),
                MealPreset("tmp", "other", "清汤麻辣烫（肉蛋菜豆均衡，不喝汤）", 505.0, 40.0, 50.0, 16.0),
                MealPreset("tmp", "lunch", "黄焖鸡米饭（去皮少汁少拌汤）", 685.0, 45.0, 84.0, 19.0),
                MealPreset("tmp", "lunch", "轻食鸡胸谷物碗（酱汁另放蘸半包）", 535.0, 42.0, 62.0, 13.0),
                MealPreset("tmp", "dinner", "清汤牛肉粉/跷脚牛肉（正常粉量）", 575.0, 38.0, 76.0, 13.0),
                MealPreset("tmp", "other", "便利店关东煮 + 饭团 + 茶叶蛋", 475.0, 26.0, 66.0, 12.0)
            )
        ),
        PluginPackage(
            id = "meal_snacks", name = "练前练后快充加餐包", version = "1.0.0", author = "FitLog 官方",
            summary = "5 个训练前后 10 分钟搞定的加餐搭配",
            kind = "meal_preset_pack", tags = listOf("加餐", "练前练后"),
            presets = listOf(
                MealPreset("tmp", "pre_workout", "香蕉 1 根 + 黑咖啡（易消化碳水）", 110.0, 1.0, 27.0, 0.5),
                MealPreset("tmp", "pre_workout", "全麦吐司 2 片 + 半勺乳清", 215.0, 16.0, 28.0, 2.5),
                MealPreset("tmp", "pre_workout", "无糖酸奶 200g + 半根香蕉", 180.0, 10.0, 22.0, 4.5),
                MealPreset("tmp", "dinner", "即食鸡胸肉 100g + 小红薯 150g", 285.0, 32.0, 30.0, 3.0),
                MealPreset("tmp", "other", "水煮蛋 2 个 + 无糖豆浆 300ml", 225.0, 20.0, 6.0, 13.0)
            )
        ),
        PluginPackage(
            id = "meal_breakfast", name = "快手高蛋白早餐包", version = "1.0.0", author = "FitLog 官方",
            summary = "4 套早起 5 分钟搞定的早餐组合",
            kind = "meal_preset_pack", tags = listOf("早餐", "蛋白"),
            presets = listOf(
                MealPreset("tmp", "other", "水煮蛋 2 个 + 牛奶 250ml + 全麦面包 2 片", 410.0, 26.0, 42.0, 14.0),
                MealPreset("tmp", "other", "无糖希腊酸奶 + 燕麦 50g + 蓝莓一小把", 340.0, 22.0, 44.0, 7.0),
                MealPreset("tmp", "other", "无糖豆浆 300ml + 鸡蛋 2 个 + 杂粮馒头 1 个", 430.0, 25.0, 55.0, 13.0),
                MealPreset("tmp", "other", "香蕉燕麦乳清杯（燕麦40g+乳清1勺+香蕉半根）", 395.0, 32.0, 52.0, 6.0)
            )
        ),

        // ================= 4. 海报皮肤包插件 (4) =================
        PluginPackage(
            id = "poster_sunset", name = "落日珊瑚海报皮肤", version = "1.0.0", author = "FitLog 设计",
            summary = "暖白珊瑚渐变背景 + 活力珊瑚橙强调，适合饮食打卡",
            kind = "poster_theme", tags = listOf("海报", "皮肤"),
            posterColors = mapOf(
                "bgStart" to "#FFF6F0", "bgEnd" to "#FFE3D6", "cardBg" to "#FFFFFF",
                "primaryText" to "#2D1B14", "subText" to "#8C6A5B", "accent" to "#F06543",
                "accentSoft" to "#FFE8E0", "accentSoftText" to "#C2410C", "pillBg" to "#F7F0EB", "pillText" to "#3E2A20"
            )
        ),
        PluginPackage(
            id = "poster_morandi", name = "莫兰迪鼠尾草海报皮肤", version = "1.0.0", author = "FitLog 设计",
            summary = "低饱和灰豆绿奶油底，高级温柔的 ins 风",
            kind = "poster_theme", tags = listOf("海报", "皮肤"),
            posterColors = mapOf(
                "bgStart" to "#F3F1EB", "bgEnd" to "#E4EAE2", "cardBg" to "#FCFBF8",
                "primaryText" to "#2A332D", "subText" to "#76827A", "accent" to "#6E8B74",
                "accentSoft" to "#E1EBE2", "accentSoftText" to "#3F634A", "pillBg" to "#EEECE6", "pillText" to "#4A554E"
            )
        ),
        PluginPackage(
            id = "poster_cyber", name = "赛博霓虹紫海报皮肤", version = "1.0.0", author = "FitLog 设计",
            summary = "深紫黑渐变 + 荧光紫强调，健身房力量打卡超酷",
            kind = "poster_theme", tags = listOf("海报", "力量"),
            posterColors = mapOf(
                "bgStart" to "#161129", "bgEnd" to "#2A1B4B", "cardBg" to "#22193B",
                "primaryText" to "#F6F2FF", "subText" to "#B4A8D6", "accent" to "#A855F7",
                "accentSoft" to "#3A2566", "accentSoftText" to "#D8B4FE", "pillBg" to "#2D214D", "pillText" to "#E9E0FF"
            )
        ),
        PluginPackage(
            id = "poster_sky", name = "晴空海盐蓝海报皮肤", version = "1.0.0", author = "FitLog 设计",
            summary = "清新天蓝浅渐变，干净通透",
            kind = "poster_theme", tags = listOf("海报", "皮肤"),
            posterColors = mapOf(
                "bgStart" to "#F0F8FF", "bgEnd" to "#DCEEFF", "cardBg" to "#FFFFFF",
                "primaryText" to "#102A43", "subText" to "#627D98", "accent" to "#0284C7",
                "accentSoft" to "#E0F2FE", "accentSoftText" to "#0369A1", "pillBg" to "#EDF5FC", "pillText" to "#243B53"
            )
        ),

        // ================= 5. AI 分析风格插件 (3) =================
        PluginPackage(
            id = "ai_style_muscle", name = "增肌保肌营养分析风格", version = "1.0.0", author = "FitLog 官方",
            summary = "AI 更侧重蛋白质分配与训练前后碳水恢复建议",
            kind = "ai_prompt_pack", tags = listOf("AI", "增肌"),
            promptAddition = "本次请特别侧重「增肌保肌」角度：1) 评估这餐蛋白质克数与优质程度（是否达到 30~40g 一餐的增肌蛋白门槛）；2) 若距训练较近，分析碳水是否足够支撑训练或帮助练后恢复；3) 对太素蛋白偏少或主食太少的情况给出具体加蛋白/加主食建议。"
        ),
        PluginPackage(
            id = "ai_style_sodium", name = "低钠清爽饮食参考风格", version = "1.0.0", author = "FitLog 官方",
            summary = "外食酱汁、隐形盐和饮水排钠角度的温和提醒",
            kind = "ai_prompt_pack", tags = listOf("AI", "外食"),
            promptAddition = "本次请特别留意「钠摄入与调味酱料」角度：如果餐食属于外卖、卤味、麻辣烫、酱料重的菜，温和提醒酱汁钠含量偏高（蘸着吃比拌着吃更好、不喝汤底）；并提醒今天正常喝够白水帮助代谢多余钠分。注意：提醒保持温和鼓励，绝不可因此建议不吃正餐或极端节食。"
        ),
        PluginPackage(
            id = "ai_style_fiber", name = "高纤肠胃友好分析风格", version = "1.0.0", author = "FitLog 官方",
            summary = "侧重蔬菜多样性、全谷物和膳食纤维摄入",
            kind = "ai_prompt_pack", tags = listOf("AI", "均衡"),
            promptAddition = "本次请特别侧重「膳食纤维与肠道友好」角度：评估这餐蔬菜份量与种类是否丰富（是否达到约 2 拳头蔬菜），主食是精制米面还是全谷物/杂豆；若蔬菜偏少，具体建议下一餐可以补哪种深绿色蔬菜或菌菇豆制品。"
        )
    ) + extraBuiltins }


    private val extraBuiltins: List<PluginPackage> = listOf(
        PluginPackage(
            id = "theme_midnight_gold", name = "黑金力量主题", version = "1.0.0", author = "FitLog 设计",
            summary = "深曜石黑金，硬核力量训练氛围 · 安装后在「我的 → 皮肤外观」选用",
            kind = "theme_pack", tags = listOf("界面主题", "皮肤"),
            themeColors = mapOf("background" to "#0F1115", "surface" to "#181B22", "surfaceAlt" to "#232732", "onSurface" to "#F3F4F6", "onSurfaceVariant" to "#A3AAB8", "outline" to "#2E3340", "accent" to "#F5C451", "accentText" to "#1A1405", "accentSoft" to "#2B2415", "accentSoftText" to "#FCD34D", "heroBg" to "#1A1710", "heroSoft" to "#2D271A", "buttonBg" to "#EAB308", "buttonText" to "#1A1504")
        ),
        PluginPackage(
            id = "theme_sakura", name = "樱花粉雾主题", version = "1.0.0", author = "FitLog 设计",
            summary = "柔雾粉白底，轻盈训练心情 · 安装后在「我的 → 皮肤外观」选用",
            kind = "theme_pack", tags = listOf("界面主题", "皮肤"),
            themeColors = mapOf("background" to "#FBF3F5", "surface" to "#FFFFFF", "surfaceAlt" to "#F7E8EC", "onSurface" to "#2E1B22", "onSurfaceVariant" to "#6E5560", "outline" to "#F0D6DE", "accent" to "#E11D48", "accentText" to "#FFFFFF", "accentSoft" to "#FCE7EE", "accentSoftText" to "#BE123C", "heroBg" to "#4A1D2E", "heroSoft" to "#6B2942", "buttonBg" to "#E11D48", "buttonText" to "#FFFFFF")
        ),
        PluginPackage(
            id = "theme_mint", name = "薄荷清风主题", version = "1.0.0", author = "FitLog 设计",
            summary = "清凉薄荷白，夏日有氧清爽感 · 安装后在「我的 → 皮肤外观」选用",
            kind = "theme_pack", tags = listOf("界面主题", "皮肤"),
            themeColors = mapOf("background" to "#F2FAF7", "surface" to "#FFFFFF", "surfaceAlt" to "#E4F4EE", "onSurface" to "#122B23", "onSurfaceVariant" to "#4E6F63", "outline" to "#D1EAE0", "accent" to "#0D9488", "accentText" to "#FFFFFF", "accentSoft" to "#CCFBF1", "accentSoftText" to "#0F766E", "heroBg" to "#0F2E27", "heroSoft" to "#18473D", "buttonBg" to "#0F766E", "buttonText" to "#FFFFFF")
        ),
        PluginPackage(
            id = "theme_cyber", name = "赛博霓虹紫主题", version = "1.0.0", author = "FitLog 设计",
            summary = "深紫暗夜，电光青紫高对比 · 安装后在「我的 → 皮肤外观」选用",
            kind = "theme_pack", tags = listOf("界面主题", "皮肤"),
            themeColors = mapOf("background" to "#0E0B1A", "surface" to "#171229", "surfaceAlt" to "#231C3D", "onSurface" to "#F3F0FF", "onSurfaceVariant" to "#B4AAD6", "outline" to "#332956", "accent" to "#22D3EE", "accentText" to "#062A30", "accentSoft" to "#262055", "accentSoftText" to "#A5F3FC", "heroBg" to "#1B1236", "heroSoft" to "#2B1D54", "buttonBg" to "#22D3EE", "buttonText" to "#062A30")
        ),
        PluginPackage(
            id = "theme_latte", name = "奶油拿铁主题", version = "1.0.0", author = "FitLog 设计",
            summary = "暖咖米白，温柔日常不刺眼 · 安装后在「我的 → 皮肤外观」选用",
            kind = "theme_pack", tags = listOf("界面主题", "皮肤"),
            themeColors = mapOf("background" to "#F6F1EA", "surface" to "#FFFDF9", "surfaceAlt" to "#EFE6DA", "onSurface" to "#2D2117", "onSurfaceVariant" to "#6E5D4F", "outline" to "#E5D9CA", "accent" to "#9A5B2C", "accentText" to "#FFFFFF", "accentSoft" to "#F3E4D2", "accentSoftText" to "#7C3F14", "heroBg" to "#352417", "heroSoft" to "#513A29", "buttonBg" to "#7C4A21", "buttonText" to "#FFFFFF")
        ),
        PluginPackage(
            id = "calc_run_pace", name = "跑步配速与完赛预测", version = "1.0.0", author = "FitLog 官方",
            summary = "输入距离与用时，自动算平均配速与半程完赛预测",
            kind = "calculator", tags = listOf("计算工具", "官方上新"),
            inputs = listOf(
                ToolFieldSpec("d", "距离 (km)", "10", 0.1, 100.0),
                ToolFieldSpec("m", "用时 (分钟)", "50", 1.0, 900.0)
            ),
            results = listOf(
                ToolResultSpec("平均配速 (分/km)", "m / d", "min/km", 2),
                ToolResultSpec("每公里秒数参考", "round(m/d*60/5)*5", "秒", 0, "逢5取整便于手表设置"),
                ToolResultSpec("半马等配速预测(分)", "m / d * 21.0975 * 1.06", "分钟", 1, "长距离含 6% 疲劳修正")
            ),
            notes = listOf("估算结果仅供参考；身体不适或有基础疾病请咨询专业人士。")
        ),
        PluginPackage(
            id = "calc_karvonen", name = "储备心率有氧区间", version = "1.0.0", author = "FitLog 官方",
            summary = "按年龄与静息心率计算更准的有氧靶心率区间",
            kind = "calculator", tags = listOf("计算工具", "官方上新"),
            inputs = listOf(
                ToolFieldSpec("age", "年龄", "30", 10.0, 90.0),
                ToolFieldSpec("rhr", "静息心率", "60", 35.0, 110.0)
            ),
            results = listOf(
                ToolResultSpec("最大心率估算", "220 - age", "次/分", 0),
                ToolResultSpec("燃脂有氧下限 60%", "rhr + (220 - age - rhr) * 0.6", "次/分", 0, "轻松说话不喘"),
                ToolResultSpec("有氧耐力上限 75%", "rhr + (220 - age - rhr) * 0.75", "次/分", 0, "微喘但能短句交流"),
                ToolResultSpec("高强度上限 85%", "rhr + (220 - age - rhr) * 0.85", "次/分", 0, "不宜长时间硬顶")
            ),
            notes = listOf("估算结果仅供参考；身体不适或有基础疾病请咨询专业人士。")
        ),
        PluginPackage(
            id = "calc_macro_ring", name = "三大营养素配比环", version = "1.0.0", author = "FitLog 官方",
            summary = "环形可视化展示碳水/蛋白/脂肪热量占比", specialRenderer = "macro_ring",
            kind = "calculator", tags = listOf("计算工具", "官方上新"),
            inputs = listOf(
                ToolFieldSpec("p", "蛋白质 (g)", "140", 10.0, 350.0),
                ToolFieldSpec("c", "碳水 (g)", "220", 20.0, 600.0),
                ToolFieldSpec("f", "脂肪 (g)", "60", 10.0, 200.0)
            ),
            results = listOf(
                ToolResultSpec("蛋白质热量占比", "p*4/(p*4+c*4+f*9)*100", "%", 1),
                ToolResultSpec("碳水热量占比", "c*4/(p*4+c*4+f*9)*100", "%", 1),
                ToolResultSpec("脂肪热量占比", "f*9/(p*4+c*4+f*9)*100", "%", 1),
                ToolResultSpec("三大营养总热量", "p*4+c*4+f*9", "kcal", 0, "4/4/9 kcal 换算")
            ),
            notes = listOf("估算结果仅供参考；身体不适或有基础疾病请咨询专业人士。")
        ),
        PluginPackage(
            id = "calc_carb_cycle", name = "碳循环高低日碳水", version = "1.0.0", author = "FitLog 官方",
            summary = "按体重和每周高碳天数算低碳/高碳分配参考",
            kind = "calculator", tags = listOf("计算工具", "官方上新"),
            inputs = listOf(
                ToolFieldSpec("w", "体重 (kg)", "65", 30.0, 200.0),
                ToolFieldSpec("days", "每周高碳天数", "2", 0.0, 5.0)
            ),
            results = listOf(
                ToolResultSpec("日均碳水目标", "w * (2.2 - 1.2 * days / 7)", "g/天", 0, "周平均分配"),
                ToolResultSpec("高碳训练日碳水", "w * 3.0", "g", 0, "放在大肌群训练日"),
                ToolResultSpec("低碳休息日碳水", "w * 1.4", "g", 0, "多配蔬菜保饱腹")
            ),
            notes = listOf("估算结果仅供参考；身体不适或有基础疾病请咨询专业人士。")
        ),
        PluginPackage(
            id = "calc_protein_split", name = "蛋白质分餐分配器", version = "1.0.0", author = "FitLog 官方",
            summary = "算出每天总蛋白与每餐该吃多少克蛋白",
            kind = "calculator", tags = listOf("计算工具", "官方上新"),
            inputs = listOf(
                ToolFieldSpec("w", "体重 (kg)", "65", 30.0, 180.0),
                ToolFieldSpec("meals", "一天吃几顿", "4", 2.0, 6.0)
            ),
            results = listOf(
                ToolResultSpec("每日总蛋白目标", "w * 1.8", "g", 0, "增肌保肌 1.6~2.0g/kg 中值"),
                ToolResultSpec("平均每餐蛋白", "w * 1.8 / meals", "g", 0),
                ToolResultSpec("练后那一餐建议", "max(30, w * 0.4)", "g", 0, "练后重点保证"),
                ToolResultSpec("其余餐平均补蛋白", "max(15, (w*1.8 - max(30, w*0.4))/(meals-1))", "g", 0, "均摊到其余餐次")
            ),
            notes = listOf("估算结果仅供参考；身体不适或有基础疾病请咨询专业人士。")
        ),
        PluginPackage(
            id = "plan_knee_friendly", name = "大体重护膝低冲击入门", version = "1.0.0", author = "FitLog 官方",
            summary = "低冲击器械与徒手训练，保护膝踝、稳步建立肌力",
            kind = "plan_pack", tags = listOf("主题课表", "新手友好"),
            plans = listOf(
            WorkoutPlan(
                id = "plan_knee_friendly_A", name = "护膝全身 A（推+腿）", phase = "CUSTOM", code = "A", note = "坐姿器械与低冲击动作为主，膝盖不舒服时减少深蹲深度",
                exercises = listOf(
                    PlanExercise(id = "plan_knee_friendly_A_0", libId = "0577", name = "坐姿器械推胸", sets = 3, minReps = 10, maxReps = 12, weightKg = 20.0, stepKg = 2.5, restSec = 90, isDuration = false, isBodyweight = false, pattern = "push", metricType = "weight_reps"),
                    PlanExercise(id = "plan_knee_friendly_A_1", libId = "2267", name = "坐姿腿举", sets = 3, minReps = 12, maxReps = 15, weightKg = 40.0, stepKg = 2.5, restSec = 90, isDuration = false, isBodyweight = false, pattern = "legs", metricType = "weight_reps"),
                    PlanExercise(id = "plan_knee_friendly_A_2", libId = "2291", name = "高位下拉（宽握）", sets = 3, minReps = 10, maxReps = 12, weightKg = 30.0, stepKg = 2.5, restSec = 90, isDuration = false, isBodyweight = false, pattern = "pull", metricType = "weight_reps"),
                    PlanExercise(id = "plan_knee_friendly_A_3", libId = "0599", name = "坐姿腿弯举", sets = 2, minReps = 12, maxReps = 15, weightKg = 20.0, stepKg = 2.5, restSec = 60, isDuration = false, isBodyweight = false, pattern = "legs", metricType = "weight_reps"),
                    PlanExercise(id = "plan_knee_friendly_A_4", libId = "2197", name = "跑步机慢跑", sets = 1, minReps = 20, maxReps = 20, weightKg = 0.0, stepKg = 1.0, restSec = 60, isDuration = false, isBodyweight = true, pattern = "cardio", metricType = "cardio_dist_time", targetMinutes = 20, targetDistanceKm = 2.2)
                ), isCustom = true
            ),
            WorkoutPlan(
                id = "plan_knee_friendly_B", name = "护膝全身 B（拉+核心）", phase = "CUSTOM", code = "B", note = "上肢拉力与核心抗伸展，不冲击关节",
                exercises = listOf(
                    PlanExercise(id = "plan_knee_friendly_B_0", libId = "1350", name = "坐姿器械划船", sets = 3, minReps = 10, maxReps = 12, weightKg = 25.0, stepKg = 2.5, restSec = 90, isDuration = false, isBodyweight = false, pattern = "pull", metricType = "weight_reps"),
                    PlanExercise(id = "plan_knee_friendly_B_1", libId = "0405", name = "坐姿哑铃推举", sets = 3, minReps = 10, maxReps = 12, weightKg = 6.0, stepKg = 2.5, restSec = 75, isDuration = false, isBodyweight = false, pattern = "push", metricType = "weight_reps"),
                    PlanExercise(id = "plan_knee_friendly_B_2", libId = "0145", name = "徒手臀桥", sets = 3, minReps = 12, maxReps = 15, weightKg = 0.0, stepKg = 1.0, restSec = 60, isDuration = false, isBodyweight = true, pattern = "legs", metricType = "bodyweight_reps"),
                    PlanExercise(id = "plan_knee_friendly_B_3", libId = "0463", name = "平板支撑", sets = 3, minReps = 30, maxReps = 30, weightKg = 0.0, stepKg = 1.0, restSec = 60, isDuration = true, isBodyweight = true, pattern = "core", metricType = "duration_sec"),
                    PlanExercise(id = "plan_knee_friendly_B_4", libId = "2141", name = "椭圆机", sets = 1, minReps = 20, maxReps = 20, weightKg = 0.0, stepKg = 1.0, restSec = 60, isDuration = false, isBodyweight = true, pattern = "cardio", metricType = "cardio_dist_time", targetMinutes = 20, targetDistanceKm = 2.5)
                ), isCustom = true
            )
            )
        ),
        PluginPackage(
            id = "plan_office_posture", name = "久坐圆肩体态改善包", version = "1.0.0", author = "FitLog 官方",
            summary = "多拉少推、胸椎灵活与肩袖稳定，针对久坐含胸",
            kind = "plan_pack", tags = listOf("主题课表", "新手友好"),
            plans = listOf(
            WorkoutPlan(
                id = "plan_office_posture_A", name = "圆肩改善 A（拉为主）", phase = "CUSTOM", code = "A", note = "划船与后束优先，搭配胸小肌拉伸",
                exercises = listOf(
                    PlanExercise(id = "plan_office_posture_A_0", libId = "5609", name = "绳索面拉", sets = 3, minReps = 15, maxReps = 20, weightKg = 10.0, stepKg = 2.5, restSec = 60, isDuration = false, isBodyweight = false, pattern = "pull", metricType = "weight_reps"),
                    PlanExercise(id = "plan_office_posture_A_1", libId = "1350", name = "坐姿器械划船", sets = 4, minReps = 10, maxReps = 12, weightKg = 25.0, stepKg = 2.5, restSec = 90, isDuration = false, isBodyweight = false, pattern = "pull", metricType = "weight_reps"),
                    PlanExercise(id = "plan_office_posture_A_2", libId = "0602", name = "蝴蝶机反向飞鸟", sets = 3, minReps = 15, maxReps = 20, weightKg = 6.0, stepKg = 2.5, restSec = 60, isDuration = false, isBodyweight = false, pattern = "pull", metricType = "weight_reps"),
                    PlanExercise(id = "plan_office_posture_A_3", libId = "2291", name = "高位下拉（宽握）", sets = 3, minReps = 10, maxReps = 12, weightKg = 30.0, stepKg = 2.5, restSec = 75, isDuration = false, isBodyweight = false, pattern = "pull", metricType = "weight_reps"),
                    PlanExercise(id = "plan_office_posture_A_4", libId = "7553", name = "门框胸小肌拉伸", sets = 2, minReps = 30, maxReps = 30, weightKg = 0.0, stepKg = 1.0, restSec = 30, isDuration = true, isBodyweight = true, pattern = "mobility", metricType = "duration_sec")
                ), isCustom = true
            ),
            WorkoutPlan(
                id = "plan_office_posture_B", name = "圆肩改善 B（胸椎+核心）", phase = "CUSTOM", code = "B", note = "轻推保量 + 胸椎旋转与深层核心稳定",
                exercises = listOf(
                    PlanExercise(id = "plan_office_posture_B_0", libId = "0314", name = "上斜哑铃卧推", sets = 3, minReps = 10, maxReps = 12, weightKg = 8.0, stepKg = 2.5, restSec = 75, isDuration = false, isBodyweight = false, pattern = "push", metricType = "weight_reps"),
                    PlanExercise(id = "plan_office_posture_B_1", libId = "2291", name = "高位下拉（宽握）", sets = 3, minReps = 10, maxReps = 12, weightKg = 30.0, stepKg = 2.5, restSec = 75, isDuration = false, isBodyweight = false, pattern = "pull", metricType = "weight_reps"),
                    PlanExercise(id = "plan_office_posture_B_2", libId = "0334", name = "哑铃侧平举", sets = 3, minReps = 15, maxReps = 20, weightKg = 4.0, stepKg = 2.5, restSec = 60, isDuration = false, isBodyweight = false, pattern = "push", metricType = "weight_reps"),
                    PlanExercise(id = "plan_office_posture_B_3", libId = "0276", name = "仰卧死虫式", sets = 3, minReps = 10, maxReps = 12, weightKg = 0.0, stepKg = 1.0, restSec = 45, isDuration = false, isBodyweight = true, pattern = "core", metricType = "bodyweight_reps"),
                    PlanExercise(id = "plan_office_posture_B_4", libId = "5904", name = "穿针式胸椎旋转拉伸", sets = 2, minReps = 30, maxReps = 30, weightKg = 0.0, stepKg = 1.0, restSec = 30, isDuration = true, isBodyweight = true, pattern = "mobility", metricType = "duration_sec")
                ), isCustom = true
            )
            )
        ),
        PluginPackage(
            id = "plan_dorm_bodyweight", name = "宿舍徒手全身塑形包", version = "1.0.0", author = "FitLog 官方",
            summary = "无需健身房器械，一张瑜伽垫练遍全身",
            kind = "plan_pack", tags = listOf("主题课表", "新手友好"),
            plans = listOf(
            WorkoutPlan(
                id = "plan_dorm_bodyweight_A", name = "徒手全身 A（力量循环）", phase = "CUSTOM", code = "A", note = "徒手自重经典动作，按次数区间双进阶",
                exercises = listOf(
                    PlanExercise(id = "plan_dorm_bodyweight_A_0", libId = "0662", name = "俯卧撑", sets = 4, minReps = 8, maxReps = 15, weightKg = 0.0, stepKg = 1.0, restSec = 60, isDuration = false, isBodyweight = true, pattern = "push", metricType = "bodyweight_reps"),
                    PlanExercise(id = "plan_dorm_bodyweight_A_1", libId = "1197", name = "徒手深蹲", sets = 4, minReps = 15, maxReps = 25, weightKg = 0.0, stepKg = 1.0, restSec = 60, isDuration = false, isBodyweight = true, pattern = "legs", metricType = "bodyweight_reps"),
                    PlanExercise(id = "plan_dorm_bodyweight_A_2", libId = "1581", name = "徒手后撤箭步蹲", sets = 3, minReps = 10, maxReps = 15, weightKg = 0.0, stepKg = 1.0, restSec = 60, isDuration = false, isBodyweight = true, pattern = "legs", metricType = "bodyweight_reps"),
                    PlanExercise(id = "plan_dorm_bodyweight_A_3", libId = "0145", name = "徒手臀桥", sets = 3, minReps = 15, maxReps = 20, weightKg = 0.0, stepKg = 1.0, restSec = 45, isDuration = false, isBodyweight = true, pattern = "legs", metricType = "bodyweight_reps"),
                    PlanExercise(id = "plan_dorm_bodyweight_A_4", libId = "0463", name = "平板支撑", sets = 3, minReps = 30, maxReps = 45, weightKg = 0.0, stepKg = 1.0, restSec = 45, isDuration = true, isBodyweight = true, pattern = "core", metricType = "duration_sec")
                ), isCustom = true
            ),
            WorkoutPlan(
                id = "plan_dorm_bodyweight_B", name = "徒手燃脂 B（低冲击有氧核心）", phase = "CUSTOM", code = "B", note = "核心与低冲击心肺结合，新手友好",
                exercises = listOf(
                    PlanExercise(id = "plan_dorm_bodyweight_B_0", libId = "0145", name = "徒手臀桥", sets = 3, minReps = 15, maxReps = 20, weightKg = 0.0, stepKg = 1.0, restSec = 45, isDuration = false, isBodyweight = true, pattern = "legs", metricType = "bodyweight_reps"),
                    PlanExercise(id = "plan_dorm_bodyweight_B_1", libId = "0276", name = "仰卧死虫式", sets = 3, minReps = 10, maxReps = 12, weightKg = 0.0, stepKg = 1.0, restSec = 45, isDuration = false, isBodyweight = true, pattern = "core", metricType = "bodyweight_reps"),
                    PlanExercise(id = "plan_dorm_bodyweight_B_2", libId = "3094", name = "开合跳", sets = 3, minReps = 30, maxReps = 40, weightKg = 0.0, stepKg = 1.0, restSec = 45, isDuration = true, isBodyweight = true, pattern = "cardio", metricType = "duration_sec"),
                    PlanExercise(id = "plan_dorm_bodyweight_B_3", libId = "0630", name = "登山跑", sets = 3, minReps = 20, maxReps = 30, weightKg = 0.0, stepKg = 1.0, restSec = 45, isDuration = true, isBodyweight = true, pattern = "cardio", metricType = "duration_sec"),
                    PlanExercise(id = "plan_dorm_bodyweight_B_4", libId = "0463", name = "平板支撑", sets = 2, minReps = 20, maxReps = 30, weightKg = 0.0, stepKg = 1.0, restSec = 30, isDuration = true, isBodyweight = true, pattern = "core", metricType = "duration_sec")
                ), isCustom = true
            )
            )
        ),
        PluginPackage(
            id = "meal_breakfast_protein", name = "中式高蛋白早餐合集", version = "1.0.0", author = "FitLog 官方",
            summary = "包子鸡蛋豆浆到燕麦奶昔，5分钟搞定的营养早餐",
            kind = "meal_preset_pack", tags = listOf("饮食搭配", "外卖食堂"),
            presets = listOf(
                MealPreset("meal_breakfast_protein_m0", "breakfast", "菜包1个 + 水煮蛋2个 + 无糖豆浆250ml", 395.0, 23.0, 44.0, 13.0),
                MealPreset("meal_breakfast_protein_m1", "breakfast", "全麦三明治（2片+鸡蛋1+鸡胸50g）+ 黑咖啡", 430.0, 28.0, 45.0, 14.0),
                MealPreset("meal_breakfast_protein_m2", "breakfast", "燕麦40g泡牛奶250ml + 鸡蛋2个", 445.0, 27.0, 48.0, 15.0),
                MealPreset("meal_breakfast_protein_m3", "breakfast", "小馄饨1碗（12个）+ 卤蛋1个", 480.0, 23.0, 62.0, 15.0),
                MealPreset("meal_breakfast_protein_m4", "breakfast", "希腊酸奶200g + 蓝莓/香蕉100g + 燕麦30g", 360.0, 23.0, 42.0, 9.0),
                MealPreset("meal_breakfast_protein_m5", "breakfast", "玉米1根 + 水煮蛋2个 + 纯牛奶250ml", 460.0, 25.0, 54.0, 17.0)
            )
        ),
        PluginPackage(
            id = "meal_cafeteria_fit", name = "食堂外卖减脂点菜包", version = "1.0.0", author = "FitLog 官方",
            summary = "黄焖鸡、沙县、麻辣烫、轻食碗怎么吃不超热量",
            kind = "meal_preset_pack", tags = listOf("饮食搭配", "外卖食堂"),
            presets = listOf(
                MealPreset("meal_cafeteria_fit_m0", "lunch", "黄焖鸡米饭（小份鸡肉吃光、米饭半盒、不喝汤）", 620.0, 42.0, 68.0, 20.0),
                MealPreset("meal_cafeteria_fit_m1", "lunch", "沙县鸡腿饭（去皮鸡腿+卤蛋+青菜，米饭7分）", 640.0, 44.0, 72.0, 20.0),
                MealPreset("meal_cafeteria_fit_m2", "dinner", "跷脚牛肉小份 + 米饭1拳 + 烫青菜", 590.0, 46.0, 62.0, 18.0),
                MealPreset("meal_cafeteria_fit_m3", "dinner", "轻食鸡胸杂粮碗（酱汁另放淋一半）", 540.0, 40.0, 55.0, 16.0),
                MealPreset("meal_cafeteria_fit_m4", "lunch", "清汤牛肉拉面（面吃2/3、加蛋加牛肉、不喝汤）", 650.0, 36.0, 82.0, 18.0),
                MealPreset("meal_cafeteria_fit_m5", "other", "便利蜂/全家饭团1个 + 即食鸡胸1袋 + 无糖茶", 480.0, 36.0, 56.0, 11.0)
            )
        ),
        PluginPackage(
            id = "poster_coral_dusk", name = "落日珊瑚海报皮肤", version = "1.0.0", author = "FitLog 设计",
            summary = "暖珊瑚橘粉渐变，热情有活力", kind = "poster_theme", tags = listOf("海报", "皮肤"),
            posterColors = mapOf("bgStart" to "#FFF1F2", "bgEnd" to "#FFE4E6", "cardBg" to "#FFFFFF", "primaryText" to "#881337", "subText" to "#9F1239", "accent" to "#E11D48", "accentSoft" to "#FFE4E6", "accentSoftText" to "#BE123C", "pillBg" to "#FFF1F2", "pillText" to "#4C0519")
        ),
        PluginPackage(
            id = "poster_matcha", name = "抹茶奶油海报皮肤", version = "1.0.0", author = "FitLog 设计",
            summary = "低饱和抹茶绿，柔和护眼", kind = "poster_theme", tags = listOf("海报", "皮肤"),
            posterColors = mapOf("bgStart" to "#F2F7F0", "bgEnd" to "#E2EEDB", "cardBg" to "#FFFFFF", "primaryText" to "#1E3324", "subText" to "#4A6B53", "accent" to "#4D7C0F", "accentSoft" to "#E8F3E1", "accentSoftText" to "#3F6212", "pillBg" to "#F3F8EE", "pillText" to "#243B27")
        ),
        PluginPackage(
            id = "ai_style_endurance", name = "耐力体能兼顾分析风格", version = "1.0.0", author = "FitLog 官方",
            summary = "侧重训练日碳水供能与练后糖原恢复的营养分析视角", kind = "ai_prompt_pack", tags = listOf("AI 风格", "营养"),
            promptAddition = "本次请额外从「耐力训练供能」角度补充分析：评估碳水克数是否足够支撑 45 分钟以上的有氧或高强度训练；若碳水偏低，建议用香蕉、米饭、全麦面包或运动饮料在训练前后补足（普通人日常无训练则不额外加碳水）；同时提醒运动前后分次补水与电解质。"
        ),
        PluginPackage(
            id = "ai_style_budget", name = "宿舍省钱高性价比蛋白风格", version = "1.0.0", author = "FitLog 官方",
            summary = "用平价食材达到蛋白目标，不推贵价补剂", kind = "ai_prompt_pack", tags = listOf("AI 风格", "营养"),
            promptAddition = "本次请额外从「平价食材与预算友好」角度补充分析：优先推荐鸡蛋、纯牛奶、无糖豆浆、鸡腿去皮、鸭胸、豆腐豆干、冷冻虾仁等便宜高蛋白食材来补齐缺口，不强行推荐昂贵补剂或进口轻食。"
        )
    )
}
