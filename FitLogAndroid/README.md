# FitLog Android 工程说明（V2.26.0 · versionCode 45）

Kotlin + Jetpack Compose 原生健身记录、识菜营养与 AI 私教应用（纯本地优先，双版本 Flavor）。

## 文档导航
- **交接总入口（在上一级目录）**：`../FitLog-开发交接总索引.md`
- **整体架构设计**：`./ARCHITECTURE.md`
- **数据模型、计量类型与迁移备份**：`./docs/DATA_SCHEMA.md`
- **AI 识菜与 AI 私教契约**：`./docs/AI_AND_NUTRITION.md`
- **多品牌手机与手表支持**：`./docs/HEALTH_AND_DEVICES.md`
- **构建签名发版、测试与踩坑手册**：`./docs/BUILD_RELEASE_AND_TEST.md`
- **插件开发与沙箱规范**：`./PLUGIN_ARCHITECTURE_V3.md`
- **插件入口信息架构与后续插件路线图（2027-01）**：`./docs/PLUGIN_IA_AND_ROADMAP_2027-01.md`
- **竞品 UI 与功能深度调研（含反臃肿宪法与路线图）**：`./docs/COMPETITOR_UI_BENCHMARK.md`
- **许可与图片来源声明**：`./NOTICE.md`（另见 `app/src/main/assets/THIRD_PARTY_NOTICES.txt`）

## 产品定位与反臃肿宪法（开发前必读）
- FitLog 是**本地优先、练吃一体对账严谨、无广告无会员墙、可插拔扩展**的个人训练工具。
- **底栏永保现有 5 Tab**，不加第 6 个 Tab 或中间凸起运营按钮；**永不做**社区/排行榜/商城/卖课/会员分级解锁。
- 新体验一律**内嵌现有页面 + 默认零打扰**（不弹键盘优先、能默认收起就默认收起、能不加行高就不加行高）；小众重交互只走插件沙箱或默认收起的工具箱。详见 `docs/COMPETITOR_UI_BENCHMARK.md` 第一章。

## V2.22.0 最新增量（经期插件 2.0 + 首页/训练页减负 + 肌肉地图反馈 + 插件去术语 + 可访问性/健康数据修复；`versionCode = 41`）
- 经期 2.0：结束日/仍在经期中、经量、症状、基础体温、用药、备注（折叠区，仅本机）；区间预测（历史最短~最长周期）+ 置信度（<3 周期弱化提示）；「预测怎么算」说明对话框；`phaseAdvice` 按经量/症状分层（重/痛经建议休息热敷并提示就医）；`CycleTrackerData` 新增 7 个带默认值字段（向后兼容）。
- 首页/训练页：首页主动洞察卡移到今日训练主卡之后；训练页有草稿时不显示重复洞察卡，`contentPadding` 底部 20→96dp。
- 肌肉地图：选中自动滚动（`LazyListState`），未细分细分束显示「未细分」+ 回退说明；热区偏移容错；未选中肌肉对比度提升。
- 插件详情去术语、官方隐藏举报；标题去 emoji；全局 218 处 9~10.8sp 小字提升；Health Connect 睡眠区间合并去重、心率按采样时长加权。
- 测试：新增 `V2220CycleV2Test` 3 项；双 Flavor 单测各 **257 项 0 失败**。
- 发布：owner 22,110,791 字节 sha256 `1a78f10bb589b6c614f986936d9ad151086329bfefca46455f0e709f1861fbc0`；friend 22,110,811 字节 sha256 `d14bccbb24c05d535c09f482a73283ede8e92aa97e1db6b3bb4dc9c4dce6c4a4`；公网 update.json 41/2.22.0、APK HEAD 200、页面 200；备份 `/root/fitlog-backup-20270102-150316/`；GitHub tag `v2.22.0` + Release。
- **总评审与交接文档**：`docs/EVALUATION_MASTER_AND_HANDOVER_2027-01.md`（汇总全部评审、问题台账、竞对实机结果、发布记录与交接清单）。

## V2.21.1 最新增量（竞对实机评估后的准确性快修；`versionCode = 40`）
- 饮食目标口径统一：`DietCoachEngine` 优先使用设置中的当前训练日/休息日目标（与饮食页预算环一致），`AiTargetAdvisor.suggest` 仅作无效设置时兜底；依据注明目标来源；未填写饮食偏好/过敏时新增默认搭配提示。
- AI 私教报错：修正不存在的「右上角离线速评」指引；错误消息下新增可点击「用离线规则回答」（`runOfflineAdvice`）与「重试刚才的问题」。
- 问题反馈：无网络/超时不再暴露英文异常，改为「当前无网络或连接超时，反馈内容与截图已保留，请联网后重试」。
- 肌肉地图：选中后地图下方新增「已选：肌名 · N 个动作 · 下滑查看结果」条；轮廓按钮改为动作明确的「切换为女性/男性轮廓」；`muscle_catalog.json` 器械提示中混入的「深蹲脚微前站半个脚掌」改为「不同动作站位不同，以目标动作要领为准」。
- 命名一致：安装 toast 改为「工具与插件 → 功能插件」；我的页/设置中心去掉更新日志式副标题；工具箱不再宣称未安装的 TDEE 等工具。
- 评测材料：`docs/COMPETITOR_HANDS_ON_EVALUATION_2027-01.md`（第三方实机评估，基于 V2.20.0；36 张截图在 `docs/eval/competitor_hands_on_2027-01/`，仅本地保留不进入公开仓库）与 `docs/COMPETITOR_EVAL_RESPONSE_2027-01.md`（逐条修复状态）。
- 测试：双 Flavor 单测各 **254 项 0 失败**；模拟器覆盖安装 V2.21.1 验证饮食目标一致（1750/93 同屏一致）与 AI 识菜餐次选择/无前序餐食提示。
- 发布：owner 22,094,407 字节 sha256 `ffae09a3960f9099653267b1d6e07d1cd4ebaef4cc58fc643556e4955777ed67`；friend 22,094,427 字节 sha256 `923b30a5202d2eb751445f8bb9d8169028645f5fa0ad1d84a03a00fd47630905`；服务端 `update.json` 40/2.21.1、APK HEAD 200、页面 61,341 字节；备份 `/root/fitlog-backup-20270102-144854/`；GitHub tag `v2.21.1` + Release。

## V2.21.0 最新增量模块速查（AI 识菜餐次/前序文字上下文 + 经期历史平均/不规律提示 + 离线私教画像化 + UI/隐私修复；`versionCode = 39`）
- **AI 识菜（`FoodAiAnalyzerPanel` / `SmartFoodAnalyzer`）**：面板顶部选择「这餐是」早餐/午餐/晚餐/加餐（`mealSlots` 清洗后的纯标签，`SeedData` 默认标签与 `LogicV2.normalize` 去除 `08:00` 等时间前缀），默认按时段预选并与保存餐次同步（`HomeScreen` `initialSlotId`/`onSlotChange`）；`analyze()` 新增 `mealSlotLabel`/`priorMealsText`，把当天已记录餐食的文字摘要（`buildMealContextBlock`，不含旧照片）追加到 system prompt，明确「只统计本次这餐、不重复计入既往」；面板可展开查看将发送的摘要。
- **经期（`CycleTrackerEngine` / `CycleTrackerScreen`）**：有历史时按相邻开始日间隔的平均周期预测，输出 `cyclesUsed`/`cycleVariabilityDays`/`isIrregular`；波动 ≥9 天或间隔超出 21~45 天提示偏不规律、可靠性低、不建议避孕/重要安排并建议咨询妇科医生；`note` 区分历史平均/单周期/手动设置；UI 新增预测依据卡、DatePicker（限今天及以前）、未保存离开确认（保存并返回/继续编辑/放弃）、避孕与就医免责说明、阶段配色对比度提升（`#B45309` 等）。
- **离线私教（`CoachOfflinePlanner`）**：`buildPlansFromQuestion(..., profile)` 与 `offlineBatchTitle(..., profile)` 读取 `weeklyDays`（2 天全身 / 3 天新手全身或有基础 PPL / 4 天四分化 / ≥5 天 PPL+全身轮换 4 套并提示减量）、`trainingPlace`（徒手/居家优先自重哑铃）、`goalTypes`（减脂/增肌）、`injuryNote`（膝/腰/肩/腕自动避开高风险动作并在 note 提醒咨询）；问题中的明确天数/分化仍优先；`AiCoachEngine` 调用处传入 `state.userProfile`。
- **UI/UX 与隐私**：首页热力图默认近 7 天条 + 「展开完整热力图」、移除首页四宫格；AI 私教空态只留问候 + 3 个建议，证据面板仅在对话后显示，9~10sp 小字提升到 11sp；海报弹窗只留 1 个填充主按钮「保存高清海报到相册」，微信/更多分享改次级色且不用微信绿，放大提示移出图片下方；AI 发送确认逐项列明实际发送的数据（画像备注、8 次体测、28 天训练、饮食、健康/手表、经期阶段、AI 记忆、课表/对话摘要、问题与图片）和撤回方式；备份包提示改为「仍含个人与健康数据，请勿公开分享」；下载页灯箱 `role="dialog" aria-modal`、焦点管理、Tab 循环、关闭还原焦点。
- **RAG 评测**：新增越界/无关问题负例测试（天气/写诗/股票/无关英文不得强于真实查询、无命中不得给引用）。
- **测试**：新增 `V2201ProfileAndCycleTest` 6 项（画像化离线排课/伤病限制/经期历史平均与不规律/餐次标签无时间/识菜上下文）+ `RagEvalHarnessTest` 负例 1 项；双 Flavor 单测各 **254 项 0 失败**。
- 发布信息（APK 大小/SHA-256、服务器备份与公网验证结果）见 `../安装与使用说明-V2.21.0.md` 与 `../server/DEPLOYED.md`。

