# FitLog G5 跨平台适配方案（二）：iOS / Kotlin Multiplatform

> 状态：**G5.2 方案文档（仅文档，不建 Xcode 工程、不构建、不改代码、不发版）** · 编制：2027-01-03（基于 V2.15.0 本地架构）
> 关联文档：[IOS_KMP_STRATEGY.md](IOS_KMP_STRATEGY.md)（路线 ADR 与开源/合规背景）、[G5_WEAR_OS_ADAPTATION.md](G5_WEAR_OS_ADAPTATION.md)（Wear OS 篇）、[DATA_SCHEMA.md](DATA_SCHEMA.md)、[DYNAMIC_FEATURES_AND_MARKETPLACE.md](DYNAMIC_FEATURES_AND_MARKETPLACE.md)。
> 前置条件：Android 端领域模型/插件协议稳定（当前 V2.15.0 本地批次的 `AppState`、`PluginPackage`/`PluginEnvelope`、`SduiScreen`、`FitCommandBus`、`muscle_taxonomy` 作为冻结基线）；实现需要 macOS + Xcode 工具链与 Apple Developer 账号（当前 Windows 环境不具备构建能力）。
> 当前顺序：G3 出图收尾（等待 Google Flow 重新启用）→ 用户明确批准后进入 G5 实现；G5 现阶段仅文档与共享层边界准备。

---

## 1. 定位、范围与架构决策

- **目标**：以最低长期维护成本提供 iOS 原生体验的 FitLog 主 App（iPhone 优先）；共享纯 Kotlin 业务核心，平台能力用接口隔离，iOS 原生 UI 用 SwiftUI。
- **已定默认决策（实现方按可核验依据先定，不额外打断用户）**：
  1. **UI 路线：KMP 共享逻辑 + SwiftUI 原生壳（路线 B）作为 iOS MVP 目标**；Compose Multiplatform 仅作为后续代码量评估备选，不进入首版依赖。理由：HealthKit、ActivityKit/Live Activities、App Store 审核与 iOS 观感用 SwiftUI 最稳，插件 SDUI 由 SwiftUI 按 `SduiScreen` 模型原生渲染即可。
  2. **版本基线：iOS 17+**（发布时按用户统计评估是否上调）；SwiftUI、HealthKit、Swift Concurrency、ActivityKit 均可覆盖；不兼容 iOS 16 及以下以降低适配面。
  3. **首发范围（MVP）**：本地训练记录 + 计划/课表编辑 + 饮食记录（含常用食物/自定义）+ 离线教练/知识中心（本地知识包 + RAG 检索）+ 手动/拍照识别食物（BYOK）+ AI 私教（BYOK 优先）+ ZIP 备份导入导出 + HealthKit 读取/训练写入（P1）。
  4. **后置范围**：公共 AI 试用网关（需评估设备防刷与 App 审核）、插件市场在线安装/上传（先只支持内置官方插件）、Live Activities/灵动岛（P2）、Apple Watch App（P3，不在 G5.2 首版）、云同步（不规划）、Cycle 追踪等敏感插件（本地可选，默认后置评估）。
  5. **分发形态**：仅 App Store / TestFlight；**取消朋友版独立包名**，改为同一 App 首次启动「空白 / 模板快速开始」选择；不提供侧载 IPA。
  6. **插件能力**：只支持 Tier-1（数据驱动插件：calculator/plan_pack/meal_preset_pack/poster_theme/ai_prompt_pack/theme_pack/SDUI screen）与本地内置官方插件；**Tier-3 原生代码插件/DEX 热修仅 Android**；Tier-2 JS 微应用首版不做（App Store 2.5.2 与安全成本高）。
  7. **AI 写入语义完全复用**：预览 → 用户明确确认 → `FitCommandBus` 单事务 → 持久撤销；SDUI 的 `preview_*` 同样走 `SduiActionBridge`；首版不在 iOS 上做任何「后台静默写入」。
- **不做**：Flutter/RN 重写、PWA/小程序套壳、iOS 端直接下载 APK/插件代码、服务器账号/云同步、iOS 端插件内购（初期市场全免费）。

---

## 2. 共享层与平台适配架构

