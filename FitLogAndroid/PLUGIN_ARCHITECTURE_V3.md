# FitLog 插件化架构说明（V2.1 底座 → V2.2 声明式插件市场已上线）

> 灵感参考：DeepSeek Harness / Cordis 的能力插槽与生命周期、VS Code 扩展点模型、思源笔记（SiYuan）的插件集市与挂件沙箱。
> 原则：**先保证训练数据绝对稳定，再开放扩展；绝不仓促热加载外部 DEX / APK 或执行不受限脚本。**

---

## 一、Stage 1（V2.1 已落地，持续生效）：进程内功能模块注册表

位置：`app/src/main/java/com/personal/fitlog/core/plugin/PluginSystem.kt`

- **清单与注册表**：`PluginManifest`（`id / name / version / author / slot / permissions / core`）与 `PluginRegistry`，配合 `AppSettings.enabledPlugins` 控制内置功能模块开关（饮食与热量、体测档案、肌酸、健康联动等），与旧版 `moduleNutrition` / `moduleBody` / `moduleSupplements` 字段双向兼容。
- **生命周期与事件总线**：`FitPlugin.onLoad/onUnload`、`PluginEventBus` 发布订阅。
- **识菜后端策略化**：`baidu_plus_llm`（百度菜品识别 + DeepSeek 文字分析）、`vision_llm`（视觉模型直读）、`text_llm`（纯文字分析）三种模式可切换，跨域不复用主 API Key。

---

## 二、Stage 2（V2.2 已上线可用）：零代码「声明式沙箱」插件市场

> 重要路线决策：经过安全评审，**V2.2 正式版不走 QuickJS/Rhino JS 脚本热执行，也不走 `.fitpkg` DEX 热加载**。第三方 JSON 插件只包含**纯数据声明**（公式字符串、课表、饮食预设、色板、提示词片段），由宿主原生 Kotlin 代码解析渲染，从架构上根除脚本引擎漏洞、无限循环卡死、文件/网络越权和 API Key 泄露面。

### 1. 五类声明式插件（`PluginPackage`）
数据模型位于 `model/Models.kt`（持久化在 `AppState.installedPlugins`），引擎位于 `core/plugin/PluginMarketEngine.kt`：

| `kind` | 类型 | 落地入口 | 宿主安全约束 |
|---|---|---|---|
| `calculator` | 计算工具插件 | **工具箱**（首页四宫格 / 我的 → 工具箱） | `SafeExpr` 纯 Kotlin 数学解析器实时计算（支持 `+ - * / %`、括号、负号与 `min/max/round/abs/floor/ceil/sqrt/clamp/log10/select`）；公式 ≤300 字符、嵌套深度 ≤24、函数参数 ≤4、禁除零（阈值 `1e-12`）、结果必须 `isFinite()`；变量名禁与函数重名、≤16 位字母数字下划线；无反射、无循环、无 I/O。`specialRenderer="plates"` 调用宿主原生可视化挂片器组件。 |
| `plan_pack` | 训练课表包插件 | **训练 → 我的计划（`CUSTOM` 自定义/插件包分组）** | 导入课表强制 `phase="CUSTOM"`、`isCustom=true`；组数 1~20、次数 1~600、重量 0~500kg、休息 15~600s 数值钳制（`PluginValidator.sanitizePlan`）；**非破坏性安装**（绝不删除用户已修改或已存在的课表，只补齐缺失项）；卸载默认保留已导入课表，用户主动勾选才按精确 `importedRefIds` 清理（绝不用跨插件前缀模糊匹配，防误删其他插件课表）。 |
| `meal_preset_pack` | 饮食搭配包插件 | **饮食 → 常吃搭配（一键记餐预设）** | 单包 1~30 个、热量 1~3000 kcal、名称去重；只新增不覆盖同名旧预设，不做静默截断删除用户预设；卸载默认保留。 |
| `poster_theme` | 海报皮肤插件 | **汇报页 → 海报配色圆点** | 10 个必需色值键全部严格匹配 `^#[0-9A-Fa-f]{6}$`；`PosterRenderer.themesFor()` 只合入 `enabled=true` 且色值合法的皮肤；插件停用/卸载后配色圆点自动消失，索引越界自动 `coerceIn` 保护。 |
| `ai_prompt_pack` | AI 分析风格插件 | **AI 识菜面板 → 分析风格胶囊** | 提示词 1~600 字，内置注入词黑名单（如「忽略以上/忽略安全/ignore previous/bypass safety」）拦截；用户选中风格后，`SmartFoodAnalyzer` 把 `promptAddition` 作为「补充侧重点」拼入主提示词，并在**末尾由宿主二次追加不可覆盖的安全底线声明**（不得建议极端节食、不得低于基础代谢、不得鼓励药物滥用等）。 |