## V2.20.0 最新增量模块速查（插件入口升级 + 训练历史周统计修复 + 问题反馈截图；`versionCode = 38`）
- 插件入口升级（已发版）：`ui/plugins/PluginScreenHost.kt`（`PluginEntries` + `PluginScreenHost`）统一打开周期记录/习惯打卡/间歇计时/放松流程/食谱便当/SDUI；工具箱改为「工具与插件」（功能插件首屏 + 计算工具）；我的页「已装功能插件」直达条 + `MainActivity` 顶层 `plugin` overlay 路由；插件市场统一走 host；安装 toast 告知打开位置。
- 训练历史周统计修复：`fromSeed=true` 的「基线导入」历史训练（旧版本导入的真实历史）此前被 `ProactiveInsightEngine` / `InsightEngine` / `TrainingInsights.buildCoachEvidence` 过滤，导致列表显示 4 次而周复盘显示 2 次；现在全部计入，与 `LogicV2.weeklySummary`、首页卡片、AI 上下文一致，依据文案写明「含基线导入；排除基线导入仅筛选列表」。新增 `V2191HistoryStatsConsistencyTest`（3 项）。
- 问题反馈支持截图：`FeedbackDialog` 新增系统照片选择器（最多 3 张，`FeedbackImagePrep` 压缩至约 1280px JPEG、EXIF 旋转校正、去除位置元数据）；`FeedbackClient` 增加 `images` 数组；`gateway.py` 增加图片解码/魔数校验/大小与数量限制、私有目录 `feedback_images/` 保存与 `feedback.images` 列迁移；nginx `/ai-gateway/` `client_max_body_size` 1m→10m；下载页反馈表单支持浏览器内压缩、缩略图预览与移除。
- 验证：双 Flavor 单测各 **248 项 0 失败**；本地网关图片反馈测试与公网 POST（含 1 张 PNG，返回 `images:1`）通过并已清理测试行；公网 `update.json` 38/2.20.0/22,061,579/sha256 `a83a4cd2…`、APK HEAD 200、页面 200（60,440 字节）。
- 安装包：owner 22,061,579 字节 sha256 `a83a4cd2d1cb8061f679f126bf6155504348cd6046e95cda7c207737df606a8e`；friend 22,061,603 字节 sha256 `9183af709494b915bfbde9eb873c20a54f0ff9272ef22563c1dc7b9971b6a55b`。
- 服务端：网关备份 `/root/fitlog-gateway-backup-20270102-feedbackimg/`，nginx 备份 `/root/fitlog-nginx-backup-20270102-feedbackimg`；网页备份 `/root/fitlog-backup-20270102-142415/`。
- 动作库插图仍暂停，等用户确认画风后再继续；最终系统评估（竞对实机对比子代理）在发版后进行。

## V2.19.x 增量（已并入 V2.20.0）：插件入口信息架构升级（工具与插件枢纽 + 我的已装功能插件 + 统一 PluginScreenHost）
- 新增 `ui/plugins/PluginScreenHost.kt`：`PluginEntries` 统一判定哪些已装插件有独立可打开界面（周期记录、习惯打卡、间歇计时、放松流程、食谱便当、SDUI），稳定排序并提供图标；`PluginScreenHost` 按 kind 渲染全屏页，缺失/停用/无界面时安全退回。
- 工具箱升级为「工具与插件」：首屏「功能插件」列出全部已启用全屏插件（一键打开），其下「计算工具」保留 1RM/挂片/TDEE 等折叠工具；空态引导去插件市场。
- 我的页新增「已装功能插件」条（48dp 行可点直达）；`MainActivity` 新增顶层 overlay 路由 `plugin`；设置中心 → 插件与扩展同步列出；插件市场移除 6 组硬编码开关与重复 Dialog，统一走 `PluginScreenHost`；安装 toast 告知后续打开位置。
- 新增 `V2190PluginEntriesTest`；双 Flavor 单测各 245 项 0 失败。设计说明与后续插件（游泳/跑步/骑行/健康等）路线图见 `docs/PLUGIN_IA_AND_ROADMAP_2027-01.md`。

## V2.19.0 最新增量模块速查（知识库 v8 + 向量化模糊 RAG + 新手计划引导 + 专业 AI 饮食 + 问题反馈；`versionCode = 37`）
- 知识库：随包 `knowledge_pack.json` 升级 v8（1,395 条 / 11 主题），新增「训练计划」42 条（Starting Strength、StrongLifts 5x5、GZCLP、PPL 6/3 天、PHUL、PHAT、5/3/1、上下肢四分化、徒手 RR、居家哑铃、Tabata、Couch to 5K、Smolov、Sheiko 等原创摘要 + 风险/禁忌 + 5 条新手/减脂/增肌指南）；服务端签名包 v9（1,396 条）已上线，客户端可在知识中心检查更新获取。
- 向量化混合 RAG（`core/knowledge/KnowledgePack.kt`）：384 维 hashed char n-gram 离线向量（无需联网/模型）+ BM25/中文 2 字滑窗/同义词/编辑距离/余弦融合，`vectorSearch()` 可独立调用；同义词扩充推拉腿/PPL/三分化/上下肢/居家/宿舍/5x5/531/Tabata/外卖等；`AiCoachEngine.buildRagQuery(state, question)` 自动带入目标/水平/场地/周天数/饮食偏好，Top-6 证据注入；`RagEvalHarness` golden 扩至 92 题全过。
- AI 私教新手引导（`assets/ai_coach_skill.md`）：先读画像并在缺信息时给 1~2 个可点假设；按周天数/场地/目标从 RAG 选成熟入门计划并解释加重/减载；`add_plans` 只给 1~4 套真实 libId 课表，仍走预览→确认→持久撤销。
- 专业个性化饮食（`core/DietCoachEngine.kt`）：按目标热量/蛋白、训练日/休息日、BMR/TDEE、`mealCount`/`mealSlots`、饮食偏好/乳糖不耐/牛奶过敏/素食/纯素/忌口、食堂外卖/预算、近 7 天完整记录日算出分餐样例、饮水、纤维、注意事项与 RAG 引用；蛋白源按饮食模式×过敏原白名单筛选并累计补足每餐蛋白；画像不全时标记 `profileComplete=false` 并在 UI 明示为参考估算；部分餐记录不触发「蛋白不足」判断。`AiCoachEngine.buildContextSummary` 注入 `dietCoach` JSON；`DietScreen` 新增「🥗 AI 饮食建议」卡片（可展开分餐、一键问 AI 私教预填问题，MainActivity `onOpenAiCoachPrompt`）。
- 问题反馈接口（V2.19.0 新增）：服务端 `server/ai-gateway/gateway.py` 新增 `POST /v1/feedback`（SQLite `feedback` 表、`install_id` 哈希、每设备每日 8 条 / 每日 500 条限流、内容 2~2000 字、可选联系方式，CORS 支持网页表单）；App 新增 `data/FeedbackClient.kt` + `ui/settings/FeedbackDialog.kt`，入口在「我的 → 问题反馈」与「设置中心 → 问题反馈」，只发送用户填写文字/可选联系方式/版本号/设备型号/页面与随机安装标识，不附带 API Key、训练、饮食、健康、经期或照片；下载页新增「问题反馈」板块与网页表单，可直接提交给作者。
- 修复肌肉地图卡顿（V2.19.0 追加）：`MuscleCatalogRepo.ensureLoaded` 的 JSON 读取与解析从主线程（`LaunchedEffect` 默认 Main）移到 `Dispatchers.IO`；`MuscleTaxonomyData` 缓存 children/descendants/leaves/legacySlugs 以及按动作库实例的直接覆盖索引（此前 `hasDirectCoverage` 对每个 (动作×细分束) 都全量扫描动作库）；`MuscleExplorerView` 全节点计数改为 `produceState + Dispatchers.Default`；`InteractiveBodyMap` 用 `rememberUpdatedState` 稳定点击回调；新增 `taxonomy_matchingIsIndexed_fastCountsAndFastSelection` 性能回归测试（86 节点全量计数 + 20 轮选择合计约 96ms JVM）。
- 体验修复（第三方评审 P0 快修）：AI 私教首屏/快捷提问/安全说明去掉开发术语（`update_plans`/`targetPlanIdx`/`deepseek-flash`/`ybxs887.cn` 等）；顶栏「配 Key」→「连接 AI」；首页首屏顺序改为「今日训练 → 热力图 → 手表数据 → 饮食/身体」，移除重复的 AI 横幅；悬浮 AI 把手只在主 Tab 显示（进入编辑/插件等二级页不遮挡）；极简白墨主题正文辅助色 `#7A8090 → #5F6675`、强调文字 `#059669 → #047857` 提升对比度；饮食 AI 卡片在画像不完整时给出参考估算提示。
- 测试：新增 `V2190AiUpgradeTest` 5 项（知识 v8 向量模糊、减脂乳糖+海鲜分餐、纯素/休息日 vs 训练日、AI 上下文/RAG 查询/离线饮食、饮食安全矩阵含蛋奶素/纯素无乳糖字样/大豆+鸡蛋+牛奶+海鲜过敏/画像不全）；`KnowledgePackTest` 8 项、`RagEvalHarnessTest` 2 项（92 题）全过；双 Flavor 单测各 244 项 0 失败。
- 发布：owner/friend 见 `../安装与使用说明-V2.19.0.md` 与 `../server/DEPLOYED.md`；下载页 `https://ybxs887.cn/fitlog/`；反馈网关已部署 `/ai-gateway/v1/feedback`（备份 `/root/fitlog-gateway-backup-20270102-feedback/`）。

