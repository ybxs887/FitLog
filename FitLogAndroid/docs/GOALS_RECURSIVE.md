# FitLog 递归目标树（G0 → G1 → G2 → G4 → G3 → G5）

> 规则：严格按用户确认顺序推进；每完成一个完整里程碑必须「构建 / 模拟器走查 / 自测 / 完整风险汇总 / 用户确认」后才能部署、GitHub 同步，不再单测过就发版。
> 2027-01 用户确认顺序调整：**G1 UI/UX 收尾 → G2 AI 原生 → G4 万物插件化 → G3 动作库与肌肉图谱（最后阶段）→ G5 Wear OS / iOS**。
> 用户要求：AI 改数据一律「预览确认 + 持久化撤销」；FitLog 内 AI 主动给可点选项；AI 不够智能要优先修确定性上下文 / 覆盖率规则 / Harness，而不是只改提示词；用户给的是方向建议，专业细节由实现方按可核验依据决定。

## 已发布里程碑：V2.14.0（versionCode 31，2027-01-02 已部署服务器并同步 GitHub）

### 已完成并在本地测试/模拟器走查的改动
- **G1.3 饮食首屏压缩** ✅：模式说明合并到副标题一行；步数/手表入口改为 Material 图标（48dp）；饮水卡半高化（去掉大杯子画布与重复说明行，保留 -250/+250/+500）。
- **G1.4 全局视觉一致性（第一批）** ✅：主流程部分 emoji 改 Material 图标（首页评估提示等）；ChoiceChipSimple / SegmentedControl / 知识库按钮触控热区 ≥48dp；知识中心与目标弹窗统一使用 palette；PlanEditor 数字字段错误提示改为字段下方小字，不再把范围塞进 label 导致红字换行；保存弹窗取消默认值兜底。
- **信息架构修正** ✅：知识包/教程笔记从 AI 私教页移出，统一为独立「健身知识中心」（系统课程 / 专业知识库 / 教程笔记 三 Tab）；知识库数量动态读取（当前 1298 条），不再写死 384/1298；知识卡标题「专业知识库」；AI 页只保留私教对话；从知识卡带入私教提问保留知识中心返回栈；清空/交接重置一并清理教程笔记与纠错本 SharedPreferences。
- **AI 目标建议 gating** ✅：`AiTargetAdvisor.missingInputs()` 统一判断必填项（目标/经验/伤病/饮食偏好/夜宵/活动量/睡眠/饮食场景/体重/身高/年龄）；AI 个人评估没填完不显示任何目标数字；保存前强制校验，未填完不能标「已完善」；首页/我的/设置中心/每日营养目标弹窗均按真实完整度显示「还差 N 项」，不再用默认值给出看似正式的建议；`GoalsDialog` 校验 7 个数字字段且身体重组不再填 250 缺口。
- **G2.1 AI-1 核心** ✅（本地）：
  - `FitCommandBus` 统一 AI 课表写入：`add_plans` / `update_plans` / `replace_plans` 全部先预览 → 明确确认 → 单事务应用 → 写 `AppState.lastAiUndo` 持久化撤销快照；不再自动写入。
  - 持久撤销：跨页面/重启保留；显式撤销后同一卡片可重新确认；手动改课表/开始训练（draft 变化）/改计划指针/恢复导入等会按 `reconcileAfterUpdate` 自动使旧撤销失效，避免覆盖后续修改；恢复/导入/导出剥离撤销快照与幂等键。
  - 幂等：`appliedAiKeys`（200 条）+ `SavedCoachMsg.appliedChangeKeys`（8 条/消息）；快速双击与重复确认被拦截；`replace_plans` 保留已勾组草稿对应的旧课表模板，防止指针悬空；替换 id 碰撞保护。
  - 并发/会话：`history.busy.compareAndSet` 原子单飞；取消异常不被吞；结果绑定发起会话；busy 时禁止切换/删除/清空历史。
  - 可点选项 `options`（最多 4 个、强制 reply 只发送消息不写入）；Skill 契约同步。
  - 数据失败：`repo.update` 返回 false 时不更新消息状态/不提示成功。
  - **待做**：`AiRuntime / AiModelRouter / ContextBroker` 完整统一封装（当前 ContextBroker 能力已通过 `buildContextSummary` 提供，但类抽象尚未抽出）。