### 2. 插件生命周期与持久化安全
- **默认预装工具**：`tool_1rm`（Epley 1RM 计算器）与 `tool_plates`（可视化挂片器）默认预装到工具箱；由 `defaultPluginsSeeded` 标记保证**全新安装、V1/V2 覆盖升级、备份恢复、首次安装插件**四条路径都会播种，且用户手动卸载后**绝不复活**。
- **安装/启停/卸载**：`PluginLifecycle` 纯函数状态变换（易于 JVM 单测），经 `FitRepository.update` 在 `stateLock` 内原子更新并触发单锁原子写盘；启停开关实时驱动工具箱、海报皮肤、AI 风格胶囊过滤。
- **多设备/备份合并**：备份 ZIP 默认脱敏不含 API Key；恢复合并时 `mergeInstalled` 按插件 `id` 去重合并（保留本机已有版本与开关），随后 `normalize` 统一规范化。
- **上限保护**：已安装插件列表上限 100 个，重复安装同一 `id` 走替换/幂等合并，不重复堆积。

### 3. 插件获取渠道（`ui/plugins/PluginMarketScreen.kt`）
1. **内置官方离线商店**：21 个官方插件（7 计算工具、4 课表包、3 饮食包、4 海报皮肤、3 AI 风格）+ 2 个预装工具，全部随 APK 离线可用，无需联网、无账号体系。
2. **SAF 文件导入**：`ActivityResultContracts.OpenDocument()`（MIME `*/*`，兼容各文件管理器把 `.json` 标成 `text/plain` 或 `application/octet-stream` 的情况）：
   - 单文件 ≤4MB 有界读取（`BackupManager.readBytesFromUri`）；
   - 支持单个插件对象 `{"id":...}`、插件数组 `[{...},{...}]`（最多 50 个），以及包装对象 `{"plugins":[...]}`；
   - 每个插件逐个经 `PluginValidator.validate` 与公式试算，非法插件拒绝安装并提示原因，**绝不执行任何代码**。
3. **自定义在线插件源**：用户可在「管理插件源」填入自己或社区托管的 HTTPS JSON 索引地址（格式同插件数组或 `{"plugins":[...]}`）：
   - 强制 `https://`（防明文传输被中间人篡改提示词/课表）；
   - OkHttp 连接 10s / 读取 15s / **总调用 20s 超时**（防慢速滴漏挂死），**2MB 有界流读取**，最多保留 200 个且逐个过 `PluginValidator` 的合法插件；
   - 缓存于独立 `SharedPreferences`（`fitlog_market_remote`），下次进市场离线也能看到上次拉到的目录；留空保存即清空远程源并恢复纯内置官方源。

### 4. 插件互传格式示例（用户自己写一个工具插件）
把下面内容保存为 `caffeine.json`，发给朋友后朋友在「插件市场 → 导入文件」选中即可装进他的工具箱：
```json
{
  "id": "custom_cup_coffee",
  "name": "咖啡因摄入安全上限计算",
  "version": "1.0.0",
  "author": "你的名字",
  "summary": "按体重估算每日咖啡因安全参考上限（mg）",
  "kind": "calculator",
  "tags": ["饮品", "日常"],
  "inputs": [
    {"key": "w", "label": "体重 kg", "defaultValue": "65", "minValue": 25, "maxValue": 200}
  ],
  "results": [
    {"label": "每日安全上限参考", "formula": "w * 3", "unit": "mg", "decimals": 0, "note": "约每公斤 3mg"},
    {"label": "运动前建议上限", "formula": "w * 2", "unit": "mg", "decimals": 0, "note": "训练前 30 分钟参考"}
  ]
}
```
公式中可用 `min(a,b)` / `max(a,b)` / `clamp(x,lo,hi)` / `round(x,n)` / `abs(x)` / `sqrt(x)` / `log10(x)` / `floor(x)` / `ceil(x)` / `select(cond,a,b)`（`abs(cond)>0.5` 取 `a`，否则取 `b`；注意 `select` 会预先计算两个分支，除法分支需确保分母本身非零或用嵌套 `clamp` 兜底）。