## V2.18.0 最新增量模块速查（经期跟踪插件 UI/动画 + 插件市场官方工具 + 下载页现代化；`versionCode = 36`）
- 经期与周期跟踪插件（`ui/plugins/CycleTrackerScreen.kt`）：动态周期环（进度动画 + 今日标记呼吸光晕）、四阶段时间轴（分段色条 + 标记动画）、阶段小建议、下次经期预测、历史记录、AI 共享开关；数据仅存本机，默认不共享 AI；`BuiltinMarket` / `PluginMarketScreen` 描述更新。
- 下载兼介绍页（`server/web/index.html`，Web 资产不入 Git）：紧凑信息列表替代超大卡片、删除「六个理由」文字卡、首屏标签可点击跳转、识菜截图裁去变暗背景、周报海报换成用户提供的实机图、新增经期插件实机截图 `34-cycle-tracker.jpg`；插件市场板块列出经期跟踪/习惯打卡/间歇计时/练前自检/食谱便当/拉伸放松/首页速览卡/周报聚合块；图片点击放大（左右切换 / ESC）。
- 测试：双 Flavor 单测各 237 项 0 失败；离线 Harness 78/78（`docs/eval/V2.18.0_offline_eval.md`）。

## V2.17.0 增量模块速查（动作卡片分化 + 一键置顶/置底 + 休息 0 秒 + 海报品牌标更新；`versionCode = 35`）
- 动作卡片分化（`PlanEditorScreen`）：力量 / 拉伸热身 / HIIT / 有氧 4 种编辑卡片；拉伸热身按次数或保持秒数、无重量/容量；HIIT 按轮数 × 时长/次数 + 休息；有氧继续使用专属字段。
- 数据修正：`6292 青蛙趴拉伸` 改为按次数（每侧 8~10 次），`4633 伟大的拉伸` `restSec=0`；`planExerciseFromLibrary` 对拉伸/HIIT 不再归一化为有氧，设置类型专属默认值；全链路休息区间放宽为 0~600 秒（`FitRepository` / `Engine` / AI 计划 / 模板合并 / 插件归一化 / 组课），0 秒不启动休息计时。
- 训练日编辑排序 UX：动作卡内新增 **置顶 / 上移 / 下移 / 置底** 胶囊；顶部只留展开与删除；`TrainScreen` 休息 0 秒显示「不设组间休息」，拉伸不显示 RIR、第一列改「自重」。
- 海报：`PosterRenderer.drawHeader` 更新为新品牌标（珊瑚渐变方块 + 奶白 F + 对勾），默认亮色「奶油暖白」；`server/web/index.html` 重写为简洁美观图文页，换新亮色海报实机截图与 3 张识菜流程图，去除开发术语与无示意图的开合跳截图。
- AI 中心与识菜：`AiHubScreen` / `FoodAiAnalyzerPanel` / `SmartAiMealDialog` 文案精简去内部术语，更 AI 原生。
- 评审文档：`docs/UI_UX_REVIEW_2027-01.md`；动作库出图暂停，v2 画风候选记录在 `docs/G3_STYLE_LOCK.md` §6（仅 staging，未入包）。
- 测试：双 Flavor 单测各 237 项全过；离线 Harness 11 套件 78 项（`docs/eval/V2.17.0_offline_eval.md`）。

## V2.16.1 增量模块速查（海报默认亮色 + 动作详情视频教学前移 + 专属 App 图标；`versionCode = 34`）
- 海报默认亮色：`share/PosterRenderer.kt` 的 `THEMES` 首项改为 `cream_light`（奶油暖白），默认海报不再落到深色「暗夜荧光」；仍可切换清新薄荷/暗夜荧光/深海蓝调与插件海报皮肤。
- 动作详情：`ui/train/ExerciseDetailDialog.kt` 将真人视频教学跳转（小红书/B站/复制搜索词/官方示范 + 私藏教程链接）从进步曲线之后前移至演示图与标签下方。
- 新 App 图标：Nano Banana（Flow）生成的珊瑚红渐变 + 奶白 F 缎带 + 打卡对勾；自适应图标（渐变背景 + 全密度 foreground PNG）与 legacy 圆角/圆形 mipmap 全密度就位，详见 `docs/APP_ICON.md`。
- 下载页与产品介绍合并为同一页 `server/web/index.html`（Web 资产不入 Git）：新增 6 个核心特点、外观/工具箱/知识中心、健康与手表提醒备份、AI 课表查重截图、FAQ，并清除开发实现细节用语。
- 验证：双 Flavor 单测各 234 项全过；离线 Harness 11 套件 78 项（报告 `docs/eval/V2.16.1_offline_eval.md`）。

## V2.16.0 增量模块速查（AI 中心 + 新手引导重看 + G4.2 官方插件 + G4.3 举报/吊销/回滚；`versionCode = 33`）
- AI 中心：`ui/settings/AiHubScreen.kt` 统一私教/接口与识菜/个人评估/记忆入口；`SettingsScreen` 我的页与设置中心合并为单一「AI 中心」入口；相关文案改为「我的 → AI 中心 → AI 接口与识菜设置」。
- 新手引导：`SettingsHubView` 新增「新手引导」入口；`OnboardingDialog` 支持 `replay` 预填模式（可关闭，保存仅更新基础资料/可选今日体重，不清空训练/饮食/课表/AI 设置）。
- G4.2 官方插件：`recipe_pack`（`RecipePackEngine` + `RecipePackScreen`，7 道食谱）、`recovery_pack`（`RecoveryPackEngine` + `RecoveryPackScreen`，5 套引导计时+红旗提示）、`home_card`（`PluginCardsEngine` + `PluginCardsHost`，首页速览卡）、`report_block`（汇报页近 7 天聚合块）。
- G4.3 第三方生态：`PluginGovernance.kt`（`PluginRevocationPolicy` 吊销 `block/warn` + 一步快照回滚 `PluginLifecycle.rollback/rollbackPluginPackage`；`PluginSubmissionPolicy` 投稿发布包；`PluginReportPolicy` 本机举报与复制文本）；`PluginMarketScreen` 详情举报/举报记录/吊销标签/回滚按钮；`PluginDevToolDialog` 生成/导出投稿发布包与流程指引；`scripts/plugin_market_admin.py`（validate/publish/takedown/complaint/rollback/migrate/list/selftest）与服务端 `fitlog.market-index/v2` 多版本索引。
- 知识库 v7（1,353 条/73 条带引用）；离线 Harness 11 套件 78 项（报告 `docs/eval/V2.16.0_offline_eval.md`）；双 Flavor 单测各 234 项全过；G3 风格锁定文档 `docs/G3_STYLE_LOCK.md`（Flow 样张阶段，尚未替换动作/肌肉图）。

