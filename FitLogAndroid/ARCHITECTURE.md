# FitLog 整体架构设计文档（ARCHITECTURE）

## 1. 技术栈与依赖版本
- **语言 / JVM**：Kotlin（JVM target 17），构建 JDK 21（编译选项 `sourceCompatibility/targetCompatibility = VERSION_17`）。
- **Android SDK**：`compileSdk = 35`、`targetSdk = 35`、`minSdk = 26`（覆盖 Android 8.0+，国内绝大多数存量与新款机型可用），`buildToolsVersion = "35.0.0"`。
- **UI**：Jetpack Compose（BOM `2024.12.01`，`org.jetbrains.kotlin.plugin.compose` 编译插件）、Material3、`material-icons-extended`。**不使用 XML 布局与 Fragment**，单 `ComponentActivity`（`MainActivity`）+ 全 Compose 声明式 UI。
- **状态与异步**：Kotlin Coroutines（`1.9.0`）+ `StateFlow` / `collectAsState` + `Mutex` 互斥锁 + `synchronized(stateLock)` 版本号控制写盘。
- **序列化**：`kotlinx-serialization-json` `1.7.3`（状态持久化与模型）；局部接口解析使用 `org.json.JSONObject`（如 `AiClient`、`SmartFoodAnalyzer`、`AiCoachEngine`）。**JSON 配置统一 `ignoreUnknownKeys = true`**（保证老版本忽略新字段、升级不崩）。
- **网络**：OkHttp `4.12.0`（连接超时 20s、读超时 90s、写超时 45s）；不使用 Retrofit，手工构建 `application/json` 请求体并解析 `choices[0].message.content`。
- **健康**：`androidx.health.connect:connect-client:1.1.0-alpha11`（**纯 AndroidX 库，不依赖 Google Play Services (GMS)**——华为等无 GMS 手机可正常安装启动，只是 `getSdkStatus()` 返回不可用）。
- **其它**：`exifinterface:1.3.7`（照片方向纠正）；图片加载使用自研 `assets` / 本地文件 `BitmapFactory` 解码 + `LruCache`，未引入 Coil/Glide，减少依赖与包体积。
- **构建特性**：`release` **不开启混淆与资源压缩**（`isMinifyEnabled = false`、`isShrinkResources = false`），减少反射序列化踩坑，定位问题简单，代价是 APK 体积约 19.45 MB。

## 2. 总体分层架构
```
┌──────────────────────────────────────────────────────────────────┐
│ UI 层（Compose Screens / Dialogs，ui.* 包）                       │
│  MainActivity 外壳 + 5 Tab + overlayStack 全屏二级页 + 全局浮层    │
│  Home / Train / Diet / CheckIn / Settings + Muscle / Plugins 等   │
└──────────────┬───────────────────────────────────────────────────┘
               │ 读取 StateFlow<AppState>，调用 repo 方法（不直接写文件）
┌──────────────▼───────────────────────────────────────────────────┐
│ 状态与仓储层（data.FitRepository，单例，挂在 FitApplication）       │
│  - MutableStateFlow<AppState> _state（UI 唯一数据源）             │
│  - Mutex + writeVersion/lastPersistedVersion（原子版本写盘）        │
│  - 草稿 draft / 模板 plans / 历史 history / 营养 / 体测 变更入口    │
└───────┬─────────────────────────────┬────────────────────────────┘
        │                             │
┌───────▼──────────────┐    ┌─────────▼─────────────────────────────┐
│ 纯逻辑层（core.*）    │    │ 外部能力与适配层                       │
│ Engine / LogicV2     │    │ data.BackupManager（流式 ZIP/SAF）     │
│ SafeExpr（插件公式）  │    │ ai.AiClient / SmartFoodAnalyzer       │
│ PluginMarketEngine   │    │ health.HealthConnectHelper            │
│ AiCoachEngine（校验） │    │ health.SystemStepSensor（全品牌计步）   │
│ MuscleCore（组课器）  │    │ timer.RestTimerService（前台计时服务）  │
│ SeedData（初始数据）  │    │ share.PosterRenderer / reminder.*     │
└──────────────────────┘    └───────────────────────────────────────┘
```
**核心设计原则**：
1. **纯逻辑可单测**：`core.Engine`、`core.LogicV2`、`core.plugin.*`、`core.coach.AiCoachEngine`、`core.muscle.MuscleCore` 均不依赖 Android UI/Context（局部 JSON 解析用 `org.json`，单测已配置依赖），核心规则放在 JVM 单测中钉死。
2. **不可变状态快照**：所有变更通过 `repo.update { old -> newState }` 生成新的 `AppState` data class 实例，`StateFlow` 驱动重组。
3. **UI 不持有跨页业务真相**：业务数据只信 `repo.state.value`；页面内仅保存表单草稿、搜索词、弹窗开关等临时 UI 状态（跨重建重要的用 `rememberSaveable`）。

