# FitLog 目标顺序、AI 原生与插件化 2.0 规划（2027-01-02 用户确认）

> 用户确认的推进顺序（递归目标）：**① UI/UX 体验收尾 → ② AI 原生深度升级 → ③ 动作库与肌肉图谱 → ④ 插件市场与万物插件化 → 最后 Wear OS / iOS**。  
> 用户明确：**AI 原生程度与动作库节奏由我按专业判断决定**；**“给用户选项”指的是 FitLog 内的 AI 在对话/卡片中主动给可点选项**（例如问今天练什么，给 A/B/C 方案按钮），不是开发过程反复询问用户。  
> AI 修改任何训练/饮食数据必须：**先生成变更预览 → 用户确认 → 才写入 → 支持一键撤销**（全部预览确认 + 可撤销）。

## 1. 当前完成阶段（截至 V2.9.0 开发中）

- 已完成并上线：V2.8.0（公共 API 试用额度默认开启、DeepSeek Flash 看图识菜、公共百度识菜 30 次/设备、插件市场基础、训练中心 2.0、设置中心两层面板、海报配色/插件海报皮肤持久化、V2.7.1 悬浮窗键盘/Health Connect 提示/更新断点续传修复）。
- 本轮（V2.9.0，UI/UX 收尾第一批）：
  - 全局悬浮 AI 把手：改为右侧贴边、48dp 触控区、长按才可拖动，避免遮挡正文与左缘返回手势；
  - 知识库页：卡片默认摘要 + 展开全文、触控热区 ≥40dp、浏览时「加载更多」；
  - 训练页「休息计时」文案统一；
  - 后续继续：海报 2.0（全宽预览/缩放、空周不出图、亮点/PR、多画幅）、数据洞察提权去重、饮食首屏压缩、全局视觉一致性。
- 百度公共识菜：服务器已配置 API Key + Secret Key，`/health baidu_configured=true`，实测返回候选并计数（每设备 30 次）。

## 2. AI 原生（AI-native）设计：让 AI 成为 FitLog 的操作系统层

目标不是“加一个聊天窗口”，而是让 AI 在首页、训练、饮食、汇报中都是原生能力，同时保持本地优先、可解释、可撤销、隐私可控。

### 2.1 五层能力

1. **统一上下文层（Context）**
   - 新增 `AiContextSnapshot`（纯 JVM data class）：当前页面、选中的训练日/动作/餐次/日期、最近训练与饮食摘要、今日手表摘要、用户目标；全部走现有白名单摘要逻辑，昵称/Key/照片绝不进入上下文。
   - 页面入口自动带入上下文：在训练页唤起 AI = 默认问“这节怎么调整”，在饮食页 = 默认问“这餐怎么补”，首页 = 今日建议。
2. **FitLog 内 AI 选项机制（Options）**
   - AI 回复结构新增 `options: [{id,label,action,description}]`，渲染为**可点选项卡片**（AiBlock option chips）；用户点选即作为下一条消息或触发预览操作。
   - 场景示例：今天练什么 → AI 给「A 推（40 分钟）/ B 拉（35 分钟）/ C 全身恢复」；睡眠不足 → 给「降容量 20% / 改休息日 / 只做拉伸」；识别菜不确定 → 给「这是一人份 / 是一半 / 两人分吃」。
   - 离线规则引擎（`CoachOfflinePlanner`）同样返回 options，保证无网也能用选项交互。
3. **自然语言操作数据（Actions with preview + undo）**
   - 统一 `AiActionProposal`：`log_meal`、`log_body`、`add_draft_exercise`、`set_draft_sets`、`toggle_sets`、`update_plan`、`add_plan`、`add_meal_preset` 等。
   - 流程：AI 输出结构化 JSON → 本地 `AiActionValidator` 校验（id 存在、数值范围、不删历史）→ 生成 diff/预览卡 → 用户点「确认应用」才调用 `FitRepository` → 记录 undo 快照，支持一键撤销。
   - 高风险动作（删除历史、覆盖模板、清空数据）禁止 AI 直接发起，只能给提示让用户手动操作。