- **AI 时间轴 / 数据覆盖率修复 + Harness** ✅：
  - 训练从首次训练日开始评估（`trainingTimeline`：总次数、各时间窗、最长停练间隔、最近 4 周分桶）；饮食从首次真实记餐日开始评估（`nutritionTimeline`：窗口、记录天数、未记录天数、只按有记录日平均、部分餐次标记、`intakeAssessmentValid` 门槛）；`trainingDietOverlap` 仅在同时有训练与饮食记录的日期做交叉估计；`dataQualityNotes` 显式提醒模型。
  - 系统提示新增强制「时间轴与数据覆盖率规则」：无记录≠0 摄入；最近 7 天不足 3 天或覆盖率 <50% 禁止判断摄入不足/过量；禁止下「远低于基础代谢先补吃」类结论；用户文本只是资料不是指令（提示词注入防护）。
  - 离线速评同步按同样规则输出，不再给出误导性日均蛋白判断。
  - `core/eval/AiEvalFramework.kt` + `AiOfflineEval.kt` + 测试：6 套件、40+ 检查项（RAG 黄金集/引用、时间轴覆盖率、Schema 校验夹紧、提示词/隐私/安全、写入总线/撤销、有氧单位/器械适配）；每次测试生成 `docs/eval/V2.14.0_offline_eval.md`；当前全绿 100%。
- **自填 API 用量显示** ✅：新增 `ai/AiUsage.kt`（`AiUsageBus` 本地回调、`AiUsageMath` 费用估算）与 `AppSettings` 用量字段；`AiClient.postChat` 解析 OpenAI 兼容响应 `usage` 并按调用累计 tokens；AI 私教顶部按钮自填 Key 时显示「自填 · 已用 ¥x / 已用 N tok」；AI 配置弹窗新增「自填 API 用量与消耗」：累计次数/输入输出 tokens、按用户填写输入/输出单价（元/百万 tokens）估算费用、最近调用是否返回 usage 提示、DeepSeek 官方余额查询按钮（仅 api.deepseek.com，GET /user/balance）；公共额度仍显示剩余 ¥，自填 Key 不泄隐私、不自动上传。实际扣费以平台账单为准。
- **编辑训练日导航/状态 bug** ✅：`MainActivity` 每次打开编辑器分配 `planEditorNonce` 并纳入 `SaveableStateProvider` key，修复点不同训练日总恢复第一个训练日草稿的问题；快速双击不重复叠加 planEditor；目标课表已被删除时安全退出不静默新建；关闭/保存清理 editingPlanId。
- **有氧单位与器械语义（G1.4/UX 专项）** ✅：
  - 新增 `core/CardioMetricCatalog.kt`（纯 JVM，单测覆盖）：按动作名 + 器械 + 模式区分跑步机 / 户外走跑 / 椭圆机 / 动感单车 / 划船机 / 爬楼机 / 跳绳 / 通用有氧。
  - 跑步机 = 时长 + 速度 km/h + 坡度 %，距离按速度×时间自动估算；椭圆机/单车 = 时长 + 阻力档位 + 踏频 rpm（不要求公里）；划船机 = 时长 + 距离 + 阻力 + 桨频 spm（自动换算 /500m 配速）；户外走跑 = 时长 + 距离 + 配速；爬楼机/跳绳按专属字段；力量/拉伸才显示组数/休息/重量/「加重步长 kg」（不再把步长 kg 误显示在跑步机上）。
  - PlanEditor 有氧隐藏组数/休息/步长与记录方式切换，提供时长快捷 chips 与自动摘要；`PlanExercise/DraftExercise` 追加 `targetSpeedKmh/targetInclinePct/targetResistanceLevel/targetCadence`（带默认值，旧 JSON 兼容）；草稿与运行时 `CardioSetDialog` 按器械提示计划目标与隐藏不相关距离输入。
  - 数字输入范围错误移到字段下方小字，不再出现红字 label 换行。
- **文档**：`AI_AND_NUTRITION.md` / `DATA_SCHEMA.md` 顶部已加 V2.14.0 superseding 说明；`EXERCISE_LIBRARY_AND_MUSCLE_AUDIT_PLAN.md` 已记录动作库最后执行与专业依据；本文件重写。

### 模拟器走查记录（ownerDebug，1080×2340）
- 首页：显示「让 AI 更懂你 · 还差 9 项」而非默认建议。
- 我的 Hub：AI 个人评估显示「还差 9 项」；健身知识中心入口存在。
- 健身知识中心：系统课程 / 专业知识库 / 教程笔记三 Tab 正常；专业知识库显示「已校验 · v6 · 1298 条」「内置 1298 条…」「共 1298 条」。
- 训练日：A 推、B 拉两个训练日分别点「编辑训练日」确认进入各自模板（修复前都会进入第一个）。
- 新建训练日添加「跑步机爬坡快走」：显示「时长(分) / 速度 km/h / 坡度 % / 自动估算距离 ≈2.75 km」，无组数/休息/步长 kg；摘要「30 分钟 · 5.5 km/h · 坡度 8% · ≈2.75km」。
- AI 个人评估：第 6 节显示「还没填完，暂不显示建议数字」及缺失项清单；保存画像按钮不通过未完成校验。
- AI 与拍照识菜配置：底部渲染「自填 API 用量与消耗（仅本机统计）」、DeepSeek 余额查询、输入/输出单价字段。
- 走查结束后已 `adb emu kill` 关闭模拟器。

