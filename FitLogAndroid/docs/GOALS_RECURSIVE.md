# FitLog 递归目标树（G0 → G1 → G2 → G4 → G3 → G5）

> 规则：严格按用户确认顺序推进；每完成一个完整里程碑必须「构建 / 模拟器走查 / 自测 / 完整风险汇总 / 用户确认」后才能部署、GitHub 同步，不再单测过就发版。
> 2027-01 用户确认顺序调整：**G1 UI/UX 收尾 → G2 AI 原生 → G4 万物插件化 → G3 动作库与肌肉图谱（最后阶段）→ G5 Wear OS / iOS**。
> 用户要求：AI 改数据一律「预览确认 + 持久化撤销」；FitLog 内 AI 主动给可点选项；AI 不够智能要优先修确定性上下文 / 覆盖率规则 / Harness，而不是只改提示词；用户给的是方向建议，专业细节由实现方按可核验依据决定。

## 本地下一批（V2.17.0 已发版）：动作卡片分化/置顶置底/休息 0 秒/海报品牌标/下载页改版/UIUX 评审（2027-01-02 续1）

- **用户评审与新增要求**：下载页海报仍为旧深色图且介绍啰嗦 → 重写下载页、换新亮色海报实机图与 3 张用户提供识菜流程图；UI/UX 需现代化、易用、AI 原生 → 输出 `docs/UI_UX_REVIEW_2027-01.md` 并精简 AI 中心/识菜文案；编辑训练日动作支持一键置顶/置底；青蛙趴拉伸应按次数、伟大的拉伸不应强制 >10s 休息、不同动作要有不同卡片；动作库画风无肌肉高亮不好看 → 暂停动作库出图（v2 候选见 `G3_STYLE_LOCK.md` §6，仅 staging 未入包）。
- **动作卡片分化**：`PlanEditorScreen` 四类卡片（力量/拉伸热身/HIIT/有氧），拉伸次数或保持秒数 + 休息 0 起 + 无重量/容量；HIIT 轮数×时长/次数+休息；`planExerciseFromLibrary` 类型默认值（拉伸 2 组、热身 6 次/静态 10 次或 30s，WGS 每侧；HIIT 不归一化为 cardio）。`TrainScreen` 休息 0 显示「不设组间休息」、`startTimer(<=0)` 不启动计时；拉伸不显示 RIR、第一列「自重」。
- **数据与休息修复**：`6292 青蛙趴拉伸` `isDuration=false`（步骤/贴士/SeedData 文案改为每侧 8~10 次）；`4633 伟大的拉伸` `restSec=0`；休息区间全链路 0~600s（`FitRepository.updateDraftRestSec`/导入/换动作、`Engine` AI 计划、`AiCoachEngine`、`CoachOfflinePlanner`、`PlanTemplateMerger`、`PluginMarketEngine`、`MuscleCore`），`TrainScreen` 休息弹窗支持 0（显示「不休息」）。
- **排序 UX**：动作卡内独立操作行 `OrderActionChip`：置顶/上移/下移/置底，禁用置灰；顶部保留展开与删除。
- **海报与下载页**：`PosterRenderer.drawHeader` 改为新品牌标（珊瑚渐变 + F + 对勾）；`server/web/index.html` 重写为 22KB 内简洁图文页（去掉 chunkId/RAG/SDUI/JSON/AST/ECDSA/单事务/哈希/快照等开发词，保留校验区 SHA-256），使用 3 张新识菜图 `21-ai-meal-pick/21-ai-meal/21-ai-meal-edit.jpg`，移除 `16-exercise-detail.jpg`（开合跳无示意图）；新增 `docs/UI_UX_REVIEW_2027-01.md`。
- **验证**：双 Flavor 单测各 237 项 0 失败；离线 Harness 11 套件 78 项 `docs/eval/V2.17.0_offline_eval.md`；模拟器走查待补（新亮色海报截图 + 训练日卡片/排序 + 0 秒休息）。
- **动作库暂停**：不替换 0294/其他动作图；`art_staging/v2_*` 与 `v2_review_0294_pair.png` 仅作画风候选，等待用户确认再决定是否批量。
- **发布**：versionCode 35 / 2.17.0；owner/friend APK、`安装与使用说明-V2.17.0.md`、服务器部署与 GitHub tag/Release 见下方已发布里程碑（部署后回填）。

## 动作库画风研究（2027-01-02，待用户判断，未入包）

- 用户要求：进一步优化动作库风格，多方参考，多发参考图和 prompt 给 Nano Banana 生成多种风格，深度研究最佳风格后交付判断风格与专业度；并补充要求动作库参考图多找不同风格。
- 产出：6 种风格同题对照（统一动作 0294 哑铃弯举峰值；Style A 追加起始帧与 0577 坐姿器械推胸）——A 3D 灰白解剖灰模 + 橙红高亮（综合 4.8 首推）、B 极简线稿 + 珊瑚高亮（4.1）、C 2.5D 运动男孩 + 珊瑚高亮（4.5）、D 暗色科技 3D（4.4）、E 扁平粗描边信息图（4.3）、F 风格化 3D 动画角色（4.4）。参考：本地竞对（训记/练练/体序/魔训）+ 现有动作库 + Bing 图片检索 30 张缩略图（`action_style_review/references_web.json`）；参考图喂入：C/F 用 v2 start、D 用 Style A v2、A 起始帧用 Style A v2。竞对/网页图仅作分析不入包。
- 交付：`art_staging/action_style_review/index.html`（已用应用内浏览器打开）、`candidates_board.png`、`reference_board.png`；报告 `docs/ACTION_ART_STYLE_RESEARCH_2027-01.md` 与 `docs/G3_STYLE_LOCK.md` §7。App 动作库资源未改动、未发版。
- 下载页补充：用户指出改版后图片与功能介绍不全、风格可优化 → 在 V2.17.0 页面基础上扩充为 15 个板块、43 个 img 标签（33 张产品截图，排除无示意图的 16-exercise-detail 与旧 22/31/32）、44,225 字节，新增首页/日常、记录与复盘、外观工具箱知识中心、恢复习惯周期健康、隐私、AI 课表查重/后缀等；已重新部署公网（44,799 字节，15 sections，43 imgs，无开合跳/开发术语）。

## V2.31.1（versionCode 52，2027-01-02 已发布）：AI 回答知识库引用默认折叠 + 练前状态自检评分方向修复（按反馈）

- 用户反馈：AI 回答里的知识库引用别全部展开，默认折叠方便翻动。
- 修改：`ui/common/AiBlocks.kt` 的 `AiEvidenceBlock`（AI 私教回复中的「知识库引用（离线 RAG）」卡片）改为默认折叠——只显示标题、条数（N 条）与来源类型 + 「展开 ▾」，点卡片切换展开/收起（`rememberSaveable` 记忆）；已折叠的「依据与参考 / 依据与补充」保持原有默认折叠逻辑。
- **修复练前状态自检评分方向搞反**（用户反馈全选好结果得 0 分）：`PreWorkoutCheckScreen` 选项按「好→差」排列（index 0 = ≥7h / 无 / 充足），但 `PrecheckEngine.evaluate` 与 `PrecheckLog` 约定 0=最差、2=最好，直接传 UI index 导致全好=0 分；新增 `PrecheckEngine.fromUiChoice(uiIndex)=2-uiIndex` 并在评分、已保存判断、写入 `PrecheckLog` 三处统一换算，历史「最近自检」显示同步正确；新增 `V2250PrecheckTest.uiChipIndexMapping_bestFirstChips_scoreTen_andWorstChips_scoreZero` 回归测试。
- 测试：双 Flavor 单测各 278 项 0 失败；owner 22,292,471 字节 sha256 `e3997b79bf12f85cdbc13146d967675ddf1a5a06ddd0aab56aedaa39480e8155`，friend 22,292,491 字节 sha256 `f6550c8e3502eb349029db92c52cb6bbbef32563c779625ec2050bed6f961e28`；update.json 52/2.31.1；下载页 AI 板块文案补充「知识库引用默认折叠」；备份 `/root/fitlog-backup-20270102-192942/`；GitHub tag `v2.31.1` + Release。

## V2.31.0（versionCode 51，2027-01-02 已发布）：饮水动画回归 + 一键达标 + 插件底部按钮避让系统导航栏 + 移除固化纠偏清单（按反馈）

- **饮水动画回归**：V2.30.x G1.3 半高化时删掉了纯 Canvas 水杯，只留静态水滴图标；本版恢复 `WaterCupCanvas`（水位渐变、波浪流动、+250/+500 时的下落水滴与涟漪），`levelAnim`/`wavePhase`/`dropProgress` 三个 Animatable 接回饮水卡，水位随饮水平滑上升。
- **饮水「一键达标」**：未达标时显示「一键达标 · 补 X ml」，点按补到今日目标（含肌酸上调目标），带底部可撤销 snackbar；达标后隐藏按钮并显示「已达标」。保留 −250 / +一杯 250ml / +500。
- **修复练前状态自检 / 经期跟踪等插件全屏页底部被系统导航栏遮挡**：`PluginScreenHost` 的 edge-to-edge Dialog 内 Compose `WindowInsets.navigationBars` 与 dialog 自身 `getRootWindowInsets` 在模拟器/部分机型上返回 0，导致固定底部保存栏压在 3 键导航栏后面；改为优先读取宿主 Activity 窗口的真实 navigationBars inset（横屏导航栏在侧边时不加底部）、其次 dialog inset、最后资源兜底，并对内容 Box 统一 `padding(bottom = inset)`。实测经期与周期、练前状态自检滚动到底后保存按钮均完整位于 126px 系统三键导航栏上方。
- **移除固化多年的「阶段纠偏清单」**：删除 `HistoryReviewScreen` 中 baseline 专用的「新手科普 · 阶段纠偏清单」写死清单卡片与 `SeedData.FIXES`；复盘页只保留基于本机真实数据的「你的数据洞察」，并新增「问 AI 教练 · 个性化阶段纠偏」入口（按近 28 天训练/饮食/体测记录生成调整方案）。
- 测试：双 Flavor 单测各 277 项 0 失败；owner 22,276,087 字节 sha256 `5740b5b1f57073f81d85a43d46f21346882896cffd6ed50f4054bab70dbf3be8`，friend 22,292,495 字节 sha256 `ad7b862fa6e485dd217f2f2176447373f713124c09fcd60a75db3912b706c9cc`；update.json 51/2.31.0；下载页更新文案（饮水动画/一键达标/个性化复盘/插件底部避让）与图片（替换 34-cycle-tracker.jpg，新增 40/41/42），公网逐图校验；备份 `/root/fitlog-backup-20270102-191535/`；GitHub tag `v2.31.0` + Release。

## V2.30.1（versionCode 50，2027-01-02 已发布）：动作库 / 肌肉地图入口显眼修正（按反馈）

- 用户反馈 V2.30.0 合并后找肌肉地图不方便、入口控件不明显：在 `TrainScreen` 动作库顶部固定显眼的 `SegmentedControl("动作列表" | "肌肉地图 · 按肌群找")`，不再把肌肉地图入口放在列表内的小卡片里；肌肉地图页顶部提示「点选人体肌肉或下方肌群列表…随时可点上方动作列表切回」；肌肉地图体验与紧凑列表头部（本次已有 X 个动作 + 加入：仅本次/同步模板）保留。
- 测试：双 Flavor 单测各 277 项 0 失败；owner 22,276,091 字节 sha256 `7e9b0f638b13241cb4c3d68f37ac4755a443427074a236ec4cd530db30a05666`，friend 22,276,111 字节 sha256 `a2dc3ce65e823d971ae251e3069271033bbaf7fca4606b00d87c8513ab1dcf60`；公网 update.json 50/2.30.1、APK HEAD 200；下载页替换 15-exercise-library.jpg 与 14-muscle-map.jpg 并更新文案；备份 `/root/fitlog-backup-20270102-173701/`；GitHub tag `v2.30.1` + Release。

## V2.30.0（versionCode 49，2027-01-02 已发布）：知识库 v11 大扩充 + 模糊搜索升级 + 动作库与肌肉地图合并 + 月历格子修复 + 服务端 AI 每日 ¥50 硬上限

- **知识库扩充（随包 v11 1430 条全部 reviewed / 服务端 v12 签名 3,403,175 字节 sha256 `b5d081f8dd08f2d8954e2c85d5d72c6722db775f72f8e5c7700ce36f1a697026`）**：
  - 42 条原有训练计划全部重写为 7 段式结构化长文（适合谁/每周怎么排/每次练什么/怎么加重/卡住减载/饮食恢复/注意与常见错误），计划均长 565 字、最短 429 字（原 120~300 字）。
  - 新增 18 套体系计划：Phrak's Greyskull LP、5/3/1 for Beginners、Candito 6-Week、Lyle Generic Bulking、Strong Curves、Thinner Leaner Stronger、囚徒健身六艺十式、徒手极简、久坐上班族 3 天、居家无器械 10 分钟、八段锦 8 式、挪威 4×4、Hal Higdon 5K/10K、新手半马 12 周、MAF 180、女性 28 天周期友好、中老年肌少症预防 2 天；训练计划共 63 条。
  - 新增 13 篇体系长文指南（`guide_*`，平均 793 字）：增肌 12~24 周、减脂全流程、热量宏量计算、蛋白质完全指南、力量举 12 周周期化、家庭健身房、跑步 0→半马 24 周、女性力量与周期、循证补剂清单、疼痛红绿灯、新手 12 周、40+ 健康、每周 2 天最大化。
  - 61 条核心短条目（营养/训练原则/补剂/伤病/动作要领）追加【补充】实操与安全细节，补齐来源/证据/风险/禁忌。
- **模糊搜索升级（KnowledgePack.kt）**：新增拼音缩写与英文别名（wt/bench/squat/deadlift/creatine/deload/rir/1rm/ppl/sbd 等）；2 字单次查询按同首字关键词纠错（卧退→卧推、深尊→深蹲），3~4 字短词按标题/关键词窗口编辑距离 ≤1，英文拼写容错（creatnie→creatine）；长句不做 bigram 模糊避免误召回（量子纠缠火箭发动机仍为空）；同义词只加分、覆盖度只计核心词；查询标题包含于查询时 +8 精确标题加权；搜索框提示更新。黄金 RAG 集 100% 通过。新增 KnowledgePackTest 用例（18 新计划、13 指南、模糊搜索）。
- **动作库与肌肉地图合并（不涉及示意图重绘）**：TrainScreen 动作库单页化——去掉「动作列表/肌肉地图」二级 Tab；搜索下常驻「按肌群找动作 · 人体肌肉地图」入口卡；顶部压缩为一行「本次已有 X 个动作」+「加入：仅本次/同步模板」切换 + 一行说明；肌肉地图页顶部加「‹ 返回动作库列表」；ExerciseLibraryView 新增 `muscleMapEntry` 插槽。
- **训练月历格子修复（用户反馈）**：日期/容量/首个计划短标签固定三行 68dp 布局，不再裁切标签；一日多练显示「1.8k×2」。
- **服务端 DeepSeek 每日上限**：`gateway.py` 将 GLOBAL_DAILY_BUDGET_YUAN 强制 clamp ≤50（当前日 ¥50/月 ¥500/单安装 ¥0.50/每日 150 次/输出 ≤1600 tokens）；/health 返回 global_daily_budget_fen=50.0、global_monthly_budget_fen=500.0；/v1/trial/status 返回 public_daily（budget/used/remaining）；超额提示写明每日 ¥50/每月 ¥500；网关备份 `/root/fitlog-backup-20270102-165944/gateway/`，重启后 active。今日已用约 ¥0.11。
- 测试：双 Flavor 单测各 277 项 0 失败；owner 22,292,475 字节 sha256 `2301b6c95b072d18b7fb94bff1be17501428223cf0eaeb59f58dc892da78a8fa`，friend 22,292,495 字节 sha256 `dfc531baf14f90942cc5c8f361c35193398348fc3b98133a522e0fdc1ac6229b`；公网 update.json 49/2.30.0、APK HEAD 200、3 张更新图 SHA 一致；备份 `/root/fitlog-backup-20270102-171842/`；GitHub tag `v2.30.0` + Release。实机验证知识中心「已更新 · v12 · 1430 条 · 服务器签名校验通过」。
- 暂缓：动作库示意图/画风重绘；Onboarding 3 步向导（用户认可旧引导）；知识库逐条临床专家复核（本轮为 AI 自审 + 可靠公开来源整理）。