## 3. 源码包结构与职责
根包：`com.personal.fitlog`（`namespace` 固定为此，**所有 `import` 与 manifest `.类名` 都以此为准**）。

| 包 / 目录 | 关键文件 | 职责 |
|---|---|---|
| 根包 | `MainActivity.kt`、`FitApplication.kt` | Activity 外壳、导航栈、全局浮层、系统栏颜色维护、根回调；Application 单例持有 `repo`、`healthHelper`、`stepSensor` |
| `model` | `Models.kt` | 全部 `@Serializable` 数据模型与插件模型（`PluginPackage`） |
| `core` | `Engine.kt`、`LogicV2.kt`、`SeedData.kt`、`AcademyContent.kt`、`TrainingInsights.kt` | 营养目标计算、1RM、容量统计、模式识别；状态规范化/合并/有限值清洗/轮换建议；默认槽位模板；学院内容；`TrainingInsights`（纯 JVM 无 Android 依赖：动作进步序列 `exerciseProgressSeries`、同重量 `reps+rir` 容量进阶洞察、实战转课表 `sessionToPlanTemplate`、AI 私教证据面板统计 `buildCoachEvidence`——排除 `fromSeed` 演示基线） |
| `core.muscle` | `MuscleCore.kt`、`MuscleCatalogRepo.kt`、`MovementPoseSpec.kt` | 肌群/组课纯逻辑、JSON 资产加载与缓存、动作到轨迹示意图姿势与器械映射 |
| `core.plugin` | `PluginMarketEngine.kt`、`SafeExpr.kt`、`BuiltinMarket.kt`、`PluginSystem.kt` | 插件校验器 `PluginValidator`、生命周期 `PluginLifecycle`、AST 公式引擎、40 个官方内置插件、功能模块开关注册表 |
| `core.coach` | `AiCoachEngine.kt` | AI 私教上下文白名单摘要、Skill 组装、严格 JSON 契约校验、离线规则速评、人群原则库 |
| `data` | `FitRepository.kt`、`BackupManager.kt`、`PhotoStorage.kt` | 状态修改与原子持久化、流式备份 ZIP 打包/恢复/安全快照、本地照片文件存取与孤儿清理 |
| `ai` | `AiClient.kt`、`SmartFoodAnalyzer.kt`、`BaiduFoodRecognizer.kt`、`MealMathCalibrator.kt` | OpenAI 兼容文本/多模态请求、识菜三模式编排、百度 token 与菜品识别、营养对账与标签清洗 |
| `health` | `HealthConnectHelper.kt`、`SystemStepSensor.kt` | Health Connect 读写（步数/消耗/睡眠/体重/心率/运动记录）、全品牌硬件计步传感器 |
| `timer` | `RestTimerService.kt` | 组间计时前台服务 `RestTimerService`、`RestTimerHub` 状态流、`TimerAlerts` 到点提醒与闹钟唤醒、`TimerAlarmReceiver` |
| `reminder` | `ReminderScheduler.kt` / Receiver 等 | 喝水/练前餐等作息闹钟调度、开机重排 |
| `share` | `PosterRenderer.kt` | Canvas 原生绘制打卡/周报海报位图、配色主题生成（含插件海报皮肤） |
| `ui.common` | `CommonUi.kt`、`UiV2.kt`、`Theme`（在 `ui.theme`）、`OnboardingDialog.kt`、`ContributionHeatmap.kt`、`DayDetailDialog.kt` | 设计系统基础件（按钮、胶囊、卡片、进度条）、图片与海报预览弹窗、新手引导、热力图与日期详情弹窗 |
| `ui.theme` | `Theme.kt` | 5 套内置色板 `FitPalettes`、插件色板转换 `fromPluginTheme`、`FitLogTheme` 系统栏图标明暗同步与生命周期/焦点恢复处理 |
| `ui.home` / `ui.diet` / `ui.train` / `ui.checkin` / `ui.body` / `ui.settings` | 对应 Screen 文件；`ui.train` 另含 `ExerciseProgressCard.kt`（纯 Compose Canvas 绘制折线/面积/最佳点高亮/RIR 饱满圆点，零第三方图表库） | 5 个一级 Tab 与各自子组件 |
| `ui.muscle` | `MuscleExplorerView.kt`、`SessionBuilderDialog.kt`、`BodyMapViews.kt`、`EquipmentIconView.kt` | 互动人体肌肉地图、按肌群组课器、原创人体/器械矢量绘制 |
| `ui.plugins` | `PluginMarketScreen.kt`、`ToolboxScreen.kt`、`PluginDevToolDialog.kt` | 插件市场、工具箱、开发者本地校验与试算工具台 |
| `ui.coach` / `ui.nutrition` | `AiCoachScreen.kt`、`FoodAiAnalyzerPanel.kt` | AI 私教聊天与教程知识库界面、识菜操作面板与结果卡 |

