# 动作库、肌肉图谱与动作示意图（Google Flow / Nano Banana 3）审查与升级计划

> 状态：规划 + V2.5.0 已完成首批数据修正；后续按阶段 P1/P2/P3 执行。

## 1. 现状审计（204 动作）

- 图像：`exact` 159 条（开源动作数据集实拍/标准图）、`ref` 30 条（参考图）、`schematic` 15 条（无图，Canvas 绘制示意图：波比跳、原地高抬腿、滑雪机、13001–13012 中的部分动作）。
- 字段：id/name/enName/equipment/category/pattern/muscles/target/restSec/isDuration/description/steps/tip/aliases/img0/img1/trainingType/defaultWeightKg/imageKind；`description` 204 条均为空（UI 用 steps/tip，后续统一）。
- 分类：trainingType 4 类（strength 121 / stretch 65 / cardio 12 / hiit 6），category 11 类，pattern 6 类（push/pull/legs/core/cardio/mobility）；肌肉目录当前 21 肌群 / 6 部位组 / 42 器械。
- **V2.5.0 已修复的问题**：`13007 颈部侧屈拉伸` 与 0713 完全重名、`13010 背阔肌扶杆拉伸` 与 1052 重复 → 改为缺失的「胫骨前肌拉伸」「大腿内收肌站姿拉伸」；`13008 胸部门框静态拉伸` 错分到练前动态热身 → 练后静态拉伸；`13004 农夫行走` 归类调整为核心/核心模式；同步 muscle_catalog 与知识库。
- 仍需人工审核：159 条 exact 图与动作名称是否一一对应、30 条 ref 图是否只是近似参考、15 条 Canvas 示意图过丑、部分动作分类/肌肉标签/要点文字需专业校对（尤其 13006–13012 通用 tip 模板化、13012 与 1925 台阶小腿拉伸高度相似）。

## 2. 动作库数据规范（P1）

1. **唯一性**：id 全局唯一（数字为开源数据集 ID，新补充用 13xxx 段）；name 不得重复；同一动作的不同名称进 aliases；重复动作合并或明确区分（如直腿/屈膝小腿拉伸）。
2. **命名**：中文标准名 ≤14 字，器械/握法前缀统一（如「哑铃平板卧推」「反手高位下拉」）；英文名小写通用术语；别名包含口语、常见错别字、英文名、器械别名。
3. **分类维度**：保持 trainingType（strength/stretch/cardio/hiit） + category（部位/拉伸大类） + pattern（push/pull/legs/core/cardio/mobility）；新增建议：`difficulty`（入门/进阶）、`homeFriendly`（是否居家可做）、`primaryMuscles`/`secondaryMuscles`（结构化替换现有 muscles 字符串）、`jointLoad`/`contraindications`（安全提示）、`reportCount`（用户反馈）。
4. **文字正确性**：steps 4–8 步，动作轨迹/呼吸/常见错误；tip 写安全禁忌与替代动作；禁止模板化灌水；description 与 summary 统一；每条必须经数据审查脚本 + 专业人员抽查。
5. **图片元数据**：新增 `imageSource`（open_dataset / google_flow_nano_banana3 / manual）、`imageLicense`、`imagePromptVersion`、`imageReviewed`（人工确认动作一致）、`imageReviewedAt`；`imageKind` 仅 exact/ref/schematic 兜底，禁止图片与名称错配（上线前人工双人核对）。
6. **校验脚本**：CI/单测检查 id/name 唯一、muscle slug 合法、图片文件存在、分类合法、别名不重复、每个 muscle 至少 2 个动作、每个动作至少 1 个主肌群。

## 3. 肌肉划分精细化（P1）

当前 21 肌群偏粗（如胸只 1 个 chest、臀只 gluteal、腿只 quadriceps/hamstring/calves）。建议扩展为目标约 45 个细粒度肌肉/肌束，并保持部位组 6~8 个：

- 胸：胸大肌上束（锁骨部）/ 中束（胸骨部）/ 下束；胸小肌；前锯肌。
- 肩：三角肌前束/中束/后束；肩袖（冈上肌/冈下肌/小圆肌/肩胛下肌）；肩胛提肌。
- 背：背阔肌（上/下外侧）、大圆肌、斜方肌上/中/下束、菱形肌、竖脊肌（髂肋肌/最长肌/棘肌）、多裂肌。
- 手臂：肱二头肌（长头/短头）、肱肌、肱三头肌（长头/外侧头/内侧头）、肱桡肌、前臂屈肌群/伸肌群、旋前/旋后肌。
- 核心：腹直肌（上/下）、腹外斜肌、腹内斜肌、腹横肌、盆底肌。
- 臀腿：臀大肌、臀中肌、臀小肌、阔筋膜张肌/髂胫束、髂腰肌、股直肌、股外侧肌、股内侧肌、股中间肌、内收长/短/大肌、股薄肌、股二头肌、半腱肌、半膜肌、缝匠肌。
- 小腿：腓肠肌内/外侧头、比目鱼肌、胫骨前肌、腓骨长短肌、足底筋膜。