4. **主动洞察卡（Proactive AiBlocks）**
   - 首页/训练/饮食/汇报按本地规则 + AI 生成原生卡片：`insight`（带证据）、`plan_suggestion`（带选项）、`meal_gap`、`recovery`、`weekly_review`。
   - 卡片必须标明“离线规则/公共额度 AI/自己的 Key”和证据来源；没有数据时给引导而不是瞎编。
   - 默认零打扰：每页最多 1 张主动卡，可收起，用户可关闭 AI 主动卡。
5. **记忆、RAG 与多模态**
   - 本地偏好/记忆（伤病、器械、口味、作息）存本机，可查看/删除；仅白名单摘要随请求发送。
   - 知识库从 383 条逐步扩到 1000+，离线 RAG 保留，在线把 Top-K 摘要作为引用注入；AI 回答可显示引用条目。
   - 多模态统一：餐食照片、体测单、未来动作视频/截图；统一走 `AiClient.chatTrial`（公共额度）或 BYOK；视觉请求增加图片压缩/大小限制/成本提示。
   - 模型路由：默认公共 `deepseek-flash`（¥0.50/设备，AI 私教+识菜共享）；关闭试用后 BYOK 直连（Key 仅存本机）；支持主模型视觉与专用视觉模型；网关按官方价计费（高峰/空闲、缓存命中）。

### 2.2 现有代码演进接口

- `model/Models.kt`：新增 `AiBlock`（密封/可序列化：`text`、`options`、`action_preview`、`insight_card`、`plan_card`、`meal_card`），`CoachUiMsg` 增加 `blocks/options/actionPreview`；兼容旧历史 JSON 默认空。
- `core/coach/AiCoachEngine.kt`：校验输出新增 `options` 与 `actions`；`buildContextSummary` 增加 `currentScreen/selection` 白名单字段；纯 JVM 可测。
- `core/ai/AiActionEngine.kt`（新，纯 JVM）：`AiActionProposal` 校验、diff 生成、应用到 `AppState` 的纯函数（便于单测与撤销）。
- `ai/AiClient.kt`：`chatTrial/chatText/completeVision` 统一返回结构化文本；`TrialChatResult` 保留剩余额度；错误码统一映射（额度用完/未配置/限流/网络）。
- `ui/coach/AiCoachScreen.kt`：渲染新增 blocks/options/action preview 确认按钮；点击选项自动发送/执行；保留离线速评、历史对话、知识包、教程笔记。
- `HomeScreen/TrainScreen/DietScreen/CheckInScreen`：接入 `AiNativeCardHost`（每页最多 1 张），支持点击选项直接进入预览确认。
- `MainActivity`：悬浮窗改为右缘手柄、长按拖动（V2.9.0 已完成）；后续悬浮窗内也支持选项卡与预览确认。

### 2.3 分阶段落地

| 阶段 | 内容 | 验收 |
|---|---|---|
| AI-1（V3.0） | 统一上下文 + AI 选项卡（离线/AI 都可点）+ AI 记餐/改训练日预览确认与撤销 | 单测覆盖 action 校验/diff/undo；真机演示 3 个自然语言操作；历史数据兼容 |
| AI-2 | 主动洞察卡（首页/训练/饮食/汇报）+ AiBlock 原生卡片 + 引用/证据/模型标签 | 每页最多 1 卡、可收起、无数据不乱建议；离线仍可用 |
| AI-3 | 本地记忆管理页 + 知识库扩容/RAG v2 + 多模态统一 + 成本/额度提示 | 记忆可删；RAG 引文可点；识菜/体测单走同一视觉通道 |

## 3. 插件化 2.0：类似 dsh 的“万物/功能插件化”

目标：**核心安全底座保持内置，其余功能尽量插件化**；插件是纯 JSON 声明式沙箱（不执行外部代码、读不到 Key、不改历史），通过 SDUI 卡片/数据包/计算器/提示词/主题/模块开关扩展。

### 3.1 插件分层

- **Tier-0 数据与资源包**：计划包 `plan_pack`、饮食搭配包 `meal_preset_pack`、海报皮肤 `poster_theme`、界面主题 `theme_pack`、AI 提示词包 `ai_prompt_pack`、知识包。
- **Tier-1 声明式功能（SDUI/能力模块）**：
  - 现有 `calculator` 升级为 SDUI 工具页（表单/滑块/结果卡/图表由 JSON schema 描述，复杂公式仍走 `SafeExpr` AST 沙箱）；
  - 新增 `home_card`（首页卡片插件，选择数据源/展示模板/点击动作）、`insight_rule`（离线洞察规则包）、`ai_action_pack`（AI 可调用动作模板，必须走宿主 action 白名单与预览确认）；
  - 核心模块开关（如 `health_connect`）继续内置，但可被插件声明扩展，不可被插件禁用安全能力。