## V2.29.0（versionCode 48，2027-01-02 已发布）：热力图合并 + AI 回答结构化 + 训练/动作详情提效 + 历史月历明细 + 动效/横屏/字号 + 下载页同步更新

- 用户反馈「坚持打卡热力图和训练热力图重复太多应合并，今天/昨天不用了」：`ContributionHeatmap.kt` 重写为单卡片——三模式（综合活跃/训练数据/饮食打卡）同时作用于格子与本周条；13 周铺满；「看近 26 周」在同一卡片内原地扩展为可横向滚动、初始停在最新周的 26 周网格；删除旧展开视图（全屏式热力图）与今天/昨天 chips，仅保留融合的本周条；`heatLevel` 统一阈值；标记本周条在综合模式下显示 练/餐/卡、训练显示组数、饮食显示餐数。
- AI 回答结构化：`AiCoachEngine.splitCoachSections` + `structureCoachAnswer`（结论≤3 行、要点去编号为 •、证据行与【…】段落折叠）；普通回答渲染结论+要点+默认折叠「依据与参考」；课表方案回答把离线 RAG/个性化饮食建议折叠到「依据与补充」；不新增/不编造来源；3 项单测。
- 训练专注模式：顶部一行「训练名 + 完成 x/y 组 · 容量 X kg · 计时」，删除列表首项容量汇总卡与「返回清单」链接；计划备注收进顶部一行。`ExerciseDetailDialog` 顶部新增四圆钮（视频/肌群/进步曲线/加入本次|加入训练），`BringIntoViewRequester` 平滑滚到对应区块，`@OptIn(ExperimentalFoundationApi)`。
- 历史月历明细：`HistoryCalendarEngine`（shortPlanTag 支持 P1-腿→腿、shortVolume 9.8k/1.3w、month 按日聚合容量/组数/多标签/sessionIds，支持 excludeSeed）；`HistoryReviewScreen` 新增「列表 / 月历明细」切换、月份翻页、日期摘要与「列表查看 ›」自动展开；2 项单测。
- 动效/横屏/字号：`FitMotion`（140/180/240ms）+ MainActivity 页面转场接入；修复 `.fillMaxSize().widthIn(max=680.dp)` 在横屏不生效（改为 `.widthIn(max=680.dp).fillMaxSize()`，实测横屏居中限宽）；AI 悬浮按钮加 `navigationBars.getRight(density, layoutDirection)` 横向安全区；全 UI 清理 10/10.5sp→11sp 并把 onSurfaceVariant 0.65~0.8 透明度改实色（7 文件 21 行）。
- 下载页同步：`server/web/index.html` 文案更新（热力图合并/26 周、AI 回答结构、部位恢复、热量口径、经期 2.1、练前状态自检、插件卸载在插件市场→已安装、主题安全网、四圆钮、月历明细；去掉「公共额度」「百度」）；product-images 替换 6 张旧图（01/02/03/05/24/34）+ 新增 5 张（35 汇报恢复、36 历史月历、37 动作详情四圆钮、38 热量口径、39 26 周热力图）；版本号/大小/SHA 同步 2.29.0；公网逐图校验 SHA 通过。
- 测试：双 Flavor 单测各 276 项 0 失败；owner 22,207,763 字节 sha256 `5cbfc543778feb3408f973673a59f9e6f401a0debe80bab708836ea6a43fa41a`，friend 22,207,787 字节 sha256 `a90cd62f7b15b5e403c203ace861c4c2d40c848f60dfbd39d78e19d6d381d571`；公网 update.json 48/2.29.0、APK HEAD 200；备份 `/root/fitlog-backup-20270102-165319/`；GitHub tag `v2.29.0` + Release。
- 仍暂缓（按用户意见）：动作库插图/画风重制、动作库与肌肉地图合并（动作库先不管）；Onboarding 3 步向导（用户认可旧引导）；知识库逐条临床专家复核（人工/素材项）。
- 实机：首页 13 周与 26 周原地切换、我的、饮食+热量口径、训练、汇报部位恢复（胸部恢复中还需约27h/肩部、肱三头恢复中）、历史月历（1.1k/上肢推/今天描边）、动作详情四圆钮、经期 2.1、插件市场均已截图。

## V2.28.0（versionCode 47，2027-01-02 已发布）：AI 去技术化收尾 + 界面残留 emoji 清理

- AI 私教：课表方案气泡 `TagPill` 不再拼接 `aiModel`（原会显示 deepseek-flash 等），只显示「AI 私教 / 本机规则引擎」。
- emoji 清理：CommonUi 播放/暂停去掉 ▶/❚❚；DietScreen「✍ 手动记一餐」→「手动记一餐」、去掉手表符号；HomeScreen 手表卡标题去 ⌚；FitnessAcademyView 课程列表不用 ⏳⏱⚖⚡ 而用 accentSoft 圆角方块+章节首字，禁忌文案去 ⚠；HistoryReviewScreen 心率去 ❤；Settings 提醒编辑「✎」→「· 修改」、备份提示去 ☰；TrainScreen 计时「⏱」→「已练」、休息「⏱/✎」→「· 改」；KnowledgePackTab 纠错去 ✎；CycleTracker 排卵阶段去 ⚡；FeedbackDialog 成功页 ✅→CheckCircle 图标；AiMemory/FoodAi/PluginMarket/PluginDevTool/课程禁忌 ⚠→「注意：」。保留 ✓/✕ 单色功能符号。
- 测试：双 Flavor 单测各 271 项 0 失败；owner 22,191,379 字节 sha256 `395c2eec3370e50cb8f6361719ffffffb71522d8c711d6c80a38e1cf810f20f9`，friend 22,191,403 字节 sha256 `69b26dc935a22f0f60c29649afaeacf93ec009b5f447e1b1934f4141e22e2580`；公网 update.json 47/2.28.0、APK HEAD 200；备份 `/root/fitlog-backup-20270102-163034/`；GitHub tag `v2.28.0` + Release。
- 仍待后续：AI 回答结构化（结论+要点+折叠依据+行动卡）、训练页/动作详情提效、历史月历明细视图、逐屏字号/对比度复核、Onboarding 3 步（用户暂认可旧引导）、动效/全页面横屏、动作库与肌肉地图合并（动作库暂不管）；动作库插图等用户确认画风；知识库逐条临床复核仍人工。

## V2.27.0（versionCode 46，2027-01-02 已发布）：热力图铺满与月份修复 + 部位恢复 + 热量口径 + 海报/空态 + 插件主题安全网

- 用户反馈：热力图月份被裁、右侧留白。修复：13 周格子按卡片宽度自适应铺满（`BoxWithConstraints` 计算 14~30dp cell，20dp 星期列 + 3dp gap），月份标签用 `wrapContentSize(unbounded)` 完整显示；本周 7 天条仍在卡内；AI 悬浮按钮默认回到右下（导航栏上方）保持可拖动。
- 竞对学习 P0/P1 落地（动作库插图不管）：
  - **部位恢复（估算）**：`core/RecoveryEngine.kt` 纯 JVM + 5 项单测。10 肌群（胸/背/腿前/腿后/臀/肩/肱二头/肱三头/小腿/核心）；大肌群 48~72h、小肌群 24~48h；按最近一次非 `fromSeed` 训练估算，优先 lib `muscles`、回退动作名关键词；汇报页两列卡片（恢复中/可训练/未练 + 上次日期 + 还需小时），点击弹窗显示窗口、预计可训练时间与免责说明。
  - **热量透明化**：饮食热量卡新增状态词（今天还没记餐 / 还差 X kcal 达标 / 已基本达标 / 已超出 X）和折叠「热量口径」（训练日/休息日目标区间+当前预设、BMR、活动消耗来源（手动/HC/计步/无）、TEF≈已吃 10%、保底不低于 BMR）。
  - **打卡/海报**：海报配色改带名称色卡（语义不变）；本周无数据置灰「生成本周海报」并说明；空态改海报骨架预览。
  - **插件主题安全网**：`core/plugin/PluginThemeSanitizer.kt` 白名单 14 token + 对比度三级回退（基础前景→自动黑白文字→整对回退；Hero 白字≥4.5）；5 套内置主题零回退；`FitPalettes.fromPluginTheme` 已接入；新增 6 项单测（含恶意全白主题）。
- 测试：双 Flavor 单测各 271 项 0 失败；owner 22,191,383 字节 sha256 `eb7ca052b8a2cb0c68f3e8aae3261d2895892b738189b7618fbfe8dfb2625753`，friend 22,191,403 字节 sha256 `462f42e4a7e106983276eea311c26ef337ce9b75ed42c7357e11fd645cd9af87`；公网 update.json 46/2.27.0、APK HEAD 200；备份 `/root/fitlog-backup-20270102-162617/`；GitHub tag `v2.27.0` + Release。
- 仍未完成（后续）：AI 回答结构化（结论+要点+折叠依据）、训练页/动作详情提效、历史月历明细视图、残留 emoji、逐屏字号/对比度复核、Onboarding 3 步向导（用户暂认可旧引导）、动效/横屏、动作库与肌肉地图合并（动作库暂不管）；动作库插图等用户确认画风；知识库临床逐条复核仍人工。

## V2.26.0（versionCode 45，2027-01-02 已发布）：首页热力图回归 + 可拖动 AI 按钮 + 底部引导升级 + 插件管理收敛 + 默认绿色主题回调

- 用户反馈驱动：热力图回首页主视觉；AI 悬浮标不能拖动且压住底部 home；旧版首页底部引导其实不错；插件卸载别放在「打开」左边易误点；V2.25 暖黄纸面不如以前的绿色主题好看。全部按此调整。
- 首页：问候 → 深色训练 Hero → 近 13 周训练热力图（7×13 贡献格、今天/选中描边、点格看/补记、完整热力图 26 周 + 三模式筛选、**旧版 7 天周条融合为卡片内“本周”7 天条（练/餐/卡标记、今天高亮），无需点击切换**）→ 今日饮食/身体概览 → 插件卡 → AI 洞察默认折叠 → 补全提示精简一行 → 手表/健康 → **底部引导**（恢复旧版工具箱/插件市场/知识中心/AI 识菜四入口 + 新手 3 步可勾选清单，完成后自动只留快捷入口）。
- AI 悬浮按钮：`BoxWithConstraints` 内可四向拖动、松手吸附左右边并写入 `coach_bubble_x/coach_bubble_y2`；范围限制在状态栏下、底部导航栏（80dp+navigationBars）上；默认 y=0.66 落在热力图卡右侧空白（实测 [965,1250][1018,1303]），可拖到最下 [965,1831][1018,1884] 仍不压导航；实测拖到 [965,951][1018,1004] 不触发点击。
- 插件管理：我的已装卡片只留「打开 ›」+ 右上「去插件市场管理 ›」；工具与插件行只留「打开」并提示去插件市场已安装停用/卸载；插件市场打开与卸载间距 14dp；设置中心去重「外观与主题」行、去独立插件页、统一「插件与工具」；插件全屏页 `widthIn(max=640.dp)` 居中。
- 饮食：无餐三入口平级（AI 识菜/手动记/搭配库），有餐主推 AI 识别，无餐不显示洞察墙。反馈弹窗：隐私说明折叠为「会发送什么？安全吗？」+ 单主按钮。设置中心 8 个菜单行换线性图标并去术语；主题新增 info/warn/danger token。
- 默认主题回调：`cream` 恢复「极简白墨」#F5F6F8/#17191F/#10B981，「dark」恢复「暗夜荧光」；V2.25 暖纸配色保留为第 6 套可选皮肤 `warm`「暖墨手帐」；热力图空格改跟随 `palette.surfaceAlt`。
- 评测补充：`docs/COMPETITOR_CN_TRIPLE_DEEP_DIVE_2027-01.md`（训记/魔训/练练健身三款深度评审，官方 App Store 截图+元数据 5/6/5 张逐张比对，含 16 维对比与 P0/P1/P2；如实标注未实机/未取得项）。实机登录尝试：训记仅微信或用户名+密码（无手机号/验证码）；练练 KeepStrong 仅微信/Google（无手机号入口）。
- 测试：双 Flavor 单测各 260 项 0 失败；owner 22,174,995 字节 sha256 `9b64af2a7cff0b5e949a5bc338ba7ac3ec7b0a12ed4c7c4b6793087f41153050`，friend 22,175,019 字节 sha256 `691b45eddeb36441dc96ee6a9d65c51f8bbfc18f18eb7394b477f6d981fdfdd0`；公网 update.json 45/2.26.0、APK HEAD 200、index.html 校验；备份 `/root/fitlog-backup-20270102-161323/`；GitHub tag `v2.26.0` + Release。
- 仍未完成（UI/UX 复评 P1/P2 与素材项）：全 App 逐屏字号/对比度复核、AI 回答结构化、打卡空态、Onboarding 3 步向导（用户暂认可旧引导）、动作库与肌肉地图合并、emoji 残留、插件皮肤白名单、动效与全页面横屏；动作库插图等用户确认画风；三件套竞对建议（部位恢复、热量区间+口径、AI 计划统一预览页、训练页提效、月历明细视图）待后续版本落地。

## V2.25.0（versionCode 44，2027-01-02 已发布）：「暖墨手帐」设计语言 + 经期 2.1 + 练前状态自检重做 + 插件卸载入口 + AI 去技术化

- 第三方全 App UI/UX 复评（V2.24.0 实机 30 张截图）交付：`docs/UI_UX_DESIGN_REVIEW_AND_STYLE_GUIDE_2027-01.md`（综合 5.4/10；风格定为「暖墨手帐 Warm Ink Journal」；P0：全局底部安全区、经期 2.1、AI 去技术化、AI 把手不遮挡、插件就近管理、导航收敛）。实机确认经期保存按钮被系统导航栏拦截；卸载只在市场最深层。
- 本版已落地：默认浅色/暗色按指南 token 重定（暖纸 #F7F5F0 / 墨黑 #1B1D21 / 翡翠绿 #0B7A5C；夜墨 #111312）；卡片统一描边、标签胶囊；`PluginScreenHost` 全屏页补导航栏底部安全区；经期页固定底部保存栏、统计卡、易孕期时间轴+排卵日/易孕期日期、经量 5 档、症状扩展两行、体温说明、按次历史摘要+编辑、修复 dirty 误报、日期确认；「练前状态自检」专用界面（0~10 分 + 4 档建议 + 红旗停训就医 + 本地日志/历史，`PrecheckEngine`+`V2250PrecheckTest`）；我的/工具与插件行内「卸载」+确认弹窗；AI 顶栏/欢迎语去 ¥/模型名/Key，RAG 引用规则不再输出方括号 ID；悬浮把手改为右下角 48dp 圆形入口。
- 评测补充：`COMPETITOR_ONLINE_FEATURES_2027-01.md`（联网竞对：openGym 支持简体中文 UI；练练 KeepStrong 登录墙；Strong/MFP/NRC 无游客；训记需登录；Keep 仅 v7a）；训记经期跟踪由官方 App Store 更新日志确认（「经期趋势分析…经期记录（免费）…结合身体节律安排训练」），此前实机被微信登录墙所阻未看到，已写入风格指南 E 节。
- 测试：双 Flavor 单测各 260 项 0 失败；owner 22,158,611 字节 sha256 `b78b3ca9a366ee753235d22fc30f73a9eab65ca184174b4cfb5da225fe6566e4`，friend 22,158,635 字节 sha256 `b30bdb45…`；公网 update.json 44/2.25.0、APK HEAD 200；备份 `/root/fitlog-backup-20270102-154532/`；GitHub tag `v2.25.0` + Release。
- 仍未完成（风格指南 P0/P1）：训练 7 个二级 Tab 与插件五入口收敛、动作库/肌肉地图合并、首页/饮食洞察卡折叠与三入口平级、AI 回答结构化（结论+要点+折叠依据）、打卡空态与配色命名、反馈弹窗精简、Onboarding 3 步向导、全 App emoji→Material Symbols 替换、插件系皮肤白名单/对比度回退、横屏适配；动作库插图仍等用户确认画风。