落地：`muscle_catalog.json` 扩展 muscles 与 aliases；`exercises` 权重映射重标（204 条 × 每条约 1 主 2~4 副）；UI 肌肉地图与动作详情按新细分展示；保留旧 slug 兼容映射与迁移测试。

## 4. 动作示意图统一生成方案（Google Flow + Nano Banana 3）（P2）

**目标**：替换 15 条 Canvas 示意图 + 30 条 ref 近似图，并逐步统一 204 条图片风格；缺失动作补齐，风格统一（同一底色、视角、线条/渲染风格、比例、无文字水印）。

1. **参考素材**：每个动作先基于 steps/tip 找到 2 个权威参考（公开动作数据集图、教科书/指南描述、授权视频截图）→ 整理「起始姿势」「发力/顶点姿势」两帧关键描述；严禁凭空生成错误动作。
2. **统一提示词模板**：如「clean modern fitness illustration, 3D/anatomical diagram, {exercise name}, {equipment}, {start/end phase description}, neutral cream background (#F7F3EA), soft consistent lighting, same camera angle, single accent green (#1F9D63) for working muscles, no text, no watermark, full body, gym equipment accurate」；负面提示排除错误握法/错误器械/多余肢体/文字。
3. **批量生成流程**：按动作 id 建任务表（id/name/equipment/phase/参考图 URL/提示词/seed），Google Flow + Nano Banana 3 批量出图（半自动/人工抽检；注意 Flow 使用条款与版权，仅用生成/授权素材，不搬运有版权图库）；每动作输出 2 帧（`<id>_0.webp` 起始、`<id>_1.webp` 发力/顶点），统一裁切 4:3 或 1:1、压缩 WebP。
4. **质量审核（必须）**：对照原文字与解剖/教练清单核对：器械是否正确、握法/站位/关节角度、主动肌是否合理、有无危险动作、图片是否含文字水印；不合格重生成；审核通过后设 `imageKind="exact"`、`imageSource="google_flow_nano_banana3"`、`imageReviewed=true`。
5. **回退**：生成失败的条目保留 `schematic` Canvas，但 Canvas 将改版为统一扁平线条人体+关键关节高亮（先保证不丑、不误导），不再使用原始粗糙 SVG。
6. **验收**：204/204 动作有图；无名称-图片错配；随机抽 30 条由教练/高阶训练者盲审 ≥90% 认可；APK 体积增长可控（图片 WebP 256–512px，总增 <6MB）。

## 5. UI/UX 与分类改进（P3）

- 动作库列表：筛选项专业分层（训练类型 / 部位 / 细分肌群 / 器械 / 发力模式 / 难度 / 居家）；搜索支持别名、英文、拼音与错别字；搜索结果按相关度分组；「找不到？反馈缺失动作」保留。
- 动作详情：主/次肌群高亮、动作轨迹两帧图对比、要点与常见错误、替代动作、相关动作、进
  步曲线、收藏/加入训练日；图片加载失败用统一图标。
- 管理：官方内置数据只读，自建动作单独标记；分类/肌肉筛选 chips 不拥挤（可横滑/分组）。
- 数据质量反馈：用户可对单条动作/图片「报错」，本地记录并可导出/后续上传。

## 6. 分阶段与验收

| 阶段 | 内容 | 验收 |
|---|---|---|
| P0（V2.5.0 已完成） | 重复/错分类数据修正；muscle_catalog 同步；知识库同步 | 单测 204 条唯一名/id、图片文件存在、muscle slug 合法 |
| P1 | 细化肌肉目录（~45 肌群）与 204 条动作重映射；补全 description/统一文案；数据校验脚本 + 单测 | 数据校验全过；肌肉地图/详情正常；抽检文案无模板化错误 |
| P2 | 建立 Flow/Nano Banana 3 参考与提示词任务表；替换 15 条 schematic + 30 条 ref；统一风格；人工审核 | 204/204 有图、双人抽检通过、无版权/文字/器械错误 |
| P3 | 动作库 UI/UX 筛选与详情升级；反馈机制 | 截图验收 + 用户可搜到全部目的动作 |

## 7. 需要你确认/提供

- 是否允许使用 Google Flow + Nano Banana 3 生成并放入 APK（注意生成内容版权/条款）；是否可由你先在 Flow 网页端生成一批，我再做命名/压缩/入库管线（避免自动化停号风险）。
- 肌肉细分目标与是否接受重标 204 条动作的主/次肌群。
- 动作文案/图片的专业审核建议由你或教练朋友做最终抽查。
