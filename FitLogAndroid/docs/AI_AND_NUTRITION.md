# AI 与营养架构（含 V2.14.0 更新）

> **V2.14.0 行为变更（以此为准，下文 V2.3~V2.13 历史段落中“add_plans 自动落库/自动加入/撤销新增”等描述已被取代）**：
> - AI 课表 `add_plans`、`update_plans`、`replace_plans` **全部不再自动写入**：先展示预览卡片 → 用户点确认 → 经 `FitCommandBus.apply` 单事务写入 → 写入 `AppState.lastAiUndo` 持久化撤销快照；顶部「一键撤销」跨页面/重启保留。
> - 手动改课表、开始训练（draft 变化）、恢复/合并备份、导入/恢复默认/插件写课表都会使旧撤销失效，避免覆盖用户后续修改；显式撤销后同一卡片可重新确认应用；已应用 key 持久化在 `SavedCoachMsg.appliedChangeKeys`（最多 8 条/消息）与 `AppState.appliedAiKeys`（全局 200 条用于幂等）。
> - AI 可在回答 JSON 里返回 `options`（最多 4 个可点选项，`kind="reply"`），点击只发送下一条消息，不直接写入任何数据。
> - 知识库与教程笔记已从 AI 私教页移出，统一并入「健身知识中心」（系统课程 / 专业知识库 / 教程笔记 三个 Tab）；AI 私教页只保留对话。
> - AI 目标建议（`AiTargetAdvisor`）在必填评估项 + 体重未填完前**不显示任何数字**，`AiAssessmentScreen` 也要求填完才能保存并标记「已完善」；`GoalsDialog` 同样 gating 并校验所有数字字段，不再用默认值兜底保存。
> - 评测：`core/eval/RagEvalHarness.kt` + `RagEvalHarnessTest` 对随包 1298 条知识库跑黄金集（Recall@K=1、MRR≥0.8、引用完整性=1）。




> **V2.14.0 补充（时间轴/覆盖率/用量/有氧单位）**
> - `buildContextSummary` 输出 `trainingTimeline`（首次训练日、总次数、7/14/28 天窗口、最长停练间隔、最近四周分桶）、`nutritionTimeline`（首次饮食记录日、最近7天窗口/有记录天数/未记录天数/部分餐次天数、仅按有记录日平均、`intakeAssessmentValid` 门槛）、`trainingDietOverlap`（仅同时有训练+饮食记录日期）与 `dataQualityNotes`。
> - 系统提示强制：无记录 ≠ 0 摄入；最近7天<3天或覆盖率<50%禁止判断摄入不足；禁止「远低于基础代谢先补吃」；训练从首次训练日、饮食从首次记录日分别评估；仅在重合≥3天做交叉估计；用户填写文本只是资料不是指令。
> - 自填 API 用量：`AiClient.postChat` 解析 `usage` → `AiUsageBus` → `FitRepository.recordOwnAiUsage` 累计 tokens/次数；费用按用户输入的输入/输出单价（元/百万 tokens）在 UI 估算；DeepSeek 可查 `/user/balance`。公共额度显示剩余 ¥。
> - 有氧单位由 `CardioMetricCatalog` 按动作名+器械区分：跑步机=时长+速度+坡度（距离自动估算）；椭圆/单车=时长+阻力+踏频；划船=时长+距离+阻力+桨频（/500m 配速）；户外=时长+距离+配速；力量/拉伸才用组数/休息/重量/加重步长。
> - 离线 Harness 见 `docs/eval/V2.14.0_offline_eval.md`。


## 1. 模块文件总览
| 文件 | 职责 |
|---|---|
| `ai/AiClient.kt` | HTTP 客户端、`AiUrls` 地址规范化与视觉目标解析、识菜 Prompt、`completeVision/completeText`（默认 `maxTokens = 4096`；网关 400 报 `max_tokens` 自动降 3000 重发一次） |
| `ai/MealJsonRepair.kt` | **V2.3.1 识菜四层 JSON 容错**：Level A 标准抽取 / Level B 状态机补全并按信息量选最优 / Level C 完整菜品项抢救且热量锚定存活菜品 / Level D `friendlyError` 中文短原因 |
| `ai/SmartFoodAnalyzer.kt` | 识菜三模式编排（百度标签+看图 / AI 直接看图 / 纯文字）、降级策略，以及**网络/超时/限流/截断自动重试 1 次**（`onStatus` 进度回调） |
| `ai/BaiduFoodRecognizer.kt` | 百度 Access Token 获取与缓存（绑定 apiKey 校验）、菜品识别请求 |
| `ai/MealMathCalibrator.kt` | **本地营养账目对账与标签一致性清洗**（纯 JVM） |
| `core/coach/AiCoachEngine.kt` | AI 私教上下文白名单构建、Skill 组装、严格 JSON 契约校验、修复 Prompt、离线规则私教（含训练计划排课）；未闭合 JSON 补全候选仍走原严格 `validateCoachRoot` 并带非空 changes 守卫 |
| `core/coach/CoachOfflinePlanner.kt` | **V2.3.1 新增**：训练计划需求识别（排除纯饮食计划）、用真实动作库生成 1~4 套完整 `WorkoutPlan`、`prepareAutoAddPlans` 名称去重与全新 `ai_coach_*` id、`coachJsonCompletionCandidates` 私教 JSON 补全候选 |
| `core/coach/CoachHistoryStore.kt` | 私教会话本地持久化（`ai_coach_history.json` 原子写）；`SavedCoachMsg.autoAddedPlanIds/retryQuestion`、`updateCurrentMessage`、`statusNote` |
| `app/src/main/assets/ai_coach_skill.md` | AI 私教固定 Skill 系统提示词（**V2.3.1 升至 v2.1**：新建计划优先 `add_plans`、最多 1 change/4 套课表、防截断闭合约束） |
| `ui/nutrition/FoodAiAnalyzerPanel.kt` | 识菜面板、拍照/相册选择、`MealAnalysisCard` 结果卡、补充克数重算回调；失败时保留照片与说明并显示友好原因；**V2.3.2** 新增 `MealAnalysis.toMealAiDetail(engineLabel)`（带长度/数量上限）与 `MealAiDetail.toMealAnalysis(...)` 供存档回看，`onResult(analysis, photos, engineLabel)` 透传引擎标签 |
| `ui/coach/AiCoachScreen.kt` | AI 私教全屏/悬浮界面（对话、知情同意、`add_plans` 自动落库、直接开练、撤销新增、在线重试、应用与撤销）与「教程提炼知识库」Tab |
| `ui/diet/MealDetailDialog.kt` | 餐食详情：**V2.3.2** 在备注下方展示「识图营养分析（已随记录存档）」`MealAnalysisCard`（总量取账本当前值、明细来自 `MealItem.aiDetail`），缩略图可点开全屏看图；旧餐食 `aiDetail == null` 不渲染分析卡 |
| `ui/common/UiV2.kt` | **V2.3.2** 新增 `PhotoViewerDialog` / `ZoomableStoredPhoto` / `clampPhotoOffset`：全屏看图（黑底、`HorizontalPager`、双指捏合 1×~5×、双击 1×↔2.5×、放大后拖动并按 `PhotoStorage.photoAspectRatio` 真实比例夹紧、1× 可翻页）；`PhotoCollageGrid` 统一接入 |