## V2.24.0（versionCode 43，2027-01-02 已发布）：知识库自审校订 v9（随包）/ v10（服务端签名）+ V2.23.0 全部内容

- 知识库 v9：1398 条（+3），2,717,041 字节 sha256 `c57502c7…`；全部 reviewed；383 条原有知识补齐证据等级/来源/风险/禁忌/适用人群，897 条开源动作库完成字段与内容校对；修正感冒训练/DOMS 就医红线；新增 kb2_breathing_rhythm、kb2_gym_reentry_after_break、in_menstrual_red_flags；KnowledgePackTest 断言全部 reviewed 与元数据完整；RAG 92 题与负例通过。
- 服务端签名包 v10：1399 条，3,193,766 字节 sha256 `a2a9be19…`，ECDSA 验签通过，已部署（备份 `/root/fitlog-knowledge-backup-20270102-152120/`），公网 manifest/pack v10 验证通过。
- 联网竞对补充：`docs/COMPETITOR_ONLINE_FEATURES_2027-01.md`（练练健身 KeepStrong 登录墙、Strong/MFP/NRC 无游客、训记需登录、openGym 无登录且**支持简体中文 UI**（纠正先前漏判）、Keep 仅 v7a；FitLog 联网反馈带图成功、AI 公共额度可用）。测试反馈 `[eval-test]` 已从服务器清理。
- 安装包：owner 22,125,843 字节 sha256 `32f02c893c5a682f34b67877bc0d1fd4f5a9bdf6fea3fa4130581043a55cfdbc`；friend 22,125,867 字节 sha256 `dd344d2461c489cfd92ba6dee629512c2e98fb6a02e3cced0f1710fdd11b50eb`；公网 update.json 43/2.24.0、APK HEAD 200；备份 `/root/fitlog-backup-20270102-152400/`；GitHub tag `v2.24.0` + Release。

## V2.23.0（versionCode 42，2027-01-02 已发布）：补齐剩余待办（编辑器高级参数、经期按次归档、AI 越界拒绝、插件吊销定期校验、emoji 清理）

- 训练日编辑器「高级参数 开/关」（简明默认：组数/休息/次数/重量；高级显示最多次数、加重步长、记录方式、备注）；训练页有草稿时隐藏入门说明。
- 经期按次归档：`CyclePeriodLog` + `CycleTrackerData.periodLogs`，保存时归档当前经期详情（最多 24 条仅本机）。
- AI 计划越界改为拒绝（组数/次数/时长/重量/休息/距离），离线 Harness 更新为「越界即拒绝」；插件吊销前台每 6 小时最多刷新一次；UI 移除 86 处装饰性 emoji。
- 双 Flavor 单测各 257 项 0 失败；owner 22,110,791 字节 sha256 `fca6e813a990221e2ca52c2b035e2754ac4b7ccb6bd1738cc752c5552ca05d15`，friend 22,110,811 字节 sha256 `0be3719a…`；公网 update.json 42/2.23.0、APK HEAD 200、页面 200；备份 `/root/fitlog-backup-20270102-151533/`；GitHub tag `v2.23.0` + Release。
- 仍需人工/环境：知识库未审核内容逐条审核（未批量删除以免破坏 RAG）、动作详情自有视频素材、官网旧截图重拍、设置页精修；模拟器 Wi-Fi 已可开启（`adb shell svc wifi enable` 后 wlan0 连接 AndroidWifi 可上网），联网竞对功能补充由子代理进行中（`docs/COMPETITOR_ONLINE_FEATURES_2027-01.md`）。

## V2.22.0（versionCode 41，2027-01-02 已发布）：经期插件 2.0 + 首页/训练页减负 + 肌肉地图 + 插件去术语 + 可访问性/健康数据

- 经期 2.0：`CycleTrackerData` 新增 periodEndDate/isOngoing/flow/symptoms/temperatureC/medication/notes；`CycleTrackerEngine` 新增 effectivePeriodLength、预测区间 earliest/latest、confidence、periodOngoing、phaseAdvice；`CycleTrackerScreen` 新增结束日/经期中/经量/症状/体温/用药/备注折叠区、预测区间与置信度展示、「预测怎么算」说明、自动按症状给建议；`V2220CycleV2Test` 3 项。
- 首页/训练页：洞察卡后移/训练页有草稿时不显示重复卡 + 底部 96dp 留白。
- 肌肉地图：选中自动滚动、细分束「未细分」与回退说明、深层无动作提示、热区偏移容错、未选中对比度。
- 插件详情去技术术语、官方隐藏举报；标题去 emoji；全局 218 处小字 11~11.5sp；Health Connect 睡眠重叠区间合并、心率时间加权。
- 测试：各 257 项 0 失败；owner 22,110,791 字节 sha256 `1a78f10b…`、friend 22,110,811 字节 sha256 `d14bccbb…`；公网 update.json 41/2.22.0；备份 `/root/fitlog-backup-20270102-150316/`；GitHub tag `v2.22.0` + Release。
- 总评审与交接：`docs/EVALUATION_MASTER_AND_HANDOVER_2027-01.md`；竞对补充（openGym 与国产竞对可得性）见 `docs/COMPETITOR_HANDS_ON_EVALUATION_CN_2027-01.md`。

## V2.21.1（versionCode 40，2027-01-02 已发布）：竞对实机评估后的准确性快修

- 第三方子代理在模拟器实机评估 FitLog V2.20.0 与竞品（Period Calendar 实机；Strong/JEFIT/MyFitnessPal/Nike Run Club 因无网络卡在首启登录墙；Clue/Lifesum ARM-only 装不上），报告 `docs/COMPETITOR_HANDS_ON_EVALUATION_2027-01.md` + 36 张截图（本地目录，不入公开仓库）。
- 本版修复：饮食页预算与 AI 饮食卡目标统一（same settings targets）；未填偏好/过敏提示；AI 报错页真实可点的「用离线规则回答」并修正误导文案；反馈网络错误友好文案；肌肉地图选中显示「已选：肌名 · N 个动作」、轮廓按钮动作命名、器械提示去掉「深蹲」错文；工具与插件命名/我的页文案。
- 测试：双 Flavor 各 254 项 0 失败；模拟器覆盖安装 V2.21.1 实测 AI 饮食卡 1750/93 与预算一致、AI 识菜「这餐是」餐次选择与提示正常。
- 发布：owner 22,094,407 字节 sha256 `ffae09a3960f9099653267b1d6e07d1cd4ebaef4cc58fc643556e4955777ed67`；friend 22,094,427 字节 sha256 `923b30a5202d2eb751445f8bb9d8169028645f5fa0ad1d84a03a00fd47630905`；公网 update.json 40/2.21.1/22,094,407/sha `ffae09a3…`、APK HEAD 200、页面 61,341 字节；备份 `/root/fitlog-backup-20270102-144854/`；GitHub tag `v2.21.1` + Release。
- 依据评测仍待后续：经期插件 2.0（结束日/经量/症状/体温/用药/备注、区间预测、数据不足与算法说明页、阶段建议按症状分层）；首页/训练页洞察卡与主卡重复、训练页底栏遮挡；肌肉地图细分束回退计数虚高与前锯肌 0、热区扩大；动作详情站内教学、海报 loading、插件详情去开发者术语；官网旧截图重拍；全局小字号/热区、编辑器简明/高级、emoji→图标、设置页去重；Health Connect 睡眠去重/心率加权、AI 计划越界拒绝、插件吊销定期校验、未审核知识清理。动作库插图等用户确认画风。

## V2.21.0（versionCode 39，2027-01-02）：补齐上一轮评审待办 + AI 识菜餐次上下文 + 经期专业预测 + 离线私教画像化

- **AI 识菜更原生**：餐次可选（早餐/午餐/晚餐/加餐，纯标签，不再写死 08:00 等时间；`SeedData` 默认标签与 `LogicV2.normalize` 清理旧标签），默认按时段预选并与入账餐次同步；`SmartFoodAnalyzer.analyze()` 新增 `mealSlotLabel`/`priorMealsText`，把当天已记录餐食的文字摘要（不含旧照片）带入 system prompt，要求只统计本次这餐、不重复计入既往、不得虚构；面板可展开查看将发送的摘要。
- **经期更专业**：`CycleTrackerEngine` 用历史开始日间隔平均周期预测，输出参与周期数/波动天数/是否不规律；波动 ≥9 天或间隔越界时提示可靠性低、不建议避孕/重要安排并建议咨询医生；UI 预测依据卡、DatePicker（限今天及以前）、未保存离开确认、避孕/就医免责说明、阶段配色对比度（`#B45309` 等）；原有 2 日期测试兼容。
- **离线私教画像化**：`CoachOfflinePlanner` 读取 `weeklyDays`/`trainingPlace`/`goalTypes`/`trainingLevel`/`injuryNote`：2 天全身、3 天新手全身/有基础 PPL、4 天四分化、≥5 天 PPL+全身 4 套轮换；徒手/居家避开器械；膝/腰/肩/腕伤病自动避开高风险动作并提示咨询；问题中的明确指令优先；`AiCoachEngine` 传 `state.userProfile`。
- **UI/隐私/可访问性**：首页热力图默认近 7 天条 + 展开完整热力图、移除四宫格；AI 私教空态只留问候 + 3 个建议、证据面板对话后显示、9~10sp 小字提到 11sp；海报弹窗单一主按钮 + 提示移出图片 + 微信次级按钮去绿；AI 发送确认逐项列明字段与撤回方式；备份包提示改为「仍含个人与健康数据，请勿公开分享」；下载页灯箱 aria-modal/焦点循环/关闭还原；RAG 新增越界负例测试。
- **测试**：新增 `V2201ProfileAndCycleTest` 6 项（画像排课、伤病约束、经期历史平均/不规律、餐次标签无时间、识菜上下文）+ RAG 负例 1 项；双 Flavor 单测各 **254 项 0 失败**；`assembleOwnerRelease`/`assembleFriendRelease` 成功。
- **安装包**：owner 22,077,963 字节 sha256 `a99494f9e72db52bb97fc889eacbdae0f93fe4c5cfd445aa60401bd9fc39b941`；friend 22,077,983 字节 sha256 `f8b83e7e709c0137a7926d45068e45275ea35eaf938f4a2fd76ef67c495789ab`。
- **发布（2027-01-02）**：公网 update.json 39/2.21.0/22,077,963/sha `a99494f9…`、APK HEAD 200、页面 61,341 字节；服务器备份 `/root/fitlog-backup-20270102-144131/`；GitHub tag `v2.21.0` + Release。
- **剩余待办（V2.22 计划）**：全局小字号/触控热区全面批改、训练日编辑器简明/高级模式与训练页首屏组输入、emoji→Material 图标与硬编码色收敛、官网旧截图重拍（02/05/09/10）、设置页去重、Health Connect 睡眠去重/心率加权、AI 计划越界拒绝而非 clamp、插件吊销定期校验、知识库未审核内容清理；动作库插图等待用户确认画风。

## 已发布里程碑：V2.20.0（versionCode 38，2027-01-02 已部署服务器并同步 GitHub）

- 插件入口升级（见 `docs/PLUGIN_IA_AND_ROADMAP_2027-01.md`）：`PluginEntries` + `PluginScreenHost`、工具箱「工具与插件」、我的页「已装功能插件」条与 MainActivity `plugin` overlay 路由、插件市场统一 host、安装 toast 提示；模拟器走查通过。
- 训练历史周统计修复：`ProactiveInsightEngine.realHistory`、`InsightEngine.build`、`TrainingInsights.buildCoachEvidence` 不再排除 `fromSeed=true` 的「基线导入」历史；与 `LogicV2.weeklySummary`、首页卡片、AI 上下文口径一致；新增 `V2191HistoryStatsConsistencyTest`（3 项），更新 `InsightEngineTest`/`TrainingInsightsTest` 预期。
- 问题反馈图片：App `FeedbackDialog` 支持最多 3 张截图（`FeedbackImagePrep` 压缩/EXIF/去元数据）+ `FeedbackClient.images`；网关 `/v1/feedback` 支持 `images`（3 张 / 单张解码 ≤2.5MB / 总计 ≤6MB / JPG/PNG/WebP 魔数校验）保存至 `feedback_images/`，`feedback.images` 列自动迁移；nginx `/ai-gateway/` body 上限 10m；下载页反馈表单支持图片压缩/预览/移除。
- 验证：双 Flavor 单测各 248 项 0 失败；本地网关图片测试与公网图片反馈（返回 images:1）通过并清理测试数据；公网 update.json 38/2.20.0/22,061,579/sha `a83a4cd2…`、APK HEAD 200、页面 60,440 字节。
- 服务端备份：网关 `/root/fitlog-gateway-backup-20270102-feedbackimg/`、nginx `/root/fitlog-nginx-backup-20270102-feedbackimg`、网页/APK `/root/fitlog-backup-20270102-142415/`。
- 动作库插图继续暂停，等用户确认画风；发版后启动第三方子代理竞对实机对比评估。

## 本地下一批（V2.19.0 开发中，未发版）：知识库 v8 + 向量化混合 RAG + 新手计划引导 + 专业个性化饮食

