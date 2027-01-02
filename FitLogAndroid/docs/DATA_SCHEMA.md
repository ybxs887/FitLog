# 数据模型、计量类型、迁移与备份格式（DATA SCHEMA）

> **V2.14.0 新增字段（全部带默认值，旧数据向后兼容）**：
> - `AppState.lastAiUndo: AiUndoRecord? = null`：最近一次 AI 课表变更的持久化撤销快照（plans/draft/selectedPlanId/activePhase/applyKey/label/createdAtMs）；恢复/导入与导出时清空。
> - `AppState.appliedAiKeys: List<String> = emptyList()`：AI 变更幂等键（最多 200 条）；恢复/导入/导出时清空。
> - `SavedCoachMsg.appliedChangeKeys: List<String> = emptyList()`：消息级已应用 key（最多 8 条），驱动卡片“已应用/撤销本次应用”状态；显式撤销时由 `clearAppliedKey` 跨会话清除。
> - `SavedCoachMsg.autoAddedPlanIds/Refs/autoAddSkipped` 保留用于旧数据兼容与 add_plans 的“▶ 练这套”映射；旧描述中“自动加入”已改为“确认后加入”。
> - AI 课表写入统一经 `FitCommandBus`；`FitRepository.update` 在 plans/draft/selectedPlanId/activePhase 被手动修改时自动清除旧 `lastAiUndo`，防止撤销覆盖后续改动。
> 
- **V2.14.0 追加字段**：
  - `PlanExercise` / `DraftExercise` 末尾：`targetSpeedKmh: Double = 0.0`（跑步机速度 km/h）、`targetInclinePct: Double = 0.0`（坡度 %）、`targetResistanceLevel: Int = 0`（阻力/难度档）、`targetCadence: Int = 0`（踏频 rpm/桨频 spm/步频/跳绳频率）。旧 JSON 缺省为 0，由 `CardioMetricCatalog.normalizePlanExercise` 按动作/器械补默认；`sets=1, stepKg=0, weightKg=0` 用于有氧。
  - `AppSettings` 末尾：`aiUsageCalls/aiUsagePromptTokens/aiUsageCompletionTokens/aiUsageLastAtMs/aiUsageLastModel/aiUsageLastHadUsage`（自填 Key 本地用量）、`aiPriceInputYuanPerM/aiPriceOutputYuanPerM`（元/百万 tokens 估算单价）、`aiOwnBalanceYuan/aiOwnBalanceCurrency/aiOwnBalanceAtMs`（DeepSeek 余额可选缓存）。默认值均向后兼容。
  - `SavedCoachMsg` 追加 `appliedChangeKeys: List<String>`；`AppState` 追加 `lastAiUndo` 与 `appliedAiKeys`（详见顶部 V2.14.0 说明）。
- 教程笔记 `fitlog_coach_tutorials` 与知识纠错 `fitlog_kp_feedback` 存在 SharedPreferences；**不随 ZIP 备份导出**，彻底清空/交接重置会清除；换机不会迁移（已知限制，后续里程碑可纳入备份）。



## 1. 持久化入口与序列化配置
- 主状态文件：`context.filesDir/fitlog_state.json`（UTF-8 JSON）。
- 备份文件：`/data/data/<包名>/backups/before_restore_*.zip`（恢复前自动安全快照，保留最近 6 个）；用户导出可存至系统 Downloads 或 SAF 选定位置。
- AI 私教会话独立文件：`context.filesDir/ai_coach_history.json`（由 `FitApplication.coachHistory` 即 `CoachHistoryManager` 单例管理；存 `SavedCoachMsg` 与 `CoachProposal`，含 V2.3.1 新增的 `autoAddedPlanIds`（自动落库的 `ai_coach_*` 课表 id，用于重启后恢复「直接开练/撤销新增」状态）与 `retryQuestion`（错误气泡一键重试），以及 V2.3.3 新增的 `autoAddedPlanRefs`（`changeIdx|planIdx|planId` 精确映射）与 `autoAddSkipped`（完全重复跳过数），最多 20 段非空会话 × 60 条消息、单条 text 截 6000 字；原子 `.tmp` rename + `Mutex` + 单调 `writeSeq` 防旧写覆盖新写；**不含 API Key，默认不进 ZIP 备份**；跨重启不恢复内存 `undoSnapshot`）。
- 轻量界面 SharedPreferences（`fitlog_ui_prefs`）：`coach_bubble_y`（AI 悬浮小把手纵向位置比例）、`ai_config_handled_nonce`（**已处理过的打开 AI 配置弹窗请求 nonce**——持久化防重弹，杀进程或切「我的」不会把旧请求当新请求反复弹配置页）。
- 序列化器：`kotlinx.serialization.json.Json`（开启 `ignoreUnknownKeys = true`；建议新增字段一律放在 **data class 参数列表末尾** 并给默认值——Kotlin 已有代码存在位置参数调用，例如 `PlanExercise(...)`、`SetEntry(kg, reps, false, false)`，**在参数中间插新字段会导致编译错误或位置错传**！）。

