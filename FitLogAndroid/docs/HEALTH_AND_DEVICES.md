# 多品牌手机与手表健康/计时架构（HEALTH AND DEVICES）

## 1. 设计目标与三通道架构
FitLog 不只支持三星。由于国内安卓生态碎片化（华为 HMS 无 GMS、小米/OPPO/vivo 各自健康平台政策不同、Google Health Connect 在国内商店覆盖率不一），App 采用**三条互补通道**，保证任何品牌手机装上都能用、有手表可升级体验：

```
通道 A：Health Connect 标准中枢（系统级 AndroidX 接口）
  手机 App / 手表配套 App → Health Connect → FitLog 读取步数/活动消耗/睡眠/心率
  FitLog → Health Connect 写入 ExerciseSessionRecord → 各品牌健康 App 读取展示
  特点：纯 AndroidX 库，不依赖 GMS；但设备上必须存在 Health Connect 模块（Android 14+ 内置，低版本需装 App）

通道 B：本机硬件计步传感器兜底（SystemStepSensor）
  Android Sensor.TYPE_STEP_COUNTER → FitLog 直接读取步数差值 → DayNutrition.sensorSteps → 营养目标与步数展示
  特点：完全绕开 Health Connect、GMS 和品牌健康云！华为无 GMS 手机、未装 Health Connect 的手机都能用

通道 C：手表通知镜像与系统计时协议（RestTimerService 前台服务通知）
  手机通知栏标准 Notification（Chronometer 倒计时 + WearableExtender 延长亮屏 + Action 按钮）
  → Wear OS 自动同步到手表卡片并支持手表按钮直接回控手机计时服务
  → 华为/小米/华米手表通过配套 App「消息通知推送」接收手腕震动提醒
```

## 2. 多品牌手机支持矩阵
`minSdk = 26`（Android 8.0+）。`build.gradle.kts` **没有任何 `com.google.android.gms` / Firebase 依赖**，因此**无 GMS 的国内华为手机可正常安装、启动、记录、备份**（`adb install` 分发 APK 即可，不依赖应用商店审核）。

| 手机品牌 | 本体安装与基础功能 | Health Connect 可用性 | 推荐计步/活动方案 | 原生私有 SDK 现状 |
|---|---|---|---|---|
| **三星 Samsung**（国行/海外） | 完整支持 | Android 14+ 内置；三星健康经「Health Connect 同步」互通 | Health Connect（步数/活动消耗/睡眠）+ 传感器可选 | 未接私有 SDK（标准通道已够） |
| **Google Pixel** | 完整支持 | 系统内置，Fitbit 写入 | Health Connect | 未接 |
| **小米 / 红米（MIUI / HyperOS）** | 完整支持（3 键导航新手按钮已专项修复） | 新 HyperOS 版「小米运动健康」部分机型已支持写入 Health Connect；老 MIUI 国行常无 HC | 有 HC 走 HC；无 HC 开 **本机硬件计步传感器** 或手动记步 | 未接小米私有 SDK |
| **华为（HarmonyOS 2~4 / 安卓兼容层，无 GMS）** | 完整支持安装运行（纯 AndroidX 无 GMS 依赖） | 国行通常**无** Health Connect | 开 **本机硬件计步传感器** + 体测页手动记体重/体脂 | **未集成 HMS Health Kit**（需 AppGallery 开发者项目与配置，见第 6 节路线） |
| **华为纯血鸿蒙 HarmonyOS NEXT（5.0+）** | ⚠️ NEXT 不再兼容安卓 APK，**不能直接安装本 APK** | 不适用 | 不适用 | 若要上纯血鸿蒙需用 ArkTS 重写 HarmonyOS 原生版（独立工程） |
| **OPPO / 一加 / Realme / vivo / iQOO** | 完整支持 | 取决于 ColorOS/OriginOS 版本是否预装或支持安装 Health Connect | HC 可用走 HC；否则本机计步传感器 | 未接私有 SDK |
| **荣耀 Honor** | 完整支持 | 新款系统部分内置 Health Connect | HC 或本机计步传感器 | 未接 |