- **知识库扩容（v8 / 服务端 v9）**：新增 `训练计划` 主题 42 条（Starting Strength、StrongLifts 5x5、Greyskull LP、Ivysaur 4-4-8、GZCLP、Texas Method、Madcow 5x5、Candito、Reddit PPL、PPL 6/3 天、PHUL、PHAT、5/3/1、BBB、nSuns、Arnold Blueprint、Golden Six、Bro Split、上下肢四分化、Jeff Nippard、全身三练、推拉两分化、徒手 RR、Hybrid Calisthenics、居家哑铃/弹力带/固定器械、7 分钟、Tabata、Simple&Sinister、Couch to 5K、女性臀腿三练、Smolov、Sheiko、DC、Mentzer 等经典体系原创摘要 + 来源/风险/禁忌，另 5 条新手选计划/重量/分化/减脂/增肌指南）；随包 v8 1,395 条 2,371,105 字节 sha256 `e2b59c23…`；`KnowledgePackTest` 更新 version=8/主题含训练计划/plan≥40；服务端签名包 v9 1,396 条 2,775,475 字节 sha256 `b8751d8d…`，已部署 `/fitlog/knowledge/`，备份 `/root/fitlog-knowledge-backup-20270102-134742/`。
- **向量化混合 RAG**：`KnowledgePack.kt` 新增 384 维 hashed char n-gram 离线向量（标题/关键词/主题/摘要/keyPoints/正文/来源加权 L2 归一化）、`vectorSearch()` 与 `search()` 混合余弦（vector-only 阈值 0.42；去除噪声 unigram）；同义词补齐推拉腿/PPL/三分化/上下肢/四分化/五分化/新手/居家/宿舍/5x5/531/Tabata/跑步/经期/饮食/外卖等；`AiCoachEngine.buildRagQuery` 按问题意图附加画像提示词，`AiCoachScreen` Top-6 RAG 注入。
- **新手计划引导**：`ai_coach_skill.md` 新增新手选择路径（2 天推拉/3 天全身或 PPL/4 天上下肢/5~6 天 PHAT/PPL/居家徒手/哑铃/减脂力量+有氧）、缺信息时先给假设 + 可点选项、动作/组数/RIR/加重/减载标准，要求引用 RAG 计划标题并用 add_plans 生成 1~4 套真实 libId 课表。
- **专业个性化饮食**：新增 `core/DietCoachEngine.kt`（目标/BMR/TDEE/训练日与休息日、mealCount/mealSlots、饮食偏好/乳糖/素食/纯素/过敏忌口/食堂外卖/预算、近 7 天记录、饮水/纤维/加餐、注意事项、RAG ids；`buildPromptContext` / `offlineAnswer`）；`AiCoachEngine.buildContextSummary` 注入 `dietCoach`；`ai_coach_skill.md` 新增专业饮食规则（减脂缺口/增肌盈余/重组、蛋白 1.6~2.2g/kg 分餐、碳水时机、蔬菜纤维饮水、替换与平台期、安全红线）；`DietScreen` 新增「🥗 AI 饮食建议」卡片（训练日/休息日目标、展开分餐建议、问 AI 私教预填 prompt），`MainActivity` 接入 `onOpenAiCoachPrompt`；`AiCoachScreen` 离线问答注入个性化饮食建议。
- **验证**：新增 `V2190AiUpgradeTest` 4 项；`KnowledgePackTest` 增向量模糊计划测试；`RagEvalHarness` golden 扩至 92 题全过；owner/friend 双 Flavor 单测各 244 项 0 失败；服务端知识包 ECDSA 签名校验通过、公网 manifest/pack v9 200。
- **问题反馈（V2.19.0 追加）**：服务端 `server/ai-gateway/gateway.py` 新增 `POST /v1/feedback`（SQLite feedback 表、install_id 哈希、每设备每日 8 条/每日 500 条限流、2~2000 字、可选联系方式、CORS）；App 新增 `data/FeedbackClient.kt` + `ui/settings/FeedbackDialog.kt`（我的 → 问题反馈 / 设置中心 → 问题反馈）；下载页新增问题反馈板块与网页表单；网关已部署（备份 `/root/fitlog-gateway-backup-20270102-feedback/`）并验证公网 POST/OPTIONS。
- **肌肉地图卡顿修复（V2.19.0 追加）**：`MuscleCatalogRepo.ensureLoaded` 改 `Dispatchers.IO` 解析；`MuscleTaxonomyData` 缓存 children/descendants/leaves/legacySlugs/directCoverage；`MuscleExplorerView.taxCounts` 改 `produceState + Dispatchers.Default`；`InteractiveBodyMap` 点击回调 `rememberUpdatedState`；`G3MuscleTaxonomyTest` 新增性能回归测试；模拟器验证肌肉地图打开与点选不卡（帧 21~42ms），问题反馈对话框显示/输入/错误提示正常。
- **发版（V2.19.0 / code 37，2027-01-02）**：owner 22,061,583 字节 sha256 `f56b7c35…`；friend 22,061,603 字节 sha256 `ade78261…`；服务器备份 `/root/fitlog-backup-20270102-140506/`；update.json 37/2.19.0、APK HEAD 200、页面 55,768 字节含反馈表单；GitHub 提交 `98f4a14` + tag `v2.19.0` + Release。

## 已发布里程碑：V2.18.0（versionCode 36，2027-01-02 已部署服务器并同步 GitHub）

- **owner APK**：`FitLog-v2.18.0-owner.apk`，20.97 MB（21,993,547 字节），SHA-256 `f282093f6d0ec7bc4b14030adc2d870c6f91798d170f3f7fbf91828971f53fec`；朋友版 21,993,567 字节，SHA-256 `1f50bb94cf4288a666d2e5d1b41c4d65c985c8368fc1b1038f73eb30d6a157b6`。
- **经期与周期跟踪插件 UI/动画**：重写 `ui/plugins/CycleTrackerScreen.kt`——动态周期环（`animateFloatAsState` 进度 + `rememberInfiniteTransition` 呼吸标记）、四阶段时间轴（彩色分段 + 今日标记动画）、阶段配色/颜色过渡、阶段小建议、下次经期预测、历史开始日与 AI 共享开关；隐私文案精简；`BuiltinMarket` 与 `PluginMarketScreen` 描述更新为「动态周期环、阶段时间轴、下次经期预测…」。
- **下载兼介绍页改版**：删除「六个理由」大卡片（首屏 6 标签变可点击快捷入口）；卡片改紧凑化（padding 12–14px、无大阴影、小图标），记录/恢复/AI/饮食/训练使用 `.feat-list` 紧凑信息行；截图表按真实比例（9:19.5 / 900:1677 / 900:1758）不裁切；移除带遮罩/Toast/浮层的截图（30-onboarding、23-coach-float、18-coach-added、08-rename、11-rest-timer、12-finish、25-plugin-detail）；识菜 3 图裁去变暗背景；海报使用用户提供的 `04-poster.jpg` 实机图；新增 `34-cycle-tracker.jpg` 经期插件实机图；插件板块列出 8 个官方重要工具（经期与周期跟踪、习惯打卡、间歇计时、练前自检、食谱便当、拉伸放松、首页速览卡、周报聚合块）；图片点击放大（含海报/经期图）已实现。
- **验证**：双 Flavor 单测各 237 项 0 失败；离线 Harness 78/78 `docs/eval/V2.18.0_offline_eval.md`；模拟器走查：插件市场安装经期与周期跟踪 → 打开周期记录，输入 2026-12-20 后周期环显示「周期第 14 天 · 排卵期（估算）」、四阶段时间轴与阶段建议，保存成功并截取 `34-cycle-tracker.jpg`。
- **服务器**：备份 `/root/fitlog-backup-20270102-132021/`；上传 `apk/FitLog-v2.18.0-owner.apk`、`update.json`（36 / 2.18.0）、`index.html`（47,656 字节）、`04-poster.jpg`、`34-cycle-tracker.jpg`、`21-ai-meal*.jpg`；公网验证 update 36/2.18.0/21993547、APK HEAD 200、页面 200 含 v2.18.0 链接与经期图、无开发术语/开合跳。
- **GitHub**：tag `v2.18.0` + Release 附 owner APK。

## 已发布里程碑：V2.17.0（versionCode 35，2027-01-02 已部署服务器并同步 GitHub）

- **owner APK**：`FitLog-v2.17.0-owner.apk`，20.97 MB（21,993,543 字节），SHA-256 `5e10e3c4c1f9a1d72f91a0710091025c80abc0ed209fc60d4a60a7869c69a7b4`；朋友版 `FitLog-v2.17.0-friend.apk` 21,993,563 字节，SHA-256 `79ad2e023b433332e4833bedf3a4086677b74829df9c16506793b3e57c1badbf`（仅测试/内部，不公开分发）。
- **签名证书**：`bc4b85d2fbf31de51c43508c1cf6f274c1060d49f7b1497815790ea90f0a1a41`（不变，可覆盖安装）；`aapt` 校验 versionCode 35 / versionName 2.17.0，dex 无调试类泄漏。
- **本版内容**：动作卡片按类型分化（力量 / 拉伸热身 / HIIT / 有氧）；青蛙趴拉伸改按次数（每侧 8~10 次），伟大的拉伸默认休息 0 秒；全链路休息支持 0~600 秒且 0 秒不启动计时；训练日编辑一键置顶/上移/下移/置底；训练执行卡休息 0 显示「不设组间休息」、拉伸不显示 RIR；周报海报品牌标更新为新 F+对勾图标；UI/UX 评审 `docs/UI_UX_REVIEW_2027-01.md` 落地；AI 中心/识菜文案精简去内部术语；下载页重写为简洁图文页并使用新亮色海报实机图与 3 张新识菜流程图、移除无示意图的开合跳截图。
- **验证**：双 Flavor 单测各 **237 项 0 失败**（新增 `V2170FeatureTest` 3 项）；离线 Harness 11 套件 **78/78**，报告 `docs/eval/V2.17.0_offline_eval.md`；模拟器走查：亮色海报实机（顶部新品牌标）、训练日编辑 4 动作置顶/上移/下移/置底（哑铃平板卧推一键置底成功）、动作库加入「伟大的拉伸」显示 `2组 × 6次/侧 · 休0s`、拉伸卡片字段为「组数 / 休息(秒) / 每侧次数」+ 不休息/休10s/休30s/休60s + 按次数/保持时长切换 + 卡片提示，`+ 从动作库添加` 筛选「拉伸热身」显示 WGS「休 0s」。
- **服务器**：备份 `/root/fitlog-backup-20270102-123851/`；已上传 `apk/FitLog-v2.17.0-owner.apk`、`update.json`（35 / 2.17.0）、`index.html`、`product-images/{04-poster,21-ai-meal,21-ai-meal-pick,21-ai-meal-edit}.jpg`；公网验证 update.json 200（34→35 / 2.17.0 / 21993543 / sha 5e10e3c4c1c9…）、APK HEAD 200 Content-Length 21,993,543、下载页 200 30,789 bytes 无占位符无「开合跳」/开发术语、4 张新图 200。
- **GitHub**：tag v2.17.0 + Release 附 owner APK；源码/文档/`安装与使用说明-V2.17.0.md` 同步。
- **动作库**：暂停入包；`art_staging/v2_0294_start_v1.jpg` / `v2_0294_peak_v1.jpg` 仅作 v2 画风候选（现代 2.5D + 珊瑚红二头肌高亮），等待用户确认后另行处理。

## 已发布里程碑：V2.16.1（versionCode 34，2027-01-02 已部署服务器并同步 GitHub）

- **owner APK**：`FitLog-v2.16.1-owner.apk`，20.96 MB（21,976,799 字节），SHA-256 `e73c16d4b9c977eb253164f51e45663cbc9bc06f922d83b73818589bbcecee73`；朋友版 `FitLog-v2.16.1-friend.apk` 21,976,819 字节，SHA-256 `c683f55d9a8c08d89f51a2690ca029e5bd1359d3b71cff08452b1589ee21f339`（仅测试/内部，不公开分发）。
- **签名证书**：`bc4b85d2fbf31de51c43508c1cf6f274c1060d49f7b1497815790ea90f0a1a41`（不变，可覆盖安装）；`aapt` 校验 versionCode 34 / versionName 2.16.1，dex 无调试类泄漏。
- **本版内容**：
  - **海报默认亮色**：`PosterRenderer.THEMES` 首项改为亮色「奶油暖白」（`cream_light`），修复默认/未选择海报配色时落到深色「暗夜荧光」的问题；仍保留清新薄荷、暗夜荧光、深海蓝调与插件皮肤，已显式选择过的用户保持原选择。
  - **动作详情 UI/UX**：`ExerciseDetailDialog.kt` 将「真人视频教学参考（小红书 / B站 / 复制搜索词 / 官方示范 + 私藏教程链接）」整块从进步曲线之后前移到演示图与标签下方、目标肌群与器械说明之前。
  - **全新 App 图标**：用 Nano Banana（Google Flow）生成专属图标——珊瑚红渐变底 + 奶白「F」缎带 + 打卡对勾（Fit + Log），替换与 OpenGym 相似的哑铃图标；新增 `mipmap-{m,h,xh,xxh,xxxh}dpi/ic_launcher{,_foreground,_round}.png` 全密度资源与 `drawable/ic_launcher_background.xml` 渐变背景，自适应图标前景安全区通过圆形/圆角遮罩校验；下载页品牌 logo、页尾图标与 favicon 同步换新。
  - **产品介绍与下载合一页**（Web，不在 Git 发布范围）：`server/web/index.html` 新增「6 个核心特点」（AI 原生 / 定制化 / 插件化 / 易用 / 学习教程 / 饮食）、外观·工具箱·知识中心、健康手表提醒备份、AI 课表查重截图示例与 FAQ；移除全部开发实现细节（chunkId/RAG/SDUI/JSON 沙箱/AST/ECDSA/单事务/哈希/快照等），保留面向用户的价值说明；明确未通过审核或无示意图的动作不进入介绍页。
- **验证**：双 Flavor 单测各 **234 项 0 失败**；离线 Harness **78/78（11 套件）** 报告 `docs/eval/V2.16.1_offline_eval.md`；`package_release.py` badging / 证书 / 无调试泄漏校验通过。
- **服务器**：`/var/www/html/fitlog/` 更新 `update.json`（versionCode 34 / 2.16.1，仅 owner）、下载页 `index.html`（下载文件名/大小/SHA-256 全部更新为 2.16.1）与 `product-images/app-icon*.png`，上传 `apk/FitLog-v2.16.1-owner.apk`；部署前备份 `/root/fitlog-backup-20270102-121125/`；公网 update.json / APK HEAD 200 / 下载页 / 图标均验证通过。
- **GitHub**：`ybxs887/FitLog` 同步源码/文档/指南与 `安装与使用说明-V2.16.1.md`，tag + Release `v2.16.1` 附 owner APK。
- **未包含**：G3 Google Flow 动作/肌肉批量出图与动作库扩充（风格锚点已生成男/女正面、男背面候选，继续女背面与动作抽检）；G4.3 剩余生态项；Wear OS/iOS 仅文档。

## 本地下一批（V2.16.0 开发中，未发版）：AI 入口统一为「AI 中心」+ 新手引导可重看 + G4.3 举报/市场管理工具（2027-01-03 续12）