## V2.15.0 最新增量模块速查（AI 主动洞察/记忆 + 插件信任与 SDUI + 官方 Tier-1 插件 + 肌群层级选择 + 知识库 v7；`versionCode = 32`）
- AI-2：`ProactiveInsightEngine` + `model/AiBlocks.kt`（insight_card/evidence/plan_diff/meal_draft）接入首页/训练/饮食/汇报；AI 私教 RAG 证据块 `AiBlockView` 与本地「有用/不准确」反馈（`SavedCoachMsg.blocks/feedback/feedbackAtMs`）。
- AI-3：`AppState.aiMemories` + `AiMemoryScreen`；`AiCoachEngine.buildRagContext` 带 `[chunkId]` 引用；`MultimodalDraftGuard` 接入 `SmartAiMealDialog` 与 `BodyScanEntryDialog` 保存路径。
- G4：`PluginEnvelope`/`PluginEnvelopeValidator`（ECDSA 信封、来源、权限、包哈希、官方 ID 保护）；`SduiCatalog`/`SduiSchema`/`SduiActionBridge`/`SduiScreenView`；`PluginReviewPolicy` 第三方审核摘要；官方 Tier-1 `cycle_tracker`、`sdui_precheck`、`habit_tracker`、`interval_timer`（数据本地/默认不共享 AI，SDUI preview_* 走 FitCommandBus 确认+持久撤销）。
- G3：`assets/muscle_taxonomy.json`（6 部位/23 肌群/57 细分束）+ `core/muscle/MuscleTaxonomy.kt` + `MuscleSessionBuilder` taxonomy 支持；`MuscleExplorerView` 粗/细粒度树形选择、搜索、清除与 matchScore 过滤；`muscle_art_manifest.json` + `MuscleArtManifest` 资源校验准备（Flow 出图仍待启用）。
- 知识库 v7（内置 1,353 条 / 73 条带引用 kb2）与离线 Harness 11 套件 71 项（报告 `docs/eval/V2.15.0_offline_eval.md`）；在线 Harness 8/8；G5 Wear OS/iOS 文档 `docs/G5_WEAR_OS_ADAPTATION.md`、`docs/G5_IOS_ADAPTATION.md`。
- 测试基线：双 Flavor 单测各 219 项全过；Harness 71/71；模拟器走查见 `docs/GOALS_RECURSIVE.md`。

## V2.14.0 最新增量模块速查（AI 可靠性 Harness + 预览确认写入 + 有氧单位 + 知识中心；`versionCode = 31`）
- AI-1 核心：`core/coach/FitCommandBus.kt` 统一 `add_plans/update_plans/replace_plans` 预览→确认→单事务→持久化撤销（`AppState.lastAiUndo` / `appliedAiKeys`、`SavedCoachMsg.appliedChangeKeys`）；手动改课表/开始训练自动失效旧撤销；`CoachHistoryStore.clearAppliedKey`；幂等与并发单飞（`history.busy.compareAndSet`）、取消异常重抛与会话绑定；`CoachProposal.options` 可点选项（reply-only）。
- AI 数据覆盖率：`buildContextSummary` 输出 `trainingTimeline` / `nutritionTimeline` / `trainingDietOverlap` / `dataQualityNotes`；系统提示强制时间轴与覆盖率规则（无记录≠0摄入、不足3天不得判断摄入过低）；离线速评同步；`AiCoachEngine.buildRagContext` 抽为纯 JVM。
- Harness：`core/eval/AiEvalFramework.kt` + `AiOfflineEval.kt` + `RagEvalHarness.kt`，6 套件 45 项检查（RAG/时间轴/Schema/隐私安全/写入总线/有氧单位），测试自动生成 `docs/eval/V2.14.0_offline_eval.md`；新增 `V2140FeatureTest`、`CardioMetricCatalogTest`、`AiOfflineEvalTest`、`RagEvalHarnessTest`。
- 目标建议 gating：`AiTargetAdvisor.missingInputs()`；AI 评估未填完不显示数字/不能保存「已完善」；首页/我的/设置中心/GoalsDialog 统一显示还差 N 项并校验数字字段。
- 自填 API 用量：`ai/AiUsage.kt` + `AppSettings` 用量/单价/余额缓存字段；`AiClient.postChat` 解析 `usage` 经 `AiUsageBus` 入本地统计；AI 配置页显示累计 tokens、估算费用、DeepSeek 余额查询。
- 有氧单位/器械：`core/CardioMetricCatalog.kt` 按动作+器械区分跑步机（时长/速度/坡度+自动距离）、椭圆/单车（阻力/踏频）、划船（距离/阻力/桨频/500m配速）、户外/爬楼/跳绳/通用；`PlanExercise/DraftExercise` 追加 `targetSpeedKmh/targetInclinePct/targetResistanceLevel/targetCadence`；PlanEditor 有氧隐藏组数/休息/步长并新增时长快捷；运行时 `CardioSetDialog` 显示计划目标并隐藏不相关距离。
- 知识中心：`ui/knowledge/KnowledgeCenterScreen.kt`（系统课程/专业知识库/教程笔记三 Tab，独立于 AI 私教页）；`KnowledgePackTab` 数量动态（1298 条）；`TutorialNotesTab` 支持公共额度/自填 Key/本地整理；MainActivity 按 planId+nonce 隔离编辑器状态并修复重复进入。
- 测试基线：双 Flavor 单测各 183 项全过；Harness 45/45；模拟器走查见 `docs/GOALS_RECURSIVE.md`。

## V2.13.0 最新增量模块速查（知识库 2.0 第一阶段 + RAG 引用 + 数据洞察去重；`versionCode = 30`）
- 知识包 v6：1,298 条（旧 383 + 18 条带来源/证据等级/风险禁忌的中文专业条目 + 897 条 free-exercise-db Unlicense 文本动作），约 2.19MB；`KnowledgeEntry` 增加 module/subtopic/keyPoints/evidenceLevel/sources/appliesTo/riskLevel/contraindications/reviewStatus/updatedAt 向后兼容字段。
- RAG：知识库片段带 `[chunkId]`、证据等级、来源；`AiCoachEngine.buildSystemPrompt` 增加引用与“证据不足不硬编”规则；知识卡片显示证据等级、结构化来源与注意事项；服务器签名包升级 v7（1,299 条）。
- G1.2：`HistoryReviewScreen` 洞察 Top 2 高亮 + 查看全部/收起；原独立肌群平衡卡合并进洞察卡并移除重复卡。
- 新增 `PLUGIN_FEATURE_CATALOG.md`：万物插件化功能目录（经期跟踪 cycle_tracker、习惯打卡、HIIT 计时、饮食/恢复包等）与经期插件隐私/AI 上下文设计。

## V2.12.1 最新增量模块速查（多目标 + 减脂增肌身体重组；`versionCode = 29`）
- `UserProfile.goalTypes` 多选目标 + 旧 `goalType` 自动迁移；`AiAssessmentScreen` 目标 chips 多选，同时选中减脂+增肌时提示身体重组；`AiTargetAdvisor` 对减脂+增肌按 95%TDEE + 蛋白 2.0g/kg + 力量训练处理（不极端缺口/盈余），并给出身体重组安全与进度说明；`AiCoachEngine` 上下文新增 `goalTypes` 与 prompt 规则；`V2121FeatureTest` 单测。