> 后台保活注意：小米/华为/OPPO/vivo 杀后台策略激进，若用户希望长时间后台组间计时准时响铃，需在系统设置允许 FitLog「自启动」「后台无限制耗电」。`RestTimerService` 已使用前台服务（Foreground Service，type `specialUse`）+ `PARTIAL_WAKE_LOCK` + `AlarmManager.setAndAllowWhileIdle` 到点精确闹钟兜底三重保障，绝大多数机型前台计时准确；极端省电模式下若进程被杀，下次打开 App 可通过 `TimerAlerts.readEndTime` 恢复计时展示。

## 3. 多品牌手表支持矩阵（重要：如实区分当前能力与原生 App 能力）
**当前版本未单独打包手表端安装包（无 Wear OS 独立 module、无 watchOS App、无 Garmin CIQ App）。** 手表能力全部经以下标准协议实现：

| 手表品牌/类型 | 组间休息计时在手表显示 | 手表按键控制手机计时 | 步数/活动消耗同步到饮食目标 | 训练心率进 FitLog | 条件与配置方法 |
|---|---|---|---|---|---|
| **三星 Galaxy Watch（Wear OS）** | ✅ 自动镜像倒计时卡片（`Chronometer` 同步走秒） | ✅ 支持 `+15s / +30s / 跳过` Action 按钮 | ✅ 三星健康→Health Connect（配 `READ_STEPS`/`READ_ACTIVE_CALORIES_BURNED`） | ✅ 若三星健康把心率写进 HC 且授 `READ_HEART_RATE` | 手机装 Wearable 配对手表，允许 FitLog 通知；HC 授权 |
| **Google Pixel Watch / TicWatch / 小米或 OPPO 的 Wear OS 版手表** | ✅ 系统级通知镜像 | ✅ Wear OS 标准 Action 按钮直接触发手机 `RestTimerService`（因为 `PendingIntent.getService` 指向手机服务，按钮点击在手表端触发系统桥接执行） | ✅ 经 Google Fit / 品牌 App 写 HC | ✅ 若品牌写心率到 HC | 允许 FitLog 通知权限与 Wear 通知同步 |
| **华为手表 GT / Watch 系列（非 Wear OS）** | ✅ 在「华为运动健康 → 设备 → 消息通知」开启 FitLog 推送后可显示通知文本（标题含剩余秒数，但文本不是逐秒刷新控件） | ⚠️ 不支持自定义通知按钮直达（取决于华为通知镜像协议） | ⚠️ 国内华为运动健康不直接写 HC → 走手机传感器或手动记 | ⚠️ 手表端直接读不到私有心率；手抄或用传感器路径 | 到华为运动健康开启 FitLog 消息推送；手机通知权限开启 |
| **小米手表 / 小米手环（非 Wear OS 版）** | ✅ 小米运动健康开启 FitLog 应用通知推送后可在腕上收到提醒与到点强提醒 | ⚠️ 以小米运动健康通知镜像能力为准（多数只展示文本） | 部分新版运动健康可写 HC；否则手机传感器 | 视 HC 是否写入而定 | 小米运动健康 → 消息通知 → 开启 FitLog |
| **华米 Amazfit / Zepp** | ✅ Zepp App 开启应用通知提醒 | ⚠️ 以 Zepp 镜像为准 | Zepp 新版本支持同步到 Health Connect（在 Zepp 设置里开启） | ✅ 若 Zepp 心率写入 HC | Zepp → 设置 → 第三方服务/Health Connect |
| **Garmin 手表** | ⚠️ Garmin Connect 主要做健身数据同步而非全量手机通知镜像；可用 Garmin 手机通知功能看通知文本 | ⚠️ 一般无自定义按钮 | ✅ Garmin Connect → Health Connect（步数、活动消耗） | ✅ **Garmin 心率写进 Health Connect 后，训练归档自动回填 `avgHeartRate`** | Garmin Connect 设置 → 已连接应用 → Health Connect |
| **Apple Watch（配 iPhone）** | ❌ Apple Watch 不能接收 Android 手机通知（iOS/Android 不互通） | ❌ | ❌ | ❌ | Apple Watch 只能配 iPhone，安卓 APK 无法直连；需未来 iOS 伴侣 App 方案 |