## 2. 根对象 `AppState` 核心字段
| 字段 | 类型 | 说明 |
|---|---|---|
| `schemaVersion` | Int | 当前结构版本（normalize 设为 2） |
| `lastAppVersionCode` | Int | 上次写入状态的 App `versionCode`（用于判断是否覆盖升级及是否允许引入作者基线） |
| `onboardingDone` | Boolean | 是否完成新手引导。**覆盖升级保留 true，永不弹引导** |
| `seededBaseline` | Boolean | 是否为迷亭作者基线账号（用于筛选基线导入记录；friend 全新装为 false） |
| `userProfile` | `UserProfile` | 昵称 `nickname`、身高 `heightCm`、年龄 `age`、性别 `gender`、目标 `bioGoal`、作息 `wakeTime`/`workoutTime`、头像文件名 `avatarPhotoName` |
| `plans` | `List<WorkoutPlan>` | 课表模板列表（允许为空；空不自动复活） |
| `selectedPlanId` | String | 当前选中的模板 ID（存在 draft 时必须等于 `draft.planId`） |
| `activePhase` | String | 当前阶段标签（如 `P1` / `P2` / `CUSTOM`） |
| `draft` | `WorkoutDraft?` | 今日/当前正在进行的未归档训练草稿（含已勾组状态） |
| `history` | `List<WorkoutSession>` | 已归档历史训练，按 `endEpochMs` 倒序 |
| `bodyScans` | `List<BodyScan>` | 体测记录（体重、体脂率、骨骼肌、内脏脂肪、水分、腰围、胸/臂/臀围等 nullable 字段 + 日期），按日期倒序 |
| `nutritionDays` | `Map<String, DayNutrition>` | 以 ISO 日期 `YYYY-MM-DD` 为 key 的饮食日记录（餐食 `MealItem`、喝水、肌酸、手动活动/步数/睡眠、传感器步数）；`MealItem.aiDetail` 保存识图快照（见 4.2） |
| `mealPresets` | `List<MealPreset>` | 常吃搭配预设（`originPluginId` 标识插件来源；**绝不截断**） |
| `checkIns` | `List<CheckInItem>` | 汇报打卡记录（`date`, `timeMs`, `title`, `note`, `photoNames`, `tags`, `type`, `aiDetail` 等；按 date+timeMs 降序） |
| `installedPlugins` | `List<PluginPackage>` | 已安装插件元数据与归属派生 `importedRefIds`（经 `sanitizeInstalledForState` 校验去重） |
| `defaultPluginsSeeded` | Boolean | 默认工具插件（1RM、挂片器）是否已播种，卸载后不自动复活 |
| `settings` | `AppSettings` | 全部偏好设置（见第 3 节） |
| 其它 | `customExercises`, `customMedia`, `customTutorials`, `healthDaily`, `fixesDone`, `learnedLessons`, `coachFeedbacks` 等 | 自建动作、绑定本地媒体 URI、收藏教程链接、健康缓存、修复清单打卡、已学课程等 |

## 3. `AppSettings` 重要字段
- 饮食目标：`dailyDeficitKcal`、`trainDayTargetKcal`、`restDayTargetKcal`、`trainDayProteinG`、`restDayProteinG`、`waterTargetMl`、`waterTargetMl` / `waterCreatineTargetMl`（肌酸日）、`sleepTargetH`。
- 模块开关：`moduleNutrition`、`moduleBody`、`moduleSupplements`（默认 true，收在「设置中心」内调整）。
- 餐次：`mealSlots: List<MealSlot(id, label, guide)>`，默认槽位：`breakfast`、`lunch`、`pre_workout`、`dinner`、`other`。
- AI 接口：
  - `aiUrl`（默认 `https://api.deepseek.com/v1/chat/completions`）、`aiModel`（默认 `deepseek-chat`，用户可改为 `deepseek-flash` 等任意模型名）、`aiKey`；
  - `aiVisionUrl` / `aiVisionModel` / `aiVisionKey`：专用视觉模型配置；
  - `visionChannel`：`"main"`（**默认**，主模型接口直接看图）/ `"auto"`（主模型优先，主模型不全回退专用）/ `"dedicated"`（专用视觉接口）；
  - `foodRecogMode`：全新装默认 `"vision_llm"`；可选 `"baidu_plus_llm"`（百度标签参考 + 主模型看图）或 `"text_llm"`（纯文字）；
  - `aiCoachConsentHost`：用户已对哪个 AI 域名授权发送数据（空表示下次先弹知情同意）。
- 外观：`themeSkin`（内置 id 或 `plugin:<id>`）、`darkTheme`（旧字段兼容）。
- 反馈与同步：`hapticFeedback`（触感震动）、`soundFeedback`（提示音与计时结束音）、`autoWriteHealthConnect`、`autoReadHealthConnect`、`healthProviderPref`（健康来源偏好提示：`auto/samsung/xiaomi/huawei/garmin/manual`）。**联动规则**：设置中心关掉 `health_connect` 模块（`PluginRegistry.isEnabled(settings, "health_connect")`）时会同步把 `autoWriteHealthConnect` 与 `autoReadHealthConnect` 置 false 并隐藏两个子开关，不出现“总开关关了子开关还开着”的孤儿状态。
- 插件：`enabledPlugins: Map<String, Boolean>`、`marketRepoUrl`（自定义远程插件源 URL）。
- AI 私教悬浮小把手开关：`coachBubbleEnabled: Boolean = true`（参数列表末尾带默认值；小把手纵向位置比例 `coach_bubble_y` 存于私有 SharedPreferences `fitlog_ui_prefs`）。

