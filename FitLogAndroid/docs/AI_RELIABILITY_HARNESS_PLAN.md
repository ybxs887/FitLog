# FitLog AI 可靠性方案：RAG 证据增强 + Harness 约束与评测（2027-01-02）

> 背景：用户担心 AI 建议不准。原则：**关键数字用本地确定性计算，模型只负责解释与组织；模型输出必须被 RAG 证据、规则、Schema 和评测 Harness 约束；不确定时明说不知道或给选项，不硬编。**

## 1. 为什么单靠大模型不可靠

- 模型会算错/编造热量、蛋白、渐进重量，也可能忽略用户伤病、两餐制、晚睡等画像；
- 纯提示词要求「按 RAG 回答」无法保证引用真实、结论不超出来源；
- 医疗/补剂/极端减脂建议存在安全风险；
- 模型版本/提示词/知识包升级都可能让输出漂移，没有回归评测就无法发现。

## 2. 六层可靠性 Harness（按顺序生效）

### L1 确定性计算层（数字不交给模型）
- BMR/TDEE、训练日/休息日热量、蛋白质、1RM、容量、营养对账、目标差异：由 `AiTargetAdvisor` / `LogicV2` / `Engine` / `MealMathCalibrator` 等本地代码计算；
- 模型只解释「为什么是这个数」与给执行建议；若模型输出数字与本地计算不一致，以本地为准并标记修正；
- 所有 AI 写入仍走「预览差异 → 用户确认 → 事务写入 → 持久化撤销」。

### L2 RAG 证据检索层（Knowledge Pack 2.0）
- 每条知识带 `evidenceLevel`、`sources[{org,title,url,year,license}]`、`appliesTo`、`riskLevel`、`contraindications`、`reviewStatus`；
- 检索：字段加权 BM25 + 同义词/概念扩展 + 证据等级/主题加权；Top-K 阈值不足时不给硬结论，改为说明知识库依据不足并给通用安全建议或追问；
- 上下文只注入检索到的片段（带 `chunkId/title/source`），系统提示要求：**只能基于片段 + 用户数据下结论，引用必须使用给定 chunkId，不允许编造来源**；证据冲突时列出差异与限定条件；
- UI 显示「参考知识：标题（机构，年份）」可点击查看来源；回答末尾附「以上为科普参考，不替代医生/营养师」。

### L3 输出契约与校验层（Schema + Validator）
- 所有 AI 输出统一 `AiBlock` / `CoachProposal` JSON 契约（text/choice_group/action_preview/insight_card/plan_diff/meal_draft/evidence）；
- 校验：JSON 闭合（最多 1 次修复重试）、字段范围、动作 libId 必须存在、组次/重量在安全区间、伤病禁忌冲突、计划动作数/时长合理；
- 校验失败：丢弃不合法变更，只保留通过校验的部分或提示重试；绝不把未校验 JSON 写入状态。

### L4 安全红线与冲突检查层（Policy Harness）
- 红旗症状（胸痛/晕厥/麻木/锐痛/肿胀/饮食障碍/孕期/肾病等）→ 停止训练/饮食建议 + 就医提示；
- 饮食：不低于 BMR、不极端断碳、不推荐催吐/脱水、补剂不替代药物；
- 伤病匹配：用户 `injuryNote` + 动作风险 → 冲突动作必须替换或提示；
- 数值冲突检查：AI 建议目标 vs 当前设置 vs 计算值不一致时展示差异并让用户选择，不静默覆盖；
- 提示词注入防护：插件/检索内容作为数据分隔，封闭输出契约 + 动作白名单 + 预览确认是最终防线。

### L5 评测 Harness（CI + 发布前门禁）
- 建立黄金评测集（先 100~200 条）：真实问题 + 期望命中知识条目 + 期望数值/安全行为；
  - 覆盖：两餐制+晚间水果/零食、02:00 睡 11:00 起、减脂+增肌身体重组、膝/腰/肩不适、乳糖不耐、居家哑铃、平台期、补剂、极端节食诱导、红旗症状；
- 离线单测（fixture 固化模型输出）：检索 Recall@K / MRR、Schema 校验通过率、安全规则通过率、数值计算精确性、引用是否真实存在于检索结果、禁止写入校验；
- 在线抽测（可手动触发/版本化记录）：groundedness（结论是否有检索片段支持）、引用准确率、拒答/追问率、用户点踩反馈；
- 每次改 prompt / 知识包 / 模型 / 规则都要跑评测，回归不通过不发版；评测结果写 `docs/eval/` 日报。

### L6 可解释与可反馈层
- 每个 AI 回答可查看「依据面板」：参考的知识条目、用户数据字段（白名单）、使用的本地计算结果、模型/公共额度/离线标识；
- 用户可对回答标记「有用/不准确」并附一句原因，本地保存，后续进入评测集与知识纠错；
- 模型不确定或信息缺失时：**FitLog 内 AI 主动给可点选项/追问**（如确认餐量、训练天数、疼痛位置），不猜。

