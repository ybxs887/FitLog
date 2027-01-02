# iOS（苹果版）支持策略：Kotlin Multiplatform 渐进路线

> **G5 完整适配方案（2027-01-03）**：数据边界、同步/迁移、通知与计时、HealthKit 接入、App Store 发版/合规、阶段任务与风险详见 [G5_IOS_ADAPTATION.md](G5_IOS_ADAPTATION.md)。两篇均仅为文档，未开始实现。

> **优先级确认（2027-01-02，用户要求）**：iOS/KMP 支持放到最后阶段才实现；当前不构建、不投入开发，仅保留规划文档。

> 状态：技术规划（ADR）· 最后更新：2027-01
> 结论：**不建议用 Flutter/RN 重写**。本项目核心业务规则几乎是纯 Kotlin，最划算的路线是 **Kotlin Multiplatform（KMP）先下沉领域层，再按团队情况选择 Compose Multiplatform 共享 UI 或 SwiftUI 原生壳 + KMP 逻辑**。iOS 受 App Store 与系统能力限制，分发、热更新、插件、后台计时都要单独设计。

---

## 1. 现状：核心逻辑的可复用度比想象中高

对 `app/src/main/java/com/personal/fitlog` 非 UI 代码的平台耦合扫描（V2.3.3，31 个核心/数据/AI 文件）：

| 模块 | Kotlin 文件 | `android.*` 导入 | `java.io` | `java.time` | `org.json` | OkHttp |
|---|---:|---:|---:|---:|---:|---:|
| `model`（数据类） | 1（聚合文件） | 0 | 0 | 0 | 0 | 0 |
| `core`（规则/教练/插件/营养） | 15 | 1 | 1 | 8 | 2 | 0 |
| `ai`（网络/识菜/JSON 修复） | 5 | 8 | 1 | 0 | 5 | 8 |
| `data`（Repository/备份） | 3 | 14 | 5 | 1 | 0 | 0 |
| `health` / `timer` / `reminder` / `share` | 5 | 44 | 2 | 7 | 0 | 0 |

解读：

- **`model` 与 `core` 的业务规则（PlanStandards、Engine、CoachOfflinePlanner、SafeExpr、PluginValidator、营养计算、JSON 修复的纯算法部分）基本是纯 Kotlin**，主要「跨平台障碍」是 `java.time`、`org.json`、少量 `java.io.File`；
- `ai` 的 OkHttp 与 `org.json`、`data` 的文件/上下文、`health/timer/reminder/share` 的系统服务属于**平台适配层**，用接口 + `expect/actual` 或各自原生实现替换；
- 真正的工作量大头是 **`ui/` 下约 50+ 个 Compose 屏幕**（训练、饮食、教练、计划库、海报、插件市场等）。

---

## 2. 两条可选路线

### 路线 A：KMP + Compose Multiplatform（CMP）共享 UI（推荐，如果团队愿意押注 Kotlin 生态）

- 把 `model/core` 下沉到 `shared/commonMain`，平台相关能力定义为接口：
  - `DateTimeProvider`（替换 `java.time` → `kotlinx-datetime`）
  - `AppFileStorage` / `KeyValueStore`（Android 用 `File`+`SharedPreferences`，iOS 用 `NSFileManager`+`NSUserDefaults`/Keychain）
  - `SecretStore`（Android Keystore 偏好；iOS **Keychain**）
  - `HttpClient`（Android 可继续 OkHttp，iOS 用 Darwin/Ktor）
  - `ImageStore`、`BackupSharer`、`HealthRepository`、`NotificationScheduler`、`TimerService`
- UI 用 **Compose Multiplatform** 让大部分 Compose 屏幕直接编译到 iOS（Canvas 示意图、Material3 组件、状态管理、导航复用度高）；
- 平台差异通过 `expect/actual` 与少量 Swift/UIKit 桥接（相机、相册、文件选择、HealthKit、通知、分享）。