## 2. 网络协议与 URL 规范化（`AiUrls.normalizeChatUrl`）
采用 **OpenAI Chat Completions 兼容协议**（`POST` JSON：`{"model": ..., "messages":[...], "temperature":0.2, "max_tokens":...}`，请求头 `Authorization: Bearer <key>`）。
`normalizeChatUrl` 规则：
- 自动补 `https://` 前缀（若用户未写协议头）；去掉末尾 `/`；
- 以 `/chat/completions` 结尾原样返回；
- 含 `api.deepseek.com` 或以 `/v1`、`/v4`、`/v数字`、`/v数字beta`、`/openai` 结尾 → 末尾追加 `/chat/completions`；
- 其它裸域名/路径 → 追加 `/v1/chat/completions`。

> ⚠️ 给国内中转/自建网关配置时，如果对方的完整路径不是以上形式，请让用户直接填完整 `.../chat/completions` 地址。

## 3. 视觉接口解析与跨域 Key 隔离（两个函数别搞混！）
安全底线：**绝不把 A 平台的 Key 发到 B 平台的域名上**。判断是否同域同时比较 `scheme`、`host`、`port`（未写端口时 https=443、http=80）。

| 函数 | 行为 | 调用方 |
|---|---|---|
| `AiUrls.resolveVisionTarget(settings)` | **严格专用视觉接口解析**：用 `aiVisionUrl`/`aiVisionModel` 与 `aiVisionKey`；仅当视觉接口与主接口**严格同域**且 `aiVisionKey` 为空时才允许复用 `aiKey`；跨域无专用 Key 直接抛 `IllegalStateException`。绝不回退主接口。 | 旧的纯专用视觉检查路径（有独立安全单测 `visionKey_crossDomainNeverReusesMainKey` 守护，**不要随意改它的语义**） |
| `AiUrls.resolveMealVisionTarget(settings)` | **识菜看图通道解析（推荐业务调用）**：当 `visionChannel != "dedicated"` 时，若主接口 `aiUrl`、`aiModel`、`aiKey` 齐全，**直接返回主接口三元组 `(aiUrl, aiModel, aiKey)`**（让支持看图的主模型如用户配置的 `deepseek-flash` 直接看图）；若 `visionChannel == "dedicated"` 或 `"auto"` 但主模型不全，则委托 `resolveVisionTarget`。 | `AiClient.completeVision`、识菜面板视觉模型名显示 |

`AppSettings.visionChannel` 三值：
- `"main"`（**默认**）：主模型看图。若主 Key 缺失，抛明确中文提示让用户去填主模型。
- `"auto"`：主模型优先；主 Key 缺失时回退 `resolveVisionTarget`。
- `"dedicated"`：强制专用视觉模型（此时面板展开视觉模型预设列表，如智谱免费 `glm-4v-flash`、阿里 `qwen-vl-plus` 等）。

**本地不再拦截 DeepSeek 域名传图**：旧版 `postChat` 里 `deepseek.com 且非 vl 模型直接 throw` 的限制已删除。现在只要 `imageBase64 != null`，`postChat` 就按标准 OpenAI 多模态格式发送 `content: [{"type":"text",...},{"type":"image_url","image_url":{"url":"data:image/jpeg;base64,..."}}]`。**若模型本身不支持图片，由接口方返回 HTTP 错误**，代码捕获处理而不是本地武断拦截。

## 4. 拍照识菜三模式流程（`SmartFoodAnalyzer.analyze`）
入口参数：`settings, profile, latestWeightKg, latestVisceral, latestWaterKg, proteinTargetG, description, photoBase64, promptAddition`（插件 AI 风格片段，运行时 `.take(600)` 再截断）。

### 4.1 `vision_llm`（AI 直接看图，全新装默认）
- 调 `runVisionPipeline` → `ai.completeVision`（内部用 `resolveMealVisionTarget`）；
- 若有 `description` 拼入补充克数/吃剩说明；无描述按一人份正常餐提示，并提醒盖饭类不要拆成多菜重复计饭克数。

### 4.2 `baidu_plus_llm`（百度标签参考 + AI 亲眼看图）
1. 若填了百度 Key/Secret：调百度菜品识别拿候选列表 `List<DishCandidate>`（含 `name`、`probability`、`kcalPer100g`）。
2. 过滤置信度 `< 0.2` 的噪声候选（全低则取前 2 个），拼成候选说明文本 `candText`，记录最高置信度 `maxProb`。
3. 组装 `sharedRules` Prompt（关键：明确告诉模型「分类标签最高置信度只有 X%，**经常把杂粮饭+红薯+鸡蛋+肉+蔬菜错认成蔬菜沙拉等单一标签**」，要求**以亲眼看到的照片为准逐项列出主食、肉蛋蛋白、蔬菜酱汁**，去重防重复计饭，用户补充文字最高优先）。
4. **优先走 `ai.completeVision` 把照片连同参考标签发给视觉/主模型看图** → `engineLabel = "百度标签参考 + <实际模型> 亲眼看图"`。
5. **降级条件严格控制**：只有当捕获异常的消息包含 `image / 图片 / multimodal / 400 / 404 / 不支持`（即接口明确拒绝图片）时才退回纯文字 `completeText` 盲猜，且强制在 warnings 首条加 `"接口未接收照片，分量为盲猜，请务必核对克数"`，`engineLabel` 明示「纯文字盲估（未看照片）」。其它错误（401 Key 错、超时断网等）**原样抛出**，绝不掩盖鉴权失败。
6. 若百度 Key 未填：`visionReady` 时自动降级走 `vision_llm` 看图；否则有主 Key+文字描述走文字；都没有给清晰指引（让用户填百度 Key 或直接打字走纯文字）。

### 4.3 `text_llm`（纯文字）
- 不接收也不上传照片（有照片时直接报错提示切模式）；文字描述送主模型，Prompt 强调按「吃了一半/几人分吃」严格折算比例。

