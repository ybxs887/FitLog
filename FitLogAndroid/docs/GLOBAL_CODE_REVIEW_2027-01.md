# FitLog 全局代码审查与架构思考（2027-01-02，基于 V2.9.0 代码）

> 评审范围：79 个 Kotlin 文件约 3.1 万行，重点 `MainActivity`、`FitRepository`、`TrainScreen`、`SettingsScreen`、`AiCoachScreen`、`AiCoachEngine`、`PluginMarketEngine`、`BackupManager`。本文件记录问题与收敛方向，不改变现有数据兼容和发布签名。

## 1. 五个优先技术债

### P0-1 AI 写入没有统一“预览确认 + 持久撤销”
- 现状：`AiCoachScreen` 的 `add_plans` 在线/离线都会直接 `repo.importPlans`，只有 `update_plans/replace_plans` 走确认；`undoSnapshot` 仅保存在 Composable 的 `remember` 中，退出页面/重启即丢失；撤销只恢复 `plans` 不恢复 `draft/selectedPlanId/activePhase`；`busy` 时仍可切历史会话；协程取消被 `catch (e: Exception)` 吞掉当作错误消息。
- 收敛：所有 AI 输出只产生 `FitCommand` 提案；新增 `FitCommandBus`（纯 JVM 可测）完成校验 → diff 预览 → 用户确认 → 单次 `repo.update` 事务 → 写入持久化撤销日志（含 plans/draft/selectedPlanId/activePhase，`messageId+changeIndex` 幂等）；取消异常重新抛出；AI 任务绑定发起时 `sessionId`。

### P0-2 写入、落盘、恢复不是同一套事务
- 现状：`FitRepository.update` 先改内存再异步整文件写盘，每次写都把主文件复制为 `.bak`；`TrainScreen` 备注每输入一个字符调用 `updateDraftNotes`，触发全量序列化+fsync；`addMeal/addMealWithPhotos` 在 `update()` 失败（数据保护/写盘失败）时仍返回成功并 Toast；`MainActivity.onPause` 主线程 `runBlocking { flushNow() }` 最多等待 2.5s；备份恢复先覆盖照片再提交状态，状态失败时旧照片可能已被覆盖且仍返回成功。
- 收敛：写接口统一返回 `Result`/失败抛错；草稿输入本地暂存 + 300~500ms 去抖；`onPause` 异步 flush；恢复期间启用全局写入门禁（`RestoreGate`），照片按新文件名/内容寻址写入，全部成功后提交状态，任意步骤失败回滚并明确报错。

### P1-3 AI 运行时碎片化，隐私告知与实际负载漂移
- 现状：各页面各自 `AiClient()`；试用重试错误分类靠字符串匹配；`buildContextSummary` 已发送心率/静息心率/HRV/血氧等 `todayHealthWatch`，但同意弹窗未列出；试用模式同意页域名硬编码 `ybxs887.cn`，实际使用 `settings.aiTrialUrl`。
- 收敛：应用级单例 `AiRuntime + AiModelRouter + ContextBroker`；路由按公共额度/BYOK/离线与任务能力显式决定；上下文与同意页共用一份 `DataUseManifest` 字段规格，单测断言实际 payload 不超出清单；同意记录绑定 host + 清单版本。

### P1-4 插件缺少可信信封与来源约束
- 现状：`PluginPackage` 无签名/哈希/来源/最低 App 版本/权限声明；`normalizeForKind` 会丢弃未知字段；同 ID 安装直接替换，不校验版本/发布者；SAF 导入/备份恢复也能覆盖官方内置 ID；市场拉取/下载在 Composable 内。
- 收敛：`PluginEnvelope`（schemaVersion/id/version/minAppVersionCode/publisherKeyId/sha256/ECDSA P-256 signature）验签后才 normalize+validate；官方 ID 只允许内置私钥签名包更新；本地未签名开发包限定 `local_` 命名空间并标注风险；宿主记录来源/哈希/版本/签名；市场逻辑抽到 `PluginMarketRepository`，缓存优先。

### P2-5 巨型 Composable 同时承担 UI、网络与业务编排
- 现状：`TrainScreen`/`SettingsScreen`/`FitRepository`/`AiCoachScreen`/`HomeScreen`/`DietScreen`/`MainActivity` 均 800~2000 行；`TrainScreen` 内联与专注训练两套流程重复；无 ViewModel/页面控制器；业务写入散落 Compose 回调。
- 收敛：不一次性大重构，每改一块抽一层控制器：`CoachSessionController`、`TrainingDraftController`、Settings 子页拆文件、overlay 路由改密封类型；Composable 只渲染和转发事件。

