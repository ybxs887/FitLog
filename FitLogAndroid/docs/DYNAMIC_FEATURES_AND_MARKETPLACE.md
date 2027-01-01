# 动态化（热更新）、插件能力升级与插件市场服务端规划

> 状态：架构决策记录（ADR）· 适用版本：V2.3.3 之后 · 最后更新：2027-01
> 本文回答三个问题：① App 能不能动态热更新、要不要服务器；② 插件能否强大到「任意新增/修改 UI 与功能」；③ 插件市场如何做到用户可上传下载。
> 结论先行：**短期不做 DEX 热修，做「应用内整包更新器 + 声明式插件/资源热更」；插件能力分三级演进；市场服务端先用静态 JSON + GitHub/对象存储零成本起步，UGC 上传阶段再上 BaaS。**

---

## 1. 先厘清「热更新」的四个层次

中文语境的「热更新」在安卓上可能指四件完全不同的事，成本、风险、合规性差别极大：

| 层次 | 含义 | 本项目建议 | 是否需要业务服务器 |
|---|---|---|---|
| **L0 应用内更新器** | App 检查版本清单 → 下载新 APK → 调系统安装器覆盖安装（同签名，数据保留） | ✅ **P0 就做**（包体仅 ~20MB，最稳） | ❌ 一个静态 `update.json` + APK 下载地址即可（GitHub Releases / OSS / CDN） |
| **L1 资源/配置热更** | 启动时拉取并缓存：提示词、插件包、动作库补丁、主题、文案、开关、灰度配置 | ✅ **P0/P1**（本项目插件 JSON、`ai_coach_skill.md` 天然适合） | ❌ 静态文件托管即可；要统计/灰度再上服务端 |
| **L2 声明式 UI 热更（Server-Driven UI）** | 服务端下发页面/流程描述（JSON/DSL），App 用内置 Compose 组件 + 安全表达式渲染，点击走受控 Action | ✅ **P1 插件升级主方向** | ❌ 静态 JSON 可起步；UGC 后需要市场后端 |
| **L3 代码热修 / 动态功能** | 下载 DEX/JAR/APK 插件或 JS/RN/Lynx 包，在 App 内加载执行任意逻辑/界面 | ⚠️ **P3 谨慎评估**：安卓兼容性、安全、签名、Compose 版本耦合、iOS 审核都受限 | ✅ 包托管 + 版本/审核/吊销服务；iOS 还受 App Store 2.5.2 限制 |

### 为什么不建议小团队现在上 Tinker 式 DEX 热修

- 本项目包体只有约 20MB、发版频率高，**整包覆盖安装成本极低**，热修省不下多少流量，却引入：
  - 各 Android 版本 / 厂商 ROM 对 `DexClassLoader`、隐藏 API、dex2oat 的兼容问题；
  - 加固/压缩/资源混淆与热修包的兼容（当前 Release 未开混淆，风险略低，但仍有）；
  - 热修代码与已发布版本的类/资源一致性、回滚、灰度、崩溃归因复杂度；
  - 安全面：一旦热修通道被劫持或签名泄露，等于允许向所有用户下发任意代码。
- **更稳的组合是 L0 + L1**：App 内一键更新整包，轻量内容走插件/配置热更。

---

## 2. L0：应用内更新器（建议的第一个迭代，1～2 天工作量）

### 2.1 产物与托管（零服务器）

在任意静态托管放一个 `update.json`（GitHub 仓库文件、GitHub Pages、Cloudflare R2、腾讯云 COS / 阿里云 OSS 均可）：

```json
{
  "versionCode": 9,
  "versionName": "2.3.4",
  "minSupportVersionCode": 8,
  "apkUrl": "https://example.com/FitLog-v2.3.4-owner.apk",
  "sha256": "<apk sha256，必填>",
  "sizeBytes": 0,
  "releaseNotes": "1. xxx\n2. xxx",
  "publishedAt": "2027-01-15T10:00:00+08:00",
  "force": false,
  "channel": "stable"
}
```

- 自用版 / 朋友版可用两个 channel 或在 JSON 里放 `owner` / `friend` 两个包对象；
- APK 与 JSON 都走 HTTPS；**除 SHA-256 外，建议再加一道签名校验**：下载完成后用 `PackageManager` 读取 APK 签名证书 SHA-256，与内置的发布证书指纹 `bc4b85d2…0a1a41` 比对，不一致直接删除并提示。

### 2.2 端上流程（复用现有技术栈）