### 2.1 KMP 模块划分（目标形态）
```
shared/ (Kotlin Multiplatform: commonMain / androidMain / iosMain)
  model/     数据类（kotlinx.serialization，字段末尾默认值；AppState/WorkoutPlan/MealItem/PluginPackage/SduiScreen...）
  core/      Engine, LogicV2, PlanStandards, SafeExpr, FitCommandBus, FitCommandBus.applyMeal,
             CoachOfflinePlanner/AiBlocks 校验, PluginValidator/PluginEnvelopeValidator/PluginReviewPolicy,
             SduiCatalog/SduiActionBridge, Rag/KnowledgeSearch/KnowledgePack, MuscleTaxonomy/MuscleSessionBuilder,
             HabitTrackerEngine, IntervalTimerEngine, CycleTrackerEngine, AiOfflineEval 的 org.json 适配层
  platform/  Clock, KeyValueStore, AppFileStorage, SecretStore, HttpClient, ImageStore, BackupSharer,
             HealthRepository, NotificationScheduler, TimerController, NetworkStatus, AppInfo
androidApp/  现有 Compose UI + Android 实现（通过 expect/actual 或接口注入；保持既有包名/签名/发版流程）
iosApp/      SwiftUI 壳 + HealthKit/UNUserNotificationCenter/Keychain/FileProvider 桥接
```
- 纯 Kotlin 复用候选（已在 V2.15.0 核对为无 Android 依赖或仅少量 `org.json`）：`Engine`、`LogicV2`、`PlanStandards`、`SafeExpr`、`FitCommandBus`、`PluginValidator`/`PluginEnvelopeValidator`/`PluginReviewPolicy`、`SduiSchema`/`SduiActionBridge`、`KnowledgePack`/`KnowledgeSearch`、`MuscleCore`/`MuscleTaxonomy`、`HabitTrackerEngine`、`IntervalTimerEngine`、`CycleTrackerEngine`、`AiOfflineEval` 的纯规则部分。`AiCoachEngine` 与部分插件工具当前使用 `org.json`，共享层迁移统一改 `kotlinx.serialization` 或封装 `JsonParser` 接口，避免双实现漂移。
- 平台适配（iOS 实现）：
  | 能力 | Android 现状 | iOS 方案 |
  |---|---|---|
  | 本地状态持久化 | 私有文件 `data.json`（`FitRepository`） | App Sandbox `Application Support/state.json`，原子写入；版本/迁移逻辑共享 |
  | 偏好/小配置 | `SharedPreferences` | `UserDefaults`（仅非敏感偏好） |
  | 密钥 | 私有偏好 + 默认 ZIP 剥离 | **Keychain** `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`；绝不放 UserDefaults/备份 ZIP 默认内容 |
  | 时间/日期 | `java.time` 少量 | `kotlinx-datetime` 或共享 `Clock` 接口（日期键 `YYYY-MM-DD` 本地时区一致） |
  | HTTP | OkHttp + `org.json` | Ktor Darwin/URLSession；JSON `kotlinx.serialization`；共享 AI 响应解析/Schema 校验 |
  | 图片/照片 | 私有目录 + FileProvider | App 沙盒 + PhotosPicker / `UIActivityViewController`；海报存相册需 `NSPhotoLibraryAddUsageDescription` |
  | 备份 | ZIP `data.json + photos/`、SAF/下载目录 | 同一 ZIP 格式；`UIDocumentPickerViewController`/系统分享；默认不导出密钥 |
  | 健康 | Health Connect（12 读 + 1 写） | HealthKit（见 §6），接口统一 `HealthRepository` |
  | 通知/计时 | `AlarmManager` + 前台服务 `RestTimerService` | `UNUserNotificationCenter` 本地通知 + 绝对时间戳计时；Live Activities 可选 |
  | 更新 | 应用内 APK 下载安装 | 仅提示跳转 App Store（无自更新） |

### 2.2 现在起继续遵守的跨平台约束（Android 侧低成本准备）
- 新逻辑优先放纯 JVM 可测对象（无 `android.*`、`java.io.File`、`android.content.Context`），时间通过参数传入（现有 `nowMs`/`today` 模式已很好）。
- 数据类新字段只在末尾追加默认值；旧 Android / 旧 iOS / 旧备份 JSON 互通；`schemaVersion` 当前 2，若未来升 3 必须保留 v2 读取迁移。
- 新插件协议字段保持平台无关：SDUI 仅 JSON + 白名单组件/动作；信封/签名/权限校验平台无关；市场 JSON 后续需补 `platforms: ["android","ios"]` 与 iOS 最低版本（实现 iOS 市场前完成，当前市场只内置官方包不受影响）。
- 不要在 core/model 新增对 `org.json` 的依赖（新代码用 `kotlinx.serialization`）；`SafeExpr`/`SduiActionBridge` 保持零平台类型。

