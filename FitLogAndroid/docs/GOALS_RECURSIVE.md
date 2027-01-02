# FitLog 递归目标树（G0 → G1 → G2 → G4 → G3 → G5）

> 规则：严格按用户确认顺序推进；每完成一个完整里程碑必须「构建 / 模拟器走查 / 自测 / 完整风险汇总 / 用户确认」后才能部署、GitHub 同步，不再单测过就发版。
> 2027-01 用户确认顺序调整：**G1 UI/UX 收尾 → G2 AI 原生 → G4 万物插件化 → G3 动作库与肌肉图谱（最后阶段）→ G5 Wear OS / iOS**。
> 用户要求：AI 改数据一律「预览确认 + 持久化撤销」；FitLog 内 AI 主动给可点选项；AI 不够智能要优先修确定性上下文 / 覆盖率规则 / Harness，而不是只改提示词；用户给的是方向建议，专业细节由实现方按可核验依据决定。

## 已发布里程碑：V2.15.0（versionCode 32，2027-01-03 已部署服务器并同步 GitHub）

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