1. 新增 `feature/update/` 模块：`UpdateRepository` 拉取 `update.json`（复用 OkHttp，注意离线/超时/重试，失败静默不打扰）；
2. 比较 `versionCode`（用 `BuildConfig.VERSION_CODE`）；
3. 有新版时在「我的 → 关于/版本」与首页弱提示，弹窗展示 releaseNotes（**弹窗内渲染错误/进度，遵循项目既有 SafeFormDialog 规范，不用会被遮挡的 Toast**）；
4. 下载到 `cacheDir` 或私有 `filesDir/update/`（不要下到外部公共目录的可执行位），用前台服务 + 通知展示进度；
5. 校验 SHA-256 + 签名指纹；
6. 通过 `FileProvider` + `ACTION_INSTALL_PACKAGE` / `PackageInstaller` 拉起系统安装器（Manifest 已有 FileProvider，需确认 `REQUEST_INSTALL_PACKAGES` 权限）；
7. 安装是同签名覆盖，数据 100% 保留；**永远不要在 App 内做卸载重装**。

> 这不是「静默安装」：安卓非系统应用必须由用户在系统安装器确认。这是正确且合规的边界。

---

## 3. 插件能力升级：从「数据包」到「三级插件体系」

现状：`PluginPackage` 已支持 `calculator / plan_pack / meal_preset_pack / poster_theme / ai_style` 等 kind，由 `PluginValidator` 做结构/长度/表达式安全校验，`SafeExpr` 提供无反射、无文件/网络能力的安全表达式，`PluginMarketEngine` 负责内置源、在线源与文件导入。**它们本质是「数据 + 受限表达式」，不能新增屏幕。**

建议把插件能力分成三级，**越强大越需要审核与签名**：

### Tier 1：声明式插件（安全、跨平台、UGC 友好，优先做）

在现有 JSON 协议上扩展 `screen_pack` / `workflow_pack`，用**服务端驱动 UI（SDUI）**描述页面：

```json
{
  "schema": "fitlog.plugin/v2",
  "id": "com.example.warmup_timer",
  "name": "热身流程卡",
  "kind": "screen_pack",
  "version": "1.0.0",
  "minAppVersionCode": 9,
  "permissions": ["read_workout", "write_draft"],
  "entry": "screen://warmup_flow",
  "screens": [
    {
      "id": "warmup_flow",
      "title": "5 分钟热身",
      "components": [
        { "type": "text", "text": "先做 2 组轻重量热身" },
        { "type": "timer", "seconds": 300, "autoStart": false },
        { "type": "checklist", "items": ["肩绕环 ×10", "空杆推举 ×10", "徒手深蹲 ×12"] },
        { "type": "button", "text": "开始正式组", "action": { "op": "draft.startNextExercise" } }
      ]
    }
  ],
  "actions": [
    { "op": "plan.add", "planRef": "..." },
    { "op": "draft.checkSet", "exerciseIndex": 0, "setIndex": 0 }
  ]
}
```

- **渲染器**：在 App 内建一个 `plugin/runtime-declarative/`，把受限组件目录（Text/Card/Button/List/Form/Chart/Timer/Checklist/Image）映射到现有 Compose 组件；
- **逻辑**：仍只允许 `SafeExpr` 表达式 + 白名单 Action（见 §4），**不下载任何可执行代码**；
- 能覆盖：新计算器、新表单、新引导流程、新报表卡片、新主题/海报/AI 风格、模板包，乃至「一个完整的小功能页」；
- 这一级的插件**天然可以在未来 iOS 版运行**（只是 JSON + 渲染器），也是 App Store 审核可接受的形态。

### Tier 2：Web / JS 微应用（中等能力，后期）

- 插件是一个离线 HTML/JS/CSS 包，运行在**专用 WebView 或 QuickJS** 沙箱；
- 通过**类型化 Bridge** 访问 FitLog 能力（读计划/饮食/历史摘要、受控写入、打开页面），Bridge 方法按 `permissions` 授权，敏感操作（删数据、导出、读 Key）一律走原生确认弹窗；
- 实施 CSP、禁远程脚本（包内资源离线加载）、网络域名白名单、JS 超时与内存限制；
- 适合：交互复杂的计算器、活动页、第三方训练课程、可视化报表；
- iOS 上同类方案受 App Store 2.5.2 约束：**只能用系统 WebKit/JavaScriptCore 执行，且不能改变 App 主要用途、不能下载原生代码**。

### Tier 3：原生代码插件（完整能力，最高门槛，最后做）

