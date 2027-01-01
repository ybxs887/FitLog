# 构建、签名发版、测试 SOP 与踩坑手册（BUILD, RELEASE & TEST）

## 1. 本机/交接环境准备
当前机器已配好的工具链路径（换电脑请装对应版本并调整环境变量）：
- **JDK**：`D:\dev-tools\jdk-21`（JDK 21；工程源码 target 17）。
- **Android SDK**：`D:\Android\Sdk`（含 `platforms;android-35`、`build-tools;35.0.0`、platform-tools `adb.exe`、emulator）。
- **Gradle 缓存目录**：`GRADLE_USER_HOME = D:\gradle-cache`（离线/加速复用 Maven 依赖缓存）。Gradle Wrapper 使用工程自带 `gradlew.bat`。
- **PowerShell 环境变量设置（每次开新终端执行）**：
  ```powershell
  $env:JAVA_HOME = "D:\dev-tools\jdk-21"
  $env:GRADLE_USER_HOME = "D:\gradle-cache"
  Set-Location D:\code\gym_app\FitLogAndroid
  ```
- **签名文件**：工程根目录 `keystore.properties`（被 `app/build.gradle.kts` 读取）：
  - `storeFile`（相对工程根目录路径）、`storePassword`、`keyAlias`、`keyPassword`。
  - 当前正式 alias 为 `fitlog`，证书 SHA-256 指纹：`bc4b85d2fbf31de51c43508c1cf6f274c1060d49f7b1497815790ea90f0a1a41`。
  - **若 `keystore.properties` 缺失**：`release` 构建会**没有签名配置**（产出未签名 APK 或签名失败），不可发给别人安装。务必将 keystore 文件与 properties 一起交接并妥善备份（不要公开上传 GitHub）。

## 2. Flavor 与 Gradle 任务名对照表
| 变体 | 包名（applicationId） | 用途 | 单测任务 | Release 打包任务 | Debug 安装包路径 |
|---|---|---|---|---|---|
| `ownerDebug` | `com.personal.fitlog.debug` | 本机调试（debug 签名，可与正式版共存） | `testOwnerDebugUnitTest` | — | `app/build/outputs/apk/owner/debug/app-owner-debug.apk` |
| `friendDebug` | `com.personal.fitlog.friend.debug` | 朋友版调试（包名 `.debug`） | `testFriendDebugUnitTest` | — | `app/build/outputs/apk/friend/debug/app-friend-debug.apk` |
| `ownerRelease` | `com.personal.fitlog` | **正式自用版（V1 同包名覆盖）** | — | `assembleOwnerRelease` | `app/build/outputs/apk/owner/release/app-owner-release.apk` |
| `friendRelease` | `com.personal.fitlog.friend` | **正式朋友版（独立包名共存）** | — | `assembleFriendRelease` | `app/build/outputs/apk/friend/release/app-friend-release.apk` |
| 仪器测试 | `com.personal.fitlog.debug`（测试 APK 后缀另算） | 跑在真机/模拟器上 | `connectedOwnerDebugAndroidTest` | — | 自动安装 debug 与被测 App |

> `namespace` 固定为 `com.personal.fitlog`：所以 `BuildConfig`、`R` 引用都在 `com.personal.fitlog` 下；`friendRelease` 启动 Activity 必须写 `com.personal.fitlog.friend/com.personal.fitlog.MainActivity`，写 `com.personal.fitlog.friend/.MainActivity` 会报 `Activity class does not exist`。
> 同理 `debug` 包名多 `.debug`，例如 friend debug 的启动类是 `com.personal.fitlog.friend.debug/com.personal.fitlog.MainActivity`。

常用一条命令跑全量验证（约 1~3 分钟，先 `--stop` 防 daemon 文件锁；本机离线构建统一加 `--offline --no-daemon`）：
```powershell
.\gradlew.bat --stop
.\gradlew.bat :app:testOwnerDebugUnitTest :app:testFriendDebugUnitTest :app:assembleOwnerRelease :app:assembleFriendRelease --offline --no-daemon
```
日志若重定向到文件，PowerShell 下建议 `*> D:\dev-tools\build.log` 后用 `Select-String -Path ... -Pattern "e: |error:" -Encoding UTF8` 或读取 UTF-8 文本查看，避免中文按 GBK 解码乱码。

## 3. 正式发布 SOP（每次改代码发版必走）
1. **递增版本号（可选但正式对外建议）**：修改 `app/build.gradle.kts` `defaultConfig` 中 `versionCode`（单调递增）与 `versionName`。自用覆盖 V1 只要 `versionCode` 不低于手机已装版本且签名相同即可 `install -r`（`versionCode` 低于已装会报降级拒绝，除非卸载——**不可卸载！**）。当前正式发版为 **V2.3.3：`versionCode = 8`、`versionName = "2.3.3"`**（V2.3.2 为 `versionCode = 7`、V2.3.1 为 `versionCode = 6`、V2.3.0 为 `versionCode = 5`、V2.2 迭代期为 `versionCode = 4`）。版本号升版前务必核查 `isUpgrading` / `lastAppVersionCode` 相关逻辑不会重灌种子数据。
2. **跑全套测试**：`testOwnerDebugUnitTest`、`testFriendDebugUnitTest`、`connectedOwnerDebugAndroidTest`（需模拟器或真机在线，V2.3.3 实测 4 项全过，双 Flavor JVM 单测各 99 项全过）。
3. **打双 Release 包**：`assembleOwnerRelease`、`assembleFriendRelease`（离线环境加 `--offline --no-daemon`）。
4. **签名与指纹验证（必做）**：
   ```powershell
   & "D:\Android\Sdk\build-tools\35.0.0\apksigner.bat" verify --print-certs app\build\outputs\apk\owner\release\app-owner-release.apk
   ```
   确认输出的 `Signer #1 certificate SHA-256 digest` 为 `bc4b85d2fbf31de51c43508c1cf6f274c1060d49f7b1497815790ea90f0a1a41`。