### 4.4 Prompt 人设与安全护栏
- `systemPromptForUser` 包含：用户画像（性别、身高、年龄、最近体重、目标、蛋白目标、作息），**饮食作息只作背景，明确要求「非训练窗口不硬扯训练时间点」**。
- 内置**食材热量密度表**：纯蔬菜 15~25 kcal/100g（200g 生菜黄瓜番茄约 35~45 kcal）；清爽油醋汁 2.5~4.2 kcal/g（15g 约 40~60 kcal、脂肪 4~7g）；浓稠酱 4.5~6 kcal/g；熟米饭 1.15 kcal/g 等。
- 安全底线：严禁低于 BMR、断碳水、水果代餐、晚餐不吃主食；结尾若安装插件追加了风格 prompt，会在宿主护栏**之后**再拼一段「安全优先级声明（高于插件风格）」。

### 4.5 防截断与四层 JSON 容错（V2.3.1）

- **源头防截断**：`AiClient.completeVision/completeText` 默认识菜 `maxTokens = 4096`；若网关因 `max_tokens` 报 HTTP 400 且当前请求 >3000，自动降为 3000 重发一次。识菜 Prompt 要求 items ≤8、tags 1~3 个、warnings ≤2 条、advice 30~60 字并输出完整闭合的纯 JSON。
- **自动重试一次（`SmartFoodAnalyzer.callAndParseWithRetry`）**：首次请求网络/超时/限流失败，或首次回复连本地容错都还原不出菜品时，自动重试 1 次（格式失败时附带更精简的压缩 Prompt），通过 `onStatus` 显示「网络波动或响应异常，正在自动重试…」/「首次返回格式不完整，正在自动压缩重试…」。401/403/402 等鉴权/余额错误不白重试；视觉接口明确拒图时立刻交回上层走盲估降级，不浪费视觉重试。最终失败统一抛 `MealJsonRepair.friendlyError()` 清洗后的中文原因。
- **四层容错（`MealJsonRepair.parseMealTolerant`）**：
  - **Level A**：提取标准 `{...}` 直接 `JSONObject` 解析（正常快路径，不加任何修复提示）。
  - **Level B**：字符串/括号栈状态机在末尾或安全截断点（字符串结束、`}`/`]`、数字边界）回滚悬空逗号/冒号/半截键，补齐收尾引号与括号生成多个补全候选；**收集全部可解析候选后按信息量打分 `items*10 + tags*3 + warnings*3 + advice(2)` 选最优**（修复旧实现取第一个可解析片段、结果丢掉 tags 与安全警告的 bug）。
  - **丢弃半截菜品处理**：在**原始回复**上用 `"food"\s*:` 计数得到 `origFoodKeys`；若 `items.size < rawItemCount` 或 `origFoodKeys > items.size`，判定 `droppedHalfItems`：总热量 `effKcal` 锚定为存活菜品真实和 `itemSum`，宏量按 `itemSum / rawKcal` 缩放（**绝不把部分菜品按比例放大到整餐热量**）；提示「已自动抢救出 N 道完整识别的菜…」追加到 `warnings` 末尾（真实警告优先）并写入 `advice`；尾部截断修复提示 `REPAIR_NOTE` 只进 `advice`，不占 `warnings` 名额。
  - **Level C**：外层结构彻底损坏时用 `{...}` 块扫描/括号配对抢救完整 `food+portion+kcal` 菜品项，热量按抢救出的真实菜品求和（宏量按估算比例回填，不放大到整餐热量），修复说明写入 `advice`，原回复真实 `warnings` 保留前 2 条。
  - **Level D**：`friendlyError(rawMsg)` 把英文 `org.json` 异常（`Unterminated object at character...`）或一屏原始 JSON 清洗为简短中文原因（401/403 Key 无效、402 余额不足、429 限流、5xx 繁忙、400/404 图片被拒、超时、DNS/网络等）。
- **UI 失败兜底**：`FoodAiAnalyzerPanel` 失败时保留照片与补充说明，只展示「这次没识别成功（照片和补充说明已保留，可直接重试）」+ 简短中文原因；用户点「开始智能识菜」即可重试，界面绝不出现原始 JSON 或英文 `org.json` 异常。

### 4.6 识图结果存档与餐食详情回看（V2.3.2）
- **保存内容**：识菜/打卡保存时把 `MealAnalysis` 压成 `MealAiDetail(score, engineLabel, items, tags, warnings, advice)`：`items` 为每道菜的 `MealAiItem(food, portion, kcal)`；`engineLabel` 沿用识菜时实际通道标签（如「主模型 deepseek-chat 看图分析」，UI 不写死品牌配置，只用「主模型」）。保存前由 `toMealAiDetail(engineLabel)` 做字段上限裁剪（engineLabel ≤120、items ≤12 且 food ≤80/portion ≤60、tags ≤10 每条 ≤40、warnings ≤8 每条 ≤240、advice ≤800）。
- **写入位置**：`FitRepository.addMealWithPhotos(..., aiDetail)` → `MealItem.aiDetail`；`FitRepository.addCheckIn(item, ..., mealAiDetail)` → `CheckInItem.aiDetail`（`type == "meal"`），同步到饮食账本时同一快照也写入对应餐食。`MealItem.aiDetail` / `CheckInItem.aiDetail` 都在 data class 末尾、默认 `null`，旧 JSON 反序列化为 `null`。
- **展示位置**：`MealDetailDialog`（饮食页与日历/汇报历史存档共用）与 `CheckInScreen` 饮食打卡复用 `MealAnalysisCard(showMacros = false, showTitle = false)` 展示「识图营养分析（已随记录存档）」：评分徽章、每道菜分量与热量、营养标签、注意事项、营养师建议、免责声明。**卡片总量（热量/三大营养素）使用餐食记录当前账本值**（`toMealAnalysis(name, kcal, proteinG, carbG, fatG)`），分项明细来自快照；用户编辑餐食后 `meal.copy(...)` 保留 `aiDetail`，旧记录 `aiDetail == null` 保持旧渲染不变。
- **看图**：`MealDetailDialog` 照片缩略图可点开 `PhotoViewerDialog` 全屏放大（双指缩放、双击放大/还原、放大后拖动平移、1× 左右滑动翻页、右上角关闭）；识菜/打卡的 `PhotoCollageGrid` 复用同一查看器。