---

## 3. 数据边界（Data Boundary）

### 3.1 数据存放与备份
| 数据 | iOS 存放 | 导出 ZIP（默认） | iCloud/系统备份策略 |
|---|---|---|---|
| `AppState` 主体（plans/draft 草稿指针/nutritionDays/mealPresets/bodyScans/checkIns/userProfile/settings 非密钥字段/installedPlugins/aiMemories/cycleTracker/habitTracker/lastAiUndo 等） | `Application Support/state.json` | 包含（导出时剥离 `lastAiUndo` 与 API Key，同 Android `stripUndoForExport`） | 随 App 容器由系统整机备份（用户可在系统关闭）；不进入 FitLog 服务器 |
| 健康衍生缓存 `healthDaily`、训练中心率摘要（`WorkoutSession.avgHeartRate/maxHeartRate/hrZoneMinutes`） | **单独 `Application Support/health_cache.json`（不混入 state.json）** | **默认不导出**；用户在导出弹窗显式勾选「包含健康数据」才写入 ZIP `health_cache.json` | **`isExcludedFromBackup = true` 且不随 iCloud 备份**（满足 App Store 对 HealthKit 数据不得存 iCloud 的合规要求）；删除 App 即清除 |
| 照片/体测照片/头像 | `Application Support/photos/` | 包含在 `photos/` | 同 App 容器备份；健康相关照片（体测照片）建议同样排除 iCloud 备份（实现时与 `health_cache.json` 同策略） |
| API Keys（`aiKey`/`aiVisionKey`/`baidu*`） | **Keychain**，不写 state.json | 默认剥离；与 Android 一样，用户显式选择「含密钥导出」才写入（iOS 版是否开放含密钥导出需在实现时安全评审，默认关闭） | Keychain 不随 iCloud 同步（`ThisDeviceOnly`） |
| `aiTrialInstallId`（若启用试用网关） | Keychain 随机 UUID（非 IDFA/IDFV） | 不导出 | 设备卸载即更换；不用于跨 App 追踪 |
| 知识包/动作库/肌肉层级/肌肉图/插件内置资源 | App Bundle 只读 + 热更新知识包写入 `Application Support/knowledge/` | 不导出 | 只读内置 + 服务器签名包（与 Android 同一套签名信任锚） |
| 备份/安全快照 | `Application Support/backups/` | 用户主动导出 | 排除 iCloud 备份（体积大且可重建） |

### 3.2 敏感数据与 AI 上下文边界（与 Android 对齐）
- `cycleTracker`：仅本地 `state.json`；`sharePhaseWithAi` 默认 false；只有插件已启用且用户主动开启共享时，`cycleContext` 才进入**手机本机** `buildContextSummary`；**不进入 iOS 系统备份/不进入默认导出 ZIP？**（实现时统一：与 Android 备份同样处理；但对 iOS 因 HealthKit 合规拆分文件，经期数据属用户手动记录，保留在 state.json，用户 iOS 整机加密备份可包含；不传 FitLog 服务器、不传给手表）。
- `habitTracker`、`aiMemories`、`SavedCoachMsg`、`lastAiUndo`、`installedPlugins` 与 Android 相同：仅本机；AI 请求只发送 `buildContextSummary` 构造的白名单上下文 + 用户输入 + RAG 片段。
- 健康数据：仅本机；AI 仅用聚合字段 `todayHealthWatch`（步数/消耗/睡眠/心率/静息心率/HRV/血氧/体重/体脂等），不发送 HealthKit 原始样本/健康 ID；HealthKit 数据不用于广告/追踪，不写入 iCloud。
- 无账号、无 IDFA、无第三方分析 SDK；AI 仅在用户主动发起时联网（BYOK 直连用户设置的 OpenAI 兼容端点，或用户显式启用试用网关）。

---

## 4. 同步与迁移（Sync & Migration）