- 形式：定义稳定的 **Plugin SDK（接口层 AAR / 接口版本号）**，第三方用 Kotlin/Java 实现独立 DEX/APK 插件，通过 `DexClassLoader` / 插件框架加载；
- 最大工程风险不是加载，而是 **Compose 编译器/运行时版本耦合、资源合并、类冲突、Android 版本兼容**，以及「插件等于任意代码执行」的安全责任；
- 建议：
  - 先把 SDK 设计成**只暴露稳定接口与 DTO，不暴露 Compose 运行时**；插件 UI 用 SDK 提供的组件 API 或返回 SDUI 描述；
  - 市场端对 Tier 3 插件**强制人工审核 + 作者实名认证 + 代码签名**，初期仅开放给官方/邀约开发者；
  - 加载前校验插件签名与兼容性矩阵（`minAppVersionCode`/`sdkVersion`），支持远程吊销；
  - **这一级是 Android 专属**；iOS 不允许此类下载原生代码，iOS 端只支持 Tier 1/2。

> 结论：**「任意修改/添加 UI 与功能」在工程上可以分两步实现**——Tier 1 的 SDUI 就能让运营/社区无需发版地新增大量页面与流程；真正任意 Kotlin 级功能留给 Tier 3 与官方审核生态，不要在开源初期就背上插件框架的维护与安全包袱。

---

## 4. 插件能力边界：统一的 `FitLogPluginApi`

无论哪一级，插件都不应直接碰数据库、Key 或网络。定义一个稳定门面：

```text
FitLogPluginApi
├── read
│   ├── plans() / plan(id) / draft()
│   ├── history(limit) / nutritionDay(date) / bodyScans()
│   └── settings.publicFlags()          // 不含 aiKey / 任何密钥
├── write（全部走 Repository 同一套校验与快照）
│   ├── addPlan(plan) / renamePlan(id,name)
│   ├── addMeal(...) / toggleSet(...) / addCheckIn(...)
│   └── 每个写操作都复用 App 现有去重/校验/备份逻辑
├── ui
│   ├── registerToolEntry(...) / registerScreen(...)   // Tier1 由 SDUI 描述
│   ├── registerPosterTemplate(...) / registerAiStyle(...)
│   └── navigate(route) / toast / dialog
└── system
    ├── http(request)（仅 Tier2，域名白名单 + 限流）
    └── storage（插件私有目录，卸载即清）
```

红线：**任何插件都不能读取 `aiKey/aiVisionKey`、不能静默上传用户健康数据、不能绕过确认删除数据、不能申请系统级权限**。

---

## 5. 插件市场服务端：要不要服务器？

### 阶段 A：零成本静态市场（现在就能做，0 元）

- 一个静态 `marketplace.json`（插件目录：id、名称、作者、kind、版本、下载地址、SHA-256、签名、截图、简介、`minAppVersionCode`、权限声明、审核状态）；
- 插件包作为文件放在 **GitHub Releases / 仓库 / Cloudflare R2 / 腾讯 COS**；
- App 端把现有「自定义市场源 URL」默认指向这个静态 JSON；作者通过 **GitHub PR** 收录插件（天然有代码评审与版本历史）；
- **不需要写后端**，就能实现「大家浏览、下载、安装插件」。

`marketplace.json` 最小示例：

```json
{
  "schema": "fitlog.market/v1",
  "updatedAt": "2027-01-15T10:00:00+08:00",
  "plugins": [
    {
      "id": "com.fitlog.warmup_timer",
      "name": "热身流程卡",
      "author": "fitlog",
      "kind": "screen_pack",
      "latestVersion": "1.0.0",
      "minAppVersionCode": 9,
      "url": "https://example.com/plugins/warmup-1.0.0.json",
      "sha256": "<sha256>",
      "signature": "<base64 签名，可选>",
      "permissions": ["read_workout", "write_draft"],
      "downloads": 0,
      "reviewStatus": "approved"
    }
  ]
}
```

### 阶段 B：UGC 上传/下载市场（需要后端，推荐 BaaS 起步）

当目标是「**任何用户都能在 App/网页上传插件，其他人搜索、评分、举报、更新**」，就需要账号、存储、数据库、审核与内容安全。建议：

- **最快方案：BaaS**——Supabase（Postgres + Auth + Storage + Edge Functions）、腾讯云 CloudBase、LeanCloud 任选；
  - 表：`users`（与 App 本地身份解耦，市场账号可选登录）、`plugins`、`plugin_versions`、`reviews`、`reports`、`downloads`；
  - 插件包放对象存储，客户端用**预签名 URL 直传/下载**，后端不中转大文件；
  - 云函数做：JSON Schema 校验、`SafeExpr` 静态检查、签名验签、限流、审核状态机、举报处理；
  - 成本：早期基本落在免费额度或几十元/月。