### 资产文件（`app/src/main/assets/`）
- `exercises.json`：192 个动作目录（含中文名、英文名、FDB 别名、`img0`/`img1`（相对 assets 路径）、`imageKind`（`exact`/`ref`/`schematic`）、重写的中文 `steps` 与 `tip`、`trainingType`、`pattern` 等）。
- `exercises/*.webp`：189 组双帧参考图（159 组 `exact` + 30 组 `ref`）。其余 3 个动作为空 `img0`，自动走 `MovementSchematicView` 原创示意图。
- `muscle_catalog.json`：21 个肌群、6 个部位分组、42 个器械图鉴条目（`equipment` 是 **list**，元素含 `key/name/icon/tips/...`）、192 动作权重与细分肌群文案。
- `body_map.json`：MuscleMap 正反面男/女几何（注意 `viewBox`（`vb`）的原点偏移，例如背面 `vb[0]=718`，绘制必须平移 `-vx,-vy`，`BodyMapViews.drawBodyGeom` 已处理）。
- `ai_coach_skill.md`：AI 私教固定 Skill 提示词。
- `THIRD_PARTY_NOTICES.txt`：App「关于/版权说明」弹窗读取的第三方许可全文（改动库必须同步更新此文件）。

### debug 源码集专属文件（不会打进 release）
`app/src/debug/java/com/personal/fitlog/DebugFoodPreviewActivity.kt` 与 `app/src/debug/AndroidManifest.xml`：用于不接网络在模拟器上预览识菜结果卡排版的调试 Activity，仅在 `assemble*Debug` 中包含；启动包名为 `<friend.release包名>.debug`（如 `com.personal.fitlog.friend.debug/com.personal.fitlog.DebugFoodPreviewActivity`）。

## 4. 导航与窗口外壳设计（`MainActivity`）
### 4.1 导航状态
- 一级 Tab：`tab: Int`（0 首页 / 1 训练 / 2 饮食 / 3 汇报 / 4 我的），存于 `rememberSaveable`；训练子 Tab：`trainSubTab`（0 今日训练 / 1 我的计划 / 2 动作库 / 3 训练记录）。
- 二级页栈：`overlayStack: List<String>`（`rememberSaveable` 存 `List<String>`）。所有全屏二级页统一走此栈：
  - `"body"`（体测）、`"toolbox"`（工具箱）、`"market"`（插件市场）、`"starterTemplates"`（模板库）、`"academy"`（新手学院）、`"planEditor"`（计划编辑器，`editingPlanId` 记录编辑目标）、`"aiCoach"`（AI 私教）、`"settingsCenter"`（设置中心，复用 `SettingsScreen(viewMode="detail")`）。
- **非 `Dialog` 的二级覆盖层**：在 `MainActivity` 的 `Scaffold` 内容 `Box` 内渲染，并在外层调用 `.padding(innerPadding)` 避让状态栏与底栏，打开时自动隐藏底栏；每页用 `saveableStateHolder.SaveableStateProvider(key = "overlay_${index}_${name}")` 保留滚动和表单状态。不要在二级页里再自己加一次 `statusBarsPadding`（会双份留白）。
- `sessionMode: Boolean`：专注训练模式。为 true 时隐藏底部 5 Tab，渲染 `ActiveWorkoutSessionView`；底部可挂全局 `RestTimerBanner`。