5. **拷贝到交付目录并回填文档哈希（用仓库内通用脚本）**：
   ```powershell
   # 在工作区根目录 D:\code\gym_app 执行
   python -X utf8 FitLogAndroid/scripts/package_release.py
   ```
   - 该脚本位于工程内 `scripts/package_release.py`，**自动从 `app/build.gradle.kts` 读取 `versionCode`/`versionName`**，换版本号无需改脚本（`package_release_v230.py` / `package_release_v220.py` 仅保留作 V2.3.0 / V2.2.0 历史复现，勿再用于当前发版）；纯 UTF-8，自动向上定位工程根目录与工作区根目录，换电脑只需确认 `D:\Android\Sdk\build-tools` 下存在 `apksigner.bat`，脚本会自动遍历最高版本目录查找；
   - 会先用 `aapt dump badging` 核对两包**包名、`versionCode='8'`、`versionName='2.3.3'`**，再检查 dex 中**不含**调试专用 `DebugFoodPreviewActivity` 与临时日志串 `SafeDialogDbg`，然后复制为根目录 `FitLog-v2.3.3-owner.apk`、`FitLog-v2.3.3-friend.apk`（绝不覆盖 V1/V2.0/V2.1/V2.2/V2.3.0/V2.3.1/V2.3.2 旧包）；
   - 用 `apksigner` 验证两包证书指纹必须为 `bc4b85d2fbf31de51c43508c1cf6f274c1060d49f7b1497815790ea90f0a1a41`；
   - 计算文件大小与 SHA-256，用精确正则替换 `安装与使用说明-V2.3.3.md` 中自用版/朋友版两行（断言各匹配且仅匹配 1 次），写回后**重新读取文件并重新计算 APK 哈希复核一致**；
   - 打印历史旧 APK（V1.0/V2.0/V2.1/V2.2/V2.3.0/V2.3.1/V2.3.2）存在性确认未覆盖；
   - V2.3.3 实测最终产物：`FitLog-v2.3.3-owner.apk` 20,577,099 字节、SHA-256 `b064df4dd46dac561f894e3588dfbe6beb2856bff0b78963ea748ad91960ba24`；`FitLog-v2.3.3-friend.apk` 20,577,115 字节、SHA-256 `4961d851c488c40a84c979a51b8b4e44ee3cb98f6afeef8fb0ba57eb9ce9633e`（以 `安装与使用说明-V2.3.3.md` 第一节脚本自动回填值为准）。历史 V2.3.2 最终产物（`FitLog-v2.3.2-owner.apk` 20,560,375 字节 / `b09f6586...`；`FitLog-v2.3.2-friend.apk` 20,560,391 字节 / `eae2c9d7...`）原样保留未覆盖。
   - ⚠️ 踩坑提醒：仓库内旧脚本 `scripts/package_release_v220.py`、`scripts/package_release_v230.py` 以及旧机器上遗留的 `D:\dev-tools\patches_v4\package_final_v220.py`（硬编码 2.2.0 文件名/文档）仅作历史归档；曾在 PowerShell 编码转换中把旧脚本中文路径与中文正则变成乱码，**不要再拿旧路径脚本发当前版本**，统一使用通用脚本 `scripts/package_release.py`。同理，PowerShell 中不要内联 `python -c "..."` 写复杂双引号正则，一律用 UTF-8 `.py` 文件执行。
6. **升级覆盖实测（新机发布前强烈建议）**：V2.3.3 用模拟器先装 `FitLog-v2.3.2-friend.apk`（versionCode 7，保留昵称「你好，朋友」、连续 3 天/累计活跃 4 天、旧课表与已勾组草稿），再执行 `adb install -r FitLog-v2.3.3-friend.apk`：实测 `dumpsys package` 变为 `versionCode=8 / versionName=2.3.3`、**不弹新手引导、不弹 AI 配置弹窗、旧数据 100% 保留**，改名弹窗与 AI 私教历史入口正常（`D:\dev-tools\upgrade_v233_friend.py` **15/15** 项通过，截图/XML/`summary.json` 存档 `verification/ui_audit_v233/upgrade/`）；自用版 `FitLog-v2.3.2-owner.apk`（vc7）→ `FitLog-v2.3.3-owner.apk`（vc8）覆盖升级 **14/14** 通过，「我的计划」`全部 (8)` 课表数量升级前后一致（`D:\dev-tools\upgrade_v233_owner.py`，存档 `verification/ui_audit_v233/owner_upgrade/`）。历史版本：V2.3.1→V2.3.2 朋友版 11/11、V2.2.0→V2.3.2 自用版、V2.3.0→V2.3.1 均实测通过（见 `verification/ui_audit_v232/` 等历史目录）。friend 全新装另验证无迷亭昵称/历史/Key、首启自选模板成功。**千万不要卸载后再装冒充覆盖测试。**