## 4. 五种动作计量类型（`metricType`）
定义在 `Engine.METRIC_TYPES`：`weight_reps`、`bodyweight_reps`、`assist_reps`、`duration_sec`、`cardio_dist_time`。`metricType` 为空字符串时由 `Engine.inferMetricType(name, pattern, isDuration, isBodyweight)` 推断（兼容旧数据）。

| metricType | 适用动作 | UI 两列标签 | `SetEntry` / `SetRecord` 存储字段 | 计入力量容量 `volumeKg`? |
|---|---|---|---|---|
| `weight_reps` | 杠铃/哑铃/器械负重力量 | `重量 kg` / `次数` | `kg` = 重量，`reps` = 次数 | ✅ `kg * reps`（非 W 热身组） |
| `bodyweight_reps` | 自重引体、徒手深蹲、俯卧撑（可挂负重） | `负重(可0)` / `次数` | `kg` = 额外负重（0 即纯自重），`reps` = 次数 | ✅ 当 `kg>0` 时计入（纯自重 `kg=0` 为 0） |
| `assist_reps` | 辅助引体、辅助双杠臂屈伸 | `辅助kg` / `次数` | `kg` = **辅助重量**（越大越轻松），`reps` = 次数 | ❌ 不计（避免把辅助力当举起重量） |
| `duration_sec` | 平板支撑、静态拉伸、计时开合跳 | `方式`（或负重）/ `秒数` | `reps` = 秒数，`kg` 可 0 或负重 | ❌ 不计 |
| `cardio_dist_time` | 跑步、爬坡、单车、椭圆机、划船机 | `时长(分)` / `距离km` | `minutes` = 分钟（Double），`distanceKm` = 公里（Double）；`reps` 兼容保留 | ❌ 不计（单独统计有氧分钟与公里） |

- `PlanExercise` 额外字段：`targetMinutes`、`targetDistanceKm`（有氧目标预设值）；`DraftExercise` 同步携带 `metricType`、`targetMinutes`、`targetDistanceKm`。
- `ExerciseRecord` 额外字段 `metricType`；格式化展示统一用 `Engine.formatRecordSet(mt, isDuration, st)`（有氧输出 `"20分/2.5km"`，避免显示成 `"20秒"`；当 `rir != null && !warmup` 且非有氧/计时时自动追加 `·RIR2` / `·RIR5+`）。

### 4.1 每组 RIR 余力字段（`SetEntry.rir` / `SetRecord.rir`）
- 定义位置：两个 data class **参数列表最末尾**：`val rir: Int? = null`（kotlinx.serialization 反序列化老 JSON 缺失该字段时自动填 `null`，V1/V2.0/V2.1 数据 100% 兼容；单测 `TrainingInsightsTest.rirSerialization_backwardCompatibleWithOldRecordsWithoutRir` 守护）。
- 取值语义：`0` = 完全力竭，`1` = 还能再做 1 次，`2` = 还能再做 2 次，……，`5` = `5+` 次及以上余力（UI 显示 `5+`）；`null` = 未记录（不强求用户填）。
- 写入入口：仅 `FitRepository.setSetRir(exIdx, setIdx, rir)` 修改（内部 `coerceIn(0, 5)`，单组生效不批量扩散）；`toggleSet`、`updateSet`、`setAllSetsWeight`、`applyLastSessionToDraftExercise` 均**不改动已有 RIR**（套上次数据只套重量次数距离时长，RIR 是当组真实体感不照抄）。
- 归档规则：`finishWorkout` 落盘 `SetRecord` 时，热身组（`warmup == true`）强制写 `rir = null`，非热身组保留 `rir`。
- UI 规则（反臃肿约束）：只对 `metricType in {"weight_reps", "bodyweight_reps", "assist_reps"}` 的动作渲染 `RIR` 表头与格子（`TrainScreen.rirExerciseSupported`）；`duration_sec`、`cardio_dist_time`、拉伸保持原 3 列布局；每行高度仍为 48dp；未填 RIR 只显示融入底色的小圆点 `·`。
- 备份与 CSV：JSON 状态文件和 ZIP 备份自动包含 `rir`；Strong/Hevy CSV 导入导出格式**不增加 RIR 列**以保证外部兼容。

### 4.2 餐食识图存档字段 `MealAiDetail`（V2.3.2）
- 定义位置：`Models.kt`
  - `MealAiItem(food: String, portion: String = "", kcal: Int = 0)`；
  - `MealAiDetail(score: Int = 0, engineLabel: String = "", items: List<MealAiItem> = emptyList(), tags: List<String> = emptyList(), warnings: List<String> = emptyList(), advice: String = "")`；
  - `MealItem.aiDetail: MealAiDetail? = null` 与 `CheckInItem.aiDetail: MealAiDetail? = null` 均在参数列表**最末尾**并带默认值（`@Serializable`，旧 JSON 缺失时反序列化为 `null`，V2.3.1 及更早存档按原样显示，不渲染识图分析卡）。