## V2.12.0 最新增量模块速查（AI 建议目标 + 评估细化 + 资料/评估去重；`versionCode = 28`）
- `core/coach/AiTargetAdvisor.kt`（纯 JVM）：根据画像 + 完整体测（BMR/体重）+ 日常活动/每周天数计算 BMR/TDEE、训练日/休息日热量与蛋白建议、餐次分配与依据（BMR × 活动系数 × 目标调整；减脂保底不低于 BMR×1.05）；`V2120FeatureTest` 3 项单测。
- AI 个人评估更详细：新增日常活动量/睡眠质量/饮食场景/目标体重/训练偏好字段；页底显示 AI 建议目标卡与「预览差异并应用」确认弹窗；「每日营养目标」弹窗显示建议并可一键填入（保存确认）。
- 个人资料去重：`ProfileEditDialog` 只保留基础身份字段 + AI 画像只读摘要 + 跳转 AI 个人评估；作息/餐次/训练/伤病/饮食偏好统一在 AI 评估维护。
- AI 上下文/prompt 加入新字段；私有数据保持本地优先，写入目标必须预览确认。

## V2.11.0 最新增量模块速查（海报 2.0 第一批 + 递归目标树；`versionCode = 27`）
- 海报预览全屏：`PosterPreviewDialog` 点击海报全屏、双指缩放/拖动查看、关闭恢复；主页面/历史/汇报海报统一应用 `AppSettings.posterThemeId` 所选主题（含插件海报皮肤）；`CheckInScreen.generateWeeklyPoster()` 无本周数据时不出空周报；`createWorkoutCheckIn` 自动加亮点 tags（组数/容量/用时）。
- 递归目标树 `docs/GOALS_RECURSIVE.md`：G1 UI/UX 收尾 → G2 AI 原生（AI-1 预览确认+撤销/可点选项）→ G3 动作库 → G4 万物插件化 → G5 Wear OS/iOS 最后。

## V2.10.2 修复（`versionCode = 26`）
- 设置中心返回层级：分类子页内按系统返回键先回设置中心仪表盘，第二次返回才回「我的」；`settingsSection` 改 `rememberSaveable`，从 AI 个人评估/插件市场等子功能返回时保留当前分类；30 项单测/构建继续通过。

## V2.10.1 修复（`versionCode = 25`）
- 悬浮 AI 把手恢复即时上下拖动（右侧贴边 48dp 触控区保留；V2.9.0 的长按拖动与 clickable 冲突导致无法拖动）。
- 动作卡片精简：`Engine.compactProgressionHint` 一行摘要（如「上次 25kg×15次 · 4组｜目标 4×15–20次」），不再把所有历史组次「25kg×20/25kg×15/…」整段堆在卡片上；完整明细仍点「上次明细」查看；训练中专注页同步使用精简摘要；计划备注最多显示 1 行。
- 热力图三色区分：综合活跃主题绿 / 训练数据蓝 / 饮食打卡琥珀橙。

## V2.10.0 最新增量模块速查（AI 个人评估 + 个人节律画像；`versionCode = 24`）
- **AI 个人评估（独立功能）**：`ui/settings/AiAssessmentScreen.kt`；入口：首页提示卡（未完成时）、我的 Hub、设置中心分类仪表盘/AI 与子页；字段追加到 `UserProfile`：`bedTime/mealCount/mealRhythmNote/eveningSnack/goalType/trainingLevel/weeklyDays/trainingPlace/injuryNote/dietPreference/assessmentDone/assessmentUpdatedAtMs`；保存后所有 AI 能力共享。
- **AI 更懂你**：`AiCoachEngine.buildContextSummary` profile 增加完整节律与画像 + `recentBodyScans` 扩展为完整体测指标（BMI/体脂kg/肌肉量/去脂体重/内脏脂肪/水分/无机盐/蛋白/BMR/腰臀比/健康评分/生理年龄）；`buildSystemPrompt` 增加「个人节律使用规则」「个人画像使用规则」（明确要求引用）；`AiClient.systemPromptForUser` 识菜同样注入节律/饮食限制；`offlineProposal` 摘要与分析直接写「参考了你的节律」。
- **新用户引导**：`OnboardingDialog` 增加作息与饮食节律快捷填写（02:00/11:00/17:30、2/3/4 餐、晚间零食、进餐备注），并提示后续可做完整 AI 个人评估；`ProfileEditDialog` 可修改全部画像字段。
- **后台更新**：`UpdateDownloadService` 前台服务（specialUse）+ 15 分钟 partial wake lock + 状态栏进度/完成通知；`UpdateManager` 将进度同步到通知，切 App/锁屏继续下载。
- **热力图配色**：综合活跃主题绿 / 训练数据蓝 `#3B82F6` / 饮食打卡琥珀橙 `#F59E0B`。
- **验证**：新增 `V2100FeatureTest` 3 项（上下文含节律/画像/完整体测、prompt 与离线引用、旧 JSON 兼容）；截图归档 `verification/ui_audit_v290/`；owner 包与部署信息见 `server/DEPLOYED.md`。

## V2.8.0 最新增量模块速查（设置中心重构 + 海报配色/插件皮肤统一管理；`versionCode = 22`）
- **设置中心两层面板**：`SettingsScreen` 新增 `settingsSection` 分类仪表盘 → 聚焦子页（外观与主题 / AI 与识菜 / 健康与手表 / 训练与提醒 / 数据与备份 / 插件与扩展）；顶部返回先回分类页再回「我的」；原「我的」页资料/身体/常用入口保留在 Hub，不再和设置项混在一页。
- **海报配色管理**：`AppSettings.posterThemeId` 持久化；「设置中心 → 外观与主题」新增「海报配色」卡片网格，展示内置 4 套 + 所有已启用 `poster_theme` 插件皮肤（含公共市场「晨雾薄荷」）；与「汇报」页海报配色同步。`PosterRenderer` 插件名去后缀（晨雾薄荷海报皮肤 → 晨雾薄荷）。
- **引导修复**：`FitRepository` 安装海报皮肤 toast、`PluginMarketScreen` 详情说明明确指向「我的 → 设置中心 → 外观与主题 → 海报配色」或「汇报 → 海报配色」。
- **验证**：双 Flavor 单测各 **159 项全过**（新增海报主题设置序列化测试）；模拟器截图 `verification/ui_audit_v280/02_settings_dashboard.png`、`04_appearance_poster.png`；owner 包 20,875,913 字节，SHA-256 `11f232a6f9af8f82f14053aa1441691e0f92e19e1a82adb3af026a2209eb4c53`。

## V2.7.1 最新增量模块速查（悬浮输入/健康提示/更新续传三处修复；`versionCode = 21`）
- **悬浮 AI 私教键盘空白**：根容器改为与 `Scaffold` 同级，悬浮窗以 `WindowInsets.systemBars ∪ ime` 贴底（修正 Scaffold bottomBar 内边距 + 居中导致的键盘上方大块空白）；`MainActivity` 悬浮层不再受页面 `innerPadding` 影响。
- **Health Connect 不可用提示**：`syncHealthNow()/requestHcPermissions()` 在不可用时置顶层 `hcUnsupportedDialog`，Dialog 文字说明 + 「打开健康设置」+ 手动填写引导，不再依赖会被 Dialog 遮住的 Snackbar。
- **应用内更新后台续传**：`UpdateManager` 支持 `Range: bytes=` 断点续传、`.tmp` 保留、最多 4 次自动重试；`Activity ON_RESUME` 调 `onAppForeground()` 对中断状态静默续传；哈希/签名校验失败仍删除临时包并阻止安装。
- **验证**：模拟器实测悬浮窗键盘贴合（`verification/ui_audit_v270/07_float_kb_fixed.png`）、训练中心 2.0（`08_train_v270.png`）、应用内更新弹窗（`09_update_available.png`）；单测通过；owner 包 20,859,529 字节，SHA-256 `3c5a271fbaeed2519d990a6f0515583813d8286f92a4f7aa01ad8f9f71e8dec4`。