## 4. 自动化测试体系

### 4.1 纯 JVM 单元测试（`app/src/test/java/com/personal/fitlog/`）
运行无需模拟器，速度快。当前测试文件与用例数：
- `core/EngineTest.kt`（8 项）：原有核心引擎逻辑（体测 6100 基线标记、营养公式、双重进阶、轮换、旧 HTML/JSON 导入、Strong/Hevy CSV、1RM 与杠铃片计算等）；
- `core/LogicV2Test.kt`（24 项）：V1 JSON 迁移与覆盖升级跳过引导、连续打卡、合并去重、AI URL 规范化、ZIP 备份往返、PR 检测、BMR 底线、视觉 Key 跨域隔离、`SafeExpr` 安全沙箱、插件校验与生命周期归属清洗、备份炸弹防护、预设不截断等；
- `core/ReviewRegressionTest.kt`（7 项）：第一轮独立评审 P0 回归（`SafeExpr` 短路/深度/边界、插件校验绕过拦截、归属防收养、NaN 清洗保证 JSON 可编码、纯饮食空课表备份、肌群目录、组课器确定性等）；
- `core/V22FeatureTest.kt`（8 项）：全部官方插件（40 个）逐个过 `PluginValidator`、主题与卸载回退、早餐槽迁移不复活、`metricType` 推断与有氧格式化、`AiCoachEngine` 契约与隐私白名单（未知 libId/非法变更类型/缺 `why` 拒绝、昵称与 Key 不进入上下文）、192 个动作轨迹示意映射、`MealMathCalibrator` 沙拉对账、主模型看图通道与跨域 Key 隔离、全品牌计步/心率字段向后兼容；
- `core/TrainingInsightsTest.kt`（8 项）：RIR 字段缺失老 JSON 向后兼容与显示、进步曲线排除热身组并按时间升序、同重量洞察按 `次数+RIR` 总容量判定、实战转模板、`buildCoachEvidence` 排除 `fromSeed` 演示数据、`rirAdviceSuffix` 仅极端余力提醒，以及同重量进阶文案/下一组目标提示/克重换算/目标口径说明；
- `core/CoachHistoryManagerTest.kt`（4 项）：AI 私教会话与方案卡持久化及重启恢复、新对话归档/切换/删除、20 段×60 条上限、损坏 JSON 容错与 `clearAll` 立即清盘；
- `core/AiCoachUpdatePlanTest.kt`（5 项）：`update_plans` 契约与 fail-closed 规则（非空 `targetPlanId` 找不到真实课表时拒绝、绝不按名字误改别套、只允许单套、拒绝非白名单写历史类型）、`diffPlanLines` 增/删/剂量调整摘要、`structureAnalysisLines` 拆 ①②③ 与序号、剥 Markdown、保留 `1.5` 小数；
- `ai/MealJsonRepairTest.kt`（**V2.3.1 新增 9 项**）：两张真实用户截断 JSON 原文完整恢复 8 道菜与标签/安全警告、停在 advice 半句自动补引用与括号、悬空逗号/半截键安全回滚、坏在 items 内部时只抢救完整菜品且**总热量锚定存活菜品不被放大**、未闭合代码块与噪声括号、完整正常 JSON 不附加修复警告、垃圾输入与 `friendlyError` 绝不泄露原始 JSON 或英文 `org.json` 异常；
- `core/CoachOfflinePlannerTest.kt`（V2.3.1 新增 7 项，**V2.3.3 重写自动加入用例**）：训练计划请求与纯饮食计划区分、离线真实动作库课表通过严格 `validateCoachRoot`、居家徒手方案选徒手动作、截断私教 JSON 本地补全后仍严格校验、补全后幻觉 `libId` 仍被白名单拒绝；V2.3.3 起自动加入断言改为**内容感知查重**（同名+同内容才跳过、同名不同内容加后缀、同批重复不静默丢弃、`update_plans` 永不自动加入、条目级 `changeIndex/planIndex/planId/skippedDuplicate` 映射），并覆盖 `SavedCoachMsg` 的 `autoAddedPlanIds/retryQuestion/autoAddedPlanRefs/autoAddSkipped` 旧 JSON 默认值与往返；
- `core/MealArchiveAndHydrationTest.kt`（**V2.3.2 新增 6 项**）：`MealItem.aiDetail` / `MealAiDetail` / `MealAiItem` JSON 往返、V2.3.1 及更早旧餐食无 `aiDetail` 字段兼容（反序列化为 null）、`MealAnalysis.toMealAiDetail` 与 `MealAiDetail.toMealAnalysis` 字段映射及长度/数量上限、`mergeStates` 合并备份保留 `aiDetail`、肌酸日饮水目标（补剂开关 × `creatine`）与 `LogicV2.weeklySummary.waterHitDays` 口径联动、`CheckInItem.aiDetail` 往返与旧打卡兼容；
- `core/PlanStandardsTest.kt`（**V2.3.3 新增 13 项**）：`composeName` 拼接/幂等/≤30 截断、来源标签与旧 id 推断、`contentSignature` 顺序敏感与 NaN 防护、`resolveUniqueName` 同名同内容跳过/同名不同内容 `（2）（3）（4）` 后缀且不超长、`uniqueName`/`duplicateNameIn`、同批重复与变体、跳过首套时条目 refs 不错位、`offlineBatchTitle` 目标/器械/分化分支、离线课表命名与元数据、`offlineProposal` 如实文案与标题即批次、`parseAndValidate` 对 add/replace 统一命名盖戳与 update 保留元数据、`WorkoutPlan` 旧 JSON 无新字段默认值与往返。