- 写入链路：`MealAnalysis.toMealAiDetail(engineLabel)`（`ui/nutrition/FoodAiAnalyzerPanel.kt`）把保存前识图结果压成快照，字段上限：`engineLabel ≤ 120` 字、`items ≤ 12`（`food ≤ 80`、`portion ≤ 60`、`kcal ≥ 0`）、`tags ≤ 10`（每条 ≤ 40、去空）、`warnings ≤ 8`（每条 ≤ 240、去空）、`advice ≤ 800` 字。`FoodAiAnalyzerPanel.onResult(analysis, photos, engineLabel)` → `SmartAiMealDialog.onSaved(..., aiDetail)` → `FitRepository.addMealWithPhotos(..., aiDetail)` 写入 `MealItem.aiDetail`；`FitRepository.addCheckIn(item, ..., mealAiDetail)` 对 `type == "meal"` 的打卡写 `CheckInItem.aiDetail`，同步到饮食账本的餐食（`syncToMeals`）也写入同一份快照。
- 回看与编辑：`MealDetailDialog` 在备注下方用 `MealAiDetail.toMealAnalysis(name, kcal, proteinG, carbG, fatG)` 还原并复用 `MealAnalysisCard(showMacros = false, showTitle = false)`，标题「识图营养分析（已随记录存档）」；**总量（kcal/蛋白/碳水/脂肪）取餐食当前账本数值**，评分/引擎标签/分项拆解/标签/警告/建议来自快照。编辑保存使用 `meal.copy(...)` 保留 `aiDetail`。`CheckInScreen` 的饮食打卡同步展示 `MealAnalysisCard`。
- 备份与合并：`AppState` 内的 `aiDetail` 随 `fitlog_state.json` 与 ZIP `data.json` 自动往返；`LogicV2.mergeStates` 保留传入状态（含 `aiDetail`）；`BackupManager` 默认 ZIP 仍将 4 个 API Key 置空，不因新增字段改变 Key 隔离规则。单测 `core/MealArchiveAndHydrationTest.kt` 6 项守护。

### 4.3 课表来源 / 方案批次 / 加入时间与内容感知查重（V2.3.3）
- `WorkoutPlan` 在参数列表**最末尾**追加三个带默认值字段（旧 `fitlog_state.json`、旧 ZIP 备份、旧插件/模板 JSON 缺字段时自动取默认值，V2.3.2 及更早数据 100% 可读）：
  - `source: String = ""`：来源码，取值见 `PlanStandards`：`ai`（在线 AI）、`ai_offline`（本机离线规则引擎）、`plugin`（插件包，也兼容非空 `originPluginId`）、`starter`（示例模板库）、`muscle`（肌肉地图）、`draft`（自由训练存课表）、`manual`（编辑页新建 / 历史回放存模板）；空串为旧数据，由 `inferSource` 按 id 前缀（`ai_coach_`/`off_`/`ai_plan_`→AI、`tpl_`→示例、`muscle_plan_`→肌肉地图）与 `originPluginId` 推断，仍无法判断返回 `legacy`，**UI 对 legacy 不显示来源标签，绝不误标成自建**。
  - `batchTitle: String = ""`：方案/批次短名（如「减脂推拉腿三练」「新手推拉入门」「自由训练」「历史训练」「胸部」），用于统一命名 `<batchTitle> · <训练日名>` 与卡片「方案：xxx」元信息；名称已包含批次时不重复显示方案行。
  - `createdAtMs: Long = 0L`：加入「我的计划」的时间戳；`0`（旧数据）不显示假日期，>0 时卡片显示 `yyyy-MM-dd 加入`。
- **命名规范**：`PlanStandards.composeName(dayName, batch)` 统一拼成 `<方案短名> · <训练日名>`，总长 ≤30 字；已带同批次前缀或名称已含 ` · ` 分隔符时幂等不重复拼接；超长先截批次（≤12 字）再压缩训练日部分。
- **查重语义（内容感知，不再只看名字）**：`PlanStandards.contentSignature(plan)` 顺序敏感地比较每个动作的 `libId`（空则用 trim 后动作名）、组数、min/maxReps、重量（有限安全转换）、目标分钟/距离、`isDuration`、`metricType`；`resolveUniqueName(base, signature, existing)` 仅当**同名且签名完全一致**才判为重复（跳过，不新增），同名但内容不同则返回 `（2）/（3）…` 后缀名（先预留后缀宽度再截短 base，保证 ≤30 字）；同一批变更内的重复课表也参与查重，同批完全相同的第二套会被跳过并计数，**绝不静默丢弃**。
- **AI 消息映射字段**：`SavedCoachMsg` 末尾追加 `autoAddedPlanRefs: List<String> = emptyList()`（元素 `"changeIdx|planIdx|planId"`，被跳过的计划不写 ref）与 `autoAddSkipped: Int = 0`（本次自动加入跳过的完全重复套数；`0` 同时表示旧消息/从未尝试）。UI 优先用 refs 精确定位「▶ 练这套」对应的课表；旧消息无 refs 时只按课表名精确/` · 后缀`匹配，匹配不到不显示按钮（不做位置兜底）。
- 单测 `core/PlanStandardsTest.kt` 13 项 + 更新后的 `CoachOfflinePlannerTest` 守护；真机 E2E 31 项见 `verification/ui_audit_v233/`。