## 5. 本地营养对账与标签清洗（`MealMathCalibrator.reconcile`）
所有走 `AiClient.parseMealJson` 的结果自动过该校准器（纯 JVM、零网络）：
1. 非有限数清零夹紧；若 `kcal<=0`，优先用 `items` 热量总和，无 items 则用 `4P+4C+9F` 回填总热量。
2. **分项和 = 总热量**：当 `items` 热量和与 `kcal` 差值 >1 kcal 时，按比例缩放各项热量并用**最大余数法**分配整数舍入余数，保证 `items.sumOf { it.kcal } == kcal.roundToInt()` **精确相等**。
3. **宏量折算热量 ≈ 总热量**：当 `|4P+4C+9F - kcal| > max(18, kcal*0.11)` 时，按比例缩放 P/C/F 整数克数后，在 `dp∈[-4..4], dc∈[-6..6], df∈[-3..3]` 邻域内暴力搜一组非负整数克数使折算热量误差最小（通常收敛到几 kcal 内）。
4. **标签一致性清洗（`cleanTags`）**：
   - 无全谷/豆类词且碳水 `<35g` 时删除含「高纤维」标签；
   - 蛋白 `<20g` 删除「高蛋白/蛋白充足」；
   - `score < 68` 时删除「高纤维/营养均衡/充足/神器」等夸赞词并只保留最多 2 个中性标签；清空时给中性兜底标签（如「含蔬菜」「参考估算」）。
5. **评分不在本地篡改**：尊重模型打的 `score`（夹紧 20~100）。UI 按分数渲染徽章：`>=80` 绿色「较优」、`65~79` 中性、` <65` 琥珀「需调整」，`<65` 时标签不用绿底 `✓` 而用中性圆点 `•`——彻底消除「55 分却一排绿勾」的矛盾视觉。

6. **与截断修复的相互约束（V2.3.1）**：`reconcile` 在 `items` 热量和与 `kcal` 差值 >1 时强制按比例重算各项热量精确凑总 kcal，且 `warnings` 只保留模型警告前 2 条 + 估算免责声明；所以 `MealJsonRepair` 部分抢救时必须把 `effKcal` 锚定存活菜品和，抢救/修复说明只放 `advice` 或 `warnings` 末尾，不能挤掉真实安全警告，也不能把部分菜品放大成整餐热量。

UI 交互特点：
- 结果卡下方紧挨 **「分量猜得不对？一句话纠正后自动重算」**：用户输入真实克数/纠错说明，通过 `refineRequest: Pair<String, Int>` 传给 `FoodAiAnalyzerPanel`，内部把「用户纠正真实分量（以此为准严格重算）：...」拼到 `desc` 前并复用 `runAnalysis()`（**继续带原照片**，无需重选图）。
- 警告放在黄色圆角 `Surface` 内的 `Column` 里逐条 `Text` 换行显示，**不使用单行横向滚动胶囊**，再长的警告也不会被截断。
- **V2.3.2 可复用全屏看图 `PhotoViewerDialog`**（`ui/common/UiV2.kt`）：黑底 `Dialog(usePlatformDefaultWidth=false, decorFitsSystemWindows=false)` + `HorizontalPager`，顶栏页码与 44dp 关闭按钮、底部手势提示（3 键导航下额外 `.padding(bottom = 64.dp)`）；`ZoomableStoredPhoto` 用单个 `pointerInput` 状态机处理双指捏合（1×~5×）、双击（1×↔2.5×，以点按点为中心，距离 64dp / 超时 320ms）、放大后单指拖动；`clampPhotoOffset` 按 `PhotoStorage.photoAspectRatio` 的真实宽高比与 `ContentScale.Fit` 可见边界夹紧，1× 不消费单指事件以保留翻页，放大后 `userScrollEnabled = !zoomed`。

## 6. AI 私教助手架构与契约（`AiCoachEngine`）

### 6.1 完整工作流
```
用户点快捷卡/输入问题
  → 若 Key 为空或用户点「离线速评」：AiCoachEngine.offlineProposal（本机规则引擎，0 费用秒回）
       - CoachOfflinePlanner.isTrainingPlanRequest(question) 命中训练计划需求（排除纯饮食计划）时：
         用动作库真实动作生成 1~4 套完整 WorkoutPlan，返回 add_plans 方案
  → 若 Key 存在：
      检查 settings.aiCoachConsentHost == 当前接口 host（URI.host）
        不等 → 弹「发送数据给 AI 前请确认」知情同意弹窗 → 用户同意后持久化 host
      后台 IO 协程（busy=true）：
        ctx = buildContextSummary(state, catalog)      // 白名单 JSON
        libPrompt = buildExerciseCatalogPrompt(lib)    // 192 个动作 libId 清单
        sys = buildSystemPrompt(skillAssetText)        // assets/ai_coach_skill.md v2.1 + CROWD_KNOWLEDGE
        raw1 = chatWithNetRetry(sys, ctx + libPrompt + 问题)   // maxTokens=6000；400 报 max_tokens 降 3000；网络/超时/限流自动重试 1 次
        p1 = parseAndValidate(raw1, lib, existingPlans)        // JSON 未闭合先用 coachJsonCompletionCandidates 补全，仍走严格校验
        if (!p1.ok) {
            // 最多一轮修复，绝不无限循环
            raw2 = chatWithNetRetry(sys, buildRepairPrompt(p1.errors) + 上下文 + 上次错误输出)
            p2 = parseAndValidate(raw2, lib, existingPlans)
            proposal = p2.proposal ?: 降级展示说明卡（不执行任何变更）
        } else proposal = p1.proposal
      失败（401/403/402 或重试后仍失败）：错误气泡文案经 MealJsonRepair.friendlyError 清洗，带「↻ 重试刚才的问题」
  → UI 渲染分行加粗分析与方案卡：
      add_plans    → 自动 autoInsertAddPlans 追加到「训练 → 我的计划」（按课表名去重、全新 ai_coach_* id、
                     CUSTOM/isCustom/userModified；原课表与历史不动；消息持久化 autoAddedPlanIds）
                     方案卡顶部（理由下方、动作清单之前）：主按钮「直接开练第 1 课「…」→」（单套为「直接开练这套计划 →」）
                     + 每套标题旁「▶ 练这套」+「查看计划列表」+「撤销新增」
                     onStartPlanNow(pid) 复用 MainActivity.startSessionForPlan(pid)：
                       同一课表草稿保留进度；有未归档勾组先弹确认；否则直接进入训练开练页
                     onGoPlans() 回训练 tab 并切 trainSubTab=1（我的计划）
                     「撤销新增」只删除本次新增的 plan id 并清空该消息 autoAddedPlanIds（原计划/草稿/历史不动）
                     若历史消息没有 autoAddedPlanIds（兜底）仍保留手动「一键加入「我的计划」（新增，不动旧课表）」
      update_plans →「确认修改这一套课表（先看改动）」→ 弹「确认直接修改这套课表？」diff 预览 →「确认修改这套」
      replace_plans→「确认替换全部课表（保留历史）」→ 确认弹窗
  → applyCoachChange（手动 update/replace，以及兜底手动 add）：先存 undoSnapshot = 当前 plans
      add_plans    → repo.importPlans（自带 ID 去重、保护已勾组草稿）
      update_plans → 按 id 精准替换 plans 中那 1 套目标课表（保留原 id），其它模板与历史不动；当前草稿若 planId 匹配且无已勾组则同步新草稿，有已勾组则草稿原样保留
      replace_plans→ 生成全新 id（ai_plan_...）替换 plans；若有已勾组草稿则保留当前 draft
  → 手动 apply 后自动 listState.animateScrollToItem(0) 滚到顶部「一键撤销」绿条 → 点击后恢复快照 plans（历史训练永不修改）
```