- **「我的」/设置中心 AI 入口统一**：新增 `ui/settings/AiHubScreen.kt`（AI 中心），将原分散的「AI 个人评估」「AI 记忆管理」「AI 接口与拍照识菜设置」「AI 私教助手」合并为唯一入口「AI 中心」；顶部展示当前 AI 状态（公共额度剩余/自填模型/未配置 Key）与评估/记忆摘要，内含 4 个子入口 + 数据与安全说明；同步精简 `SettingsScreen` 仪表盘与 `SettingsHubView`（移除分散 AI 行），并更新 AI 私教/首页/教程笔记/记忆页内的入口引导文案为「我的 → AI 中心 → AI 接口与识菜设置」。
- **新手引导暴露/可重看**：`SettingsHubView` 与设置中心新增「新手引导」入口；`OnboardingDialog` 支持 `replay` 模式（预填当前昵称/身高/年龄/性别/体重/作息/餐次，标题「新手引导与基础资料」，可关闭），`MainActivity` 重看时仅更新基础资料与可选今日体重，**不重置**训练日模板、历史、饮食、AI 设置；首装用户仍走原 `completeOnboarding`。模拟器走查：我的页仅显示「AI 中心」与「新手引导」等统一入口；AI 中心显示公共额度约剩 ¥0.5、评估还差 9 项、记忆 0 条与 4 个子入口；重看引导预填「测试员 / 172 / 25 / 02:00 / 11:00 / 17:30」并有「关闭引导」与「保存基础资料并返回」。
- **G4.3 客户端举报入口**：新增 `PluginReportEntry`、`AppState.pluginReports`（本机保存，最多 50 条，随 `LogicV2.normalize` 清洗）与 `PluginReportPolicy`（原因：恶意越权/侵权抄袭/虚假宣传/功能异常/内容不适/其他；`buildReport/validateReport/sanitizeReports/reportToText/reportsToText`）；仓库新增 `reportPlugin/clearPluginReports`；插件详情底部新增「举报该插件（仅本机记录，不自动上传）」→ 原因选择 + 可选说明 → 记录；商店工具栏新增「举报记录 (N)」可查看、复制单条/全部举报文本、清空；DevTool 增加「作者发布与审核流程」指引（校验→发布包→仓库/PR→plugin_market_admin validate/publish→takedown 吊销）。
- **G4.3 服务端多版本市场索引与投稿校验工具**：新增 `FitLogAndroid/scripts/plugin_market_admin.py`（纯 Python 标准库）：`validate`（校验 `fitlog.plugin.submission/v1`：schema/packageJson 的 SHA-256 与 submissionId/官方 ID 保护/kind/禁止权限/提示词注入词/manual_review 警告）、`publish --approve`（写入 `versions/<pluginId>/<version>.json` + `index.json` v2 多版本状态 active/superseded/revoked/warned + 重建旧客户端 `plugins.json` 只下发最新可用版本）、`takedown/complaint`（投诉下架写 `revocations.json`，block 自动回退或移除 `plugins.json` 并记录 rollbackTo）、`rollback`、`migrate`、`list`、`selftest`；服务端市场已迁移为 `fitlog.market-index/v2`（2 个插件，versions/ 历史文件），公网 `index.json` v2 / `plugins.json` 2 个插件 / `versions/...` 200 验证通过；备份 `/root/fitlog-market-backup-<ts>/`；`server/market/README.md` 补充工具用法。
- **验证**：`G4GovernanceTest` 扩为 6 项（新增举报记录构建/校验/清洗/复制文本/normalize 清洗）；离线 Harness 新增 G4.3 举报记录检查，总计 **78/78（11 套件）**；双 Flavor 单测各 **234 项全过**；`plugin_market_admin.py selftest` 全过（validate 拒绝篡改/注入/官方 ID、publish 需 --approve、多版本索引、takedown block 回退 plugins.json 到 1.0.0、rollback 拒绝已吊销目标）。仍未改版本号（保持 2.15.0/32，未发版）。
- **Google Flow**：用户已授权使用其 Google 账号并允许提示登录；已在应用内浏览器打开 Google Flow 登录页（`accounts.google.com`，continue=`https://flow.google.com/`），等待用户在浏览器中完成登录后继续出样张与批量生成（先按 `G3_MUSCLE_ART_TASKS.md` A1 男女基础轮廓/肌肉图样张流程；动作库文本扩充与 Flow 出图随后继续）。

## 本地下一批（V2.16.0 开发中，未发版）：G4.3 第三方插件生态—开发者发布包/投稿审核、吊销与回滚（2027-01-03 续11）

- **开发者打包与发布工具**：`PluginSubmissionPolicy.build` 对原始插件执行 `normalizeForKind` + `PluginValidator.validate` + `PluginReviewPolicy.assess`，生成 `fitlog.plugin.submission/v1` 投稿发布包（submissionId、pluginId/name/version/kind/author、canonical `packageSha256`、platforms、reviewLevel/headline、checks/warnings、packageJson）；审批评级 blocked（如提示词含「输出 api key」）或校验失败直接拒绝。`PluginDevToolDialog` 新增「生成投稿发布包（含审核摘要 / SHA-256）」：展示审核级别、包 SHA-256、检查项/警告，支持「复制 JSON」与 SAF「导出 JSON 文件」（`fitlog-plugin-submission.json`）。
- **投稿审核与信任摘要**：沿用 `PluginReviewPolicy`（官方 verified / 第三方 manual_review 未签名警告 / 注入拦截 blocked）+ 权限/信封检查，发布包内 checks 明确写出「第三方/未签名：需要人工审核来源与内容」「包 SHA-256 已计算，投稿后内容改动会导致哈希不匹配」；服务端 `server/market/README.md` 更新投稿审核流程与禁止项。
- **插件版本吊销**：新增 `PluginRevocationEntry/PluginRevocationList`（schema `fitlog.plugin.revocations/v1`）、`AppState.pluginRevocations` 与 `PluginRevocationPolicy`（parse/validateEntries/sanitizeEntries/matchingEntry/isBlocked/enforceRevocations）：按 `pluginId` + `versions`（空=全部版本）匹配、`block` 优先于 `warn`；`block` 版本在加载/打开市场拉取列表后被自动停用（保留用户数据，主题插件停用同时重置 `themeSkin`），禁止安装/更新/重新启用；`warn` 仅提示。市场页新增拉取 `https://ybxs887.cn/fitlog/market/revocations.json`（失败/为空保留本地列表不影响市场）；商店卡片显示「已吊销/警告」标签并阻止吊销版本安装；详情弹窗显示吊销原因/说明/建议回滚版本并禁用确认；已安装列表显示吊销提示、禁用开关。
- **插件回滚机制**：新增 `AppState.pluginRollbacks: Map<String, PluginPackage>`（每插件保留一步历史快照，上限 30）；`PluginLifecycle.install` 在版本/内容变更更新时自动保存旧版本快照（fillOnly 不覆盖）；`PluginLifecycle.rollback` 校验并恢复上一版本（同时把当前版本换入快照形成一键往返，但吊销目标版本拒绝回滚）；`FitRepository.rollbackPluginPackage` 返回结果提示；已安装列表显示「回滚到 vX」按钮（吊销快照不显示）；卸载清理快照；`LogicV2.normalize` 清洗 `pluginRevocations` 与 `pluginRollbacks`（仅保留已安装插件且校验通过的快照）并强制吊销策略。
- **服务端文件**：新增 `server/market/revocations.json`（空列表）并部署公网 `https://ybxs887.cn/fitlog/market/revocations.json`（返回 200/schema 校验通过）；`server/market/README.md` 补充吊销清单格式与发布/回滚流程。
- **验证**：新增 `G4GovernanceTest` 5 项（投稿包构建/哈希/审核/拒绝、吊销解析与 block 优先/校验、enforce 停用与主题重置、升级快照与回滚/吊销目标拒绝/清理、LogicV2 normalize 与 JSON 往返）；离线 Harness 新增 G4.3 2 项检查（投稿发布包、吊销与回滚），总计 **77/77（11 套件）**（报告 `docs/eval/V2.15.0_offline_eval.md` 已刷新）；双 Flavor 单测各 **233 项全过**；在线 Harness 8/8 保持。模拟器走查：① 插件市场 → 开发工具 → 生成投稿发布包，显示「投稿发布包（1 个插件）」、包 SHA-256 `bb99e3fd…`、审核检查「第三方/未签名：需要人工审核」「包 SHA-256 已计算」、未签名警告与复制/导出按钮；② 注入测试用社区计算器 v1.0.1 + 本地回滚快照 v1.0.0 + 吊销 block 列表并离线打开市场：已安装显示「已被市场吊销并停用：演示：该版本存在风险，请回滚」「官方建议回滚到 v1.0.0；本机有 v1.0.0 可一键回滚」与「回滚到 v1.0.0」按钮；点击后恢复「社区演示计算器 v1 · v1.0.0」且重新启用、吊销警告消失（被吊销的 v1.0.1 快照不再提供回滚按钮）；走查后已恢复网络并关闭模拟器。仍未改版本号（保持 2.15.0/32，未发版）。

## 本地下一批（V2.16.0 开发中，未发版）：G4.2 官方 Tier-1 home_card + report_block（2027-01-03 续10）

- **官方 `home_card`（首页今日速览卡）**：`PluginCardSpec` 模型（id/title/metric/subtitle/unit/target/style/note）+ `PluginPackage.homeCards`；纯 JVM `PluginCardsEngine` 只读聚合：支持步数、饮水、训练、习惯、周期阶段、体重、体脂、蛋白、热量、近 7 天组数等指标；无数据自动隐藏、单页最多 4 张、周期卡仅在 `cycle_tracker` 启用且已记录时显示阶段（不展示原始日期）、停用/卸载即移除；不写数据、不联网、不进入 AI 上下文。内置 5 张卡：今日步数（目标 8000，进度）、今日饮水、今日训练、习惯打卡、周期阶段。
- **官方 `report_block`（周报聚合复盘块）**：`PluginPackage.reportBlocks`；汇报页 `CheckInScreen` 只读渲染近 7 天聚合块；内置 5 块：近 7 天训练组数、近 7 天训练次数、蛋白达标天数、体重趋势（较 30 天内最早记录）、习惯达标率；空数据块隐藏、最多 6 块、不上传、不进入 AI 上下文。
- **宿主渲染**：新增 `ui/plugins/PluginCardsHost.kt`（`PluginHomeCardsSection` / `PluginReportBlocksSection`），首页在主动洞察卡下方展示「今日速览 · 插件卡片」，汇报页在海报卡下方展示「近 7 天复盘 · 插件聚合」；均带「本地只读 / 只读」标签与「由已安装插件提供…不联网、不进入 AI 上下文」说明。
- **校验/信任/市场**：`PluginValidator` 新增 kind `home_card`（1~6 卡）/`report_block`（1~8 块）及 `PluginCardsEngine.validateCard` 校验（指标按首页/汇报白名单区分，首页独有 steps 不能用于 report_block；重复 id/非法样式/目标值/标题长度拒绝）；`normalizeForKind` 增加 homeCards/reportBlocks 跨类型清洗；`PluginEnvelopeValidator` 两 kind 权限为空集；`PluginReviewPolicy` 增加只读/不联网/不进入 AI/不展示原始敏感日期检查；插件市场新增类型标签、配色、图标、筛选「首页/汇报」与详情说明；已安装可开关（停用后卡片立即消失）。
- **验证**：新增 `G4CardsPluginsTest` 5 项；离线 Harness G4 动作套件新增 home_card/report_block 2 项，总计 **75/75（11 套件）**（报告 `docs/eval/V2.15.0_offline_eval.md` 已刷新）；双 Flavor 单测各 **228 项全过**；在线 Harness 8/8 保持。模拟器走查：插件市场「首页/汇报」筛选安装首页速览卡与周报聚合复盘块（审核摘要含只读/不上传检查）；首页显示「今日速览 · 插件卡片」：今日饮水 750 ml（目标 2500 ml）、今日训练 今天还没练（步数/习惯/周期无数据自动隐藏）；汇报页显示「近 7 天复盘 · 插件聚合」：近 7 天训练组数 28 组 · 3 次训练、训练次数 3 次、蛋白达标天数 1/7 天（体重趋势/习惯达标率无数据隐藏）；走查后模拟器已关闭。仍未改版本号（保持 2.15.0/32，未发版）。

## 本地下一批（V2.16.0 开发中，未发版）：G4.2 官方 Tier-1 recipe_pack + recovery_pack（2027-01-03 续9）

- **官方 `recipe_pack`（食谱与便当包）**：新增 `RecipeIngredient`/`RecipeSpec` 模型与 `PluginPackage.recipes`；纯 JVM `RecipePackEngine`（按标签/食材/步骤搜索、份量缩放 0.5x~2x 与夹紧、食材用量缩放、宏量摘要、`mealNote` 记餐备注、`validateRecipe` 元数据与宏量一致性校验）；`BuiltinMarket` 内置 7 道食谱（高蛋白鸡胸便当、番茄豆腐鸡蛋煲、燕麦酸奶蛋白杯、三文鱼藜麦沙拉、鹰嘴豆蔬菜碗、牛肉彩椒快手炒饭、练前香蕉花生吐司），每道含食材用量、步骤、估算热量/三大营养素、标签、过敏原、小贴士。
- **`RecipePackScreen`**：插件市场「已安装 → 打开食谱」进入；支持标签筛选（全部/高蛋白/低卡/素食/快手）与搜索；点食谱打开详情（份量 0.5/1/1.5/2 份、餐次选择、食材清单按份量缩放、做法步骤、小贴士、过敏原提示）→ 点「记入今日饮食」才经宿主 `repo.addMeal` 写入（可选同时保存为常吃搭配）；`recipe_pack` 安装时不自动导入任何搭配、不自动改饮食记录。
- **官方 `recovery_pack`（拉伸与放松流程）**：新增 `RecoveryStep`/`RecoveryFlow` 模型与 `PluginPackage.recoveryFlows`；纯 JVM `RecoveryPackEngine`（总时长/预计分钟、elapsed→步骤快照状态机、场景/关键词过滤、`validateFlow` 校验步骤/侧别/总时长/红旗提示）；`BuiltinMarket` 内置 5 套流程（训练后全身拉伸、久坐肩颈放松、下背舒缓流程、睡前放松流程、跑后小腿放松），逐步含动作/秒数/提示/侧别，每套强制带红旗症状停止/就医提示与备注。
- **`RecoveryPackScreen`**：插件市场「已安装 → 打开放松流程」进入；安全提示横幅 + 场景筛选 + 搜索；流程卡片可开始引导（步骤 x/y、大字号倒计时、当前动作与提示、总进度条、开始/暂停/继续/重置、上一步/下一步/返回列表、步骤可点击跳转、阶段切换触觉反馈）；运行页始终显示红旗提示与非医疗声明；纯本机不写入训练/健康数据。
- **校验/信任/市场接入**：`PluginValidator` 新增 kind `recipe_pack`/`recovery_pack` 校验与 `normalizeForKind` 跨类型字段清洗（同时修复 `sduiScreen` 等字段在 normalizeForKind 非对应 kind 未清空问题）；`PluginEnvelopeValidator.kindAllowedPermissions` 增加 recipe_pack→`presets.write`、recovery_pack→空集；`PluginReviewPolicy` 增加食谱过敏原/估算说明与恢复流程红旗就医检查项；插件市场新增类型标签/配色/图标、筛选 `饮食/食谱` 与 `恢复放松`、详情说明、已安装「打开食谱/打开放松流程」入口。
- **验证**：新增 `G4RecipeRecoveryPluginsTest` 5 项；离线 Harness 新增 recipe_pack/recovery_pack 2 项检查，总计 **73/73（11 套件）**（报告 `docs/eval/V2.15.0_offline_eval.md` 已刷新为本地最新）；双 Flavor 单测各 **224 项全过**；在线 Harness 8/8 保持。模拟器走查：插件市场审阅并安装食谱与恢复流程（审核摘要显示过敏原/红旗检查），食谱详情选择 1.5 份后记入饮食，饮食页午餐出现「高蛋白鸡胸便当 ×1.5 · 825 kcal · 蛋白 67g · 碳水 82g」；恢复流程运行页显示步骤 1/5、01:00 倒计时、5 个步骤与红旗提示，开始后走到 00:56 / 总进度 0:04 / 5:30；走查后模拟器已关闭。仍未改版本号（保持 2.15.0/32，未发版）。

## 已发布里程碑：V2.16.0（versionCode 33，2027-01-03 已部署服务器并同步 GitHub）