> 交接时向用户/客户解释口径：**Android 阵营的 Wear OS 手表体验最完整（手表卡片+按键回控手机）；华为/小米非 Wear OS 手表通过通知推送有震动提醒；Garmin 通过 Health Connect 同步步数消耗与训练心率；Apple Watch 跨平台系统封闭无法直连安卓手机。**

## 4. 各通道代码实现细节

### 4.1 Health Connect（`health/HealthConnectHelper.kt`）
- **权限集合**：
  - `readPermissions`（基础读）：`ActiveCaloriesBurnedRecord`、`StepsRecord`、`SleepSessionRecord`（**故意保持这 3 个不变**，`readDailySummary` 用 `granted.none { it in readPermissions }` 判断——只要授了其中一项就能读对应数据，部分授权不被拒绝）；
  - `writePermissions`：`ExerciseSessionRecord`；
  - `heartRatePermission`（`READ_HEART_RATE`，可选心率权限）；
  - `allPermissions = readPermissions + writePermissions + {heartRatePermission}`：UI「授权权限」按钮一次拉起系统授权页，允许用户只勾一部分。
- **AndroidManifest 声明**：5 个基础权限 + `READ_HEART_RATE`，以及 `<uses-permission android:name="android.permission.ACTIVITY_RECOGNITION" />`。
- **可用性检查**：`sdkStatus()` 调 `HealthConnectClient.getSdkStatus(context)`；无 HC 模块（如国行华为）返回非 `SDK_AVAILABLE`，`isAvailable()` 返回 false，所有读写安全返回失败/空，不抛未捕获异常。
- **读取日摘要 `readDailySummary(dateStr)`**：聚合当日活动热量（`ACTIVE_CALORIES_TOTAL`）与步数（`COUNT_TOTAL`），睡眠按前一日 18:00 至当日 14:00 窗口裁剪累加（分页 `pageToken` 遍历防漏）；体重取近 7 天最新一条（需要 `READ_WEIGHT` 权限——注意当前 `readPermissions` 未包含 `WeightRecord`，所以 `weightKg` 默认不会读到，要读体重需把 `READ_WEIGHT` 权限和 Manifest 声明一起补上，或者引导用户在体测页记体重）。
- **心率读取 `readAverageHeartRate(startMs, endMs)`**：检查 `heartRatePermission` 是否已授权（未授权立即返回 null，不弹权限框），分页读 `HeartRateRecord` 并遍历 `rec.samples` 的 `beatsPerMinute` 取均值，有效范围 25~240 过滤，总平均夹紧 30~240。最多翻 10 页防极端数据卡死。
- **训练回写 `writeWorkout(session)`**：写入 `ExerciseSessionRecord`，`exerciseType` 当前固定为 `EXERCISE_TYPE_STRENGTH_TRAINING`（即便本次全是有氧也写成了力量类型——**交接改进点**：可根据 `session.records` 是否有非时长力量组判断，纯有氧写 `EXERCISE_TYPE_CARDIO` 或 `RUNNING`），标题为 `planName`，备注写入容量与动作摘要；写入成功返回 HC recordId 存到 `session.hcRecordId` 并标记「已同步健康 ✓」。所有读/写外层都有 `runCatching` 防 SecurityException 闪退。
- **触发位置**：`MainActivity` 的 `requestHcPermissions()`（ActivityResult Contract `RequestMultiplePermissions` 或 HC 专用权限 Contract，以源码为准）和 `syncHealthNow()`；归档后自动写入在 `TrainScreen` 的完成归档逻辑中（检查 `settings.autoWriteHealthConnect`）。