- **阶段 C：自建后端（规模化后）**——Go/Node + PostgreSQL + Redis + S3/COS + CDN；服务端**只存插件元数据与包，不碰用户健康数据**；成本粗估 1C2G 服务器 + 对象存储 + 流量约 **50～150 元/月**（不含备案/合规成本）。

核心数据模型：

```text
plugins(id, slug, name, authorId, kind, summary, iconUrl, latestVersionId,
        status[pending|approved|rejected|taken_down], downloadCount, createdAt)
plugin_versions(id, pluginId, version, minAppVersionCode, permissions,
        packageUrl, sha256, signature, changelog, createdAt)
reviews(id, pluginId, userId, rating, content, createdAt)
reports(id, pluginId/versionId, reporterId, reason, status, createdAt)
```

关键机制：**版本不可变、签名可验、审核状态可吊销、举报有入口、作者可删自己的包（已下载用户不受影响，但停止新下载）**。

### 审核与合规（UGC 必须正视）

- 上传者协议：保证拥有插件版权、不含恶意代码/侵权素材；
- Tier 1 走自动校验（Schema + 表达式扫描 + 权限声明）+ 抽检；Tier 2/3 必须人工审核；
- 提供举报与下架后台，保留审核日志；
- 若服务器在中国大陆并向公众提供信息发布服务，可能涉及 **ICP 备案、内容安全与生成式 AI/算法相关合规要求**；面向海外则注意 GDPR。本项目 AI 默认用用户自己的 Key、数据本地，合规面较小，但**市场 UGC 属于信息发布服务，责任不同**，正式运营前建议咨询专业人士。

---

## 6. 与 iOS / 跨平台的关系（详见 [IOS_KMP_STRATEGY.md](IOS_KMP_STRATEGY.md)）

- 声明式 Tier 1 插件与市场 JSON 协议**设计成平台无关**，未来 iOS 直接复用；
- **Tier 3 原生代码插件与安卓 DEX 热修不要作为跨平台方案**，iOS App Store 禁止下载原生可执行代码，iOS 端动态能力只能走 SDUI / 系统 WebKit；
- App 更新器在 iOS 上改为「跳转 App Store」，不下载 APK/IPA。

---

## 7. 建议的版本路线图

| 版本 | 主题 | 具体内容 |
|---|---|---|
| **v2.3.4（P0）** | 分发与更新基建 | 应用内更新器（`update.json` + 签名校验 + 系统安装器）、静态插件市场目录、插件详情页展示权限/来源/审核状态 |
| **v2.4（P1）** | 插件 v2 / SDUI | `screen_pack/workflow_pack` Schema、组件目录、Action 白名单、插件权限模型；市场目录支持评分/截图/版本历史 |
| **v2.5（P2）** | UGC 市场服务端 | BaaS 账号/上传/审核/举报/下载计数；App 内市场账号（可选，不影响本地使用）；作者后台网页 |
| **v3.0（P3）** | 跨平台与高级插件 | KMP 下沉核心 + iOS 版（见 iOS 文档）；评估 Tier 2 JS 微应用；Tier 3 原生插件 SDK 仅在生态需求明确且有审核能力后启动 |

---

## 8. 对代码结构的要求（保持「合规、简洁、划分合理」）

新增能力建议按功能模块分包，而不是继续往 `ui/` 与 `core/` 里堆：

```text
core/                 # 纯 Kotlin：模型、规则、PlanStandards、SafeExpr、校验（不依赖 android.*）
data/                 # Repository、备份、存储适配（Android 实现）
domain/plugin-api/    # 插件稳定接口、DTO、权限、版本协商（未来可下沉 KMP）
feature/update/       # 应用内更新器（清单、下载、校验、安装）
feature/market/       # 市场 UI、目录仓库、安装状态
plugin/runtime-dsl/   # Tier1 SDUI 解析与 Compose 渲染
plugin/runtime-web/   # Tier2 Web/JS Bridge（后期）
```

持续遵守项目既有红线：数据类新字段**只能末尾追加并给默认值**；弹窗内错误内联展示；Key 不进插件/备份/日志；所有写操作走 Repository 以复用校验、快照与撤销；每个新能力配 JVM 单测，发版前跑双 Flavor 单测 + 仪器测试 + 真机 E2E 并把产物归档到 `verification/`。