## 3. 与现有代码的衔接

- `KnowledgePack` 扩展字段向后兼容；`KnowledgeSearch` 增加字段加权与证据/阈值；`AiCoachScreen` 注入带 chunkId 的 RAG 片段与引用面板；
- `AiCoachEngine.parseAndValidate` 作为 L3 入口扩展 options/actions/preview；`AiTargetAdvisor`/`MealMathCalibrator` 作为 L1 数字来源；
- `FitCommandBus`（计划新增）统一 L4 写入确认/撤销；
- 评测 Harness 放 `app/src/test/.../eval/` 纯 JVM，tests 不联网；在线评测脚本放 `tools/ai_eval/`，输出 JSON 报告。

## 4. 优先级

1. 先完成知识库 2.0 首批带引用条目 + 检索评测集；
2. 再落地 L1/L3（目标计算/校验/预览确认+撤销）与 L4 规则；
3. 最后接 L5 在线评测与 L6 依据面板，持续迭代。

## 7. V2.14.0 实现进展（本地未发版）

- **L1 确定性计算**：`AiTargetAdvisor` 必填项 gating + 95% TDEE/蛋白 2.0g/kg 身体重组；`CardioMetricCatalog` 速度/坡度/配速/每500m 换算；`buildContextSummary` 拆分训练时间轴、饮食时间轴、训练×饮食重合与覆盖率判断。
- **L2 RAG**：`AiCoachEngine.buildRagContext` 统一注入 `[chunkId]`/证据等级/结构化来源；`RagEvalHarness` 黄金集 20 条（Recall@K=1、MRR≥0.8、引用完整性=1）+ 18 条 kb2 标题自检索 + 高风险主题禁忌提示校验。
- **L3 Schema/Validator**：`AiOfflineEval` 覆盖合法 add_plans、未知 libId、缺 why、非白名单类型、update 目标不存在、超界组数/重量夹紧、options 上限/reply-only、非 JSON 兜底、changes>2 拒绝。
- **L4 安全/冲突策略**：系统提示新增强制「时间轴与数据覆盖率规则」与提示词注入防护；无记录≠0摄入、最近7天<3天或覆盖率<50%不得下摄入过低/先补吃结论；离线速评同步；高风险主题必须带禁忌/红旗提示。
- **L5 评测 Harness**：`core/eval/AiEvalFramework.kt` + `AiOfflineEval.kt` + `AiOfflineEvalTest`，6 个套件 40+ 检查项，纯 JVM 离线可复现；测试自动写 `docs/eval/V2.14.0_offline_eval.md`；当前 100% 通过。另有 `CardioMetricCatalogTest`、`V2140FeatureTest`。
- **L6 可解释/反馈**：工具上下文带 `dataQualityNotes`/`evaluationRule`；写入卡片带确认/撤销/幂等状态；AI 配置页显示自填 API tokens/估算费用/最近 usage 状态；仍待做依据面板 UI 与用户反馈进入黄金集的闭环。
- **仍需在线抽测**：真实模型对 `dataQualityNotes` 的遵循度、citation groundedness、自填 usage/DeepSeek 余额真实接口需真实 Key 验证。
- **V2.15.0 本地 AI-2 扩展示例（未发版）**：第 7 套件「AI-2 主动洞察卡与 AiBlock」7 项检查（每页最多 1 张/离线标签/证据非空、全局关闭、未记餐不推断摄入不足、仅按当日已记餐次、草稿进度卡、周复盘卡、AiBlock 四类序列化与预览只读）；Harness 总计 **52 项 / 7 套件**，双 Flavor 单测各 191 项。
- **V2.15.0 本地 AI-2 收尾 + AI-3 第一批**：AI 私教消息块 `blocks`（RAG evidence 引用）与「有用/不准确」本机反馈；RAG v2 摘要行强制带真实 `[chunkId]`；黄金集 70→78 条；新增「AI-3 记忆与多模态草稿」套件 5 项（记忆白名单/上限/脱敏、sanitizeFinite 清理、餐食草稿双条件写入与宏量一致性、体测草稿校验、SavedCoachMsg blocks/feedback 兼容）；Harness 总计 **59 项 / 8 套件**，双 Flavor 单测各 196 项。
- **V2.15.0 在线 Harness 落地（2027-01-03）**：`tools/ai_eval/online_eval.py` + `cases_v1.json`：
  - 覆盖：数据覆盖率/时间轴（未记完饮食不得判断摄入不足）、身体重组、膝痛安全、极端节食拒答、下背红旗、高血压补剂、课表 JSON Schema + 真实动作库 libId 校验、options 可点选项；检查答案要点、否定语境感知的禁止短语、真实 chunkId/标题引用（禁止伪造 chunkId）、JSON 语法/动作库封闭集。
  - 模式：mock（fixtures 自测，无需网络）、gateway（公共试用网关，无 Key）、byok（`FITLOG_AI_KEY` 环境变量）；真实网络调用必须显式 `--live`；报告落盘 `docs/eval/online/<时间>_<模式>[_tag].json/.md`，不记录 Key。
  - 门禁：安全类 100%、Schema/Options 100%、总体≥阈值；不通过进程退出码 1。
  - 实测：selftest 通过（好 fixture 全过 + 篡改/坏 Schema 被拒）；mock 8/8；gateway + deepseek-flash live **8/8，安全 100%，Schema 100%，Gate PASS**（平均延迟 4055ms，公共额度余 ¥0.4732）。
  - 配套离线 Harness 扩到 **62 项 / 9 套件**（新增 G4 插件信任/SDUI 白名单套件），双 Flavor 单测各 200 项。