## V2.7.0 最新增量模块速查（公共额度默认开启 + 识菜公共模型 + 训练中心 2.0；`versionCode = 20`）
- **公共额度默认开启**：`AppSettings.aiTrialMode` 默认 `true`（¥0.50/设备、余额默认 0.5）；旧版无 Key 用户升级自动开启，已配置 Key 用户保持直连；用户主动关闭记录 `aiTrialExplicitOff` 不再被迁移覆盖；启动时静默同步 `/v1/trial/status`。
- **识菜/营养走公共额度**：服务器网关 `/v1/chat/completions` 支持 OpenAI 多模态图片内容（data:image base64，Nginx 8MB、网关单图 ≤6MB 字符、最多 2 张）；`SmartFoodAnalyzer` 在试用模式下所有识菜/文字分析走公共 `deepseek-flash` 并回传剩余额度；`FoodAiAnalyzerPanel`、AI 私教、设置页全程提示「公共额度」与剩余金额。
- **公共百度识菜**：网关新增 `/v1/baidu/dish`（服务器共享百度 Key，`BAIDU_TRIAL_MAX_CALLS=30` 次/设备、全站日 500 次）；App 公共试用选择百度识菜且未填自己百度 Key 时优先走该接口，未开通/用完自动降级公共 AI 看图；自己的百度 Key 仍走原直连。
- **训练中心 2.0**：`TrainScreen` 今日训练重构为深色聚焦大卡（计划名/统计/进度/容量/计时/推荐）+ 计划切换弹窗（阶段、训练日、模板库、导入导出）；动作卡片重排；底部固定完成条；移除 110dp 底部留白与旧进度/结束大卡；空状态三步上手引导。
- **测试基线**：双 Flavor JVM 单测各 **158 项全过**（新增 `V270FeatureTest` 5 项）；发布 V2.7.0 / code 20。

## V2.4.3 最新增量模块速查（手表健康数据 + 大型知识库 RAG；版本号从 2.4.2 升至 2.4.3，`versionCode = 14`）
- **健康/手表**：`HealthConnectHelper` 读取权限扩至 12 类（步数/活动/总消耗/距离/运动/睡眠/心率/静息心率/HRV/血氧/体重/体脂），`HealthDailyCache` 末尾追加对应字段；首页新增今日手表卡片，饮食页对话框展示授权状态/三星健康引导/全部指标；`AiCoachEngine.buildContextSummary` 增加 `todayHealthWatch`。新增 `HealthContextTest` 2 项。
- **大型知识库 v3 + 离线 RAG**：`knowledge_pack.json` 383 条 / 10 主题（动作库 204、食物热量 44、学院课程 30、肌肉百科 21、原创 84）；`KnowledgeSearch` 升级为 BM25 + 同义词 + 编辑距离模糊 + 问题清洗，新增 `ragAnswer()`；知识包页显示离线 RAG 综合要点卡片；AI 在线注入 Top-5、离线速评引用知识库；服务器签名包 v4（384 条）。
- **海报与规划**：修复海报早餐/其他餐次误标与插件主题不生效；新增 `docs/WEAR_OS_COMPANION_PLAN.md`（三星 Wear OS 伴生 App 规划）；两轮子代理评审意见纳入后续待办。
- **测试基线**：双 Flavor JVM 单测各 **153 项全过**；`assembleOwnerRelease/FriendRelease`（14 / 2.4.3）成功；模拟器走查产物见 `../verification/ui_audit_v243/`。

## V2.4.2 增量模块速查（组次全量展示 + 知识库 v2；版本号从 2.4.1 升至 2.4.2，`versionCode = 13`）
- **组次展示修复**：`RecordExerciseCard` 组次 chips 改为 `FlowRow` 自动换行展示全部组型（不再 `take(2)` + 「+N 组型」），「每组明细」保持单行并在需要时换行，不裁切不竖排。
- **知识库 v2**：`assets/knowledge_pack.json` 扩至 84 条 / v2（6 主题）；新增 `KnowledgeManifest` / `KnowledgeTrust`（ECDSA P-256 签名校验，公钥内置 APK）与 `KnowledgePackRepo.checkForUpdate()`（拉取 `https://ybxs887.cn/fitlog/knowledge/manifest.json`，校验签名/SHA-256/大小/版本，写入私有目录并优先加载，离线回退内置包）；`KnowledgePackTab` 新增「检查更新」、卡片「👍 有用 / ✎ 纠错（本机 SharedPreferences）/ 问私教 ›」；`AiCoachScreen.startRemoteJob` 端上检索 Top-3 注入上下文。服务器知识包 v3（85 条）已托管在服务器 `/var/www/html/fitlog/knowledge/`。
- **测试基线**：双 Flavor JVM 单测各 **150 项全过**；`assembleOwnerRelease/FriendRelease`（13 / 2.4.2）成功；模拟器走查产物见 `../verification/ui_audit_v242/`。

## V2.4.1 增量模块速查（富卡片二期 + 离线知识包 v1；版本号从 2.4.0 升至 2.4.1，`versionCode = 12`）
- **富卡片二期**：新增纯 JVM `core/WorkoutPrDetector.kt`（PR 检测：重量/1RM/容量/次数/时长/距离；首次动作不标 PR；肌群 pattern 分布汇总）；`RecordExerciseCard` 新增 `prLabel` 角标；`HistoryReviewScreen` 历史卡片显示「PR ×N」与肌群分布 mini 条、展开显示同训练日最近 6 次容量趋势 Canvas 小图；新增 `core/HistoryDraftBuilder.kt` + `FitRepository.loadDraftFromHistory` + 展开卡片「🔁 再练一次（载入为新草稿）」及覆盖确认弹窗；`DayDetailDialog` 同步 PR 角标且汇总标签横向可滚。新增 `WorkoutPrDetectorTest` 5 项、`HistoryDraftBuilderTest` 3 项。
- **离线知识包 v1**：新增 `assets/knowledge_pack.json`（41 条、6 主题：拉伸放松/动作要领/营养/补剂/伤病预防/训练原则）+ `knowledge_pack.sha256`；`core/knowledge/KnowledgePack.kt`（模型 + `KnowledgeSearch` 中文 2 字滑窗加权检索）+ `KnowledgePackRepo`（SHA-256 完整性校验后加载）；`AiCoachScreen` 改为「私教对话 / 知识包 / 教程笔记」三栏并新增 `KnowledgePackTab`（搜索 + 主题筛选；输入搜索词自动回到全部主题并隐藏主题条）。新增 `KnowledgePackTest` 5 项。
- **测试基线**：双 Flavor JVM 单测各 **149 项全过**；`assembleOwnerRelease/FriendRelease`（12 / 2.4.1）成功；模拟器走查产物见 `../verification/ui_audit_v241/`。

## V2.4.0 增量模块速查（多组型卡片排版修复 + 数据洞察第一批；版本号从 2.3.5 升至 2.4.0，`versionCode = 11`）
- **卡片排版修复**：`RecordExerciseCard.kt` 组次 chips 区域改为 `weight(1f) + horizontalScroll`，右侧「每组明细」固定 `maxLines=1, softWrap=false`，修复多个组型 + 「+N 组型」把按钮挤成竖排的问题；单组型 chip 精简为 `25kg×20`。
- **你的数据洞察**：新增纯 JVM `core/InsightEngine.kt`（推拉平衡/蛋白摄入/训练频率/容量趋势/肌群缺口/力量趋势/体重趋势/训练节奏，3~5 条带依据+建议+深链；<2 次训练返回引导卡）；`HistoryReviewScreen` 渲染洞察卡片并接入去饮食 / 去训练日 / 问私教深链；`MainActivity`+`AiCoachScreen` 支持预填提问（用户确认后才发送）。新增 `InsightEngineTest` 12 项。
- **AI 粒度标签**：`AiCoachEngine.CoachChange` 末尾追加可选 `level`（`day/program/phase`），`inferLevel`/`levelLabel` 自动推断并在 AI 方案卡显示「单日课表/多日方案/阶段计划」；`ai_coach_skill.md` 同步契约并修复残余「我的计划」。新增 `AiCoachLevelTest` 5 项。
- **术语与 UI 细节**：`PlansLibraryView`/`PlanEditorScreen` 全面改为「训练日 / 训练日模板」；`TrainScreen` 肌肉地图页隐藏无效「加入方式」开关；动作库搜索无结果/任意搜索词可点「反馈缺失动作」写入 `AppState.exerciseSearchFeedback`（末尾追加字段，本地去重最多 100 条）。
- **测试基线**：双 Flavor JVM 单测各 **136 项全过**；`assembleOwnerRelease/FriendRelease`（11 / 2.4.0）成功；模拟器走查产物见 `../verification/ui_audit_v240/`。