### 4.2 本机硬件计步传感器（`health/SystemStepSensor.kt`）
- 使用 `Sensor.TYPE_STEP_COUNTER`（硬件累计自开机以来总步数，超低功耗批处理传感器）。
- **为什么不用简单 `counter - 今日0点值` 而是分段锚点**：计步值自开机累计且手机重启会清零，简单相减在重启后会变成负数或归零。本实现用 SharedPreferences（`fitlog_step_sensor.xml`）持久化：
  - `day`（当前统计日期）、`baseSteps`（当前分段之前已累计的今日步数）、`segStart`（当前分段起点的传感器原始值）、`lastCounter`（上次原始读数）、`todaySteps`（计算出的今日总步数）。
  - **跨午夜**：`date` 变了 → `baseSteps=0`、`segStart=c`（今天从当前传感器值重新计）。
  - **检测到重启**：`c < prevLast` → `baseSteps += (prevLast - segStart)`、`segStart = c`（把重启前那段步数并进来，重启后从 0 继续累加，今日步数单调不减）。
  - 步数上限夹紧 `0..200,000`。
- **生命周期**：`FitApplication.onCreate` 创建 `stepSensor` 并调用 `startIfPermitted()`（已授权过就自动监听；未授权不注册）。Android 10+ 监听步数传感器需要 `ACTIVITY_RECOGNITION` 运行时权限，用户在「设置中心 → 多品牌健康与手表联动 → 本机硬件计步传感器」点「授权开启」时通过 `ActivityResultContracts.RequestPermission` 申请。
- **进入营养计算**：`DietScreen` 中 `LaunchedEffect(sensorSteps, ...)`：当用户未手动填 `manualSteps` 且 Health Connect 没有步数时自动调 `repo.saveSensorSteps(today, st)` 写入 `DayNutrition.sensorSteps`，`Engine.computeNutrition` 据此展示步数并给有限正加成（见 `DATA_SCHEMA.md` 第 5 节）。它**不会覆盖**用户手填的 `manualSteps`/`manualActiveKcal` 或 Health Connect 数据。

### 4.3 组间休息计时与手表通知协议（`timer/RestTimerService.kt`）
- **进程内共享状态**：`RestTimerHub.state: MutableStateFlow<TimerUiState>`（`running/endAtMs/totalSec/label/finishedTick`），主界面与专注页顶部的全局浮层 `MainActivity.RestTimerBanner` 订阅它（100ms 刷新本地计算剩余秒数，不依赖每秒重建服务）。
- **计时基准**：用绝对时间戳 `endAtMs = now + seconds*1000` 计算剩余，不受后台协程延迟影响。`TimerAlerts.saveEndTime` 把 `endAtMs` 持久化到 SharedPreferences，同时 `AlarmManager.setAndAllowWhileIdle` 设置到点 `TimerAlarmReceiver` 兜底闹钟（进程被杀后闹钟仍能唤醒提醒）。
- **前台服务通知（`buildTimerNotification`）**：
  - Channel：`fitlog_rest_timer`（IMPORTANCE_LOW，运行中静音不反复响）与 `fitlog_rest_done`（IMPORTANCE_HIGH，结束时响铃+震动）；
  - `.setOngoing(true).setOnlyAlertOnce(true).setCategory(CATEGORY_STOPWATCH).setVisibility(VISIBILITY_PUBLIC)`；
  - `.setUsesChronometer(true).setChronometerCountDown(true).setWhen(endAtMs)`：**系统和手表端自己按时间戳走倒计时，不需要每秒发新通知刷新数字**（省电且手表端流畅）；
  - 动作按钮：`+15s`（`ACTION_ADD`, delta=15, requestCode=2）、`+30s`（delta=30, requestCode=4）、`跳过`（`ACTION_SKIP`, requestCode=3）。**这些 `PendingIntent.getService` 直接作用于手机端 `RestTimerService`**，因此在 Wear OS 手表上点击通知按钮会直接通过系统桥接控制手机计时；
  - `.extend(NotificationCompat.WearableExtender().setHintScreenTimeout(NotificationCompat.WearableExtender.SCREEN_TIMEOUT_LONG))`：延长手表端亮屏时间便于瞟时间（注意：`WearableExtender` 在 core 1.15 **没有 `setHintAmbient` 方法**，别写不存在的 API；真正的 AOD 常驻表盘需要原生 Wear OS App）。