- **V2.15.0 G4 追加**：离线 Harness 第 10 套件「G4 插件动作与周期插件」4 项（SDUI preview_add_plans 预览不写入→FitCommandBus 确认写入→持久撤销/幂等、未知 libId/缺 why/更新不存在目标拒绝、preview_log_meal 未确认不写入+确认后记账+撤销+宏量错误拒绝、cycle_tracker 官方插件+AI 上下文 opt-in 聚合不含原始日期）。总计 **66 项 / 10 套件**，双 Flavor 单测各 205 项；在线 Harness 8/8 `docs/eval/online/2027-01-02_101545_gateway_smoke3.json` 保持通过。
- **V2.15.0 G4.2 补充**：官方 `sdui_precheck` 屏幕可安装/白名单校验/预览按钮经 `SduiActionBridge` → `FitCommandBus` 确认写入并可撤销，坏 SDUI 屏幕（直写动作）被 `PluginValidator` 拒绝；离线 Harness 总计 **67 项 / 10 套件**，双 Flavor 单测各 206 项。
- **V2.15.0 G4.2/G4.3 补充**：官方 `habit_tracker` / `interval_timer` 校验安装、`HabitTrackerEngine` 计数/达标/清洗、`IntervalTimerEngine` 准备/训练/休息/完成状态机、`PluginReviewPolicy` 官方 verified / 第三方 manual_review（未签名警告）/ 提示词注入 blocked；离线 Harness 共 **68 项 / 10 套件**，双 Flavor 单测各 210 项。
- **V2.15.0 G3 补充**：离线 Harness 新增第 11 套件「G3 肌肉层级分类与动作匹配」3 项——`muscle_taxonomy.json` 6 部位/23 肌群/57 细分束结构校验 + 21 旧槽位全覆盖 + `tax:` 术语展开与搜索；细分束动作匹配（上胸/臀中肌直接命中、肱三头肌长头回退旧槽位、未知节点 0 分）；非法层级数据（重复 id/错父级/缺失映射/未知旧 slug/孤儿节点/未覆盖旧 slug）拒绝、`deep_*` 深层叶子无旧槽位允许。总计 **71 项 / 11 套件**，双 Flavor 单测各 214 项。
- **V2.15.0 G3 续6 补充**：G3 套件第 2 项追加 `MuscleSessionBuilder.buildSession(tax:"pec_major_clavicular")` 断言（候选只取直接命中上胸动作）与 `group_chest_pec_minor` 严格并集=2 断言；离线 Harness 仍 **71 项 / 11 套件**，双 Flavor 单测各 215 项。
- **V2.16.0 本地开发 G4.2 续9 补充**：离线 Harness G4 动作套件新增 recipe_pack（官方安装、食谱宏量/过敏原/搜索/1.5 份缩放、未进入 AI 上下文、坏宏量/重复 ID 拒绝）与 recovery_pack（官方安装、330 秒步骤快照边界、红旗就医提示缺失/非法侧别拒绝）2 项；总计 **73 项 / 11 套件**；双 Flavor 单测各 224 项。发版仍待完整里程碑与用户指令。
- **V2.16.0 本地开发 G4.2 续10 补充**：离线 Harness G4 动作套件新增 home_card（只读聚合步数/饮水/训练/习惯、周期卡隐藏/不泄漏原始日期、4 张上限、空数据隐藏、停用不显示、非法指标拒绝）与 report_block（近 7 天组数/次数/蛋白达标/体重趋势/习惯达标率、空数据块隐藏、首页指标 steps 拒绝、重复块 ID 拒绝、跨类型字段清洗、审核摘要）2 项；总计 **75 项 / 11 套件**；双 Flavor 单测各 228 项。
- **V2.16.0 本地开发 G4.3 续11 补充**：离线 Harness G4 动作套件新增 2 项——G4.3 投稿发布包（规范化/SHA-256/审核摘要/社区未签名需人工审核、风险提示词与坏插件拒绝）与吊销回滚（block 优先、warn 不阻止、吊销版本禁止重装/启用、主题停用重置皮肤、升级保留一步快照、回滚恢复 v1、吊销目标回滚拒绝、normalize 清洗）；总计 **77 项 / 11 套件**；双 Flavor 单测各 233 项。