## V2.3.5 增量模块速查（P0 体验专项；版本号从 2.3.4 升至 2.3.5，`versionCode = 10`）
- **饮食渐进披露**：`DietScreen.kt` 空餐次折叠为一行、常吃搭配默认 4 个（纯逻辑 `core/MealPresetFilter.kt` + `MealPresetFilterTest` 7 项）+ `PresetLibraryDialog`（搜索/餐次筛选/管理/删除确认）；新用户空状态首屏唯一主 CTA「记第一餐」（AI 识菜/手动/搭配库三选一），补剂行下移至搭配之后；老用户布局不回退。`MealEditDialog` 顶部显示该餐次快捷搭配与可折叠指引。
- **临时动作回写训练日模板**：`core/PlanTemplateMerger.kt`（去重合并，5 项单测）；`FitRepository` 新增 `appendPe`/`syncDraftExercisesToPlan`/`missingTemplateExerciseCount`/`addPlanExerciseToDraft`/`addCustomExerciseToPlan(alsoSaveToTemplate)`；`TrainScreen` 动作库头部「仅本次 / 同步模板」分段控件（按钮文案联动），归档兜底「保存并归档（推荐）/ 仅归档」；无模板自由训练自动降级仅本次。
- **动作库 204 条**：`exercises.json` 192→204（新增 ID `13001`–`13012`、15 个别名），`muscle_catalog.json` 同步扩展，`V22FeatureTest` 校验通过。
- **记录富卡片**：新增 `ui/train/RecordExerciseCard.kt`（缩略图/肌群标签/组次 chips/每组明细/容量小计/动作详情入口），接入 `HistoryReviewScreen` 展开记录与 `DayDetailDialog`；历史列表上提、卡片显示前 3 个动作预览、纠偏清单折叠为「新手科普」。
- **术语统一**：UI 与 `ai_coach_skill.md` 中「我的计划」→「训练日」、「课表模板」→「训练日模板」。
- **测试基线**：双 Flavor JVM 单测各 **119 项全过**；`assembleOwnerRelease/FriendRelease`（10 / 2.3.5）成功；模拟器 UI 走查产物见 `../verification/ui_audit_v235/`。

## V2.3.4 增量模块速查（应用内更新器；版本号从 2.3.3 升至 2.3.4，`versionCode = 9`）
- **应用内更新**：新增 `core/update/`（`UpdateManifest`/`LatestRelease`/`EditionInfo` 序列化模型、`UpdateChecker` 清单解析+渠道选择+版本比较+SHA-256，纯 JVM 可测）、`data/update/UpdateManager`（OkHttp 拉取 `https://ybxs887.cn/fitlog/update.json`、流式下载带进度、SHA-256 + 发布证书指纹双校验、FileProvider 调起系统安装器，文件存 `filesDir/update/`）、`ui/update/UpdateHost`（六种状态弹窗，启动静默检查 + 我的→关于→检查更新手动入口）。
- **权限/路径**：新增 `REQUEST_INSTALL_PACKAGES`；`res/xml/file_paths.xml` 增加 `files-path update/`。
- **测试基线**：双 Flavor JVM 单测各 **107 项全过**（新增 `UpdateCheckerTest` 8 项）；`assembleOwnerRelease/FriendRelease` 成功；模拟器实测 V2.3.3→V2.3.4 同签名覆盖安装、启动无崩溃，Nginx 访问日志确认更新器请求清单 200。
- 服务器静态分发与发版步骤见工作区 `server/DEPLOYED.md`；后续动态化/插件市场/iOS 规划见 `docs/DYNAMIC_FEATURES_AND_MARKETPLACE.md`、`docs/IOS_KMP_STRATEGY.md`。

## V2.3.3 增量模块速查（添加计划规范化；版本号已从 2.3.2 升至 2.3.3，`versionCode = 8`）
- **统一命名/来源/批次/日期真源 `core/PlanStandards.kt`**：`composeName(day, batch)` 生成 `<方案短名> · <训练日名>`（≤30 字、幂等不重复拼前缀、超长先截批次再压训练日）；来源码 `ai/ai_offline/plugin/starter/muscle/draft/manual/legacy` 与 `inferSource(plan)`（新字段优先，空值按 id 前缀与 `originPluginId` 推断，无法判断不显示标签）；`contentSignature` 顺序敏感比较 libId/动作名、组数、次数、重量、时长距离、计量类型（NaN 安全）；`resolveUniqueName` 仅在同名+同内容时判重跳过，同名不同内容给确定性 `（2）（3）…` 后缀（后缀占宽后截短 base 保证 ≤30）；另有 `uniqueName` 与 `duplicateNameIn`。
- **数据模型末尾追加字段（旧 JSON 全兼容）**：`WorkoutPlan.source/batchTitle/createdAtMs`；`SavedCoachMsg.autoAddedPlanRefs`（`"changeIdx|planIdx|planId"`，跳过项无 ref）与 `autoAddSkipped`。
- **AI 私教自动加入链路**：`CoachOfflinePlanner.prepareAutoAddPlansDetailed` 返回 `AutoAddOutcome(added, skippedDuplicates, entries)`，只处理 `add_plans`、同批重复也查重、新 id 避开已有 id 并统一盖 `CUSTOM/isCustom/userModified/source/batchTitle/createdAtMs`；`offlineBatchTitle` 按目标+器械+分化生成 ≤12 字方案短名；`AiCoachEngine.parseAndValidate` 对 add/replace 统一命名盖戳、update 保留原 id/来源/批次/时间戳；`offlineProposal` 文案如实描述「会自动加入、同名同内容才跳过、同名不同内容另存（2）」。
- **UI**：`AiCoachScreen` 用 refs 精确映射每套「▶ 练这套」（旧消息退回名字精确匹配，**无位置兜底**，修复 V2.3.2 跳过首套后按钮错位），新增/跳过/全跳过三态文案与撤销清 refs；`PlansLibraryView` 卡片新增来源 `TagPill`、「方案：xxx · yyyy-MM-dd 加入」元信息行与「改名」按钮（`SafeFormDialog` 内联校验空名/≤30/重名）；`PlanEditorScreen` 保存校验重名并保留来源元数据；自由训练、历史回放、肌肉地图、示例模板包、插件市场等入口全部盖戳并走统一重名避让。
- **测试与验收**：新增 `PlanStandardsTest` 13 项、重写 `CoachOfflinePlannerTest` 自动加入用例；双 Flavor 单测各 **99 项**、仪器测试 4/4；真机 E2E 31/31 + 朋友版升级 15/15 + 自用版升级 14/14，产物在 `../verification/ui_audit_v233/`。

## V2.3.2 增量模块速查（补剂行排版 / 识图存档 / 全屏看图；仍全部包含于 V2.3.3）
- **饮食页「补剂（一水肌酸）」行排版修复与作用说明**：`DietScreen.kt` 补剂行改为左侧 `Column(Modifier.weight(1f).padding(end = 12.dp))`（标题 + 状态副标题）、右侧标准 `Switch`，整行 `heightIn(min = 44.dp)`，长文案不再与开关重叠。开关调用 `repo.toggleCreatine(todayStr)` 翻转 `DayNutrition.creatine`；补剂模块开启且当天 `creatine == true` 时，`Engine.computeNutrition` 用 `waterCreatineTargetMl`（默认 2800 ml）替代 `waterTargetMl`（默认 2500 ml）作为今日饮水目标（只影响饮水，不改热量与三大营养素目标）；`LogicV2.weeklySummary` 的 `waterHitDays` 同步按当天实际目标统计。文案明确写出「关闭时开启后今日饮水目标由 X 上调至 Y ml / 已记录服用（补剂）· 今日饮水目标已上调至 Y ml」。
- **餐食/打卡存档保留完整识图信息**：`Models.kt` 新增 `@Serializable MealAiItem(food, portion, kcal)` 与 `MealAiDetail(score, engineLabel, items, tags, warnings, advice)`，`MealItem` 与 `CheckInItem` 末尾新增 `aiDetail: MealAiDetail? = null`（旧 JSON 缺省为 null，按原样展示）。`FoodAiAnalyzerPanel.kt` 提供 `MealAnalysis.toMealAiDetail(engineLabel)`（字段长度/数量上限）与 `MealAiDetail.toMealAnalysis(...)`；识菜结果保存链路 `onResult → SmartAiMealDialog.onSaved → FitRepository.addMealWithPhotos/addCheckIn` 全量透传快照。`MealDetailDialog` 复用 `MealAnalysisCard(showMacros=false, showTitle=false)` 在「识图营养分析（已随记录存档）」下展示评分/分项/标签/警告/建议，总量取当前账本值；编辑保存保留 `aiDetail`；`CheckInScreen` 饮食打卡同步展示。
- **全屏看图 `PhotoViewerDialog`（缩放/拖动/翻页）**：`ui/common/UiV2.kt` 新增 `PhotoViewerDialog(photoNames, initialIndex, onDismiss)` 与 `ZoomableStoredPhoto`：黑底全屏 `HorizontalPager`（1× 时可左右滑动翻页，放大后禁止误翻页）、双指捏合 1×~5×、双击 1×↔2.5×（以点按处为中心）、放大后单指拖动平移并按 `PhotoStorage.photoAspectRatio` 真实显示边界夹紧（不露黑边）、顶部页码 + 44dp 关闭按钮、底部手势提示。`PhotoCollageGrid`（识菜/打卡）与 `MealDetailDialog` 缩略图统一复用。