## 5. 核心计算口径
1. **容量 `volumeKg`**：在 `FitRepository.finishWorkout` 与 `logPastWorkout` 中计算：排除 `isDuration`、`cardio_dist_time`、`assist_reps` 以及 `Engine.isStretchExercise(name, pattern)`（名称含拉伸/伸展/泡沫轴），仅累加非热身 `!warmup` 组的 `kg * reps`。
2. **PR、加重与 RIR 提醒**：`LogicV2.findPRsInDraft` 识别重量×次数新纪录；下一次参考重量更新只针对 `weight_reps` 的模板动作；`Engine.progressionAdvice` 在基础建议后调用 `rirAdviceSuffix`：只有当上次工作组**至少有 2 组记了 RIR** 且平均 RIR `<=0.6`（接近力竭）或 `>=3.5`（余力过大）时才追加简短提示，RIR 适中时返回空串保持静默。
2.1 **实战转课表模板（`TrainingInsights.sessionToPlanTemplate`）**：把某条 `WorkoutSession` 的工作组（排除 `warmup` 和 `isStretchExercise`）转换为 `phase="CUSTOM"`、`isCustom=true` 的新 `WorkoutPlan`：每个动作 `sets` 取实际工作组数（1~12 夹紧），`weightKg` 取该动作工作组出现次数最多的 `kg`，`minReps/maxReps` 取实际次数最小/最大值（UI 层已在 `minReps == maxReps` 时显示单值而非 `12~12`），`stepKg` 在 `1~17.5kg` 时为 1.0 否则 2.5。通过 `repo.savePlanTemplate` 保存（不覆盖原 ID，不影响已勾草稿与轮换）。
3. **营养目标（`Engine.computeNutrition`）**：
   - **肌酸日饮水目标（V2.3.2 文档同步，逻辑随 V2.3.2 修复周报口径）**：当 `settings.moduleSupplements && day.creatine` 时饮水目标用 `settings.waterCreatineTargetMl`（默认 2800 ml），否则用 `settings.waterTargetMl`（默认 2500 ml）；`LogicV2.weeklySummary` 的 `waterHitDays` 也按当天实际目标 `target * 0.9` 统计。补剂开关（`DayNutrition.creatine`，`repo.toggleCreatine(date)`）只影响饮水目标，不改热量与三大营养素目标。
   - `safeFloor = max(BMR, 1200)`（热量摄入永不低于此底线）；
   - 优先级：`manualActiveKcal > 0`（手动填活动消耗，按 BMR + 活动 - 缺口重算）> `health.activeKcal`（Health Connect 活动消耗高于 350kcal 部分给 0~200 kcal 有限加成）> `day.sensorSteps`（本机计步传感器步数，估算活动消耗并在超出基线后给 0~150 kcal 正加成，不拉低基础目标）> 默认目标；
   - `steps` 展示优先级：`manualSteps > health.steps > sensorSteps`。
4. **训练草稿正式计时、热身守卫与套上次不变量（`FitRepository`）**：
   - `WorkoutDraft.startedAtMs: Long?` 是「正式计时」起点（UI 显示 `⏱ 正式组计时 mm:ss（勾第 1 组起算）`）：`toggleSet` 只在 `becameDone && !st.warmup && d.startedAtMs == null` 时写入 `startedAtMs`，**勾 W 热身组绝不启动正式计时**；取消勾选也不会误启动计时。
   - 训练页进度、容量与归档资格一律只统计 `!it.warmup` 的正式组；只勾了热身组时页面「完成并归档」按钮禁用。
   - `finishWorkout(cardioNote, notes)` 遍历草稿时跳过 `ex.sets.none { it.done && !it.warmup }` 的纯热身动作；若整节课没有任何已完成非热身组则返回 `null`，**不清空草稿、不推进轮换、不写 history**。
   - `applyLastSessionToDraftExercise(exIdx)`：遍历草稿组时 `if (st.done) st` 原样保留**已勾选组的全部数值（重量/次数/距离/时长/RIR）**，只对未勾选组套用上次记录工作组数值；RIR 即使未勾也遵循 4.1 节不照抄规则。

## 6. 状态不变量与 `LogicV2.normalize`
App 启动加载、恢复备份、合并备份时都会过 `LogicV2.normalize(state, currentVersionCode)`，顺序要点：
1. **先过 `sanitizeFinite`**：所有 Double 字段保证有限非 NaN，范围夹紧（重量 0~1000kg、心率 30~240bpm、传感器步数 0~200000 等）。**NaN/Infinity 若不清洗会导致 JSON 编码抛异常，从而后续每次持久化静默失败**——这是最高优先级防线。
2. 作者基线判定：`legacyAuthor` 只在 `isUpgrading`（`lastAppVersionCode < 当前versionCode`）且状态带作者基线特征时置 true；friend 纯净全新装绝不灌入迷亭基线。
3. 设置规范化：补齐 `breakfast` 餐槽到首位（保留旧午餐/练前/晚餐顺序与自定义槽）；早餐预设按 `breakfastPresetsSeeded` 只补种一次；目标热量/蛋白范围夹紧；插件 `themeSkin` 若指向不存在或未启用的 `theme_pack` 自动回退 `"cream"`。
4. ID 去重：`plans`、`mealPresets`、`customExercises`、`history`、`bodyScans` 等按 id 去重；**`plans` 为空时绝不自动塞回默认计划**。
5. 草稿指针一致性：`draft` 非空 ⇒ `selectedPlanId = draft.planId`，`activePhase` 对齐草稿。
6. 插件清洗：`ensureDefaultPluginsSeeded` 后再经 `PluginLifecycle.sanitizeInstalledForState`（去重、跑 `PluginValidator`、重建 `importedRefIds`）。