### 4.1 数据同步模型（首版无账号、无云同步）
- **手机本地为唯一数据源**：iOS 首版是单机 App，不接 FitLog 服务器存用户数据；服务器仅用于「知识包签名更新」与「更新说明」只读拉取（可选，离线可用内置版本）。
- **跨设备迁移 = ZIP 备份导入/导出**：
  - 格式与 Android `BackupManager` 互通：ZIP 根 `data.json`（AppState JSON，`schemaVersion=2`）+ `photos/<filename>`；iOS 可额外写 `health_cache.json`（仅当用户勾选含健康数据时）。`FitLog Backup v2` 说明文本保持兼容。
  - 读取校验同 Android：限制大小（≤300MB）、拒绝重复 `data.json`、仅 `data.json`/`backup.json` 兼容、UTF-8 BOM 处理、合并(merge)/替换(replace) 两种模式、恢复前写本机安全快照、恢复后剥离 `lastAiUndo`/`appliedAiKeys` 避免跨设备撤销错乱。
  - 跨平台恢复注意：Android `installedPlugins` 的 `kind=calculator/plan_pack/meal/poster/theme/ai_prompt/sdui_screen/cycle_tracker/habit_tracker/interval_timer` 在 iOS 均可解析；插件信封/签名校验用共享 `PluginEnvelopeValidator`；仅 Android 支持的未来 kind 在 iOS 显示「此插件当前仅 Android 可用」但不崩溃、不丢失数据。`customMedia` 的 Android `content://` URI 在 iOS 无效 → 忽略并保留占位说明（照片通过 `photos/` 迁移）；`hcRecordId` 在 iOS 无效但保留字段不覆盖。
  - 时间/日期：所有 `YYYY-MM-DD` 日期键保持字符串原样，不按设备时区重算历史日期。
- **备份与 iCloud**：用户可把 ZIP 导出到「文件」App 或 iCloud Drive，这是用户主动文件操作；App 本身不自动上传服务器。健康数据默认不随 ZIP 导出（需显式勾选），并在 iOS 上 `health_cache.json` 排除 iCloud 备份。

### 4.2 未来扩展预留（不实现）
- 若未来做 iCloud 私有同步（不推荐首版）：仅同步非健康数据（健康衍生数据永不上 iCloud）；`cycleTracker`/`aiMemories`/`SavedCoachMsg` 默认不参与或单独端到端加密开关；字段追加默认值策略与 `schemaVersion` 迁移先完成。
- Apple Watch（P3）：与 Wear OS 同一套语义（手机权威、手表意图事件、`msgId` 幂等、离线 outbox、快照版本），传输改为 `WatchConnectivity`（`WCSession`）；手表端 HealthKit 训练心率用 `HKWorkoutSession`；首版 iOS 不做 watchOS App。
- Android ↔ iOS 双端并行的用户数据迁移：只通过 ZIP，不提供云中转；两个平台同一备份可互相恢复（除平台专属字段如 `hcRecordId`/`wearSource` 保留但忽略）。

---

## 5. 通知与计时（Notifications & Timers）

### 5.1 通知清单（全部为本地通知，无远程推送/无服务端 token）
| 通知 | 触发 | iOS 实现 | 说明 |
|---|---|---|---|
| 日常提醒（补水/练前加餐/晚间营养，对应 `ReminderConfig` 3 个时段） | 用户开启且到点 | `UNCalendarNotificationTrigger`（`repeats: true`，时分来自 `ReminderConfig.wakeWater/preWorkoutMeal/eveningProtein`） | 关闭时移除对应 pending requests；与 Android 相同仅手机发，避免与未来手表双响 |
| 组间休息进行中 | 开始休息 | **Live Activity（ActivityKit）** 或应用内计时；通知中心不常驻进度条（iOS 不允许普通本地通知实时刷新进度） | 首版无 Live Activity 时靠应用内绝对时间计时 + 预定结束通知；重进 App 按 `startedAtMs` 校正 |
| 组间休息结束 | 休息到点 | 开始/调整休息时 `UNTimeIntervalNotificationTrigger`（`repeats:false`）预定结束通知，固定 identifier 覆盖旧计划；+15/+30/暂停/跳过时先移除再重排 | App 被挂起/杀掉仍会响；声音可用 `UNNotificationSound.default`；尊重系统静音/DND/专注模式 |
| 休息通知快捷动作（+30s / 跳过） | 用户点通知按钮 | `UNNotificationCategory` 注册 `REST_ADD_30`、`REST_SKIP`；`UNUserNotificationCenterDelegate` 处理 action 并重排/取消结束通知 | 需要用户点击才执行；不要求后台常驻；实现时验证冷启动 action 路径 |
| 训练提醒/自定义 | 现有扩展能力 | 同日常提醒机制 | 首版只迁移 `ReminderConfig` 3 个时段 |
| 手表扬声器/Apple Watch 提醒 | 不适用 | 无 | 未来 Apple Watch 单独设计 |
- 权限：`UNUserNotificationCenter.requestAuthorization([.alert,.sound,.badge])` 在用户首次开启提醒/休息计时相关功能时请求；拒绝后可用应用内计时，不反复弹窗。不申请 Critical Alerts（需 Apple 特批，不做医疗级警报）。Time Sensitive 通知默认不用（避免审核与打扰）。
- 通知标识：固定 identifier 集合（如 `fitlog.reminder.water`、`fitlog.rest.end`），与共享 `ReminderConfig` 对应，删除/重排幂等。