**当前全套单测每个 Flavor 共 99 项**（`app/build/test-results/test*UnitTest/*.xml` 实测 `tests="99" failures="0" errors="0"`；owner/friend 均通过）。

> 注意：单元测试读文件时工作目录是 `app` 模块目录，路径写 `src/main/assets/...`。`unitTests.isReturnDefaultValues = true` 使调用未 mock 的 Android 静态方法返回默认值而不是抛异常；测试依赖里加了 `org.json:json` 供 `org.json` 解析断言使用。

### 4.2 仪器测试（`app/src/androidTest/java/com/personal/fitlog/`，需模拟器/真机）
- `PhotoPosterBackupTest.kt`：照片导入、海报渲染、完整 ZIP 备份往返与 Key 零泄露、孤儿照片清理；
- `ReducerBackupInstrumentedTest.kt`（在真实 `FitApplication.repo` 上运行，每次测试 `finally` 块恢复原状态并清理测试快照）：
  1. 50 条餐食预设记餐不截断、删最后课表保留已勾草稿、纯饮食空课表 ZIP 往返恢复；
  2. 早餐槽存在、`updateMeal` 改营养备注、热身与静态拉伸不进力量容量（精确断言 20kg×10=200kg）；
  3. `warmupOnly_neverStartsFormalTimerNorArchives_andApplyLastKeepsCheckedSets`：只勾 W 热身组不启动 `startedAtMs`、`finishWorkout` 返回 `null` 且不清草稿不归档；勾正式组后 `startedAtMs` 非空；`applyLastSessionToDraftExercise` 不改已勾组重量/次数只填未勾组；归档只计 1 个正式组容量。以上合计 `PhotoPosterBackupTest` 1 项 + `ReducerBackupInstrumentedTest` 3 项 = **4 项仪器测试**（`connectedOwnerDebugAndroidTest` 在 `FitLogTest` API 35 全过）。
- 新增仪器测试**必须在 `finally` 中恢复 `original` 状态**（`repo.applyRestoredStateSync(original)`），否则会污染后续测试与模拟器数据。

### 4.3 模拟器使用要点
- AVD 名称：`FitLogTest`（API 35，1080×2340，默认英文系统，swiftshader 图形渲染）。
- 启动命令（建议在工具提供的后台 shell 里**直接运行**以下命令，不要用 `Start-Process`；实测后者拉起的模拟器可能在命令结束时被回收）：
  ```powershell
  & "D:\Android\Sdk\emulator\emulator.exe" -avd FitLogTest -gpu swiftshader_indirect -no-snapshot-save
  ```
- 关闭模拟器：测试全部结束后执行 `& D:\Android\Sdk\platform-tools\adb.exe -s emulator-5554 emu kill`（**只准用 `emu kill` 关模拟器，绝不可 taskkill python.exe**，本机有科研 Python 进程 `run_opt.py` / `cert_scp_v2_referee_suite.py` 在跑）。注意：只写 `settings put secure navigation_mode 0` 不会立即换出 `◀ ● ■`，必须配合 `cmd overlay enable ...threebutton` 才生效；模拟器实测 3 键栏上沿像素 `y=2214`（栏高 `126px`，状态栏高 `63px`，屏幕总高 `2340`）。
- 切换 3 键导航模式测试：
  ```bash
  adb shell settings put secure navigation_mode 0
  adb shell cmd overlay disable com.android.internal.systemui.navbar.gestural
  adb shell cmd overlay enable com.android.internal.systemui.navbar.threebutton
  # 测完恢复手势导航：
  adb shell cmd overlay disable com.android.internal.systemui.navbar.threebutton
  adb shell cmd overlay enable com.android.internal.systemui.navbar.gestural
  ```