`reconcilePlanPointers`（`PluginLifecycle`）保证任何插件安装/卸载/删除计划后：`draft != null` 时 `selectedPlanId == draft.planId`。

## 7. 版本迁移路径（V1 → V2.0 → V2.1 → V2.2 → V2.3.0 → V2.3.1 → V2.3.2 → V2.3.3）
- V1 使用同一 JSON 文件 `fitlog_state.json` 与同一签名包名。V1 数据缺少的 V2 字段由 `@Serializable` 字段默认值自动填充，再经 `normalize` 清洗。
- 覆盖升级识别 `isUpgrading`：迷亭老用户保留昵称、7 次基线训练、体测、课表和设置，`onboardingDone` 保持 true 不弹向导；同时通过升级播种逻辑补齐默认工具插件与早餐槽。
- `friend` 全新安装：`createFreshState` + 欢迎页 `completeOnboarding` 生成朋友自身体测估算与所选新手模板（可选纯净推拉腿 A/B/C 或经典四分化）。
- **V2.2.0 → V2.3.0（versionCode 4 → 5）**、**V2.3.0 → V2.3.1（versionCode 5 → 6）**、**V2.3.1 → V2.3.2（versionCode 6 → 7）** 与 **V2.3.2 → V2.3.3（versionCode 7 → 8）** 均已用 `install -r` 模拟器实测：版本号正确变更、不弹新手向导、不弹 AI 配置弹窗，昵称、连续打卡、课表与已勾组训练草稿 100% 保留（V2.3.3 朋友版 15/15、自用版 14/14，自用基线「全部 (8)」课表数量不变）。**V2.3.2 数据变更仅为 `MealItem/CheckInItem` 末尾新增可空 `aiDetail`**；**V2.3.3 数据变更仅为 `WorkoutPlan` 末尾新增 `source/batchTitle/createdAtMs` 与 `SavedCoachMsg` 末尾新增 `autoAddedPlanRefs/autoAddSkipped`**，全部带默认值，不改既有字段语义；旧课表来源由 id/`originPluginId` 运行时推断、不回写迁移，旧聊天消息无 refs 时走名字匹配，升级不会重写或丢失历史记录。`LogicV2.normalize` 的 `legacyAuthor` 仅对原本含作者基线标记的数据为真，升级不会给朋友版混入迷亭/T6100 基线；`FitRepository.loadInitial` 在版本号变大时先写一份 `pre_upgrade_v*_json_backup.json` 快照再迁移。

### 7.1 独立本机文件：AI 私教会话历史（不在 `AppState` 内）
- 文件位置：`context.filesDir/ai_coach_history.json`（由 `core/coach/CoachHistoryStore.kt` 的 `CoachHistoryManager` 读写，单例挂在 `FitApplication.coachHistory`）。
- 根结构：`CoachHistoryFile(version, currentId, sessions: List<CoachChatSession>)`，`CoachChatSession(id, title, createdAtMs, updatedAtMs, messages: List<SavedCoachMsg>)`；`SavedCoachMsg(role, text, proposal: CoachProposal?, isError, isOffline, timeMs, autoAddedPlanIds: List<String> = emptyList(), retryQuestion: String = "", autoAddedPlanRefs: List<String> = emptyList(), autoAddSkipped: Int = 0)`（`proposal` 内嵌 `CoachChange` 与 `WorkoutPlan`）。新增字段均放在参数列表末尾并带默认值，旧版 `ai_coach_history.json` 缺字段时自动取空列表/空串/0，100% 向后兼容。
- **V2.3.1 运行态与并发更新（V2.3.3 扩展 refs/skipped）**：`CoachHistoryManager.updateCurrentMessage(index, expectedTimeMs, transform)` 仅当目标消息 `timeMs` 与预期一致时才原子更新并落盘（用于 `autoInsertAddPlans`/`undoAutoAdded` 在消息上持久化或清空 `autoAddedPlanIds/autoAddedPlanRefs/autoAddSkipped`，避免切换会话/并发写入覆盖）；`statusNote: MutableStateFlow<String>` 仅保存在内存中用于在线重试等瞬时状态提示，不写盘。自动加入的课表通过 `FitRepository.importPlans` 追加到 `AppState.plans`（`CUSTOM/isCustom=true/userModified=true`、全新唯一 `ai_coach_*` id、V2.3.3 起统一盖 `source/batchTitle/createdAtMs`），**不修改消息以外的旧课表、草稿与历史**；「撤销新增」只删除该消息 `autoAddedPlanIds` 中仍存在的 plan id，并把消息上的 `autoAddedPlanIds` 与 `autoAddedPlanRefs` 清空（`autoAddSkipped` 保留为当次查重结果，UI 据此显示跳过说明）。
- 边界与上限：只存本机私有目录，**不含 API Key**、**默认不随 ZIP 备份导出**（`BackupManager` 不打包它）、不自动上传；最多保留 20 个非空会话、每会话最近 60 条消息、单条 `text` 截断 6000 字。用户清空只删会话数据，不影响 `AppState`。