### 5.2 计时与后台
- **绝对时间计算**：休息/训练计时不用依赖后台线程的秒表；以 `startedAtMs/totalSec/pausedAtMs` 计算剩余，UI 用 SwiftUI `TimelineView`/Timer 仅刷新展示；静默/切后台回来按系统时间校正，无漂移。
- **暂停/继续/+15/+30/跳过**：状态机与 Android `RestTimerService` 语义保持一致，写纯 Kotlin 共享状态机并单测（跨端同一测试向量）。
- **Live Activities / 灵动岛（P2）**：`ActivityKit` + Widget Extension（`NSSupportsLiveActivities=YES`），休息开始时 `Activity.request`，通过 `Text(timerInterval:)` 自走计时，App 在前台时 `Activity.update`；应用被挂起时无法主动 `end`，需在结束通知/用户回到 App 时清理，或后续评估 ActivityKit push（需服务端，违背无服务器原则，暂不采用）。首版不包含。
- **后台限制**：iOS 无 Android 式常驻前台服务；不依赖后台执行训练计时；运动健康采集用 HealthKit `HKObserverQuery` + `enableBackgroundDelivery`（见 §6），频率由系统调度，不保证精确时间。
- **日程/专注模式**：本地通知受系统专注模式影响属预期行为；不绕过高优先级限制。

---

## 6. 健康数据接入（HealthKit）

### 6.1 统一接口与映射
- 新增共享接口 `HealthRepository`（Android 实现包装现有 `HealthConnectHelper`；iOS 实现 `HealthKitRepository`）；业务逻辑仍消费 `HealthDailyCache` / `WorkoutSession` 字段与纯 JVM 合并规则（单测覆盖）。
- **读取权限与字段映射**（`HKHealthStore.requestAuthorization(toShare:read:)`，按需分组请求）：