#### 6.1.1 首屏训练证据面板与三步真实进度（V2.2 本轮调研反哺新增）
- **`CoachEvidenceBoard`（`ui/coach/AiCoachScreen.kt`）**：
  - 学自 openGym AI Coach 首屏“先看数据证据再对话”与 Keep 洞察卡，但**只在 `messages.isEmpty()`（尚未开始对话）时作为 LazyColumn 第一项渲染**——一旦用户发出任何问题，它自动消失，不占对话空间（反臃肿原则）。
  - 数据来自纯 JVM 函数 `TrainingInsights.buildCoachEvidence(state)`（本机实时计算，**绝不发网络请求、不花 Token**）：过滤 `fromSeed` 演示/基线数据，统计近 28 天训练次数与正式组数、代表力量动作（至少 2 个不同日期有重量训练，优先训练次数多、并列时取最新估算 1RM 较高的大重量动作而非小重量侧平举）的最新估算 1RM 与较首次涨幅 %、最新体测体重与对比变化（找 ≥7 天前的最近体测作为参照，标签写明对比日期）、近 7 天有记餐日的平均蛋白与目标区间、近 14 天推/拉/腿臀/核心正式组条形图与一句平衡洞察。
  - 缺失数据一律显示 `—` 或“记录后更新”，无训练时明写“不使用演示假数据”；配色严格使用设计系统对比对 `palette.buttonBg`（卡底）与 `palette.buttonText`（文字），半透明层用 `palette.buttonText.copy(alpha=0.10f)`，保证任意换肤（含彩色皮肤与插件皮肤）下文字对比度不翻车。
- **三步打勾进度卡（非假动画）**：由 `coachBusyStage`（`0`=汇总本地摘要，`1`=等待 AI 网络回复，`2`=本地契约安全校验）与 `coachBusyRepairing` 驱动：
  - `startRemoteJob` 把流程拆成多次 `withContext` 切换：先在 `Dispatchers.Default` 构建 `ctx/libPrompt/sys/userMsg` → 主线程置 `coachBusyStage=1` → `Dispatchers.IO` 发第 1 次 `chatText` → 主线程置 `coachBusyStage=2` 并在 `Dispatchers.Default` 跑 `parseAndValidate`；若未过校验则置 `coachBusyRepairing=true, coachBusyStage=1` 发起唯一一次修复 `chatText` → 再回阶段 2 校验。
  - UI 已完成步骤显示 `CheckCircle`，当前步骤显示小 `CircularProgressIndicator`，未开始步骤显示灰圆点；若处于修复中，第 2 步文案明确变为「首次回复格式未过校验，正在自动修复（仅 1 次）…」。绝无后台定时器模拟假进度。`finally` 中重置 `busy/stage/repairing`。

### 6.2 白名单上下文 `buildContextSummary`
发送给远程模型的 JSON 字段严格只有：
- `profile`：`gender`、`age`、`heightCm`、`goal`（**不含昵称**）；
- `recentBodyScans`（最多 8 次）：`date, weightKg, bodyFatPct, waistCm, skeletalMuscleKg`；
- `weightChangeVsPrevKg`；
- `recentWorkouts28d`（最多 24 次）：`date, name(课表名), durationMin, volumeKg, sets, topLifts(最多5个动作重量×次数摘要)`（**不含训练备注原文**）；
- `weeklyFrequencyLast4Weeks`、`pushVsPullSets28d`、`nutrition7d`（记录天数、平均热量、平均蛋白克数）、`targetKcal`、`targetProteinG`、`currentPlans`（前若干套课表的 `id`、`name`、`code`、`phase` 与 `exercisesDetail`（含 libId、组×次@kg 明细）及 `exercises` 简表——给模型真实课表 id 以便 `update_plans` 精准定位要改哪一套）。

**硬隐私规则（有单测守护）**：上下文绝不包含 `nickname`、任何 API Key（DeepSeek/百度/视觉）、照片文件名、提醒配置、位置信息。

### 6.3 AI 输出 JSON 契约与校验器 `parseAndValidate`
AI 回复可以先有自然语言，末尾给 ` ```json ` 块（`extractJsonObject` 会扫描平衡花括号，支持引号与转义）。结构见 `ai_coach_skill.md`：
- **V2.3.1 截断补全 + 严格校验守卫（防截断但不放水）**：`parseAndValidate` 标准抽取失败时，调用 `CoachOfflinePlanner.coachJsonCompletionCandidates(raw)` 从尾到头在安全截断点回滚并补齐引号/括号，生成候选逐个走**完全相同的 `validateCoachRoot`**。新增守卫 `intendedChangesNonEmpty = Regex("\"changes\"\s*:\s*\[\s*\{")`：原回复明显写了非空 `changes` 时，必须 `out.ok && proposal.changes.isNotEmpty()` 才算救活，补全出空 `changes=[]` 的空壳会被拒绝并进入修复轮/错误处理；幻觉 `libId` 仍 100% 被白名单拒绝。
- 顶层：`summary`（必填非空，截断 160 字）、`analysis`（截断 900 字）、`changes`（数组；校验器兼容上限 ≤2 项，v2.1 Skill 要求模型一次最多输出 1 个 change、`add_plans` 最多 4 套课表以防截断）、`nutritionTips`（≤4 条每条 ≤120 字）。
- 封闭变更类型：`ALLOWED_CHANGE_TYPES = {"add_plans", "replace_plans", "update_plans"}`。**其它任何类型（如 `delete_history`、`delete_all`、模型幻觉出的写历史类型）一律拒绝，没有 default 分支**。
- **`update_plans` 专属字段与 fail-closed 规则**：`CoachChange` 末尾新增 `targetPlanId: String = ""`（`parseAndValidate(raw, lib, existingPlans = ...)` 需要传入当前已有课表做解析）。显式非空 `targetPlanId` 必须**严格匹配现有课表真实 id**（支持模型误填但精确匹配时剥离引号处理，找不到即报错并提示用 `currentPlans` 的真实 id，**绝不回退按 `name` 去改名字相近的另一套课表**）；只有 `targetPlanId` 留空时才允许用与现有课表完全一致的 `name` 兜底定位，两者都无匹配直接拒绝。`update_plans` 每个变更 `plans` **必须恰好 1 套**（多套请拆成多个 change 但受总数 ≤2 限制）。解析成功后落库前仍由宿主把目标课表 `id` 写回 `newPlan`（保留原 `id/phase/code/originPluginId`，标记 `userModified=true`），保证 UI 确认按钮只会精准替换那一套原课表。
- **结构化分析与 diff 纯函数（有单测守护）**：
  - `structureAnalysisLines(raw)`：先去 `\r\n`、剥离 Markdown `**` 与反引号 `` ` ``；在 `①~⑫` 序号前强制断行（行首除外）；用带小数保护前瞻的 Regex 在 `。；` 或换行后的 `1.`/`2、` 等序号前断行（`1.5kg` 这类小数绝不拆开）；最后去空行、最多取 8 行、每行截 320 字。UI 对每行第一个 `：` 位置在 `1..22` 内的行做前缀加粗（`buildAnnotatedString`），实现「① 减量原因：正文」小标题加粗分行，不再挤成一大段。
  - `diffPlanLines(old, new)`：按 `libId`（空则名称）配对，输出 `− 移除：...`、`+ 新增：...`、`~ 调整：旧剂量 → 新剂量` 中文差异行，直接嵌在方案卡和最终确认弹窗里供用户拍板前核对。