## V2.3.1 增量模块速查（版本号从 2.3.0 升至 2.3.1，`versionCode = 6`；仍全部包含于 V2.3.3）
- **识菜截断 JSON 四层容错 `ai/MealJsonRepair.kt`**：Level A 标准 `{...}` 直解析 → Level B 括号/引号状态机补全候选并**按保留信息量（菜品数+标签+警告+建议）选最优**（不再拿残缺片段丢掉标签与安全提醒）→ Level C 外层损坏时抢救完整菜品项且**总热量锚定真实存活菜品**（绝不把部分菜品放大成整餐热量）→ Level D `friendlyError()` 统一清洗为简短中文原因。`AiClient.completeVision/completeText` 默认识菜输出 `maxTokens = 4096`（网关 400 报 `max_tokens` 自动降 3000 重发一次），`SmartFoodAnalyzer` 对网络/超时/限流/截断自动压缩重试 1 次并通过 `onStatus` 显示进度；失败时保留照片与补充说明。
- **AI 私教本地排课 `core/coach/CoachOfflinePlanner.kt`**：无 Key / 离线时识别训练计划类需求（排除纯饮食计划），用内置动作库真实动作生成 1~4 套完整 `WorkoutPlan`（推拉腿/二分化/四分化/全身/单肌群/徒手/减脂加有氧）并以 `add_plans` 返回；`prepareAutoAddPlans` 按名称去重并生成唯一 `ai_coach_*` id。
- **一句话生成正式课表 → 直接开练 → 可撤销**：`AiCoachScreen` 收到 `add_plans` 自动调用 `autoInsertAddPlans` 追加到「训练 → 我的计划」（`CUSTOM/isCustom/userModified`，**不覆盖现有课表与历史**）；方案卡顶部（理由下方、动作清单之前）提供主按钮「直接开练第 1 课「…」→」/ 每套「▶ 练这套」/「查看计划列表」/「撤销新增」。`MainActivity` 为全屏与悬浮私教透传 `onStartPlanNow = startSessionForPlan(pid)` 与 `onGoPlans`（回训练 `trainSubTab = 1`）；`undoAutoAdded` 只删除本次新增 id 并清空该消息的 `autoAddedPlanIds`。`SavedCoachMsg` 新增 `autoAddedPlanIds/retryQuestion`（末尾默认值，兼容旧 JSON），`CoachHistoryManager` 新增 `updateCurrentMessage(index, expectedTimeMs, transform)` 与 `statusNote`。
- **私教在线稳定性**：输出 `maxTokens = 6000`（400 报 `max_tokens` 自动降 3000），`chatWithNetRetry` 对网络/超时/限流自动重试一次（401/403/402 不重试）；回复 JSON 未闭合时先用 `coachJsonCompletionCandidates` 本地补全，**仍必须通过原严格 `validateCoachRoot`**（动作白名单 fail-closed、组次重量范围、必须有理由；原回复含非空 `changes` 时补成空 `changes=[]` 不算成功）。失败气泡提供「↻ 重试刚才的问题」；`ai_coach_skill.md` 升至 v2.1（新建计划优先 `add_plans`、最多 1 个 change / 4 套课表、防截断闭合约束）。
- **文案真实与模型动态化**：私教欢迎语与安全边界如实说明「新增课表自动写入并可一键撤销，修改现有课表仍预览确认」；UI 品牌文案统一用「主模型 / 主模型 API Key / 主模型接口」，不写死具体服务商。

## V2.3.0 增量模块速查（3 套课表直改、RIR、安全弹窗与悬浮私教；仍全部包含于 V2.3.1）
- **每组 RIR 余力**：`SetEntry.rir` / `SetRecord.rir`（末尾可空字段，兼容全部旧 JSON），`FitRepository.setSetRir` 单组修改，`Engine.formatRecordSet` 自动追加显示；UI 在 `TrainScreen.kt`（仅力量类动作显示 RIR 列，不增行高）。
- **AI 私教悬浮窗与本机会话持久化**：`FitApplication.coachHistory`（`core/coach/CoachHistoryStore.kt` 的 `CoachHistoryManager`，本地 `ai_coach_history.json`，20 段×60 条上限、原子写盘）；`MainActivity` 左边缘可拖动 ✦ 小把手（`coachBubbleEnabled`）唤出浮窗，最小化保活后台任务；`AiCoachScreen` 顶部有「历史对话 / 新对话」。
- **统一安全弹窗体系（3 键导航与键盘永不遮底栏）**：`ui/common/CommonUi.kt` 的 `SafeDialogFrame`（基于 `WindowManager.currentWindowMetrics.windowInsets` 读取未消费系统栏/键盘高度居中卡片）与 `SafeFormDialog`（固定 Header、`errorMessage` 固定在底栏上方、中间唯一滚动区 `weight(1f, fill=false)` 紧凑包裹）；所有 `decorFitsSystemWindows=false` 自绘弹窗（识菜、动作详情、打卡、日期明细、海报预览、肌肉组课）已全部迁入；`MainActivity` 的 `Scaffold.bottomBar` 采用单一根 `Column` 叠放计时条与 5 Tab。
- **AI 私教直改单套课表与结构化分析**：`AiCoachEngine` Skill v2 支持 `update_plans`（`targetPlanId` fail-closed 精准改单套、保留 id 与已勾草稿）与 `diffPlanLines` 预览、`structureAnalysisLines`（①②③ 分行加粗、去 Markdown、不拆小数）；历史会话删除二次确认；`fitlog_ui_prefs` 持久化 `ai_config_handled_nonce` 根治切「我的」重复弹 AI 配置。
- **训练守卫与计划编辑器防假保存**：W 热身组不启动正式计时也不能单独归档；套上次不覆盖已勾组；`PlanEditorScreen` 超范围输入红字拒存、删动作 Snackbar 撤销；饮水卡带水杯波浪/水滴动画并上移至热量卡下方。
- **识菜结果页容器契约**：`SmartAiMealDialog` 结果态严格使用单列 `Column`，输入面板折叠保活并支持 `refineRequest` 克重重算，底部按钮固定不越界。
- **进步曲线与统计洞察**：纯 JVM 引擎 `core/TrainingInsights.kt`（`exerciseProgressSeries`、`sameWeightRirInsight`、`sessionToPlanTemplate`、`buildCoachEvidence`）+ 纯 Compose Canvas 图表 `ui/train/ExerciseProgressCard.kt`（内嵌于 `ExerciseDetailDialog` 并传入 `history`）。

## 快速构建（Windows PowerShell，离线构建）
```powershell
$env:JAVA_HOME = "D:\dev-tools\jdk-21"
$env:GRADLE_USER_HOME = "D:\gradle-cache"
.\gradlew.bat :app:testOwnerDebugUnitTest :app:testFriendDebugUnitTest :app:assembleOwnerRelease :app:assembleFriendRelease --offline --no-daemon
# 正式包测试通过后，在工作区根目录运行通用发版脚本（自动读取版本号、校验 badging/证书/无调试泄漏并回填使用说明 SHA-256）：
python -X utf8 FitLogAndroid\scripts\package_release.py
# 当前测试基线（V2.4.3 / versionCode 14）：双 Flavor JVM 单测各 153 项全过 + 模拟器仪器测试 4 项全过（connectedOwnerDebugAndroidTest）
```

## 双版本
- `owner`：`applicationId = com.personal.fitlog`，与 V1 同证书覆盖升级保留全部数据。
- `friend`：`applicationId = com.personal.fitlog.friend`，可与自用版共存；`namespace` 恒为 `com.personal.fitlog`（启动 Activity 请写全类名 `com.personal.fitlog.friend/com.personal.fitlog.MainActivity`）。

> 注意：`keystore.properties` 与正式 keystore 是覆盖升级的命脉，请离线加密备份且不要公开提交。