| FitLog 字段 | HealthKit 类型 | 读取/聚合说明 |
|---|---|---|
| `steps` | `HKQuantityTypeIdentifier.stepCount` | 当日累计（`cumulativeSum`） |
| `activeKcal` | `activeEnergyBurned` | 当日累计 |
| `totalKcal` | `activeEnergyBurned` + `basalEnergyBurned` | HealthKit 无单独「总消耗」类型，按当日两者之和（与 HK 口径一致；注明与 Android TotalCaloriesBurned 可能有算法差异） |
| `distanceKm` | `distanceWalkingRunning` | 当日累计（km） |
| `exerciseMin` | `appleExerciseTime` | 当日累计分钟（`HKQuantityTypeIdentifier.appleExerciseTime`） |
| `sleepHours` | `sleepAnalysis`（类别样本） | 取 asleep 阶段并合并重叠（`HKCategoryValueSleepAnalysis.asleepUnspecified/asleepCore/asleepDeep/asleepREM`），按本地时区归日；与 Android 的睡眠重叠去重逻辑共享 |
| `heartRateAvg/Min/Max` | `heartRate` | 当日样本 min/max/平均（`HKStatisticsQuery` 或样本聚合） |
| `restingHeartRate` | `restingHeartRate` | 最新/当日均值 |
| `hrvRmssd` | ⚠️ HealthKit 只提供 **`heartRateVariabilitySDNN`** | **不写入 `hrvRmssd`**；新增可选字段 `hrvSdnn: Double?` 到 `HealthDailyCache`（末尾追加默认 null），`source` 标注；AI 上下文同时输出 `hrvSdnnMs` 与说明「SDNN 与 Android RMSSD 不可直接比较」；字段缺失不造假 |
| `spo2Avg` | `oxygenSaturation` | HealthKit 值 0.0~1.0，转换为百分比（×100）存储，与 Android 对齐 |
| `weightKg` | `bodyMass` | 最新/当日值（kg） |
| `bodyFatPct` | `bodyFatPercentage` | HealthKit 值 0.0~1.0，转换为百分比存储 |
| 训练写入 | `HKWorkout`（`HKWorkoutActivityType.traditionalStrengthTraining` 力量；有氧按 `CardioMetricCatalog` 映射到 `.running/.walking/.cycling/.elliptical/.rowing/.stairClimbing/.jumpRope/.other` 等；含 start/end、时长、可选 activeEnergy） | 受 `autoWriteHealthConnect`（共享设置概念，iOS 文案「自动写入健康 App」）控制；写入成功把 `HKWorkout` UUID 记入 `WorkoutSession.hkWorkoutId`（新增可选字段，末尾追加）；不写饮食/饮水/经期等数据 |

### 6.2 授权与隐私合规
- `Info.plist`：
  - `NSHealthShareUsageDescription`（读取健康数据用于当日活动/恢复参考与 AI 分析，不上传服务器）；
  - `NSHealthUpdateUsageDescription`（仅写训练记录到健康 App）；
  - `NSCameraUsageDescription`（识菜/体测拍照）、`NSPhotoLibraryAddUsageDescription`（保存海报）、`NSPhotoLibraryUsageDescription`（如需非 PHPicker 选图；优先 PHPicker 免该权限）。
- Entitlements：`com.apple.developer.healthkit` = true；如启用后台健康更新再加 `com.apple.developer.healthkit.background-delivery`（P1 可选）。
- 授权流程：用户点击「连接 Apple 健康」→ 先显示应用内说明（读哪些、写哪些、仅本机、不用于广告、可随时在系统设置撤销）→ 分两批请求：先读基础（步数/热量/距离/运动/睡眠/心率），再读体征（静息心率/HRV/血氧/体重/体脂）；写训练单独请求。任一拒绝继续可用手动记录与其余已授权项。
- **App Store 合规要点（实现阶段必须逐条核对）**：
  - HealthKit 数据仅用于健康/健身功能，不用于广告/数据经纪/追踪；不写入 iCloud（`health_cache.json` 与体测照片 `isExcludedFromBackup=true`，state.json 中不含健康衍生字段）；
  - `PrivacyInfo.xcprivacy` 声明 required-reason API（UserDefaults、文件时间、磁盘空间等按实际使用声明）与 `NSPrivacyTracking=false`；
  - App Privacy 标签：本地处理的健康/健身数据不视为「收集」；但 **AI 请求会把用户输入的饮食/训练文本/上下文发送到模型端点**，若使用公共试用网关或 BYOK 直连第三方模型，需按实际披露「用户内容/健康健身信息用于 App 功能、不与身份关联、不追踪」，并在隐私政策写明接收方（模型提供方/网关）；
  - 医疗免责声明：AI 与健康数据仅作健身参考，不诊断/不治疗；不宣称治疗疾病；
  - 不得要求用户必须授权 HealthKit 才能使用 App 非健康功能；不得用 HealthKit 数据做信用/保险/雇佣决策。
- 字段兼容：`HealthDailyCache` 新增 `hrvSdnn: Double? = null`、`hkSource: String = ""`（可选）只在末尾追加；`WorkoutSession` 新增 `hkWorkoutId: String = ""` 末尾追加；旧 Android JSON 读取不受影响；Android 端忽略 `hrvSdnn/hkWorkoutId` 但保留在 state 中（跨端 ZIP 往返不丢失）。

---

## 7. 发版范围与合规（Release Scope）