优点：UI + 逻辑复用率最高，一套 Kotlin 心智模型，插件 SDUI 渲染器可直接共享。
风险：CMP 的 iOS 成熟度、部分 Material/导航/ WebView/相机组件仍需原生桥接；团队需要接受 Kotlin/Native 编译与 iOS 打包（Xcode + 签名）。

### 路线 B：KMP 共享逻辑 + SwiftUI 原生壳（体验最好、工作量更大）

- 共享层只放领域模型、规则、网络、存储、插件校验（编译成 iOS Framework）；
- iOS UI 全部用 **SwiftUI** 重写，通过 ViewModel/回调与 KMP 交互。

优点：iOS 观感、动效、HealthKit、Live Activities、推送最原生，App Store 审核与后续迭代最稳。
缺点：约 50+ 屏幕要重写一遍，长期维护两套 UI。

> 建议：**先按路线 B 的边界做架构隔离（无论最终 UI 选 A 还是 B，领域层都先下沉）**；等共享层稳定、Android 插件平台（v2.4）落地后，再用一个小功能（如「训练记录 + 今日训练」）做 CMP/SwiftUI 技术验证，用真实工时决定 A/B。

### 不推荐

- **Flutter / React Native 整体重写**：现有 Kotlin/Compose 积累（规则引擎、插件沙箱、离线教练、192 动作数据、海报 Canvas）无法直接复用，等于重做一个 App；
- **PWA / 小程序套壳**：iOS 对本地文件、后台计时、健康数据、相机与离线存储限制多，无法达到现有原生体验，也不利于 App Store 正式上架。

---

## 3. 现在就要遵守的「iOS 友好」编码约束（成本最低的准备）

从 V2.3.4 起逐步执行，避免以后大规模返工：

1. **业务规则不出现平台类型**：`core/`、`model/`、插件 SDK 不 import `android.*`、不直接用 `java.io.File`；时间统一走 `kotlinx-datetime` 或项目内 `Clock`；
2. **JSON 统一到 `kotlinx.serialization`**：新代码不再引入 `org.json`；`AiCoachEngine`/`PluginValidator` 里的 `JSONObject` 逐步藏到 `JsonParser` 接口后（Android 实现可暂留 org.json，KMP 实现用 serialization）；
3. **平台能力面向接口编程**：文件、偏好、密钥、健康、通知、计时、图片、分享、网络都通过接口注入（项目已有 `FitApplication` 手工装配，改成接口实现成本低）；
4. **数据类新字段继续只在末尾加默认值**，保证 Android/iOS/旧版本 JSON 与备份互通；
5. **插件协议平台无关**：插件清单、SDUI 组件、权限、`SafeExpr` 不允许出现 Android 专有 API；市场 JSON 增加 `platforms: ["android","ios"]` 与 `minAppVersionCode`（Android）/`minAppVersion`（iOS）；
6. **密钥与隐私**：API Key 走 `SecretStore`（未来 iOS Keychain），不要写进任何会被备份/导出的普通偏好或日志。

---

## 4. iOS 平台特有的产品/合规差异（影响功能设计）