## 2. AI 原生落地：三个约定 + 三个阶段

### 三个约定
1. **上下文约定**：`AiContext`（例如 `Home(today)` / `Train(planId, libId, setIdx)` / `Diet(date, mealId)` / `Body(scanId)`）；页面选中对象时更新全局上下文，悬浮入口显示“正在参考：xx”，可清除；`ContextBroker` 只取所需白名单字段。
2. **输出块约定**：回复升级为 `AiBlock` 列表：`text / choice_group / action_row / plan_diff / meal_draft / insight_card / evidence`。**FitLog 内 AI 主动给可点选项**（如“今天练什么”给 A/B/C 方案卡），点击只继续对话或进入预览确认。
3. **写入命令约定**：模型没有直接写入权，只产出白名单命令提案；宿主校验 ID/数值/范围 → 预览 diff → 用户确认 → 事务应用 → 一键撤销；删除历史/清空数据等高风险动作禁止 AI 发起。

### 阶段
- **AI-1（V3.0）**：应用级 `AiRuntime/AiModelRouter/ContextBroker`；上下文挂载到首页/训练/饮食/悬浮入口；`choice_group` + 自然语言记餐/调课表预览确认 + 持久化撤销；统一 `AiClient` 错误码。
- **AI-2**：主动洞察卡（每页最多 1 张，带证据与模型/离线标识）；`plan_diff/meal_draft/insight_card/evidence` 原生卡片；本地规则先算，LLM 仅在同意后改写文案，不自动执行修改。
- **AI-3**：本地记忆管理页（可查看/删除）；知识库扩容与 RAG v2 引用；多模态统一“识别 → 可编辑草稿 → 确认写入”；成本/额度提示。

### 安全红线
系统安全规则 > 宿主业务规则 > 用户请求 > 检索/历史数据 > 插件内容；用户文本/备注/检索内容作为数据分隔转义；提示词注入最终防线是封闭输出契约 + 动作白名单 + 预览确认；Key 永不进入上下文；外发内容可查看 manifest。

## 3. 插件化 2.0（类似 dsh 的万物插件化，但内核必须小）

- **不可插件化的内核**：仓储与写入事务、备份恢复、权限、AI Key 与路由、隐私清单、插件验签器。
- **先行只读/数据包**：兼容现有 calculator/plan_pack/meal_preset_pack/poster_theme/theme_pack/ai_prompt_pack；新增只读首页/洞察卡片包、知识/提示词包。
- **再开放受限交互**：`screen_pack/workflow_pack`，组件目录限定 Text/Card/Button/ChoiceGroup/List/Form/Chart/Timer/Checklist/Image；交互只能发 Action 白名单 → `FitCommandBus`；写操作插件声明 `write_*` 权限并走预览/撤销；不加载 DEX/APK/不受限 JS。
- **模块开关**：保留 `PluginSystem` 作为能力开关/依赖检查；核心安全能力不可被第三方插件关闭。
- **信任与市场**：包与索引均哈希 + ECDSA 签名；版本单调、发布者一致；官方 ID 不可被本地/第三方覆盖；本地开发使用 `local_` 命名空间 + 水印，与正式安装共用校验/预览器；审核分级 + 举报/吊销/回滚；市场逻辑拆出 `PluginMarketRepository`；卸载默认保留用户数据。

## 4. 下一步先做的三件事

1. **先做 AI 写入与任务控制**：`FitCommandBus` 统一所有 AI 修改（含 `add_plans`）的校验/预览/确认/持久撤销/幂等；修复会话归属与取消异常处理。
2. **补数据安全最低保障**：写接口失败显式化、草稿输入去抖、移除 `onPause` 主线程 `runBlocking`、恢复写入门禁与照片无覆盖落盘+失败回滚。
3. **实现 AI-1 内核**：应用级 `AiRuntime/AiModelRouter/ContextBroker` + 全局上下文 + `choice_group`/`plan_diff` 两种 AiBlock；同时完成 `PluginEnvelope` 验签与官方 ID 保护，为 AiBlock 与插件 SDUI 共用渲染器打基础。