### 4.2 返回键路由（`BackHandler`）
在 `MainActivity` 顶层只有一个外壳返回拦截器：
`BackHandler(enabled = overlayStack.isNotEmpty() || sessionMode || tab != 0)`，优先级：
1. `overlayStack` 非空 → 弹最后一个二级页（`dropLast(1)`）；
2. `sessionMode == true` → 退出专注页回到训练内联清单（不丢弃草稿勾组）；
3. `tab != 0` → 切回 `tab = 0` 首页；
4. 首页且栈空 → 不拦截，正常退出 App。

弹窗（AlertDialog / Dialog）在 Android 窗口层级高于 Activity，`BackHandler` 会先被 Dialog 自身消费，不会误弹底层页面。

### 4.3 系统栏与背景
- `Theme.kt` 的 `FitLogTheme` 在 `SideEffect` 中设置透明状态栏与 `palette.surface` 导航栏色，并设置状态栏/导航栏图标明暗；同时监听 `ON_RESUME` 和窗口焦点恢复重新应用（解决从系统文件选择器 SAF 返回后状态栏白字看不见的问题）。
- `MainActivity` 根 `Box` 背景绘制放在 `.padding(innerPadding)` **之前**，保证状态栏/导航栏区域填充的是皮肤底色而不是黑带。
- 新手引导 `OnboardingDialog`（文件名虽叫 Dialog，但实现已改为**主 Activity 窗口内的普通全屏 `Surface`**，由 `if (!state.onboardingDone)` 渲染在根布局末尾）：**不要用 `android.app.Dialog` 包装它**，否则 Dialog 子窗口在部分 MIUI/三星 3 键导航模式下拿不到真实 `navigationBars` inset，导致底部「开启我的 FitLog」按钮被系统 3 键导航条盖住无法点击（这是实测踩坑根治点）。

## 5. 状态持久化与并发模型（`FitRepository`）
- **内存真相**：`_state: MutableStateFlow<AppState>`，所有写操作经 `fun update(transform: (AppState) -> AppState): Boolean`：
  - 在 `synchronized(stateLock)` 下先检查 `writeBlocked`（损坏保护模式为 true 时拒绝写，防覆盖原损坏文件）；
  - 执行 `transform` 后强制过 `LogicV2.sanitizeFinite`（把 `NaN/Infinity` 变安全数），更新 `_state` 并递增 `writeVersion`；
  - 异步 `persist(snapshot, version)` 通过 `Mutex` 排队写磁盘，只有 `version >= lastPersistedVersion` 才写，过期快照直接丢弃，保证**慢写的旧任务绝不会覆盖新状态**。
- **原子落盘**：先写临时文件（`fitlog_state.json.tmp`）→ 写完后 rename 替换主文件 `filesDir/fitlog_state.json`（并保留 `.bak`）。写失败会置 `_saveError` 并在 App 顶部显示不可忽略的红色重试横幅，绝不静默吞错。
- **同步恢复路径**：备份恢复等关键操作使用 `applyRestoredStateSync`（`runBlocking` + `Mutex`），一次性写入磁盘成功后再返回，失败回滚内存状态。
- **Key 不入备份**：备份生成 JSON 时把 `settings.aiKey`、`aiVisionKey`、`baiduApiKey`、`baiduSecretKey` 清空（合并恢复时保留本机已有的非空 Key）。

## 6. 核心业务域设计
### 6.1 训练域：模板（`WorkoutPlan`）与草稿（`WorkoutDraft`）分离
- 修改「今日训练」的组数、重量、加动作默认**只改草稿 `draft` 不改课表模板**，除非用户明确点「保存为课表模板」/计划编辑器保存（`savePlanTemplate` 保留 `originPluginId` 与 `userModified`）。
- `draft` 不变量（由 `PluginLifecycle.reconcilePlanPointers` 与 `LogicV2.normalize` 维护）：
  - `draft != null` ⇒ `selectedPlanId == draft.planId`；
  - 删除课表模板时若该模板已有勾组草稿，**保留草稿**（置为自由/保留草稿状态，不把用户练到一半的勾组清掉）；允许删空 `plans` 且不自动复活默认课表（由用户主动一键套用新手模板或去模板库）。