---

## 三、远期可选扩展（未在当前版本启用，启用前需重新安全评审）

如果未来确实出现声明式 JSON 无法满足的需求，按风险从低到高考虑：

1. **更多声明式扩展点**：自定义提醒规则声明（时间窗 + 本地通知文案，无网络权限）、更多原生可视化小部件（如配重百分比表、训练容量对比图，类似 `plates` 的宿主白名单组件）。
2. **脚本沙箱（谨慎评估，非默认路线）**：若引入 QuickJS，必须独立原生隔离实例、严格内存与指令数/超时中断（防 `while(true)`）、零文件系统与零直接网络 API，只能通过宿主白名单桥接读脱敏摘要，且绝不暴露 `settings.aiKey / baiduSecretKey`。
3. **原生代码插件（独立 APK + IPC）**：只有接蓝牙体脂秤 SDK、Wear OS 深度扩展等原生能力才考虑。做成**独立签名 APK**通过受权限保护的 `ContentProvider`/AIDL 与主 App 通信，独立 `:plugin` 进程隔离崩溃，不做运行时下载 DEX 注入主进程。

---

## 四、演进记录
- **V2.1**：Stage 1 进程内注册表与模块开关上线，完成架构设计文档。
- **V2.2 起（当前 V2.3.1 仍沿用）**：跳过风险较高的脚本/DEX 热加载阶段，直接落地**零代码声明式沙箱插件市场**（5 类插件、内置 21+2 插件、SAF 导入、自定义 HTTPS 源、生命周期与卸载保护、公式沙箱与 AI 提示词安全底线全部经单测与真机/模拟器回归）。


## 归属与安全补充（V2.2 终版）
- 插件导入的课表与饮食预设通过在实体上记录 `originPluginId` 标记归属；`installedPlugins[].importedRefIds` 仅由实体归属派生（备份中伪造的 `importedRefIds` 会在 `LogicV2.normalize` 时重建失效）。
- 安装冲突不覆盖用户已有计划/预设；卸载勾选清理时只删除 `originPluginId == 插件ID && !userModified` 的实体；用户修改过的内容永久保留。
- 所有入口（内置源、文件导入、远程 HTTPS 源、备份恢复/合并）统一经 `PluginValidator` 校验与按 `kind` 字段白名单清洗；表达式引擎为 AST 短路求值并限制原始长度、AST 深度与有限数值域。


---

# 开发者上手指南补充（V2.2 终版：theme_pack / macro_ring / 本地开发工具台）

## 1. 开发者如何开发插件（不需要写 Kotlin、不需要打包 APK）
插件是纯 JSON 数据文件（后缀建议 `.json`）。最简单的开发调试闭环就在 App 里：
1. 打开 **「插件市场 → 右上角「开发工具」」**（插件开发工具台）。
2. 点模板胶囊一键填入 7 种参考写法（计算器、界面主题 `theme_pack`、配比环工具 `macro_ring`、课表包、饮食包、海报皮肤、AI 风格），直接修改 JSON。
3. 点 **「重新校验并试运行」**：工具台调用与正式安装**完全相同**的 `PluginValidator.normalizeForKind` + `PluginValidator.validate`，失败会给出具体中文原因（例如哪个公式在哪个输入边界算不出有限值、哪两个颜色对比度不够、哪个输入默认值越界）；通过后下方直接显示**默认值试算结果预览**。
4. 点 **「安装到本机测试」** 立刻在工具箱/主题皮肤/我的计划里看到真实效果。不满意回去改 JSON 重装即可（同名同 ID 插件更新不会覆盖你手动改过的课表）。