## 8. 备份 ZIP 格式与恢复流程（`BackupManager`）
### ZIP 条目（流式读写，内存不一次性装整个文件）
| Entry 名 | 内容 |
|---|---|
| `data.json` | 完整 `AppState` 的 JSON，默认导出前将 4 个 Key 字段置空（除非用户显式勾选「包含 API Key」） |
| `manifest.txt` | 文本元信息（导出版本/时间/脱敏说明等） |
| `photos/<安全文件名>` | **只打包当前数据中被引用的照片**（餐食 `photoNames`、打卡 `photoNames`、头像等实际引用的文件），不打包孤儿旧照片 |

同时兼容导入：`.zip` 包，以及早期单文件 JSON 备份。所有入口流读取都经 `readStreamBounded` 先限大小（备份默认 ≤4MB 压缩输入，防 300MB 炸弹读进内存再检查）。

### 恢复安全流水线（`restoreFromFile` / `restoreFromBytes`）
1. **先全量校验 JSON 结构与语义**在内存/暂存目录完成（含 `schemaVersion`/`plans` 或 `userProfile` 等核心字段存在性校验；纯饮食且 `plans=[]` 的合法备份也可恢复），**此阶段绝不碰用户正式照片和正式状态**。
2. **原子写恢复前安全快照**：在 `backups/` 目录写 `before_restore_<ts>.zip.tmp`，流写完后关闭并尝试 `fd.sync()`（用 `runCatching` 包裹——模拟器部分文件系统 fsync 会抛 `SyncFailedException` 但磁盘写满早已在 `write()` 报错），再 rename 成正式 zip 并校验长度 >0；写失败**立即中止恢复**。旧快照只在新快照成功后才裁剪。
3. 暂存照片逐个流式拷入正式 `photosDir`。
4. 计算目标状态：
   - **智能合并（merge=true）**：`LogicV2.mergeStates` 去重合并历史/体测/饮食/课表；保留本机非空 Key；合入已安装插件并经 `sanitizeInstalledForState` 重校验；
   - **覆盖恢复（merge=false）**：备份替换当前状态，保留本机 Key（备份不含 Key 时），跨天过期草稿清理，`onboardingDone` 置 true。
5. 经 `repo.applyRestoredStateSync` 加锁原子写盘并更新 `_state`。UI 层恢复期间显示不可取消的忙碌遮罩，禁止并发改数据。

- **V2.15.0 追加字段（均带默认值，旧数据兼容）**：
  - `AppState.aiMemories: List<AiMemoryItem>`：本地长期 AI 偏好备注（id/text/tag/createdAtMs，最多 30 条，text≤100 字；`LogicV2.sanitizeFinite` 清理空白/无 id/超长）；进入 AI 上下文时只取前 12 条且 text≤100。
  - `SavedCoachMsg.blocks: List<AiBlock>`（insight_card/evidence/plan_diff/meal_draft）与 `feedback: Int`（1 有用 / -1 不准确 / 0 无）、`feedbackAtMs: Long`；旧历史 JSON 缺字段默认空列表/0。
  - 新增 `model/AiBlocks.kt`、`core/ai/MultimodalDraftGuard.kt`（`MealDraft`/`BodyScanDraft` 统一草稿契约，非 AppState 持久字段）。

- **V2.15.0 G4 追加字段**：`PluginPackage.envelope: PluginEnvelope? = null`（schema/pluginId/version/kind/packageSha256/signature/source/minAppVersionCode/permissions/signedAtMs）；旧插件 JSON 无 envelope 默认 null，按未签名社区/本地包处理（官方 ID 受保护）；`PluginPackage` 字段末尾追加，保持向后兼容。

- **V2.15.0 G4 周期与撤销追加字段**：
  - `AppState.cycleTracker: CycleTrackerData`（lastPeriodStart/periodLengthDays/cycleLengthDays/sharePhaseWithAi 默认 false/history≤24）；由 `CycleTrackerEngine.sanitize` 清理，宿主管控，第三方插件不可读；仅 opt-in 时以聚合 `cycleContext` 进入 AI 上下文。
  - `AiUndoRecord.nutritionDays: Map<String, DayNutrition>? = null`：仅餐食写入撤销记录使用；`FitCommandBus.applyMeal` 写 nutritionDays 并记录持久撤销，undo 时恢复。

- **V2.15.0 G4.2 追加字段**：`PluginPackage.sduiScreen: SduiScreen? = null`（schema=`fitlog.sdui/v1`，id/title/components: List<SduiComponent{type,id,label,text,value,unit,options,actionType,actionLabel,actionTarget}>）；kind=`sdui_screen`，仅允许 SduiCatalog 白名单组件与安全/preview_* 动作；旧插件无该字段默认 null。