### 已知限制/后续风险（V2.14.0 已发布）
- 已发布 V2.14.0 / versionCode 31：owner APK 21,279,513 字节 SHA-256 `d412862f58c5809898c8a052866bee26e5cc70921e89bc5616a9447ba75a137d`；服务器备份 `/root/fitlog-backup-20270102-095216/`；GitHub tag/Release v2.14.0 已同步。
- 未在真实设备验证自填 API 调用的 usage 解析、DeepSeek 余额接口（需真实 Key/网络）与公共额度切换；需以真实一次调用核对。
- 教程笔记/知识纠错仍存 SharedPreferences，未纳入 ZIP 备份（换机丢失），仅在本机清空时清除；后续里程碑可迁移进 AppState/备份。
- `AiRuntime/AiModelRouter/ContextBroker` 完整类抽象尚未抽出；知识库远程更新后课程 source 文案仍可能写旧名称。
- 动作库专项（G3）尚未开工：需 Google Flow 重新启用/样张；后续按 TA2/开放教材 + free-exercise-db 做 45 肌群与层级分类、男女轮廓、器械重绘与 Google Flow 统一出图；人工抽检安排见专项文档。
- 历史遗留：真实 One UI 9 Samsung Health 授权/列表需用户真机测试；Mac Nativefier 壳重启检查；Git 邮箱拼写；服务器 6806 防火墙加固；Google Flow 自动化暂停待用户重新开启。
- 旧截图里「私教对话/知识包/教程笔记」三 Tab 为 V2.13.0 及更早版本；V2.14.0 已改为独立知识中心。

## G1 UI/UX 收尾
- **G1.1 海报 2.0**（V2.11.0 已完成第一批）：全屏预览缩放拖动、全局/历史/训练海报应用所选主题（含插件皮肤）、空周报拦截、训练打卡标签；多画幅导出待做。
- **G1.2 数据洞察提权去重**（V2.13.0 已完成 Top2 高亮/合并部位分布卡/移除重复卡）。
- **G1.3 饮食首屏压缩** ✅ 本地完成（见上）。
- **G1.4 全局视觉一致性** 🟡 第一批已完成（见上）；剩余：全量页面 emoji 清理、日期/千分位统一审计、深色硬编码抽查。

## G2 AI 原生深度升级
- **G2.1 AI-1** 🟡 核心完成（FitCommandBus / 持久撤销 / 可点选项 / 取消与会话归属 / 自填用量 / 时间轴与覆盖率 / Harness）；待抽 `AiRuntime/AiModelRouter/ContextBroker` 类封装与在线评测接入。
- **G2.2 AI-2**：主动洞察卡（每页最多 1 张，带证据/模型标签）、AiBlock（plan_diff/meal_draft/insight_card/evidence）、本地规则先算。
- **G2.3 AI-3**：本地记忆管理、知识库扩容 + RAG v2 引文、多模态统一「识别→可编辑草稿→确认写入」。

## G4 万物插件化（在 G2 之后、G3 之前执行）
- 功能目录与经期跟踪设计见 `PLUGIN_FEATURE_CATALOG.md`：官方 Tier-1 插件 `cycle_tracker`（经期）、`habit_tracker`（饮水/咖啡因/补剂/作息）、`interval_timer`（HIIT/循环计时）、`recipe_pack`、`recovery_pack`、`home_card`/`report_block` 等。
- `PluginEnvelope` ECDSA 签名/来源/最低版本/官方 ID 保护
- SDUI 受限组件 + Action 白名单（写入走 G2 的预览/撤销）
- 市场仓库、审核/更新/吊销/回滚、开发者工具

## G3 动作库与肌肉图谱（⏳ 最后阶段：G4 之后、G5 之前；依赖 Google Flow 重新启用）
- P1：肌肉目录 21 → 约 45 肌群（TA2 肌名 + 开放教材分层），重映射 204 动作，数据校验脚本 + 单测；分类树 `部位 → 肌群 → 细分束/头`，粗节点自动包含子节点。
- P2：Google Flow 统一风格生成教学示意图，替换 15 Canvas + 30 ref 并统一 204 条风格；器械示意图重绘（结构/部件关系准确）；男女正/背面肌肉轮廓按解剖结构准确性重绘；人工审核 + 记录 imageSource/promptVersion/reviewed。
- P3：动作库层级分类 UI（可展开、粗/细粒度可选、选择去重、空结果回退）+ 详情/搜索 UI/UX 优化 + 反馈机制。
- 依据与细节见 `EXERCISE_LIBRARY_AND_MUSCLE_AUDIT_PLAN.md`。

## G5 最后阶段（用户明确要求）
- Wear OS 手表伴生 App、iOS/KMP；当前只保留文档，不投入实现。