- 必填 `why`：每个变更必须有非空 `why`（截断 240 字），无理由的方案拒绝。
- 动作映射：每项必须提供 `libId`（必须在 192 动作库内）或与库内精确匹配的 `name`；映射不到即报错，**绝不保留空动作或臆造动作**。采用库内动作的真实 `name`、`libId`、`pattern`、`restSec`、`trainingType` 等推导 `metricType`。
- 数值边界：课表每变更 1~4 套（总 `changes` ≤2）、每套动作 2~16 个、名称非空；组数 1~6；力量次数 1~50；时长 10~300 秒；有氧目标 5~90 分钟、距离 0.3~30km；重量 0~300kg；休息 15~300s。有氧强制 `sets=1` 并写 `targetMinutes/targetDistanceKm`。
- 只要存在任何 `errors` 就返回 `ok=false` 和中文错误列表供修复轮使用；`changes` 为 `[]`（纯答疑不改课表）是合法的。

### 6.3.1 会话持久化、悬浮唤出与连续上下文（本轮用户新需求落地）
- **持久化存储**：`CoachHistoryManager`（`core/coach/CoachHistoryStore.kt`）作为 `FitApplication.coachHistory` 全局单例，管理当前会话 `currentId` 与非空历史 `sessions`（按 `updatedAtMs` 降序）。所有界面读 `history.revision` StateFlow 派生 `messages`，写操作走 `history.appendMessage/startNewSession/openSession/deleteSession/clearAll`（**单向数据流，禁止再写回本地可变 `mutableStateListOf` 造成双源循环**）。磁盘写使用 IO 协程 + `Mutex` + 单调 `writeSeq` 跳过过期序号，写 `.tmp` 再 rename 原子替换。
- **悬浮窗共享运行态**：`history.busy / stage / repairing` 是共享的 `MutableStateFlow`，全屏路由 `"aiCoach"` 与悬浮窗宿主里的两个 `AiCoachScreen` 实例共享同一组进度与 `busy` 锁；悬浮窗最小化时 `MainActivity` 用 `Modifier.layout` 保持组合（不 place 子节点、0 尺寸、`alpha(0)`）并传 `isActive = false` 抑制弹窗窗口漏出，使进行中的网络协程和 `scope` 不中断。左上角返回图标在 `isFloating=true` 时为 `KeyboardArrowDown`（最小化而非销毁）。
- **历史会话删除确认与模型标签**：历史对话列表「删除」先置 `confirmDeleteSessionId` 弹「删除这段历史对话？」二次确认（避免小按钮一点即永久删档），恢复标题 `Column` 触摸高度 ≥44dp；非离线消息标签改为动态 `"AI 私教 · ${state.settings.aiModel.take(14)}"`（不再写死 DeepSeek 品牌）；AI 配置弹窗内的「填入常用官方接口」等预设按钮单行显示，手填裸域名/路径自动按 `AiUrls` 规则补全；识菜/私教/设置/首页界面文案统一用「主模型 / 主模型 API Key」，不写死具体服务商品牌。
- **上下文衔接与隐私**：`startRemoteJob` 在 `addMsg` 当前问题之前先取 `history.recentContextBlock()`（最近 4 条消息，用户条截 300 字、教练条 summary+analysis 截 400 字并去换行），拼入 `userMsg` 的 `【我们最近几轮对话摘要】` 段。知情同意弹窗字段清单已加入 `最近 4 条历史对话摘要（用于衔接上下文，非全部历史）`；绝不发送昵称、Key 或全部聊天存档。`undoSnapshot` 不持久化到磁盘，跨会话/重启不显示旧快照撤销。
- **V2.3.1 会话字段与运行态（V2.3.3 扩展）**：`SavedCoachMsg` 末尾新增 `autoAddedPlanIds: List<String> = emptyList()`（持久化哪些消息已自动加入哪些课表 id，重启后仍显示「已生成/撤销新增/直接开练」）与 `retryQuestion: String = ""`（错误气泡一键重试原问题）；V2.3.3 再追加 `autoAddedPlanRefs: List<String> = emptyList()` 与 `autoAddSkipped: Int = 0`（详见 6.3.3）；旧 `ai_coach_history.json` 缺字段自动取默认值。`CoachHistoryManager` 新增 `updateCurrentMessage(index, expectedTimeMs, transform)`（按时间戳校验并发修改，用于自动加入/撤销后原子更新消息并落盘）与 `statusNote: MutableStateFlow<String>`（在线重试等瞬时状态，不持久化）。