- **V2.15.0 G4.2 追加字段**：`AppState.habitTracker: HabitTrackerData`（habits: List<HabitItem{id,name,unit,targetPerDay,createdAtMs}> ≤20；logs: List<HabitLog{habitId,date,count}> ≤4000，`HabitTrackerEngine.sanitize` 清理日期/未知习惯/超界计数）。
- **V2.15.0 G3 追加资源**：`assets/muscle_taxonomy.json`（schema=`fitlog.muscle.taxonomy/v1`，version=1，updatedAt/reference/artStatus=`pending_google_flow_generation` + `nodes: List<MuscleTaxonomyNode{id,name,latin,english,level(region|group|muscle),parentId,legacySlugs:List<String>,aliases:List<String>,artRequirement}>`）；6 部位/23 肌群/57 细分束，旧 21 槽位全覆盖，深层 5 节点 `legacySlugs` 为空且 `artRequirement` 以 `deep_` 开头。术语：`tax:<nodeId>` 可在 `shownMuscles/termLabel/expandTerms` 中使用，旧 slug 与 `group:<legacyGroupId>` 保持兼容。出图资源 manifest 计划字段：`assets/muscle_art_manifest.json`（nodeId/gender/view/file/sha256/reviewedBy/reviewedAt，待出图后落盘）。
- **G5 规划字段（仅文档，未实现，2027-01-03）**：
  - `HealthDailyCache`：iOS HealthKit 只能提供 HRV SDNN，计划末尾追加 `hrvSdnn: Double? = null`（不覆盖 `hrvRmssd`）；iOS 端健康衍生缓存单独存 `health_cache.json`（`isExcludedFromBackup`）。
  - `WorkoutSession`：Wear 计划末尾追加 `maxHeartRate: Int? = null`、`hrZoneMinutes: Map<String, Int> = emptyMap()`、`hrRecovery1min: Int? = null`、`wearSource: String = ""`、`wearSessionId: String = ""`；iOS 计划追加 `hkWorkoutId: String = ""`。
  - 可穿戴事件幂等：手机端计划追加 `wearAppliedEventIds`/`lastWatchSeq`（或独立 ack store）并清洗上限；协议 `wearProtocolVersion=1`，白名单 DTO 严禁透传 `AppSettings`/`cycleTracker`/`habitTracker`/`aiMemories`/`lastAiUndo`/`installedPlugins`。详见 `G5_WEAR_OS_ADAPTATION.md` §3-4 与 `G5_IOS_ADAPTATION.md` §3-4、§6。
- **V2.16.0 本地开发追加字段（G4.2 recipe_pack / recovery_pack，未发版）**：
  - `PluginPackage.recipes: List<RecipeSpec> = emptyList()`：`RecipeSpec{id,name,slotId(breakfast|lunch|pre_workout|dinner|other),servings(1..12),kcal,proteinG,carbG,fatG,minutes(1..180),tags≤6,allergens≤8,ingredients: List<RecipeIngredient{name,amount}>(1..15),steps(0..10),tips≤200}`；仅 kind=`recipe_pack` 保留，其他 kind 经 `normalizeForKind` 清空。
  - `PluginPackage.recoveryFlows: List<RecoveryFlow> = emptyList()`：`RecoveryFlow{id,title,target,minutes(1..60),steps: List<RecoveryStep{exercise,durationSec(10..600),cue,side(""|左|右|左右|双侧)}>(2..12),redFlags(1..5，须含就医/医生指引),note≤200}`；仅 kind=`recovery_pack` 保留；纯本机引导，无新增 AppState 字段。
  - 合法 kind 增加 `recipe_pack`、`recovery_pack`；权限允许集 recipe_pack→`presets.write`，recovery_pack→空集。
- **V2.16.0 本地开发追加字段（G4.2 home_card / report_block，未发版）**：
  - `PluginCardSpec{id,title,metric,subtitle,unit,target?,style(standard|compact|progress),note}`；`PluginPackage.homeCards: List<PluginCardSpec> = emptyList()`（kind=`home_card`，1~6 张）与 `PluginPackage.reportBlocks: List<PluginCardSpec> = emptyList()`（kind=`report_block`，1~8 块）；其他 kind 经 `normalizeForKind` 清空。
  - 指标白名单：首页 `steps/water/workout_today/habit_today/cycle_phase/weight/protein_today/calories_today/weekly_sets`；汇报 `weekly_sets/weekly_workouts/weight_trend/weight/bodyfat/protein_days_7d/habit_week/habit_today/workout_today`；首页独有指标（如 steps）不可用于 report_block。合法 kind 增加 `home_card`、`report_block`（权限均为空集）；纯本机只读聚合，无新增 AppState 字段。
- **V2.16.0 本地开发追加字段（G4.3 第三方插件治理，未发版）**：
  - `AppState.pluginRevocations: List<PluginRevocationEntry> = emptyList()`：`PluginRevocationEntry{pluginId,versions:List<String>(空=全部),severity(block|warn),reason,message,revokedAt,rollbackToVersion}`；来自 `market/revocations.json`（`PluginRevocationList{schema="fitlog.plugin.revocations/v1",updatedAt,entries}`），`LogicV2.normalize` 经 `PluginRevocationPolicy.sanitizeEntries/enforceRevocations` 清洗并对 block 匹配的已装版本置 `enabled=false`（保留数据；主题插件同时重置 `themeSkin`）。
  - `AppState.pluginRollbacks: Map<String, PluginPackage> = emptyMap()`：每插件一步历史版本快照（最多 30，仅保留已安装插件且经 `PluginValidator` 校验通过的包）；更新插件版本/内容时由 `PluginLifecycle.install` 写入，`rollback` 恢复并交换快照，`uninstall` 清理；`normalize` 经 `sanitizeRollbacks` 清洗。
  - 投稿发布包（不落盘，导出 JSON）：`PluginSubmission{schema="fitlog.plugin.submission/v1",submissionId="sub_"+sha256前16位,pluginId,name,version,kind,author,packageSha256,platforms:["android"],reviewLevel(verified|manual_review),reviewHeadline,checks,warnings,submittedAtMs,packageJson(规范化插件 JSON)}`。