- 避免系统权限弹窗挡住 UI 自动化脚本：先 `adb shell pm grant <包名> android.permission.POST_NOTIFICATIONS`（通知权限授予模拟器重启后保留）。
- UI 脚本操作技巧（历史脚本放在 `D:\dev-tools\` 下，如 `verify_helpers2.py`、`verify_common.py`）：
  - 查找文字点击时优先走「向上找最近 `clickable=true` 父节点」再点中心（直接点 Text 中心有时落在非点击区域）；
  - 匹配按钮用**精确相等 `text == "..."`**，不要 substring（例如 `"用它组一节训练"` 会匹配到说明文字「或直接用它组一节训练」导致点错）；
  - 查弹窗是否关闭/回到底层页时看稳定标志文案，不要只靠 `keyevent 4` 固定次数（键盘弹起时第一次返回键只关键盘）；
  - `uiautomator` 对半滚出裁剪区域的子 View 常报未裁剪 bounds，判断遮挡以截图实际像素为准。
- **ADB 中文输入限制**：`adb shell input text <中文>` 在模拟器上会抛 `NullPointerException: Attempt to get length of null array`；自动化验收不要尝试中文注入，优先点界面现成快捷卡/已有文字触发功能（例如私教空会话点「✨ 给我定制专属课表」即可触发离线排课），**不要为测试加后门或临时输入法**。
- **专注训练页悬浮把手不可用**：进入训练专注页（sessionMode）后左侧 AI 悬浮小把手点不出来，验证「撤销新增 / 查看计划列表」等私教后续操作需先用 `keyevent 4` 或返回按钮退出专注页再打开浮层。
- 本轮 V2.3.1 真 3 键导航验收截图与 UI XML 存档在 `verification/ui_audit_v231/`（含离线排课自动落库 `state_after_autoadd.json`、直接开练页 `08_direct_start_plan_session.png`、撤销后 `state_after_undo.json`、朋友版 V2.3.0→V2.3.1 升级前后截图/XML）。
- 本轮 V2.3.2 真 3 键导航验收（`D:\dev-tools\seed_v232_ui.py` + `D:\dev-tools\e2e_v232.py`，owner debug 种子数据）43/43 项通过，截图/XML/`summary.json` 存档在 `verification/ui_audit_v232/`（补剂行关/开两态与饮水联动、餐食详情完整识图卡、旧存档无 AI 块兼容、全屏看图 1×/双击放大/放大后平移/双击还原/滑动翻页/关闭）；朋友版 V2.3.1→V2.3.2 升级 11/11 项在 `verification/ui_audit_v232/upgrade/`。
- 本轮 V2.3.3 真 3 键导航验收（`D:\dev-tools\seed_v233_ui.py` 播种旧/新元数据混合课表 + `round2/2b/3/3b/4`、`legacy_history`、`editor_variant` 分步脚本，owner debug 包 `com.personal.fitlog.debug`）主流程 **31/31** 通过，116 个截图/XML/状态快照在 `verification/ui_audit_v233/owner_debug_e2e/`，脚本副本在 `verification/ui_audit_v233/scripts/`，汇总 `verification/ui_audit_v233/summary.json`；朋友版 V2.3.2→V2.3.3 升级 15/15（`upgrade_v233_friend.py`）、自用版 V2.3.2→V2.3.3 升级 14/14（`upgrade_v233_owner.py`）分别在 `verification/ui_audit_v233/upgrade/` 与 `.../owner_upgrade/`。经验：① 验证「同名不同内容加（2）」可直接在计划编辑器把首动作组数 3→4 保存后重发同一张快捷卡（离线排课确定性生成同内容）；② 验证旧聊天记录兼容可直接 `run-as` 覆盖 `files/ai_coach_history.json` 为 V2.3.2 格式（无 refs/skipped 字段）；③ 长卡片内按钮与标题间距可达 700px，按「标题下方 850px 内最近的编辑/练这套按钮」关联，不要写死 480px。

## 5. 实战踩坑手册（前人血泪，接手必读）

### 构建 / Kotlin 编译类
0. **中文 `.bat` 必须 CRLF，且 `chcp 65001` 不能放在被 cmd 从头解析的同一遍里**：根目录 `一键安装到三星手机.bat` 保持 **UTF-8 无 BOM + CRLF**。实测 UTF-8 无 BOM 且在脚本中部直接 `chcp 65001` 时，cmd 的批处理字节定位会错位，中文 `echo` 行尾片段被当成命令报 `'xxx' is not recognized`，嵌套 `for /f + if (...)` 安装块也可能被破坏（LF 行尾错误更多；UTF-8 BOM 与 GBK 变体虽不报错但违反无 BOM/UTF-8 约定）。现行解法：文件开头放纯 ASCII 引导段——父进程 `set FITLOG_BAT_UTF8=1` → `chcp 65001 >nul` → `cmd /c "%~f0" %*` 重开自身并 `exit /b %errorlevel%`，子进程因环境变量直接 `goto :fitlog_main`，整文件在 65001 代码页下从头解析。改完用 `cmd /c 一键安装到三星手机.bat < NUL` 跑一遍；无真机时可 `adb connect 127.0.0.1:5555` 让模拟器多出一个非 `emulator-` 前缀的串口来实测安装块（脚本会跳过 `emulator-*`，但会对 TCP 串口执行真实 `install -r`）。
1. **`rememberSaveable` 解析不到**：它在 `androidx.compose.runtime.saveable.rememberSaveable` 子包中，`import androidx.compose.runtime.*` **不包含**它！新文件用了就必须单独 import（`mutableIntStateOf` 等 runtime 类在 `runtime.*` 里有）。`CollectAsState` 用扩展属性需 `import androidx.compose.runtime.collectAsState`（有时 `runtime.*` 已带）。
2. **`PlanEditorScreen` 等 `Box` 内不能嵌套无限高度 LazyColumn**：`Column` 里放 `LazyColumn(Modifier.fillMaxSize())` 会导致下面内容高度被挤没；固定顶底栏结构统一用 `Column { Header; LazyColumn(Modifier.weight(1f)); Footer }`。
3. **`PrimaryButton` 不收 `colors` 参数**：用默认配色即可；给 `PrimaryButton` 传 `Modifier.heightIn(min = ...)` 比写死小高度更能兼容大字体。
4. **Kotlin 不支持 Int 自动转 Float**：自定义 DrawScope 辅助函数坐标参数写成 `Float` 而传整数 `off(48, 92)` 会报几百个类型不匹配。辅助函数参数统一用 `Number` 再 `.toFloat()`（参见 `EquipmentIconView.kt`、`MovementSchematic.kt`）。
5. **`when` 中 `else` 必须在最后**：补丁插分支插在 `else` 后面直接编译报错。
6. **Gradle `object` 中属性初始化顺序**：`val all = listOf(...) + extraBuiltins` 若 `extraBuiltins` 声明在 `all` 下方，会初始化时报 `Variable must be initialized`；改为 `by lazy { ... }` 或将依赖列表放前面声明。

### Compose / Insets / 状态类
7. **`Dialog`（`decorFitsSystemWindows=false`）里 `systemBarsPadding()` 与 `view.rootWindowInsets` 都会被消费成 0（targetSdk 35 真机实测铁证）**：在 `androidx.compose.ui.window.Dialog` 且 `DialogProperties(usePlatformDefaultWidth=false, decorFitsSystemWindows=false)` 下实测（`SafeDialogDbg` 日志验证）：Compose `WindowInsets.navigationBars.getBottom() = 0`、`view.rootWindowInsets.getInsets(systemBars()).bottom = 0`、`rootView.rootWindowInsets` 也是 0（被 Dialog 的 `ContentFrameLayout` 消费）；`ime.bottom` 在 view 上为 `757`（不含底下 126px 导航栏）而键盘真实总高是 `883`。**唯一拿到未消费真值的 API 是 `WindowManager.currentWindowMetrics.windowInsets`**（实测返回 `statusBar.top=63`、`systemBars.bottom=126`、`ime.bottom=0/883`，其中 `ime.bottom` 已包含底下导航栏高度）。
   - **统一解法（强制）**：自绘全宽 `Dialog` 一律用 `CommonUi.kt` 里的 **`SafeDialogFrame`**（固定高卡片传 `fixedHeightFraction`，紧凑包裹卡片传 `fixedHeightFraction = null` + `maxHeightFraction`），表单弹窗直接用 **`SafeFormDialog`**（内部已委托 `SafeDialogFrame`）。严禁再写 `Surface(Modifier.fillMaxHeight(0.9x).systemBarsPadding())`——那只是在赌比例居中恰好不压线（`0.88` 碰巧过、`0.92` 必压 2214）。
   - **`SafeFormDialog` 六条不变量**：① 外层 `SafeDialogFrame` 已扣安全区，内部卡片用 `weight(1f, fill=false)` 内容包裹 + `maxHeightFraction` 上限（短内容紧凑贴合不拉大段空白，长内容内部滚动底栏不动）；② 子组件**严禁再自带 `verticalScroll`** 包一层（双层滚动冲突/无限高度崩溃）；③ 报错必须传 `errorMessage` 画在底栏正上方（**模态 `Dialog` 会挡住 Activity 的 Toast 和 Scaffold Snackbar，用户在弹窗里根本看不到**）；④ 底栏按钮高度 ≥44~46dp；⑤ 数字键盘用 `scrollContent=false` 免滚动一屏露出；⑥ `Checkbox` 不要强行 `size(34.dp)` 缩小（M3 最小交互尺寸约束会把它画成两条竖线，应直接放 ≥44dp 高的可点 Row 里用 `onCheckedChange = null`）。
8. **`Scaffold.bottomBar` 槽内严禁写多个并列根 Composable（本次计时条被底栏吞掉事故）**：M3 `Scaffold` 的 `bottomBar` 是 SubcomposeLayout，多个根子节点会**在同一底部坐标重叠摆放**而不是上下堆叠——之前 `Column{RestTimerBanner}` 与 `NavigationBar` 平级写在 `bottomBar` 里，普通模式计时条被底栏盖住、专注模式没有 `NavigationBar` 时计时条又掉进 3 键导航栏。正确写法：**`bottomBar` 只放一个根 `Column`**，统一加 `.navigationBarsPadding()`，内部依次放 `RestTimerBanner` 和 `NavigationBar(windowInsets = WindowInsets(0,0,0,0))`（清零 `NavigationBar` 自带 inset 防双份底部留白），这样 `Scaffold` 的 `innerPadding` 也会包含完整计时条高度，列表最后一项与归档按钮都能滚到计时条上方。
9. **`Modifier.layout` 与 `clipToBounds` 顺序**：想裁剪收缩动画的子项，**`clipToBounds()` 必须写在 `.layout { ... }` 前面**（`Modifier.clipToBounds().layout {...}`）；写反会把裁剪层放到子项完整尺寸上，内容往上滑出时画到状态栏区域。
10. **可折叠头部测量死循环**：别在高度随折叠变化的父容器里用 `onSizeChanged` 测子项自然高度（父变矮→子变矮→高度越测越小）。正确做法是在 `Modifier.layout` 内用 `constraints.copy(minHeight=0, maxHeight=Constraints.Infinity)` 测自然高度并外部裁剪可见高度（见 `TrainScreen` 的 enterAlways 折叠头）。
11. **`imePadding()` 与 `systemBarsPadding()` 顺序**：`systemBarsPadding()` 放外层、`imePadding()` 放内层 Column（先处理系统栏再处理键盘）；普通 Dialog 弹窗用系统 `AlertDialog` 自带窗口适配最省心。
12. **异步单例数据（如 `MuscleCatalogRepo.catalog`）不是 Compose State**：只在首次组合读 `MuscleCatalogRepo.catalog` 会拿到 null 并永久缓存空值。必须同时订阅 `MuscleCatalogRepo.readyVersion.collectAsState()` 并在 `remember(..., mVer)` key 里带上版本号（Home Hero 小人体冷启动不显示就是这么修好的）。

- **wrapContent 高度容器内严禁嵌套 `Modifier.fillMaxHeight()` 子节点（插件市场胶囊拉成整屏黑柱事故）**：`Surface`/`Box` 外层只写 `heightIn(min = 40.dp)`（无 `max` 上限）时，传给内部子节点的 `maxHeight` 是父容器给的剩余屏幕高度（横向滚动 `Row` 里可达 1300px）；内层若写 `Box(Modifier.fillMaxHeight())`，会把整屏剩余高度吃满并反推外层一起撑爆。**内层居中容器应写 `heightIn(min = 40.dp)` 或固定尺寸，外层补 `wrapContentHeight()`**；另外 `SoftTextField` 的 `placeholder` lambda 里自定义的 `Text` 不会自动继承 `singleLine` 的单行限制，长提示语必须显式写 `maxLines = 1, overflow = TextOverflow.Ellipsis`（大字体手机 `font_scale = 1.3` 下尤其明显）。大改公共组件（如 `ChoiceChipSimple`）后必须实测插件市场、动作库、训练记录等多个引用页，不能只看改过的目标页。

### 数据 / 并发 / 插件安全类
12. **NaN / Infinity 进 `AppState` = 之后所有修改不落盘**：JSON 编码器遇到非有限浮点抛 `SerializationException`，`persist` 的 `runCatching` 会捕获并报错或旧代码静默吞掉。任何解析用户输入/网络返回的 Double 都要在 `LogicV2.sanitizeFinite` 和解析处夹紧与判 `isFinite()`。
14. **Dialog 内多个结果区块误放 `Box`（本次识菜叠层事故）**：`Box` 的所有直接子节点都叠在左上角（`if (x) { ... }` 里写多个 Composable 不会自动包成 `Column`）！表单或结果列表必须放进 `verticalScroll` 的 `Column`，底部按钮放在外层固定 `Column` 底部并用 `weight(1f)` 给中间滚动区。需要「隐藏但保持组合与协程存活」时，不要用 `if` 销毁组合，改用自定义 `Modifier.layout` 测量真实尺寸后上报 0 高度（或不 place 子节点）+ `alpha(0)`。
13. **位置参数调用 data class**：给 `Models.kt` 的 data class 加字段**永远加在参数最后面并带默认值**（很多历史代码用 `SetEntry(kg, reps, false, false)` 这种位置参数构造）。
14. **插件卸载绝不能按 ID 前缀或同名删用户课表**：只能按实体 `originPluginId == 插件ID && !userModified` 删；`importedRefIds` 在 `normalize` 时一律由实体归属重建（防备份伪造）。
15. **`BackupManager` 的 `fd.sync()` 在某些文件系统抛 `SyncFailedException`**：已在安全快照写入处用 `runCatching { fos.fd.sync() }` 包裹（磁盘满会在流 `write()` 阶段就抛异常中止，不依赖 fsync 兜底）。
16. **`adb root` 在重启模拟器/重连后可能掉回 `shell`**：脚本若用 `cat /data/data/...` 失败并默认返回空字符串，容易误判业务断言失败；调试用 root 读文件时先打印 `adb shell whoami` 确认返回 `root`。

### V2.3.3 计划规范化 / 查重 / refs 映射专项踩坑
- **查重必须内容感知，不能只看名字**：`PlanStandards.contentSignature` 要逐项覆盖 `libId`（空则退回动作名）、组数、min/maxReps、重量、时长/距离、`isDuration`、`metricType`，且**顺序敏感**（动作顺序不同视为不同课表）；重量比较先过 `num(v)` 有限性保护，避免 `BigDecimal.valueOf(NaN)` 抛异常。`resolveUniqueName` 只在「同名 + 同签名」时判重跳过；同名不同内容必须给 `（2）（3）` 后缀，且后缀要先占宽度再截短 base，保证最终长度 ≤30。
- **自动加入的按钮映射只能信 refs，不能按位置猜**：V2.3.2 的「▶ 练这套」错位根因是跳过第 1 套后仍按列表位置取第 1 个已加 id。V2.3.3 用 `autoAddedPlanRefs`（`changeIdx|planIdx|planId`）做精确映射，被跳过的计划**不写 ref、不渲染按钮**；旧消息无 refs 时只允许按课表名精确/` · 后缀`匹配，匹配不到就不显示按钮，**禁止退回位置下标**。
- **弹窗内校验错误必须画在弹窗里**：改名弹窗用 `SafeFormDialog(errorMessage=...)` 内联红字（空名/超长/重名），不要用 Toast——模态 Dialog 会挡住 Activity Toast/Snackbar；计数用 `newName.trim().length` 与保存时的 `cleanName` 口径一致（空白折叠后可能更短）。
- **新增数据字段一律末尾追加带默认值**：`WorkoutPlan.source/batchTitle/createdAtMs` 与 `SavedCoachMsg.autoAddedPlanRefs/autoAddSkipped` 均如此；旧 JSON 反序列化后 `createdAtMs=0` 不显示假日期、`autoAddSkipped=0` 同时承担「旧消息/从未尝试」语义，UI 用 refs 是否非空区分新旧消息的 id 来源。
- **离线/在线文案不能声称「已加入」**：自动加入发生在 UI 层（`autoInsertAddPlans`），引擎层 `offlineProposal` 只产出变更；摘要/分析只能写「会自动放进、同名同内容才跳过、同名不同内容另存（2）」，避免引擎单测与无 UI 场景出现虚假完成态。

### V2.3.2 补剂行 / 识图存档 / 全屏看图专项踩坑
- **`Dialog(decorFitsSystemWindows=false)` 全屏看图底部提示不要只靠 `navigationBarsPadding()`**：本机 3 键导航模拟器实测弹窗内底部 inset 为 0，提示条会被导航栏挡住；`PhotoViewerDialog` 底部提示采用 `.navigationBarsPadding().padding(bottom = 64.dp)`，并在 1080×2340（导航栏上沿 y=2214）实机截图确认提示完整露出（约 y=2191）。
- **缩放 + 翻页手势放同一个 `pointerInput` 状态机**：不要同时挂 `detectTapGestures` 与自定义 `awaitEachGesture`（会抢事件导致双击与拖动失灵）；`ZoomableStoredPhoto` 在单一循环里自行判定双击（距离 64dp / 超时 320ms）、捏合（`calculateZoom`）与单指拖动；1× 时单指手势不 `consume` 让 `HorizontalPager` 正常翻页，放大后 `userScrollEnabled = !zoomed` 且拖动 `consume`，避免放大后横滑误翻页。
- **放大后的平移范围要按真实图片比例夹紧**：`StoredPhoto` 在 `ContentScale.Fit` 下 1× 可见区域不一定是整盒宽高（长图/宽图会在一个方向留黑边）；`PhotoStorage.photoAspectRatio` 用 `inJustDecodeBounds` 只读宽高比（不整张解码），`clampPhotoOffset(raw, scale, boxSize, aspect)` 按 `baseW*scale/2` 计算 `maxX/maxY`，防止拖出屏幕露出黑边或拖不动（E2E 曾因 1× 竖图无横向放大空间导致拖动像素差只有 8.8，修正夹紧公式后正常）。
- **存档字段一律加在 data class 末尾并带默认值**：`MealItem.aiDetail`、`CheckInItem.aiDetail` 都放在最后且默认 `null`；`MealDetailDialog` 编辑保存必须用 `meal.copy(...)` 保留 `aiDetail`，旧记录 `aiDetail == null` 不渲染分析卡，避免破坏 V2.3.1 及更早存档。
- **识图快照与账本总量分离**：`MealAiDetail` 只存评分/引擎标签/分项/标签/警告/建议快照；`MealDetailDialog` 还原 `MealAnalysis` 时传入餐食当前 `kcal/proteinG/carbG/fatG`，用户编辑营养数值后卡片总量随账本更新、明细仍来自存档。

### V2.3.1 识菜 / 私教专项踩坑
17. **部分菜品绝不能放大到整餐热量**：`MealMathCalibrator.reconcile` 在 `items` 热量和与 `kcal` 差值 >1 时会把各菜品按比例缩放精确凑总热量，且 `warnings` 只保留模型警告 `take(2) + 免责声明`。因此 `MealJsonRepair` 丢过被截断的半截菜品时必须令 `effKcal = items.sumOf { kcal }`、宏量按 `itemSum / rawKcal` 缩放；抢救/修复提示写入 `advice` 或追加到 `warnings` 末尾，不能挤在真实安全警告前面，并用**原回复** `"food"\s*:` 计数判断是否丢菜（安全回滚会删掉半截菜，单看修复后的 JSON 看不出来）。
18. **私教 JSON 本地补全不是放宽校验**：`CoachOfflinePlanner.coachJsonCompletionCandidates` 只补括号/回滚截断尾巴，补出的 JSON 仍必须走原 `validateCoachRoot`（动作白名单、组次重量边界、必填 `why` 全部照旧）；原回复含 `"changes": [{` 时，补全出空 `changes=[]` 的空壳不算救活，必须 `proposal.changes.isNotEmpty()` 才算通过，否则进入修复轮/失败重试。幻觉 `libId` 继续 100% 拒绝。
19. **UI 文案不能写死模型品牌，也不能再写“AI 不会直接写库”**：界面标签统一用「主模型 / 主模型 API Key / 主模型接口」（仅 `Models.kt` 默认配置值 `deepseek-chat` 属于配置默认值例外）；`add_plans` 会自动落入「我的计划」并支持一键撤销，首屏安全边界必须如实说明，`update_plans / replace_plans` 仍先预览/确认再写入。

## 6. 版本控制与协作建议（交接后强烈建议做）
当前目录此前未作为 Git 仓库管理，改动历史只能靠文件和备份追溯。接手后第一件事建议在**不含敏感签名密码的前提下**初始化 Git（或私有 GitLab/Gitee 仓库）：
- 把 `keystore.properties` 和 `keystore/` 加入 `.gitignore`（或私有加密管理），但**离线另存一份加密备份到网盘/移动硬盘**；
- 忽略 `build/`、`.gradle/`、`.idea/`、`local.properties`；
- 提交源码、文档、资产与 `NOTICE.md`，之后每次发版打 Tag（如 `v2.2.0`）便于回滚对比。