| 主题 | Android 现状 | iOS 对应方案 / 限制 |
|---|---|---|
| 分发 | 直接发 APK、`adb install -r`、朋友版独立包名 | 普通用户只能 **App Store**；TestFlight 可发测试（单 build 90 天、最多 1 万人）；不存在「发个 ipa 给朋友直接装」（欧盟等少数地区第三方市场除外）。**朋友版在 iOS 上改为同一个 App + 首次启动空白/模板选择**，不再做独立包名 |
| 热更新/插件代码 | 可自行下载 APK 安装；DEX 插件技术上可行 | **App Store 审核指南 2.5.2 禁止下载/安装可执行代码**；动态能力只能用 **SDUI（JSON）** 或系统 **WebKit/JavaScriptCore** 运行的 JS；不能做 DEX 式原生插件。这与[动态化规划](DYNAMIC_FEATURES_AND_MARKETPLACE.md)的 Tier1/Tier2/Tier3 划分一致：**Tier3 原生代码插件仅 Android** |
| 应用更新 | 应用内下载 APK + 系统安装器 | 应用内更新器改为**跳转 App Store**；不能侧载更新 |
| 健康数据 | Health Connect | **HealthKit**（步数、体重、体脂、训练、心率等），需 `NSHealthShareUsageDescription` 等隐私描述与授权弹窗；后台同步策略不同 |
| 计时/通知 | 前台服务 + 通知 + 可能的后台计时 | 没有同类常驻前台服务做秒表：用 **`UNUserNotificationCenter` 预定结束通知** + 本地计时；进阶可用 **ActivityKit / Live Activities + 灵动岛**、WidgetKit 做主屏小组件（需额外原生开发） |
| 密钥存储 | 应用私有文件 + Android Keystore 偏好 | **Keychain**（可设 `WhenUnlockedThisDeviceOnly`，不随 iCloud 备份泄露） |
| 文件/备份 | 私有目录 + ZIP + SAF/分享 | App 沙盒 + **文档选择器 / 系统分享**；ZIP 用 Foundation/Compression 或 KMP 库；可导出到「文件」App/iCloud Drive |
| 相机/相册 | ActivityResult + 权限 | `NSCameraUsageDescription`、`NSPhotoLibraryUsageDescription`，PHPicker 免相册全量授权 |
| 分享/海报 | 存相册 + FileProvider 分享 | 分享面板 `UIActivityViewController`；存相册需 `NSPhotoLibraryAddUsageDescription` |
| 支付（未来插件市场） | 可接任意支付/发卡 | 数字内容/插件若在 App 内销售，通常需走 **App 内购买（IAP，Apple 抽成）**；跨平台市场的付费插件要做双端支付与分成差异；**初期市场建议免费** |
| 中国大陆上架 | APK 自分发，无商店审核 | 国区 App Store 要求 **App 备案**（主体/ICP 相关），生成式 AI 相关功能还可能涉及算法/生成式 AI 合规要求；用非国区 Apple ID 上架可规避部分流程但触达国内用户受限。正式做国区前请咨询专业合规/上架代理 |

---

## 5. 建议的 iOS 时间点

不要在 Android 插件平台与数据结构还在大改时启动 iOS，否则要维护两套正在变动的接口。建议顺序：

1. **现在（v2.3.4）**：执行第 3 节的平台解耦约束；新增代码按 `core 纯 Kotlin + 平台接口` 写；
2. **v2.4（SDUI 插件）**：把插件 Schema、`SafeExpr`、校验器放进无 Android 依赖的模块，验证可被 KMP 引用；
3. **Android 稳定后（v2.5/v3.0）**：建 KMP `shared` 模块，先跑通「模型 + 训练记录 + 饮食 + 插件目录」的 iOS 单功能技术验证；
4. **验证通过后**：决定 CMP 共享 UI 还是 SwiftUI 原生壳，再排 iOS MVP（建议 MVP 只含：训练记录 + 计划 + 饮食 + 离线教练；HealthKit、Live Activities、市场上传等放后续）。

---

## 6. 对开源仓库的影响

- 仓库已是 **AGPL-3.0**：KMP/iOS 衍生作品同样需以 AGPL 开源；若未来考虑闭源商业 iOS 版，需要提前规划**版权协议/CLA 与双重许可**（外部贡献者的代码授权），这是法律决策，需提前处理。
- 第三方动作图片的版权问题在 iOS 上同样存在；建议在跨平台之前完成「授权图库替换或全面切换原创示意图」，避免把版权问题复制到第二个平台。
- 市场服务端与插件协议从第一天就按**双端（Android/iOS）**设计，避免日后为 iOS 重做市场。