- **安全与服务导出**：`RestTimerService` 在 Manifest 中 `android:exported="false"`，外部 shell 用 `adb shell am start-foreground-service` 拉起会被系统拒绝（`Permission Denial`），这是正常安全设计，测试时应从 UI 勾组或点计时按钮触发。
- **到点提醒去重**：`TimerAlerts.fireDoneOnce` 用 `lastAlertedEndAt` 同步锁保证协程循环与精确闹钟只触发一次提醒。音量和震动分别读取 `settings.soundFeedback` / `settings.hapticFeedback`（关声音时通知走 `fitlog_rest_timer` 低优先级静音渠道，不借 `IMPORTANCE_HIGH` 渠道漏声音）。

## 5. 真机测试清单（换品牌手机时必测）
1. 新手引导在「3 键导航」与「全面屏手势」两种模式下「开启我的 FitLog」都能完整点击；
2. 首启未授通知权限时勾一组触发计时，系统弹通知权限框时 App 不崩，允许后通知正常出现；
3. 华为无 GMS 机型安装启动不弹 GMS 缺失错误，`HealthConnectHelper.isAvailable()` 返回 false 时饮食页正常显示；
4. 授予「身体活动」权限后拿手机走 50 步，传感器步数在饮食页或健康卡出现（模拟器虚拟传感器可能不产生步数事件，属正常现象）；
5. Wear OS 手表配对后看手表卡片是否出现 `+15s/+30s/跳过` 按钮并实测点击回控。

## 6. 后续原生扩展路线图（给下一位开发者的实施建议）

### 6.1 原生 Wear OS 手表 App（实现真正息屏常亮表盘与本地计时）
1. 在 `settings.gradle.kts` 增加 `include(":wear")`，建 `wear` 模块（`com.google.android.wear:wear` + `androidx.wear.compose:compose-material`），applicationId 建议与手机一致或按 Play 多 APK 规则配 `versionCode` 偏移。
2. 手表端本地运行 `CountDownTimer`（从手机同步 `endAtMs` 时间戳），不依赖手机通知转发；支持 AOD（AmbientModeSupport）。
3. 手机↔手表通信走 **Wear Data Layer API（`Wearable.getDataClient` / `MessageClient`）**：手机推送 JSON 路径 `/fitlog/timer`（`{"endAtMs":...,"label":...}`）与 `/fitlog/session`（今日计划概要）；手表回传 `/fitlog/timer/action`（`+15s`/`skip`/`checkSet`）在手机上调用 `repo.toggleSet` / `RestTimerService`。无网络也能走蓝牙直连低延迟通道，且完全不依赖 Google Play 云服务（局域网蓝牙通道可用）。

### 6.2 华为运动健康 HMS Health Kit（仅华为安卓/HarmonyOS 2~4 设备）
- 需要在华为开发者联盟创建应用、申请 **Health Kit** 权限（步数/热量/心率/运动记录读写，部分健康数据需人工审核）、下载 `agconnect-services.json` 放入 `app/` 并配置签名 SHA-256 指纹。
- 用 flavor 隔离 HMS 依赖（例如新增 `huawei` flavor 或独立 module 反射隔离），避免在未配置 HMS 的构建变体上初始化崩溃；签名与包名变了会影响覆盖升级，务必规划清楚再接入。

### 6.3 苹果 Apple Watch / iOS 伴侣 App
- Apple Watch 不能连安卓手机。若要支持苹果全家桶用户，只能开发 iOS 伴侣 App（Swift/SwiftUI + WatchConnectivity）+ Apple Watch App（HealthKit 读写），并通过自建同步服务或导出文件与安卓 FitLog 互导。