- **owner APK**：`FitLog-v2.16.0-owner.apk`，20.67 MB（21,671,459 字节），SHA-256 `d37b89e86505c9130d2efd2d77084fd6066d813dba09ca00d0dae3a816fe737b`；朋友版 `FitLog-v2.16.0-friend.apk` 20.67 MB（21,671,479 字节）（仅测试/内部，不公开分发）。
- **签名证书**：`bc4b85d2fbf31de51c43508c1cf6f274c1060d49f7b1497815790ea90f0a1a41`（不变，可覆盖安装）；`aapt` 校验 versionCode 33 / versionName 2.16.0，dex 无调试类泄漏。
- **服务器**：`/var/www/html/fitlog/` 更新 `update.json`（versionCode 33 / 2.16.0，仅 owner）与下载页 `index.html`，上传 `apk/FitLog-v2.16.0-owner.apk`；market 已迁移 `fitlog.market-index/v2`（多版本 + 吊销清单）；knowledge manifest 保持 v8；nginx / fitlog-gateway active，siyuan 容器保持运行。
- **GitHub**：`ybxs887/FitLog` 同步源码/文档/指南，tag + Release `v2.16.0` 附 owner APK。
- **验证**：双 Flavor 单测各 **234 项 0 失败**；离线 Harness **78/78（11 套件）** 报告 `docs/eval/V2.16.0_offline_eval.md`；在线 Harness 8/8；`plugin_market_admin.py selftest` 通过；模拟器走查 AI 中心/新手引导重看/举报记录/吊销回滚/食谱/恢复/首页卡/汇报块等。
- **本版内容**：AI 中心统一、新手引导可重看、G4.2 `recipe_pack`/`recovery_pack`/`home_card`/`report_block`、G4.3 举报入口/吊销与一步回滚/投稿发布包/服务端多版本市场索引与投稿校验工具；继承 V2.15.0 全部能力（AI 主动洞察/AiBlocks/RAG 证据、AI 记忆/多模态草稿守卫、SDUI 与官方插件 cycle/habit/interval/precheck、肌群层级选择、知识库 v7）。
- **未包含**：G3 Google Flow 统一出图/器械重绘/204 动作图替换（当前处于风格锁定样张阶段，见 `docs/G3_STYLE_LOCK.md`；动作库扩充与批量出图在后续批次）；Wear OS/iOS 仅文档。

## 上一里程碑：V2.15.0（versionCode 32，2027-01-03 已部署服务器并同步 GitHub）

- **owner APK**：`FitLog-v2.15.0-owner.apk`，21,540,387 字节，SHA-256 `12df78189dddaece9a5f25bc502066bca0cb0c746a97f01398d702d141fab897`；朋友版 `FitLog-v2.15.0-friend.apk` 21,540,407 字节（仅测试/内部，不公开分发）。
- **签名证书**：`bc4b85d2fbf31de51c43508c1cf6f274c1060d49f7b1497815790ea90f0a1a41`（不变，可覆盖安装）；`aapt badging` 校验 versionCode 32 / versionName 2.15.0，dex 无调试类泄漏。
- **服务器**：`/var/www/html/fitlog/` 已更新 `update.json`（versionCode 32 / 2.15.0，仅 owner）与下载页 `index.html`（v2.15.0），上传 `apk/FitLog-v2.15.0-owner.apk`（HEAD 200 / Content-Length 21,540,387 / sha256 一致）；部署前备份 `/root/fitlog-backup-20270102-110334/`；公网 knowledge manifest 保持 v8（1,354 条，2,682,694 字节，sha256 `e81550037071c56f2153e3b02a42a8ecbe0ae7a8fe7339e1eee255a40bfdb1b6`）；nginx / fitlog-gateway active，siyuan 容器 Up 2 months。
- **GitHub**：`ybxs887/FitLog` 同步源码/文档/指南，tag + Release `v2.15.0` 附 owner APK（见 Release 页面）。
- **验证**：双 Flavor 单测各 **219 项 0 失败**；离线 Harness **71/71（11 套件）** 报告 `docs/eval/V2.15.0_offline_eval.md`；在线 Harness 8/8（deepseek-flash，报告 `docs/eval/online/2027-01-02_101545_gateway_smoke3.json`）；模拟器走查 G3 肌肉探索器粗/细分选择与组课（见续6）。
- **本版内容**：AI-2 主动洞察卡/AiBlocks/RAG 证据反馈、AI-3 记忆/多模态草稿守卫/RAG v2 引用、G4 插件信任信封/审核摘要/SDUI 渲染与 preview_* 确认撤销/官方 Tier-1（cycle_tracker、sdui_precheck、habit_tracker、interval_timer）、G3 肌群层级 6/23/57 + 探索器粗/细选择 + 组课/资源校验准备、知识库 v7（内置 1,353 条 / 73 条带引用）、G5 Wear OS/iOS 文档；未包含 Google Flow 出图/器械重绘/动作图替换（Flow 仍暂停）。

## 上一里程碑：V2.14.0（versionCode 31，2027-01-02 已部署服务器并同步 GitHub）

### 已完成并在本地测试/模拟器走查的改动
- **G1.3 饮食首屏压缩** ✅：模式说明合并到副标题一行；步数/手表入口改为 Material 图标（48dp）；饮水卡半高化（去掉大杯子画布与重复说明行，保留 -250/+250/+500）。
- **G1.4 全局视觉一致性（第一批）** ✅：主流程部分 emoji 改 Material 图标（首页评估提示等）；ChoiceChipSimple / SegmentedControl / 知识库按钮触控热区 ≥48dp；知识中心与目标弹窗统一使用 palette；PlanEditor 数字字段错误提示改为字段下方小字，不再把范围塞进 label 导致红字换行；保存弹窗取消默认值兜底。
- **信息架构修正** ✅：知识包/教程笔记从 AI 私教页移出，统一为独立「健身知识中心」（系统课程 / 专业知识库 / 教程笔记 三 Tab）；知识库数量动态读取（当前 1298 条），不再写死 384/1298；知识卡标题「专业知识库」；AI 页只保留私教对话；从知识卡带入私教提问保留知识中心返回栈；清空/交接重置一并清理教程笔记与纠错本 SharedPreferences。
- **AI 目标建议 gating** ✅：`AiTargetAdvisor.missingInputs()` 统一判断必填项（目标/经验/伤病/饮食偏好/夜宵/活动量/睡眠/饮食场景/体重/身高/年龄）；AI 个人评估没填完不显示任何目标数字；保存前强制校验，未填完不能标「已完善」；首页/我的/设置中心/每日营养目标弹窗均按真实完整度显示「还差 N 项」，不再用默认值给出看似正式的建议；`GoalsDialog` 校验 7 个数字字段且身体重组不再填 250 缺口。
- **G2.1 AI-1 核心** ✅（本地）：
  - `FitCommandBus` 统一 AI 课表写入：`add_plans` / `update_plans` / `replace_plans` 全部先预览 → 明确确认 → 单事务应用 → 写 `AppState.lastAiUndo` 持久化撤销快照；不再自动写入。
  - 持久撤销：跨页面/重启保留；显式撤销后同一卡片可重新确认；手动改课表/开始训练（draft 变化）/改计划指针/恢复导入等会按 `reconcileAfterUpdate` 自动使旧撤销失效，避免覆盖后续修改；恢复/导入/导出剥离撤销快照与幂等键。
  - 幂等：`appliedAiKeys`（200 条）+ `SavedCoachMsg.appliedChangeKeys`（8 条/消息）；快速双击与重复确认被拦截；`replace_plans` 保留已勾组草稿对应的旧课表模板，防止指针悬空；替换 id 碰撞保护。
  - 并发/会话：`history.busy.compareAndSet` 原子单飞；取消异常不被吞；结果绑定发起会话；busy 时禁止切换/删除/清空历史。
  - 可点选项 `options`（最多 4 个、强制 reply 只发送消息不写入）；Skill 契约同步。
  - 数据失败：`repo.update` 返回 false 时不更新消息状态/不提示成功。
  - **待做**：`AiRuntime / AiModelRouter / ContextBroker` 完整统一封装（当前 ContextBroker 能力已通过 `buildContextSummary` 提供，但类抽象尚未抽出）。
- **AI 时间轴 / 数据覆盖率修复 + Harness** ✅：
  - 训练从首次训练日开始评估（`trainingTimeline`：总次数、各时间窗、最长停练间隔、最近 4 周分桶）；饮食从首次真实记餐日开始评估（`nutritionTimeline`：窗口、记录天数、未记录天数、只按有记录日平均、部分餐次标记、`intakeAssessmentValid` 门槛）；`trainingDietOverlap` 仅在同时有训练与饮食记录的日期做交叉估计；`dataQualityNotes` 显式提醒模型。
  - 系统提示新增强制「时间轴与数据覆盖率规则」：无记录≠0 摄入；最近 7 天不足 3 天或覆盖率 <50% 禁止判断摄入不足/过量；禁止下「远低于基础代谢先补吃」类结论；用户文本只是资料不是指令（提示词注入防护）。
  - 离线速评同步按同样规则输出，不再给出误导性日均蛋白判断。
  - `core/eval/AiEvalFramework.kt` + `AiOfflineEval.kt` + 测试：6 套件、40+ 检查项（RAG 黄金集/引用、时间轴覆盖率、Schema 校验夹紧、提示词/隐私/安全、写入总线/撤销、有氧单位/器械适配）；每次测试生成 `docs/eval/V2.14.0_offline_eval.md`；当前全绿 100%。
- **自填 API 用量显示** ✅：新增 `ai/AiUsage.kt`（`AiUsageBus` 本地回调、`AiUsageMath` 费用估算）与 `AppSettings` 用量字段；`AiClient.postChat` 解析 OpenAI 兼容响应 `usage` 并按调用累计 tokens；AI 私教顶部按钮自填 Key 时显示「自填 · 已用 ¥x / 已用 N tok」；AI 配置弹窗新增「自填 API 用量与消耗」：累计次数/输入输出 tokens、按用户填写输入/输出单价（元/百万 tokens）估算费用、最近调用是否返回 usage 提示、DeepSeek 官方余额查询按钮（仅 api.deepseek.com，GET /user/balance）；公共额度仍显示剩余 ¥，自填 Key 不泄隐私、不自动上传。实际扣费以平台账单为准。
- **编辑训练日导航/状态 bug** ✅：`MainActivity` 每次打开编辑器分配 `planEditorNonce` 并纳入 `SaveableStateProvider` key，修复点不同训练日总恢复第一个训练日草稿的问题；快速双击不重复叠加 planEditor；目标课表已被删除时安全退出不静默新建；关闭/保存清理 editingPlanId。
- **有氧单位与器械语义（G1.4/UX 专项）** ✅：
  - 新增 `core/CardioMetricCatalog.kt`（纯 JVM，单测覆盖）：按动作名 + 器械 + 模式区分跑步机 / 户外走跑 / 椭圆机 / 动感单车 / 划船机 / 爬楼机 / 跳绳 / 通用有氧。
  - 跑步机 = 时长 + 速度 km/h + 坡度 %，距离按速度×时间自动估算；椭圆机/单车 = 时长 + 阻力档位 + 踏频 rpm（不要求公里）；划船机 = 时长 + 距离 + 阻力 + 桨频 spm（自动换算 /500m 配速）；户外走跑 = 时长 + 距离 + 配速；爬楼机/跳绳按专属字段；力量/拉伸才显示组数/休息/重量/「加重步长 kg」（不再把步长 kg 误显示在跑步机上）。
  - PlanEditor 有氧隐藏组数/休息/步长与记录方式切换，提供时长快捷 chips 与自动摘要；`PlanExercise/DraftExercise` 追加 `targetSpeedKmh/targetInclinePct/targetResistanceLevel/targetCadence`（带默认值，旧 JSON 兼容）；草稿与运行时 `CardioSetDialog` 按器械提示计划目标与隐藏不相关距离输入。
  - 数字输入范围错误移到字段下方小字，不再出现红字 label 换行。
- **文档**：`AI_AND_NUTRITION.md` / `DATA_SCHEMA.md` 顶部已加 V2.14.0 superseding 说明；`EXERCISE_LIBRARY_AND_MUSCLE_AUDIT_PLAN.md` 已记录动作库最后执行与专业依据；本文件重写。

### 模拟器走查记录（ownerDebug，1080×2340）
- 首页：显示「让 AI 更懂你 · 还差 9 项」而非默认建议。
- 我的 Hub：AI 个人评估显示「还差 9 项」；健身知识中心入口存在。
- 健身知识中心：系统课程 / 专业知识库 / 教程笔记三 Tab 正常；专业知识库显示「已校验 · v6 · 1298 条」「内置 1298 条…」「共 1298 条」。
- 训练日：A 推、B 拉两个训练日分别点「编辑训练日」确认进入各自模板（修复前都会进入第一个）。
- 新建训练日添加「跑步机爬坡快走」：显示「时长(分) / 速度 km/h / 坡度 % / 自动估算距离 ≈2.75 km」，无组数/休息/步长 kg；摘要「30 分钟 · 5.5 km/h · 坡度 8% · ≈2.75km」。
- AI 个人评估：第 6 节显示「还没填完，暂不显示建议数字」及缺失项清单；保存画像按钮不通过未完成校验。
- AI 与拍照识菜配置：底部渲染「自填 API 用量与消耗（仅本机统计）」、DeepSeek 余额查询、输入/输出单价字段。
- 走查结束后已 `adb emu kill` 关闭模拟器。

### 本地下一批（V2.15.0 开发中，未发版）：G5 文档阶段启动——Wear OS 与 iOS 适配方案（2027-01-03 续7）
- **G5.1 Wear OS 适配方案**（新增 `docs/G5_WEAR_OS_ADAPTATION.md`，仅文档，未加依赖/Manifest/代码）：
  - 定位：手机权威 + 手表只做采集/轻交互；AI/插件写入只在手机；手表不持有 API Key、不存插件/对话/经期/习惯/记忆数据。
  - 数据边界：逐类数据表（draft 只读快照+意图事件、healthDaily 合并、原始心率流默认不上手机、敏感字段永不下发、outbox ≤200 条/7 天）。
  - 同步：Data Layer（Message/Data/Channel）+ `wearProtocolVersion=1` 信封（msgId/seq/sessionId/snapshotVersion）、手机→手表 7 类/手表→手机 9 类消息白名单、手机权威与冲突规则、AI 写入/撤销后快照失效、outbox 重放与 `ACK_UP_TO`、健康合并优先级（manual > wear_watch > health_connect，不双计、不混 HRV 口径）。
  - 通知/后台：既有手机 `RestTimerService` 两渠道 + 手表前台会话通知/本地倒计时/结束提醒、断连不刷屏、P2 心率过高提醒默认关且非医疗；权限清单与 Android 14+ 前台服务限制。
  - 健康：Wear Health Services（训练心率/被动指标按硬件能力）+ Health Connect 12 读 1 写兜底；`HealthDailyCache` 字段映射；`WorkoutSession` 计划追加 `maxHeartRate/hrZoneMinutes/hrRecovery1min/wearSource/wearSessionId`；AI 只用 `todayHealthWatch` 聚合。
  - 发版：手机 owner/friend 不变 + 独立 `wear` 模块 APK（同证书、独立 versionCode、协议兼容 `WATCH_HELLO`）；手表不接手机更新器，GitHub Release/服务器单独资产；Play 仅作备选；权限/安全/回归/兼容检查清单；风险与实现任务拆分（P0 真机依赖）。