### 7.1 分发
- **唯一公开渠道：App Store**；测试：TestFlight（内部 100 人 / 外部最多 1 万人，单 build 90 天有效）；**不存在**「发 IPA 给朋友直接装」（欧盟等第三方市场除外）；原 `friend` 版改为同一 App 首次启动选「空白开始/示例模板」。
- **应用更新**：iOS 应用内不下载安装包；检查更新仅展示 App Store 版本说明与跳转链接。知识包仍可像 Android 一样从 FitLog 服务器拉取**签名 JSON 数据包**（仅数据、非可执行代码；App Store 允许）。
- **无账号要求**：不强制登录；所有功能离线可用（AI/知识包更新除外）；若 App 含账号创建则需 App 内删除账号——FitLog 无云端账号，不触发。
- **年龄分级**：健康/健身类 + AI 生成内容，建议 12+ 或 17+（按 Apple 问卷如实填写医疗/健康信息与用户生成内容项）；不涉及赌博/成人内容。
- **中国大陆 App Store**：需 App 备案（ICP 主体/App 备案）；公网生成式 AI 服务（公共试用网关）可能涉及生成式 AI 合规与内容安全评估；BYOK 直连用户自填端点风险相对低但需在隐私政策说明。**默认首版可先面向非国区/TestFlight 验证**，国区正式上线前需用户决定主体备案与合规路径（不阻塞文档）。
- **开源义务**：仓库 AGPL-3.0，iOS 衍生版本同样需提供对应源码（App Store 分发不得限制 AGPL 源码获取权；如未来考虑闭源需先完成 CLA/双许可，属法律决策）。
- **第三方素材**：动作图/肌肉图需先完成 G3 原创化与授权核对，避免版权素材进入 App Store 审核；G5 iOS 发布前必须完成 G3 出图替换（`artStatus` 不再 pending）。

### 7.2 版本与兼容
- iOS 版本号独立（如 1.0.0 (1)）；与 Android 不要求同版本号；数据契约由 `schemaVersion` + 字段末尾默认值保证；插件协议声明 `platforms` 与最低 iOS 版本（实现市场前补）。
- 最低系统 iOS 17+；设备：iPhone（首版不含 iPad 专属布局，按 iPhone 优先，iPad 兼容运行）；Apple Watch 首版不支持。
- 证书/签名：需 Apple Developer Program 账号与分发证书（托管于开发者）；Android 发布证书 SHA-256 `bc4b85d2fbf31de51c43508c1cf6f274c1060d49f7b1497815790ea90f0a1a41` 不受影响。

### 7.3 插件与市场在 iOS 的范围
- 内置官方插件（SDUI/计算器/课表包/饮食包/海报皮肤/主题/AI 风格）用共享 `PluginValidator`/`SduiCatalog` 校验；SDUI 由 SwiftUI 宿主按白名单组件与 `preview_*` 动作渲染，确认后走 `FitCommandBus` + 持久撤销。
- 在线插件市场首版不做上传/付费；仅保留与 Android 相同的只读目录拉取（如启用）；市场 JSON 过滤 `platforms` 含 `ios`；Tier-3 原生插件永不支持；Tier-2 JS 首版不做。
- `cycle_tracker`/`habit_tracker` 等官方 Tier-1 在 iOS 可本地运行（共享引擎与数据类）；是否随首版内置由实现阶段排期决定（对应 App Review 健康敏感项按 §6 隐私要求处理）。

---

## 8. 测试、验收与实现阶段任务

### 8.1 复用与新增测试
- **共享纯 JVM 测试（迁入 shared 后直接复用/运行）**：现有 215 项单测中的核心逻辑（`G3MuscleTaxonomyTest`、`G4Tier1PluginsTest`、`G4PluginActionsTest`、`ReviewRegressionTest`、`V2150Ai3FeatureTest` 等）与离线 Harness 71 项——共享层不得因平台迁移降低门槛；`AiOfflineEval` 中 `org.json` 依赖改共享 JSON 适配并保持报告。
- **iOS 新增测试**：
  - Swift 单元测试：HealthKit 映射（用 fake `HealthRepository` 的样本测试→ `HealthDailyCache`，含 SDNN 不混 RMSSD、0~1 百分比换算、睡眠去重）、休息计时状态机与通知调度（协议/时间注入）、Keychain `SecretStore`、备份 ZIP 读写与 Android 备份互通（固定夹具 ZIP）、插件 SDUI 渲染模型、AI Schema 夹紧（复用共享层测试向量）。
  - UI 测试/走查：训练记录、计划、饮食、知识中心、AI 私教预览确认撤销、SDUI 预检插件、备份导入导出、Health 权限拒绝/部分授权、通知权限拒绝、深色模式、动态字体。
  - 真机/TestFlight：HealthKit 真实读写授权与后台更新（模拟器可手工加样本但传感器场景需真机）、AI BYOK/网关、TestFlight 安装升级、ZIP 从 Android 导出→ iOS 导入→ 再导回 Android 往返一致性。
  - 合规走查：隐私标签、`PrivacyInfo.xcprivacy`、HealthKit 数据不进 iCloud 验证（检查 `isExcludedFromBackup` 与导出内容）、AI 隐私披露一致性。