### 6.3.2 「智能识菜 & 营养分析」弹窗（`SmartAiMealDialog`）结果态 UI 契约（修复叠层后强制遵守）
- **严禁把输入面板与结果区块放进同一个 `Box`**：结果态必须在同一个 `verticalScroll` 的 `Column` 内从上到下排列：`✓ 分析完成 + 重拍/换方式重识` 行 → `FoodAiAnalyzerPanel`（折叠保活容器内）→ 重算 busy 状态行 / 错误提示卡 → `MealAnalysisCard` → `一句话纠正克重重算` 卡 → `核对并微调最终入账数值`（eName/eKcal/ePro/eCarb/eFat）→ `记入到哪个餐次` 胶囊。
- **输入面板折叠保活**：`panelVisible = lastResult == null || showInputForm`；隐藏时外层包裹容器使用 `alpha(0f)` 和自定义 `layout`（`measurable.measure(constraints)` 按真实宽度高度测量后上报 `layout(width, 0)` 并 place 于 (0,0)，父容器高度为 0 不显示），从而**保持 `FoodAiAnalyzerPanel` 组合存活**——内部 `photoNames`、`desc`、`mode` 与 `LaunchedEffect(refineRequest?.second)` 克重重算链路不断链。
- **状态回传**：`FoodAiAnalyzerPanel` 新增可选参数 `onStatusChange(busy, statusText, error)`（默认空实现，不影响 `CheckInComposerDialog` 等其它调用方），通过 `LaunchedEffect(busy, statusText, error)` 上报；弹窗折叠态下的重算进度条与失败原因直接画在结果页里，绝不出现“后台悄悄重算失败但用户看不到报错”。
- **底部固定栏与安全容器**：中间滚动区 `Modifier.weight(1f)`，底部 `取消`（`lastResult == null` 时为 `关闭`）与 `确认记入今日账本` 固定在外层 `Column` 底部。外层容器**已从裸 `Surface(Modifier.fillMaxHeight(0.92f).systemBarsPadding())` 升级为公共 `SafeDialogFrame(fixedHeightFraction = 0.92f)`**（详见 `BUILD_RELEASE_AND_TEST.md` 踩坑 7：通过 `WindowManager.currentWindowMetrics.windowInsets` 读取未消费的状态栏/3 键导航栏/输入法真实高度，先在安全区里居中卡片再测量高度）——已在真 3 键导航模拟器实测：不弹键盘时底栏在 `◀ ● ■` 上方约 100px 处，软键盘弹起时白卡圆角底边严丝合缝停在键盘上沿之上且 5 个微调输入框仍可见可改。

### 6.3.3 计划命名规范化、内容感知查重与 refs 精确映射（V2.3.3）
- **统一命名（`core/PlanStandards.kt`）**：所有进入「我的计划」的课表统一为 `<方案短名> · <训练日名>`（≤30 字）。在线 `add_plans/replace_plans` 由 `parseAndValidate` 用变更 `title` 作方案短名拼接（已带同前缀或已含 ` · ` 时幂等不重复拼）；`update_plans` 保留目标课表原 `batchTitle` 与来源/时间戳，仅在批次非空时重算名字；离线引擎用 `CoachOfflinePlanner.offlineBatchTitle(question)` 按目标（减脂/增肌）+器械（徒手）+分化/单部位生成 ≤12 字短名（如「减脂推拉腿三练」「增肌徒手四分化」「减脂徒手全身训练」「增肌胸部专项」）。`assets/ai_coach_skill.md` 已同步强制命名与 JSON 示例。
- **来源/批次/日期元数据**：`WorkoutPlan` 末尾追加 `source/batchTitle/createdAtMs`（默认值兼容旧 JSON）。来源码与标签：`ai`/`ai_offline`→AI 定制、`plugin`（或非空 `originPluginId`）→插件包、`starter`→示例模板、`muscle`→肌肉地图、`draft`→自由训练、`manual`→自建；旧数据按 id 前缀（`ai_coach_/off_/ai_plan_/tpl_/muscle_plan_`）推断，无法判断不显示标签。自由训练存课表、历史回放存模板、肌肉地图、示例模板包、插件市场、编辑器新建等入口全部盖戳并走统一重名避让。
- **内容感知查重（不再只看名字）**：`contentSignature` 顺序敏感地比较 `libId`（空则动作名）、组数、次数上下限、重量、时长/距离、`isDuration`、`metricType`；`prepareAutoAddPlansDetailed` 只处理 `add_plans`（`update_plans` 永不自动加入），同名+同签名才跳过，同名不同内容用 `（2）（3）…` 后缀另存（后缀占宽后截短 base 保证 ≤30 字），同一批内的完全重复也只加 1 套并计数，绝不静默丢课表。返回 `AutoAddOutcome(added, skippedDuplicates, entries)`，`entries` 保留原始 `changeIndex/planIndex` 与最终 `planId/finalName/skippedDuplicate`。
- **UI 三态与 refs 映射（`AiCoachScreen.kt`）**：自动加入后消息持久化 `autoAddedPlanIds`、`autoAddedPlanRefs`（`"changeIdx|planIdx|planId"`，跳过项无 ref）、`autoAddSkipped`。卡片按 change 过滤 refs 得到本变更已加课表：有新增显示「新增 X 套 / 本次跳过 Y 套」+ 主开练按钮 + 每套「▶ 练这套」；全部跳过时只显示内联说明，不显示任何加入/开练按钮；旧消息（无 refs）退回按课表名精确/` · 后缀`匹配，匹配不到不显示按钮，**禁止位置下标兜底**（修复 V2.3.2 第 1 套被跳过后按钮错开到第 2 套的问题）。撤销新增同时清空 ids 与 refs。
- **文案真实性**：引擎层 `offlineProposal` 不声称「已直接放进/点下方直接开练」（引擎不写库），只描述「会自动加入、同名同内容才跳过、同名不同内容另存（2）、可撤销」；真正的新增/跳过计数由 UI 层 `autoInsertAddPlans` 结果回填到摘要/分析 ④ 与 Toast。
- **手动改名**：「我的计划」卡片新增「改名」，`SafeFormDialog` 内联校验空名/≤30 字/与其它课表重名（错误画在弹窗内，不依赖 Toast）；保存只改名字，动作、来源、批次、日期与训练草稿进度均保留（`FitRepository.savePlanTemplate` 同步 `draft.planName`）。