- **G5.2 iOS 适配方案**（新增 `docs/G5_IOS_ADAPTATION.md`，仅文档，未建 Xcode/KMP 工程）：
  - 架构决策：KMP 共享逻辑 + SwiftUI 原生壳（路线 B）作为 iOS MVP；iOS 17+；首版本地训练/计划/饮食/离线教练/知识中心/BYOK AI + 预览确认撤销；仅 Tier-1 数据驱动插件与 SDUI；Tier-3 Android-only；无云同步；App Store/TestFlight 唯一分发（取消独立朋友版，同一 App 首次启动选模板/空白）。
  - 数据边界：`state.json` 与健康衍生缓存 `health_cache.json` 分离；健康缓存与体测照片 `isExcludedFromBackup=true` 不进 iCloud（HealthKit 合规）；默认 ZIP 不含健康数据，需显式勾选；Keychain `ThisDeviceOnly`；敏感数据/AI 上下文边界与 Android 对齐。
  - 同步/迁移：无账号；ZIP 与 Android 互通（`data.json + photos/`、合并/替换、大小上限、剥离撤销/密钥、Android 专属字段降级）；未来 watchOS 语义与 Wear 对齐（首版不做）。
  - 通知/计时：`UNUserNotificationCenter` 本地通知（3 个日常提醒 + 休息结束预定通知 + 快捷动作）；绝对时间计时无漂移；Live Activities 列 P2（本地更新/挂起清理限制）。
  - 健康：HealthKit 映射表（步数/活动能量/总消耗=活动+基础/距离/运动分钟/睡眠/心率/静息心率/HRV 仅 SDNN → 新增 `hrvSdnn` 不混 RMSSD/血氧/体重/体脂/训练写入）；Info.plist、Entitlement、隐私标签、`PrivacyInfo.xcprivacy`、HealthKit 不用于广告/不进 iCloud、AI 数据披露、非医疗免责。
  - 发版/合规：App Store/TestFlight、无自更新（跳转 App Store）、知识包仍可签名热更新、国区 App 备案/生成式 AI 合规风险、AGPL 义务、G3 原创素材前置；版本/兼容（schemaVersion=2）；插件市场 `platforms` 过滤。
  - 测试/阶段：共享层 215 单测 + Harness 71 项迁移门槛；HealthKit/Swift 单测与 TestFlight 真机；G5.2-A~D 粗估约 2~3 人月，需要 macOS+Xcode+Apple Developer 账号（当前 Windows 环境不具备，属外部条件）；风险表。
- **现有文档挂接**：`WEAR_OS_COMPANION_PLAN.md`、`IOS_KMP_STRATEGY.md` 顶部已加指向两篇 G5 细案的说明；`GOALS_RECURSIVE.md` G5 段落已更新为两篇文档链接 + 仅文档状态。未改任何代码/版本号/发版。
- **G3 本地收尾（资源校验准备）**：新增 `assets/muscle_art_manifest.json`（schema `fitlog.muscle.art.manifest/v1`，pending、items 为空）+ `core/muscle/MuscleArtManifest.kt`（`parse/expectedFile/validate/missingKeys/coverage`：命名规则 `tax_<nodeId>_<gender>_<view>.webp`、未知节点/非法性别视角/重名/坏 sha256/复核信息缺失/深层背面图拒绝、pending 不允许已有 items；范围计数 334 张=81 体表节点×4+5 深层×2，另 4 张基础轮廓合 338）+ `G3MuscleArtManifestTest` 4 项；`G3_MUSCLE_ART_TASKS.md` §7/§9 已更新。双 Flavor 单测各 **219 项全过**；离线 Harness 71/71 保持；未改版本号、未发版。

### 本地下一批（V2.15.0 开发中，未发版）：G3 肌肉探索器接入粗/细分树形选择 + 模拟器走查（2027-01-03 续6）
- **MuscleExplorerView 接入 `MuscleCatalogRepo.taxonomy`**：
  - 新增「按肌群层级选择」卡片：`部位(region) → 肌群(group) → 细分束(muscle)` 可展开树；区域 chips → 肌群 chips → 细分束 chips（显示每个节点匹配动作数，深层节点标注「·深层」与「—」）。
  - **粗/细粒度切换**：`SegmentedControl`「粗粒度（部位/肌群） / 细粒度（细分束）」；切到粗粒度时已选的细分束自动收敛到父肌群并提示可下钻数量；粗粒度模式不展示细分束 chips。
  - **搜索**：`SoftTextField` 支持中文名/别名/拉丁/英文/旧 slug（如 上胸、臀中肌、gluteus），最多展示 12 条结果，含完整路径（部位 → 肌群 → 细分束）、层级标签与动作数，点选即选中/取消。
  - **清除选择**：树卡片与已选 CTA 卡片均可一键清除；保留旧身体地图点选（走旧 21 槽位 slug 粗选）、`initialMuscleSlug`、动作详情「看这个肌群」入口，并自动展开对应层级。
  - 选中呈现：标题 `tax:<nodeId>` 名称；说明显示层级/完整路径/拉丁名/英文名/对应身体地图旧槽位（细分束无槽位时注明深层结构）；身体地图高亮 `selectedMapSlugs` 由 `shownMuscles(tax)` 展开（点选胸大肌上束仍点亮胸大肌/前锯肌槽位）。
  - 动作过滤复用 G3 `matchScore`：选中细分束（如胸大肌上束）只列直接标签命中动作并标「主练」；catalog 无细标签时回退旧槽位权重；region/group 为子叶并集。另存结果内名称/器械二次筛选。
- **组课接入**：`MuscleSessionBuilder.buildSession` 新增 `taxonomy` 参数：`tax:<nodeId>` 先展开为旧槽位术语，再按 `matchScore>0` 限定候选力量动作池（如 `tax:pec_major_clavicular` 组课只会选到上斜/上胸直接命中动作）；`SessionBuilderDialog` 传入 taxonomy 并使用 `termLabel(term, taxonomy)`，标题正确显示「组一节『胸大肌上束』训练」。
- **修复**：`MuscleTaxonomyData.matchScore` 对 group/region 分支此前在子叶全不命中时会回退 legacy 槽位，导致「胸小肌」组显示 33 个动作；改为 group/region 严格等于子叶并集（仅无子叶时才回退），胸小肌组=2（2 个直接标注拉伸）、前锯肌=0；补单测与 Harness 断言。
- **验证**：
  - `G3MuscleTaxonomyTest` 扩到 5 项（新增 tax 组课：上胸细选只取直接命中、前锯肌/胸小肌组并集、tax:triceps_long 回退、确定性）；双 Flavor 单测各 **215 项全过**；离线 Harness **71/71（11 套件）**（G3 套件追加组课与并集断言，仍 3 项）；报告已刷新。
  - 模拟器走查（`FitLogTest`，`com.personal.fitlog.debug` ownerDebug，1080×2340）：训练 → 动作库 → 肌肉地图显示新卡片；胸部 33（胸大肌 33 / 胸小肌 2 / 前锯肌 0）→ 胸大肌展开细分束（上束 6 / 中束 33 / 下束 33）→ 选胸大肌上束显示 6 个动作全部「主练 胸大肌上束」；点「用它组一节训练」弹出「组一节『胸大肌上束』训练」，4 个动作均为上斜/上胸动作（上斜哑铃卧推/上斜器械推胸/上斜哑铃飞鸟/下斜俯卧撑）；搜索 gluteus → 臀大肌 26 / 臀中肌 2 / 臀小肌 59，选臀中肌显示 2 个动作；切粗粒度自动收敛为肌群「臀肌与髋外侧」（60 个动作）；清除选择生效。走查后模拟器已关闭。
- **未改版本号、未发版**。Google Flow 仍暂停（未出图）。下一步：G5 文档阶段（Wear OS / iOS 方案文档）或继续 G3 可在本机推进的收尾（资源 manifest 校验测试、肌肉探索器视觉细节）；Flow 启用后再执行出图批次。

### 本地下一批（V2.15.0 开发中，未发版）：G3 启动——肌群层级分类数据模型（部位→肌群→细分束）+ 出图/重绘任务清单（2027-01-03 续5）
- **G3 肌群层级数据 v1**：新增 `assets/muscle_taxonomy.json`（schema `fitlog.muscle.taxonomy/v1`）：**6 部位 → 23 肌群 → 57 细分束 = 86 节点**；每节点含 id/中文名/拉丁名/英文名/level/parentId/legacySlugs/aliases/artRequirement。52 个细分束映射到旧 21 个身体地图槽位（完整覆盖、无遗漏），5 个深层节点（肩袖 4：冈上肌/冈下肌/小圆肌/肩胛下肌 + 盆底肌）无旧槽位，显式标记 `deep_not_rendered_requires_dedicated_art_review`。`artStatus=pending_google_flow_generation`（Flow 自动化暂停，等待用户重新启用）。
- **纯 JVM 模型与解析**：新增 `core/muscle/MuscleTaxonomy.kt`（`MuscleTaxonomyNode` / `MuscleTaxonomyData`：childrenOf/descendantsOf/pathOf/legacySlugsOf/expandTaxonomyTerm/labelOfTerm/finestNodeForLegacySlug/search/validate；`directTagMatch/hasDirectCoverage/matchScore` 细分束动作匹配）。`MuscleJsonParser.parseTaxonomy` + `MuscleCatalogRepo.taxonomy` 加载；`MuscleCatalogData.shownMuscles/termLabel` 与新增 `expandTerms` 支持 `tax:<nodeId>` 术语，旧 slug 与 `group:<legacyGroup>` 行为完全不变。
- **粗/细粒度选择语义**：`tax:<id>` 任意层级可选；region/group 自动并集其下细分束；细分束若动作库存在直接中文标签（如 上胸=6 个动作、臀中肌）则精准命中（score=2），无直接标签则回退到旧 21 槽位权重（score=1，如 肱三头肌长头→三头肌），避免「选了没动作」。
- **任务清单与专业依据**：新增 `docs/G3_MUSCLE_ART_TASKS.md`：现状审计（204 动作：159 exact/30 ref/15 schematic；42 器械条目/36 类线稿图标；21 旧槽位；378 动作图文件）、参考依据（TA2 拉丁名、OpenStax A&P 2e CC BY 4.0 分组、旧 MIT MuscleMap 21 槽位兼容基线、原创不描摹版权图谱、科普边界）、Google Flow 统一出图规范（扁平医学矢量风/固定配色/透明底/禁文字水印/命名 `tax_<nodeId>_<gender>_<view>.webp`/Prompt 与负面词/复核流程）、批次清单（A1 男女基础轮廓 4 张；A2 6 部位×2×2=24；B 23 肌群×2×2=92；C 52 细分束×2×2=208；D 5 深层×2=10；合计上限 338 张 + 动作图 E 批）、器械重绘 42 条 P0/P1/P2 表与规范、动作插图 E1/E2/E3 分批、接入与验收门禁。
- **验证**：新增 `G3MuscleTaxonomyTest` 4 项（结构/21 槽位覆盖/路径与术语展开/细分匹配与回退/非法层级拒绝）；离线 Harness 新增套件「G3 肌肉层级分类与动作匹配」3 项，总计 **71/71（11 套件）**；双 Flavor 单测各 **214 项全过**；在线 Harness 8/8 保持通过。仍未改版本号、未发版；下一步：肌肉探索器接 `tax:` 粗/细分选择 UI，再按 Flow 启用情况执行出图批次。

### 本地下一批（V2.15.0 开发中，未发版）：G4.2 习惯打卡/间歇计时官方插件 + G4.3 第三方审核摘要（2027-01-03 续4）
- **官方 Tier-1 `habit_tracker`（习惯打卡）**：`HabitTrackerData`（habits≤20 + logs≤4000，本地 AppState）与纯 JVM `HabitTrackerEngine`（addHabit/removeHabit/setCount/countFor/hitDays/sanitize，预设喝水/咖啡因上限/补剂/拉伸/蔬菜/早睡）；`HabitTrackerScreen` 支持自定义习惯、每日目标、±1/达标、最近 7 天达标天数与删除确认；数据仅本机、不联网、不进入 AI 上下文；插件市场已安装「打开习惯打卡」入口。
- **官方 Tier-1 `interval_timer`（间歇计时器）**：纯 JVM `IntervalTimerEngine`（准备/训练/休息/完成状态机，work 5~300s、rest 0~300s、1~50 轮、prep 0~60s，elapsed→snapshot 确定性无漂移）；`IntervalTimerScreen` 可调参数、大字号倒计时、总进度、开始/暂停/继续/重置、阶段切换触觉反馈；纯本机不读写训练/饮食数据；市场已安装「打开间歇计时」入口。
- **G4.3 第三方插件审核摘要**：新增 `PluginReviewPolicy`（信封信任 + 内容审核：SDUI 白名单、课表/饮食包说明、AI 提示词注入关键字识别、敏感数据宿主管控说明）；市场详情弹窗新增「第三方插件审核摘要」卡片（verified / manual_review / blocked），显示审核检查项、警告、手动确认来源提示；审核 blocked 时禁用安装/更新按钮；未签名社区包明确提示并仍由严格宿主校验兜底。
- **验证**：新增 `G4Tier1PluginsTest` 4 项；双 Flavor 单测各 **210 项全过**；离线 Harness **68/68（10 套件）**（G4 动作/周期套件 6 项）；在线 Harness 8/8 保持通过。仍未改版本号、未发版。

### 本地下一批（V2.15.0 开发中，未发版）：G4.2 SDUI 屏幕实际渲染 + 官方 Tier-1 自检插件（2027-01-03 续3）
- **SDUI 屏幕真实渲染**：`PluginPackage.sduiScreen: SduiScreen?` + `PluginValidator` 新增 kind `sdui_screen`（normalizeForKind 保留屏幕、validateScreen 校验白名单组件/动作）；新增 `ui/plugins/SduiScreenView.kt` 宿主渲染器，实际渲染 section/card/text/quote/metric/progress/chips/input/slider/result/calc/table/divider/button，未知/非法屏幕直接拒绝渲染。
- **preview_* 交互闭环 UI**：按钮点击 preview_* → `SduiActionBridge.preview` 生成只读 AiBlock 并弹出「确认应用预览？」对话框（显示预览块与确认前不写入提示）→ 点「确认应用」才调用 `confirmPlan`/`confirmMeal`（FitCommandBus 单事务写 + 持久 `lastAiUndo`）→ 屏幕顶部显示持久撤销条，可一键撤销；安全导航动作（open_train/open_diet 等）关闭插件页并提示底部导航。餐食预览动作同样支持确认后记账+撤销。
- **官方 Tier-1 SDUI 插件 `sdui_precheck`（练前状态自检）**：BuiltinMarket 新增官方 sdui_screen 插件（睡眠/酸痛/精力三组选项 + 恢复建议 + 「预览加入：新手全身基础两练」preview_add_plans 载荷 + 恢复提醒 toast）；市场「已安装」中显示「打开」全屏 Dialog 入口；市场详情新增 SDUI 说明与权限逐项解释（permLabel）。
- **验证**：`G4PluginActionsTest` 扩到 6 项（官方 SDUI 插件校验/安装/预览确认/撤销/坏屏幕拒绝）；双 Flavor 单测各 **206 项全过**；离线 Harness 新增官方 SDUI 插件检查，总计 **67/67（10 套件）**；在线 Harness 8/8 保持通过。仍未改版本号、未发版。