### 8.2 阶段与工作量粗估（待批准后细化）
| 阶段 | 内容 | 粗估（人日，仅参考） |
|---|---|---|
| G5.2-A | KMP `shared` 模块拆分（model/core/platform 接口）、纯 JVM 测试/离线 Harness 在 shared 可运行、Android 改为依赖 shared 不回归 | 10~18 |
| G5.2-B | iOS SwiftUI MVP：本地存储/仓库、训练记录+计划+饮食+知识中心+离线教练+BYOK AI+预览确认撤销 | 25~40 |
| G5.2-C | 备份 ZIP 互通、SDUI/官方插件渲染、Keychain、通知与休息计时、Live Activities（可选） | 8~14 |
| G5.2-D | HealthKit 读/写、权限与隐私合规、TestFlight、App Store 材料与审核 | 8~14 |
| G5.2-E | Apple Watch App（P3，后置） | 另行评估 |
- 合计 iOS 手机 MVP 约 **2~3 人月**（需要 macOS + Xcode + Apple Developer 账号）；不属于当前 Windows 环境可完成的本地批次，需用户明确批准并准备工具链后启动。

### 8.3 主要风险
| 风险 | 说明 | 缓解 |
|---|---|---|
| 缺少 macOS/Xcode/Apple 账号 | 当前环境无法编译/签名 iOS | 先把纯 Kotlin 共享层准备好；等用户提供环境或批准云 macOS |
| App Store 审核（健康声明/动态能力/AI 内容） | 可能被拒或要求修改 | 首版纯原生+数据驱动插件、无下载代码、清晰免责声明、隐私标签如实；AI 输出保留「不准确反馈」与安全拒答规则 |
| HealthKit 口径差异（HRV SDNN vs RMSSD、总消耗） | 与 Android 数据不可直接比较 | 新增 `hrvSdnn` 字段不覆盖 `hrvRmssd`；AI 上下文标注口径；文档说明 |
| 健康数据 iCloud 合规 | App 容器默认进系统备份 | 健康缓存拆分独立文件并 `isExcludedFromBackup`；默认 ZIP 不导出健康数据 |
| 国区上架/生成式 AI 合规 | 需备案与内容安全 | 先非国区/TestFlight；国区前由用户确认主体与合规方案 |
| AGPL 与商业闭源冲突 | 分发需开源义务 | 保持 AGPL；若考虑闭源先处理 CLA/双许可（法律决策） |
| 公共试用网关在 iOS 被滥用 | 设备 ID 可被重置 | 首版 iOS 以 BYOK 为主；试用网关需额外设备风控/额度策略，另行评估 |
| 与 Android 字段漂移 | 双端行为不一致 | 共享 core + 同一测试向量 + `schemaVersion` 契约 + 离线 Harness 共享 |

---

## 9. 当前结论与下一步
- G5.2 方案文档完成（数据边界、同步/迁移、通知/计时、HealthKit、发版/合规、任务拆分、风险均已覆盖）；**未创建任何 iOS/KMP 代码或工程**。
- 顺序建议：先完成 G3 剩余（Google Flow 重新启用后的出图/器械重绘/动作图替换与资源校验），再进入 G5 实现；若用户希望先做 Android 侧共享层准备，可在不引入 iOS 构建的前提下按 §2.2 约束继续写纯 Kotlin 逻辑。
- 需要用户/外部条件的只有：Google Flow 重新启用（G3 出图）、macOS + Xcode + Apple Developer 账号（G5.2 实现与签名）、以及（可选）Galaxy Watch 真机（G5.1 P0 验收）。文档阶段无阻塞。