### 6.4 如何调试与更换模型 / 本地模型
- 想换模型：直接在 App「我的 → 设置中心 → AI 接口与拍照识菜设置（或顶部配置识菜与 AI 接口）」改主模型 URL、模型名、Key 即可（不需要改代码）。识菜、私教、设置、首页界面与接口错误提示统一使用「主模型 / 主模型 API Key / 主模型接口」和真实入口「我的 → 设置中心 → 配置识菜与 AI 接口」，不再写死旧菜单路径或具体服务商品牌（`Models.kt` 的 `aiModel = "deepseek-chat"` 仅作为可覆盖的出厂配置默认值）。
- 接本地 Ollama / 内网 OpenAI 兼容服务：注意 `AndroidManifest.xml` 设了 `usesCleartextTraffic="false"`——**默认禁止明文 HTTP**。若开发者要接局域网 `http://192.168.x.x` Ollama，需自行配置 `network_security_config.xml` 放行指定私网 IP 段（出于安全默认不全局放开 HTTP），且跨域不能用云端 Key。
- Prompt 调优改 `app/src/main/assets/ai_coach_skill.md` 即可（打包进 APK，无需重编 Kotlin 代码）；人群知识库在 `AiCoachEngine.CROWD_KNOWLEDGE`。

## 7. 识菜常见报错速查
| 报错现象 | 常见原因与处理 |
|---|---|
| `HTTP 401` / 鉴权失败 | Key 错或 Key 与 URL 平台不匹配（例如把 A 平台 Key 填到 B 平台 URL）。检查同域 Key 规则 |
| `HTTP 400` 且报 `image` / 参数错误 | 该模型不支持 `image_url` 多模态格式，或图片 base64 过大/格式异常；百度模式会自动降级文字并提示盲估 |
| `HTTP 429` | 额度耗尽或触发 RPM 限流（部分平台用 402 提示余额不足）；识菜 401/403/402 不白重试，429/5xx 自动重试 1 次 |
| 返回非 JSON 或「JSON 解析失败」 | 中转模型在 JSON 外又包了说明文字/代码块，或回复被截断；V2.3.1 识菜先走 `MealJsonRepair` 四层容错自动补全/抢救，仍失败则自动压缩重试 1 次，界面只显示简短中文原因，绝不甩英文 `org.json` 异常或原始 JSON（识菜默认 `maxTokens=4096`，网关 400 报 `max_tokens` 自动降 3000 重发） |
| 私教回复被截断 / 补全后 `changes` 为空 | `parseAndValidate` 用 `coachJsonCompletionCandidates` 本地补全后仍走严格校验；原回复含非空 `changes` 却只补出空壳会被拒并进入修复轮/错误气泡「↻ 重试刚才的问题」；Skill v2.1 限制最多 1 change / 4 套课表/短 summary 防截断 |
| 模型名不存在 | 检查「模型名」框是否填了服务商真实型号（默认占位 `deepseek-chat` 只是出厂示例，用户改成自定义型号后原样使用） |

---

## V2.19.0 增量（2027-01-02）：知识库 v8 + 向量化 RAG + 新手计划引导 + 专业个性化饮食

1. **知识库 v8 / 服务端 v9**：新增 `训练计划` 主题 42 条（35+ 经典训练体系 + 5 条新手/减脂/增肌指南），详见 `KNOWLEDGE_SOURCE_REGISTRY.md`。
2. **离线向量化混合 RAG（`core/knowledge/KnowledgePack.kt`）**：`KnowledgeSearch` 增加 384 维 hashed char n-gram 向量缓存与余弦混合评分，`vectorSearch()` 公开 API；原词项加权/模糊编辑距离保留；同义词扩充训练分化、器械、居家、常见饮食口语与错别字（如推啦腿→PPL/三分化）。`AiCoachScreen` 发送私教问题时用 `AiCoachEngine.buildRagQuery(state, question)` 按计划/饮食意图附加目标、水平、场地、周训练天数、饮食偏好等画像词，Top-6 注入并展示证据块。
3. **AI 私教新手计划引导（`assets/ai_coach_skill.md`）**：要求先读取画像（目标/经验/每周天数/场地/伤病/节律）；缺失时 1~2 句说明假设 + 2~3 个可点选项，不把复杂计划直接甩给新手；从 RAG 优先选用经典新手计划（全身三练/推拉腿 3 天/Starting Strength/StrongLifts 5x5/GZCLP/上下肢四分段/徒手推荐/居家哑铃/减脂有氧等）；明确写为什么选这套、怎么加重、什么时候减载；用 `add_plans` 只给 1~4 套真实动作库 libId 的课表。
4. **专业个性化饮食引擎（`core/DietCoachEngine.kt`，纯 JVM）**：
   - 输入：`AiTargetAdvisor` 目标热量/蛋白、训练日/休息日判断、体重/BMR/TDEE、饮食偏好/场景/过敏/作息餐次/晚間习惯、近 7 天饮食记录（仅记录日平均）；
   - 输出：`headline`、目标 kcal/蛋白/碳水/脂肪、按实际 `mealCount` 与 `mealSlots` 分配的分餐样例（乳糖不耐避开牛奶/酸奶并改分离乳清/植物蛋白、素食/纯素避开动物蛋白并提醒 B12/铁/钙、海鲜/蛋/豆/牛猪忌口替换、食堂外卖建议、预算友好）、饮水 ml、纤维 25~30g、晚间加餐建议、注意事项（热量不低于 BMR、记录不足 3 天不判断摄入达标等）、依据与 RAG 命中条目 id。
   - `buildPromptContext()` 生成 `dietCoach` 摘要；`AiCoachEngine.buildContextSummary` 注入结构化 `dietCoach` 对象（目标、训练/休息日、分餐样例、注意事项、ragIds），供在线模型结合世界知识给出专业且贴合用户的回答；`offlineAnswer()` 供离线私教/无 Key 场景给具体饮食建议与知识库引用。
   - `ai_coach_skill.md` 新增「专业饮食建议」规则：任何饮食问题必须参考 `dietCoach` + 画像 + 节律 + 近 7 天记录，给 1 天/训练日休息日样例餐（按餐次、每餐蛋白 25~35g 或两餐制加量）、乳糖不耐/素食/外卖替换、减脂/增肌/身体重组热量原则、平台期检查顺序与红线。
   - **DietScreen 新增「🥗 AI 饮食建议」卡片**：展示训练日/休息日目标、分餐摘要，可展开看每餐食材与份量、饮水/纤维/注意事项，并可「问 AI 私教」带问题进入 AI 私教（MainActivity 通过 `onOpenAiCoachPrompt` 预填 prompt）。
5. **测试**：新增 `V2190AiUpgradeTest`（知识 v8 计划 + 模糊/向量检索；减脂乳糖不耐+不吃海鲜分餐 2 餐、蛋白目标、避开牛奶海鲜、RAG 引用；纯素无动物性食材 + B12 提醒 + 训练日/休息日热量与饮水对比；AI 上下文含 `dietCoach`、`buildRagQuery` 注入画像、离线饮食回答含知识库引用）；`KnowledgePackTest` 新增向量混合模糊测试；`RagEvalHarness` 92 题全过；双 Flavor 单测各 244 项 0 失败。