- **Tier-2 受限脚本**（远期，可选）：不默认开启；需强沙箱/审核；优先用 Tier-1 覆盖“万物插件化”。

### 3.2 信任与市场

- 插件包：`*.fitplug`（ZIP/JSON）含 manifest（id/name/version/kind/minAppVersion/author/license/hash/signature/changelog/screenshots）。
- 签名：官方 ECDSA P-256（与知识包/更新器一致）签名清单 + 包哈希；社区未签名包明确标识；官方内置 ID 不可被公共市场覆盖。
- 市场：服务器 `market/marketplace.json` + `packages/<id>/<version>.fitplug`；客户端校验签名/hash/权限声明，安装前展示权限与变更，支持更新/回退/卸载。
- 审核：禁止网络请求、读取 Key/私有数据、医疗承诺、侵权素材；AI 提示词包尾部强制追加宿主安全底线；下载计数匿名化。

### 3.3 开发者工具

- 内置插件开发工具（现有 `PluginDevToolDialog` 升级）：模板生成、JSON Schema 校验、预览（SDUI 渲染预览）、导入/导出、本地测试数据、发布打包。
- 文档：`PLUGIN_ARCHITECTURE_V3.md` / `MARKET_PLUGIN_SPEC.md` 更新为万物插件化规范。

## 4. 动作库与肌肉图谱（顺序在 AI 后）

- P1：肌肉目录 21 → 约 45 个细粒度肌群（胸上/中/下束、三角肌三束、斜方肌三束、菱形肌、前锯肌、腹横肌、臀中/小肌、TFL/髂胫束、股直/外侧/内侧/中间肌、内收肌群、腘绳肌三束、小腿三头肌、胫骨前肌等），重映射 204 条动作主/次肌群，补全校验脚本与单测。
- P2：统一 Google Flow / Nano Banana 3 两帧示意图流程（需用户配合生成/确认参考图与版权要求），替换 15 条 Canvas + 30 条 ref 并人工审核；Canvas 兜底改为统一扁平人体线条+关键关节高亮。
- P3：动作库筛选/搜索/详情 UI/UX 升级。

## 5. 全局代码审查与架构思考（持续）

- 现状：单 Activity + 全 Compose；79 个 Kotlin 文件约 3.1 万行；`TrainScreen` 1997 行、`FitRepository` 1519 行、`SettingsScreen` 1476 行、`AiCoachScreen` 1298 行是主要大文件，继续加功能前应拆分（按 Tab / 子页 / 业务域）。
- 已识别待收口：
  1. `ARCHITECTURE.md` 仍写“192 动作/3 个无图”，实际 204 动作/15 schematic，需要同步为真实数据；
  2. `FitRepository` 单文件承担状态/迁移/训练/饮食/体测/健康/备份入口，建议保持公开 API 不变、内部按扩展函数/委托拆分；
  3. AI 调用有三套路径（`chatTextTrial`、`chatText`、`SmartFoodAnalyzer`），需在 V3.0 收敛为统一 `AiGateway`（额度/错误分类/图片限制/日志脱敏）；
  4. UI 页面很多 `remember` 临时状态与设置真值混用（海报配色已修为持久化）；后续新功能遵循“业务真相只进 AppState/Repo”；
  5. 备份/恢复与数据库版本迁移需要补迁移回归测试；知识包/插件签名校验继续复用同一 ECDSA 信任链；
  6. 悬浮层已移出 Scaffold 内容区，后续所有全局浮层/底部条统一按 safeDrawing/IME 规则实现，避免再次出现键盘空白。

## 6. 下一步先做的三件事

1. 完成 V2.9.0 UI/UX 第一批（悬浮把手、知识库页、训练文案）并真机回归；
2. 启动 V3.0 AI-1：统一上下文 + FitLog 内 AI 选项卡 + 自然语言记餐/调课表（预览确认 + 撤销），同时把 AI 调用收敛到统一网关接口；
3. 同步更新 `ARCHITECTURE.md` 与路线图，再进入动作库 P1 与插件化 2.0 设计。