## 2. 新增插件类型与渲染器规范
- **`theme_pack`（界面皮肤主题包）**：`themeColors` 必须包含 14 个 `#RRGGBB` 键：`background, surface, surfaceAlt, onSurface, onSurfaceVariant, outline, accent, accentText, accentSoft, accentSoftText, heroBg, heroSoft, buttonBg, buttonText`。
  - 准入对比度：`onSurface/background ≥ 4.0`、`onSurface/surface ≥ 4.0`、`onSurfaceVariant/surface ≥ 2.8`、`buttonText/buttonBg ≥ 3.0`、`accentSoftText/accentSoft ≥ 2.8`、`accentText/accent ≥ 2.6`，且 `heroBg` 与纯白 `#FFFFFF` 对比度 `≥ 4.5`（保证首页大卡白字可读）。
  - 安装后在「我的 → 设置中心 → 主题皮肤」出现主题卡一键应用；停用或卸载当前主题包自动回退默认皮肤 `cream`。
- **`calculator` 新增 `specialRenderer = "macro_ring"`**：标准计算器字段不变（1~12 个 `inputs`、1~8 个 `results`），但 `results` 至少 3 项，前 3 项的结果值会被当作三部分占比（若总和在 80~120 之间按百分比直接画，否则按数值比例归一化）绘制彩色圆环与百分比条。示例见开发工具台「配比环工具」模板。
- `SafeExpr` 可用函数白名单：`min(a,b), max(a,b), round(a), abs(a), floor(a), ceil(a), sqrt(a), clamp(x,min,max), log10(x), select(cond,a,b)`（`select` 短路只求值被选分支）。表达式为 AST 解析，限制原始长度 ≤300、AST 深度、变量白名单与非有限值结果。

## 3. 插件市场需要服务器和域名吗？
**不需要。** 当前架构按去中心化静态数据设计：
- **离线零网络**：40 个官方插件直接内置在 APK 的 `BuiltinMarket` 中，离线可浏览安装。
- **文件互传（推荐个人/朋友间）**：把插件保存为 `xxx.json` 用微信/QQ 发给朋友 → 对方在插件市场点「导入文件」选择即可安装（`.json` 被系统识别成 `text/plain` 也能选）。**注意：正式对外分发他人时，请使用不含第三方参考实拍图的纯净朋友版包名或自写插件 JSON。**
- **在线源（也无需自购服务器/域名）**：把目录 JSON（支持单对象、数组、`{"plugins":[...]}`）放到 **GitHub Pages、Gitee Pages、Cloudflare Pages、GitLab Pages** 等免费静态托管上，拿到 `https://...` 链接，在市场「管理插件源」填入即可。强制 HTTPS、2MB 读取上限、20s 超时，自定义源不能覆盖官方插件 ID，拉取成功才保存 URL。
- **什么时候才需要后端服务器/域名？** 只有当你想运营一个带「账号登录、开发者实名上传审核、下载量排行、评分评论、自动签名分发与付费结算」的公共插件商店平台时才需要。即便到那时也建议：**客户端只做 HTTPS 拉取与本地 `PluginValidator` 沙箱校验，绝不在客户端热加载执行 DEX/JS**，安全边界不变。想更进一步可在市场源 JSON 里加哈希/签名摘要字段做发布者签名校验（当前版本尚未强制签名，自定义源请只用自己信任的地址）。

## 4. 形成自己特色的建议（产品定位）
- 坚持**「本体极简 + 插件增强 + 纯数据安全沙箱」**：本体只保留首页/训练/饮食/汇报/我的 5 个清爽入口，设置收进设置中心；特色扩展（主题皮肤、专项人群课表、特殊公式工具、私教提示风格）全部做成可分享的小 JSON 插件。
- 把「AI 私教 + 肌肉地图 + 识菜」作为主机核心体验，把**可分享的中文主题课表包、本地口味饮食包、皮肤主题包**做成社区传播点（朋友之间微信发一个 JSON 就能互相种草一套课或一套皮肤），这是 Keep/训记等闭源中心化工坊很难做到的轻量差异化。