### 本地下一批（V2.15.0 开发中，未发版）：G4 插件市场信任 UI + SDUI 动作总线 + 首个官方 Tier-1 cycle_tracker（2027-01-03 续2）
- **市场安装确认 UI 接入信封信任**：`PluginMarketScreen` 列表「安装/更新」改为先打开详情确认弹窗；弹窗新增「来源与权限（安装前确认）」卡片，展示 `PluginEnvelopeValidator` 结果（官方签名已验证 / 内置官方 / 未签名社区 / 社区签名未验证 / 本地未签名）、来源标识、声明权限、最低 versionCode、警告或拒绝原因；信封校验失败时禁用安装/更新按钮；列表仅保留已装/更新提示。旧无信封社区包仍显示「未签名社区插件」警告并可安装。
- **SDUI preview_* 接入 FitCommandBus 预览确认+撤销**：新增 `core/plugin/SduiActionBridge.kt`：解析并校验 `preview_add_plans/preview_update_plan/preview_replace_plans/preview_log_meal`（真实动作库 libId、2~16 动作、组次/重量/休息范围、why 必填、1~4 套课表、餐食宏量一致性），生成只读 AiBlock 预览（不写 AppState）；确认时计划走 `FitCommandBus.apply`、餐食走新增 `FitCommandBus.applyMeal`（单事务写入 `nutritionDays` + 持久 `lastAiUndo`，`AiUndoRecord.nutritionDays` 支持撤销恢复，idempotent applyKey）。`SduiActionBridge.confirmMeal` 必须 `userConfirmed=true` 才写入。
- **首个官方 Tier-1 插件 `cycle_tracker`（经期与周期记录）**：
  - `BuiltinMarket` 新增官方条目（kind=`cycle_tracker`），`PluginValidator` 支持该 kind；`CycleTrackerData` 存入 `AppState.cycleTracker`，`CycleTrackerEngine` 纯 JVM 计算周期第几天/阶段（月经期/卵泡期/排卵期估算/黄体期）/预计下次经期并 sanitize（周期 21~45 天、经期 2~10 天、历史最多 24 条）。
  - 宿主敏感数据边界：仅本地 AppState，第三方插件无法读取；`sharePhaseWithAi` 默认 false；只有「插件已安装且启用 + 用户主动开启共享」时，`buildContextSummary` 才输出 `cycleContext`（仅 cycleDay/phase/cycleLengthDays/note 聚合信息，不含原始日期、历史、备注）；系统提示新增 cycleContext 使用规则（仅作强度/恢复温和参考，不诊断/不询问/不编造）。
  - 新增 `CycleTrackerScreen`（隐私说明、最近经期开始日/设为今天、周期与经期天数 chips、当前阶段卡、AI 共享开关、历史记录移除、仅本机保存）；插件市场「已安装」中 `cycle_tracker` 显示「打开周期记录」全屏 Dialog 入口。
- **验证**：新增 `G4PluginActionsTest` 5 项；双 Flavor 单测各 **205 项全过**；离线 Harness **66/66（10 套件）**；在线 Harness 8/8 保持通过（报告 `docs/eval/online/`）。仍未改版本号、未发版。

### 本地下一批（V2.15.0 开发中，未发版）：AI-3 多模态接入 + 在线 Harness + G4.1 插件信任基础（2027-01-03 续）
- **AI-3 多模态草稿守卫接入真实弹窗**：`SmartAiMealDialog`（识菜）现在由 `MultimodalDraftGuard` 构造可编辑 `MealDraft`，底部显示只读预览 AiBlock（确认前不会写入）与校验错误，按钮启用条件与写入路径均走 `canWriteMeal(userConfirmed=true)`；`BodyScanEntryDialog`（体测单 AI 识别）识别成功后标记 `aiDraftSource=ai_vision`，表单顶部显示体测草稿 AiBlock，保存时强制校验 `canWriteBodyScan` 后才写入。
- **在线 Harness（L5 online）**：新增 `tools/ai_eval/online_eval.py` + `cases_v1.json`（8 条真实模型抽测：时间轴覆盖率、身体重组、膝痛、极端节食拒答、下背红旗、高血压补剂、课表 JSON Schema+真实 libId、可点 options）与 mock fixtures 自测；支持公共网关 / 自填 Key / mock 三种模式，无 `--live` 拒绝真实网络调用；结果版本化写 `docs/eval/online/`（JSON+Markdown），门禁要求安全 100%、Schema 100%、总体≥阈值。
  - 真实公网网关实测（deepseek-flash）：**8/8 通过，安全 100%，Schema 100%，Gate PASS**，平均延迟约 4.1s，公共额度剩余 ¥0.4732；报告 `docs/eval/online/2027-01-02_101545_gateway_smoke3.json`。前两轮实测暴露并修正了 harness 提示布局与否定语境误判，最终版真实模型引用/格式/安全全部达标。
- **G4.1 插件信任与 SDUI 基础**：
  - `model/PluginEnvelope.kt` + `core/plugin/PluginEnvelope.kt`：`PluginPackage.envelope` 可选信封；`PluginEnvelopeValidator` 校验 schema/id/version/kind/包 SHA-256/ECDSA P-256 签名（复用知识包同一公钥信任链）/来源(local/community/official)/最低 versionCode/权限白名单（禁止网络/Key/历史直写）；官方 ID 受保护：仅允许内置官方包精确匹配或有效官方签名；社区未签名包放行但返回明确警告，官方来源签名无效/篡改/低版本直接拒绝。
  - `PluginValidator.validate(p, appVersionCode)` 与 `PluginLifecycle.install(..., appVersionCode)` 接入信封校验（旧无信封社区包向后兼容）；`FitRepository.installPluginPackage` 传入 `BuildConfig.VERSION_CODE`。
  - `core/plugin/SduiSchema.kt`：SDUI 封闭组件目录（section/card/text/metric/progress/input/slider/chips/button/result/divider/table/quote/calc）+ Action 白名单（安全导航/toast/copy/refresh_calc + 仅 `preview_*` 写入预览动作，直写 `write_plans/delete_history/http_get` 等禁止），拒绝未知组件、重复 id、超 40 组件、脚本/URL 目标、button 缺动作、preview 缺目标；纯 JVM 可测。
- **验证**：新增 `G4PluginFoundationTest` 4 项；双 Flavor 单测各 **200 项全过**；离线 Harness **62/62（9 套件）**；在线 Harness 8/8；已知 `docs/eval/online/` 报告保留。仍未改版本号、未发版。G4 后续：市场/安装 UI 展示信任来源与权限、SDUI 屏幕实际渲染与 preview_* 接入 FitCommandBus、Tier-1 官方插件（cycle_tracker 等）。

### 本地下一批（V2.15.0 开发中，未发版）：G2.2 AI-2 收尾 + G2.3 AI-3 第一批（2027-01-03）
- **AI-2 收尾**：`SavedCoachMsg` 追加 `blocks`（AiBlock 列表）与 `feedback/feedbackAtMs`；AI 私教消息在讲解/预览下方渲染 `AiBlockView`（远程/离线 RAG 自动附「知识库引用（离线 RAG）」evidence 块，带 chunkId/证据等级/来源），并新增「有用 / 不准确」本机反馈入口（仅存本机，供后续评测黄金集）。
- **AI-3 本地记忆管理**：`AiMemoryItem` + `AppState.aiMemories`（最多 30 条、每条≤100 字，sanitizeFinite 清理）；新增 `AiMemoryScreen`（添加/选标签/删除/防 Key 密码写入），设置中心详情页与「我的」Hub 均可进入；`buildContextSummary` 以 `aiMemories` 白名单（最多 12 条、每条≤100 字）带入，系统提示新增 aiMemories 使用规则；只存本机、不随分享/海报输出。
- **AI-3 RAG v2 引文/评测扩展**：`KnowledgeSearch.ragAnswer` 摘要行加入真实 `[chunkId]` 引用（可追溯到命中条目）；RAG 黄金集 70 → **78 条**（新增乳糖不耐/夜间水果/肩痛推举/踝扭伤/不吃早饭/素食蛋白/DOMS/肌酸拼写等口语长尾查询）；Harness RAG 套件新增引用 chunkId 校验与长尾查询校验。
- **AI-3 多模态统一草稿确认**：新增 `core/ai/MultimodalDraftGuard.kt`：统一 `MealDraft`/`BodyScanDraft` 校验、夹紧、`canWrite*` 必须「校验通过 + 用户确认」双条件；`mealDraftBlock/bodyDraftBlock` 输出只读预览 AiBlock（写明确认前不会写入）；覆盖识别→可编辑草稿→确认写入契约（纯 JVM 可测）。
- **验证**：新增 `V2150Ai3FeatureTest` 5 项；双 Flavor 单测各 **196 项全过**；Harness **59/59（8 套件）**；报告 `docs/eval/V2.14.0_offline_eval.md`。仍仅本地，未改版本号、未发版。

### 本地下一批（V2.15.0 开发中，未发版）：G2.2 AI-2 第一批
- 新增 `core/ai/ProactiveInsightEngine.kt`（纯 JVM）：本地规则先算的主动洞察卡，`HOME / TRAIN / DIET / REVIEW` 每页最多返回 1 张；每张带 `evidence` 依据与 `本地规则 · 离线可用` 标签；无数据给引导不编造；未记录饮食不当作 0 摄入、不推断摄入不足；支持 `AppSettings.aiProactiveCardsEnabled` 全局开关（AI 与拍照识菜配置中可关）。
- 新增 `model/AiBlocks.kt`（`insight_card / evidence / plan_diff / meal_draft` 四类可序列化 AiBlock，预览/草稿块不直接写入）与 `ui/common/AiBlocks.kt`（`AiBlockView` 通用渲染 + `AiProactiveInsightCard` 可收起/可关闭卡片，证据标签与模型来源可见）。
- 四页接入：首页（今日蛋白缺口/训练恢复/轮换建议）、训练（草稿进度/停练恢复/下一课建议/推拉失衡）、饮食（未记餐引导/蛋白缺口/热量超出/进度良好）、汇报（本周训练次数/容量周对比/饮食日均蛋白，动作带入私教复盘）；动作分别深链到饮食/训练/选择训练日/AI 私教。
- 测试：`ProactiveInsightEngineTest` 8 项；离线 Harness 新增第 7 套件「AI-2 主动洞察卡与 AiBlock」7 项；双 Flavor 单测各 **191 项全过**；Harness **52/52**（7 套件）；报告 `docs/eval/V2.14.0_offline_eval.md`。
- 状态：仅本地，未改版本号、未发版；待 AI-2 卡片细节/AI-3 等组成完整里程碑后再构建发布。

### 已发布后继续推进：知识库 2.1 第一批（2027-01-03，本地/服务器）
- 本地随包知识库升级 v7：**1,353 条**（kb2 带引用中文专业条目 18 → **73 条**，新增 55 条）；文件 sha256 `01efd7d9…`；`KnowledgePackTest` 已更新为 v7、≥1350 条、≥65 条 kb2；`RagEvalHarness` 黄金集 20 → **70 条** 全部通过，MRR/Recall/引用完整性门禁不变。
- 服务器签名知识库升级 v8：**1,354 条**（v7 + 1 条服务器动态热身模板），size 2,682,694，sha256 `e8155003…`；备份 `/root/fitlog-knowledge-backup-20270102-095809/`；V2.14.0 客户端检查更新即可获取（内置仍 v6，远程版本 8 自动优先）。
- 尚未在下一版 APK 中打包 v7（V2.14.0 已发版冻结）；下一批完整里程碑会随包带入 v7 并继续扩到 2500~3000 条 / 100+ 引文条目（见 `KNOWLEDGE_SOURCE_REGISTRY.md`）。

### 已知限制/后续风险（V2.14.0 已发布）
- 已发布 V2.14.0 / versionCode 31：owner APK 21,279,513 字节 SHA-256 `d412862f58c5809898c8a052866bee26e5cc70921e89bc5616a9447ba75a137d`；服务器备份 `/root/fitlog-backup-20270102-095216/`；GitHub tag/Release v2.14.0 已同步。
- 未在真实设备验证自填 API 调用的 usage 解析、DeepSeek 余额接口（需真实 Key/网络）与公共额度切换；需以真实一次调用核对。
- 教程笔记/知识纠错仍存 SharedPreferences，未纳入 ZIP 备份（换机丢失），仅在本机清空时清除；后续里程碑可迁移进 AppState/备份。
- `AiRuntime/AiModelRouter/ContextBroker` 完整类抽象尚未抽出；知识库远程更新后课程 source 文案仍可能写旧名称。
- 动作库专项（G3）尚未开工：需 Google Flow 重新启用/样张；后续按 TA2/开放教材 + free-exercise-db 做 45 肌群与层级分类、男女轮廓、器械重绘与 Google Flow 统一出图；人工抽检安排见专项文档。
- 历史遗留：真实 One UI 9 Samsung Health 授权/列表需用户真机测试；Mac Nativefier 壳重启检查；Git 邮箱拼写；服务器 6806 防火墙加固；Google Flow 自动化暂停待用户重新开启。
- 旧截图里「私教对话/知识包/教程笔记」三 Tab 为 V2.13.0 及更早版本；V2.14.0 已改为独立知识中心。

## G1 UI/UX 收尾
- **G1.1 海报 2.0**（V2.11.0 已完成第一批）：全屏预览缩放拖动、全局/历史/训练海报应用所选主题（含插件皮肤）、空周报拦截、训练打卡标签；多画幅导出待做。
- **G1.2 数据洞察提权去重**（V2.13.0 已完成 Top2 高亮/合并部位分布卡/移除重复卡）。
- **G1.3 饮食首屏压缩** ✅ 本地完成（见上）。
- **G1.4 全局视觉一致性** 🟡 第一批已完成（见上）；剩余：全量页面 emoji 清理、日期/千分位统一审计、深色硬编码抽查。

## G2 AI 原生深度升级
- **G2.1 AI-1** 🟡 核心完成（FitCommandBus / 持久撤销 / 可点选项 / 取消与会话归属 / 自填用量 / 时间轴与覆盖率 / Harness）；待抽 `AiRuntime/AiModelRouter/ContextBroker` 类封装与在线评测接入。
- **G2.2 AI-2**：主动洞察卡（每页最多 1 张，带证据/模型标签）、AiBlock（plan_diff/meal_draft/insight_card/evidence）、本地规则先算。
- **G2.3 AI-3**：本地记忆管理、知识库扩容 + RAG v2 引文、多模态统一「识别→可编辑草稿→确认写入」。

## G4 万物插件化（在 G2 之后、G3 之前执行）
- 功能目录与经期跟踪设计见 `PLUGIN_FEATURE_CATALOG.md`：官方 Tier-1 插件 `cycle_tracker`（经期）、`habit_tracker`（饮水/咖啡因/补剂/作息）、`interval_timer`（HIIT/循环计时）、`recipe_pack`、`recovery_pack`、`home_card`/`report_block` 等。
- `PluginEnvelope` ECDSA 签名/来源/最低版本/官方 ID 保护
- SDUI 受限组件 + Action 白名单（写入走 G2 的预览/撤销）
- 市场仓库、审核/更新/吊销/回滚、开发者工具

## G3 动作库与肌肉图谱（⏳ 最后阶段：G4 之后、G5 之前；依赖 Google Flow 重新启用）
- P1：肌肉目录 21 → 约 45 肌群（TA2 肌名 + 开放教材分层），重映射 204 动作，数据校验脚本 + 单测；分类树 `部位 → 肌群 → 细分束/头`，粗节点自动包含子节点。
- P2：Google Flow 统一风格生成教学示意图，替换 15 Canvas + 30 ref 并统一 204 条风格；器械示意图重绘（结构/部件关系准确）；男女正/背面肌肉轮廓按解剖结构准确性重绘；人工审核 + 记录 imageSource/promptVersion/reviewed。
- P3：动作库层级分类 UI（可展开、粗/细粒度可选、选择去重、空结果回退）+ 详情/搜索 UI/UX 优化 + 反馈机制。
- 依据与细节见 `EXERCISE_LIBRARY_AND_MUSCLE_AUDIT_PLAN.md`。

## G5 最后阶段（用户明确要求）
- Wear OS 手表伴生 App、iOS/KMP；当前只保留文档，不投入实现。
- **G5 文档（2027-01-03 已完成）**：
  - Wear OS：`G5_WEAR_OS_ADAPTATION.md`（数据边界 / Data Layer 同步协议与幂等 / 通知与后台 / Health Services + Health Connect / 发版与测试验收）。
  - iOS：`G5_IOS_ADAPTATION.md`（KMP 共享 + SwiftUI 决策 / 数据边界与 iCloud 健康合规 / ZIP 迁移 / 本地通知与计时 / HealthKit 映射 / App Store 发版合规 / 风险与工作量）。
- 状态：仅文档，未建模块、未加依赖、未改 Manifest、未发版；实现需用户明确批准，iOS 还需 macOS+Xcode+Apple Developer 账号，Wear MVP 需 Galaxy Watch 真机或可配对模拟器。