- 指标类型 `metricType`（详见 `DATA_SCHEMA.md`）决定 UI 列、录入弹窗与容量公式。完成归档 `finishWorkout`：
  - 只收 `done == true` 的组转为 `SetRecord`；
  - `volumeKg` 只统计力量重量组（排除时长组、有氧组、辅助器械组、拉伸与热身 W 组）；
  - 回写模板最近正式重量（仅 `weight_reps`）；推进同 `phase` 下按 `code` 排序的下一课轮换指针；
  - 异步读取本课时段 Health Connect 平均心率（若已授权）回填 `session.avgHeartRate`；
  - 停止组间计时器、触发彩带/音效/轻震、按设置自动写入 Health Connect。

### 6.2 饮食域
- 餐次由 `settings.mealSlots`（`List<MealSlot>`）驱动，首槽恒为 `breakfast`（`LogicV2.normalize` 自动给老用户补齐且不丢原槽位）；早餐预设通过 `breakfastPresetsSeeded` 标志只播种一次。
- 热量目标（`Engine.computeNutrition`）：按自动/训练日/休息日选默认热量与蛋白目标；摄入保底不低于 BMR 或 1200；手表/手动活动消耗只在高于基线时给有限正加成（防止中午手表累计活动量不足导致目标热量塌到 BMR）；本机传感器步数提供次级正加成兜底。
- 误删恢复：删除餐食先逻辑移除（`deletePhotosNow=false`），Snackbar「撤销」调用 `restoreMeal` 原样插回，`onDismissed` 未撤销才 `cleanupOrphanPhotos`。

### 6.3 插件系统（沙箱）
零代码、零热加载：插件只是 JSON（`PluginPackage`），**绝不加载 DEX/Apk/Jar/JS**。详见 `PLUGIN_ARCHITECTURE_V3.md`。关键机制：
- 统一入口校验：`PluginValidator.normalizeForKind` 按 `kind` 剥离无关字段（防跨类型夹带）→ `validate`（长度、数量、公式域边界试算、WCAG 对比度、提示词黑名单）。
- 归属模型：导入的课表/饮食预设写 `originPluginId = 插件ID`；`installedPlugins[].importedRefIds` 永远由实体 `originPluginId` 派生（防备份伪造收养用户已有课表）；卸载清理只删 `originPluginId` 匹配且 `!userModified` 的实体。

### 6.4 主题与色板
`FitLogTheme` 根据 `settings.themeSkin` 取色板：
- 内置 5 个 key：`cream`（极简白墨）、`dark`（暗夜荧光）、`orange`（活力暖橙，暖橘底+焦糖橙渐变大卡）、`ocean`（深海蓝调，海蓝底+海洋蓝渐变大卡）、`lavender`（紫藤雾面，紫底+紫罗兰渐变大卡）。
- 插件皮肤：`themeSkin = "plugin:<插件id>"`，在 `MainActivity` 找出对应已安装且启用的 `theme_pack` 插件传入 `FitLogTheme(pluginTheme = ...)`，由 `FitPalettes.fromPluginTheme` 解析为 `FitPalette`。`LogicV2.normalize` 与 `PluginLifecycle.uninstall/setEnabled` 保证失效插件皮肤自动回退 `cream`。

## 7. UI 设计系统与常用组件（改 UI 时优先复用）
- `ui.theme.LocalFitPalette.current`：所有颜色必须优先取色板字段，禁止在新页面硬编码纯白底/纯黑字导致暗夜皮肤看不清。
- `ui.common` 常用件：
  - `SectionCard`、`SectionTitle(title, subtitle, trailing)`；
  - `PrimaryButton`（默认取 `buttonBg/buttonText`）、`TonalButton`、`SoftTextField`（支持 `maxLines/minLines/leadingIcon`）；
  - `ChoiceChipSimple(label, selected, onClick)`、`SegmentedControl(options, selectedKey, onSelect)`、`TagPill(text, bg, fg)`、`HorizontalChipRow`（横向滚动胶囊行）；
  - `PrimaryButton` 等按钮内部已做防连点/统一高度样式时，**外层不要再传 `colors` 参数**（`PrimaryButton` 签名不接受 `colors`！编译报错高发点）；
  - 多行标签或警告请用 `FlowRow` 或 `Column` 完整换行，**不要把长句放进只能横滑的 `HorizontalChipRow` + 单行 `TagPill` 里**（会出现右边截一半用户不知道能滑）。
