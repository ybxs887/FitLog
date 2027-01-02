# FitLog G3 动作库/肌肉图谱 · 风格锁定与动作正确性验收（2027-01-03）

> 状态：**风格锁定 v2 候选（动作库暂停入包，等待用户确认新画风）**。用户 2027-01-02 评审反馈：v1 扁平解剖风“画风不好看、发力肌肉没有高亮”，暂停动作库出图，先完成 V2.17.0 其他需求。先确定风格并生成风格参考图（style anchor），再把参考图作为后续 Flow 生成的统一输入；每张动作示意图必须先通过动作正确性核对才允许入包。Google Flow 已由用户账号登录并生成首批男正面样张（见 `art_staging/`），当前继续生成本批 style anchor。
> 关联：`G3_MUSCLE_ART_TASKS.md`（批次清单/Prompt）、`EXERCISE_LIBRARY_AND_MUSCLE_AUDIT_PLAN.md`（背景依据）。

## 1. 锁定风格（Style Lock v1）

以 Flow `Nano Banana 3` 首批男正面样张（`art_staging/sample_male_front_01.jpg`，2720×1530，16:9 2K JPEG）为风格基线，最终规则如下：

| 维度 | 锁定要求 |
|---|---|
| 画法 | 扁平化 2D 医学/健身示意矢量风（flat vector textbook illustration），允许极简 cel 阴影，禁止写实照片/3D 渲染/复杂背景 |
| 配色 | 肤色 `#EFE3D8`；肌肉 `#D8B4A0`；肌腱/关节 `#F4EDE7`；轮廓线 `#5B4636`；短裤统一为低饱和赤陶/浅棕 `#C9A18D`（或近色，禁止花哨图案）；背景纯白 `#FFFFFF` |
| 线条 | 约 2px 等效深棕描边（16:9 2K 图约 3px），线条均匀、无粗黑阴影、无渐变厚涂 |
| 构图 | 人物居中、全身/目标部位完整（头-脚或动作所需关节完整），四周留白 ≥8%，正/背面或 45° 前侧视角固定；动作图统一 45° 前侧或侧视，禁止随机视角 |
| 服饰/隐私 | 统一纯色运动短裤/运动背心（必要时），无品牌 logo、无文字、无纹身；符合解剖教学用途，不性化、不夸张 |
| 画面禁忌 | 无任何文字/数字/字母/箭头/标注线/水印/logo；无多余手指/肢体；无截断头脚（除局部肌肉图按模板允许的构图） |
| 规格 | Flow 生成 16:9 2K JPEG → 人工审图 → 裁切/补白为 1024×1024 方图 → WebP ≤80KB；肌肉/区域图用透明底时必须先把白底替换为 alpha；原图存 staging 不进 APK |
| 命名 | 肌肉/部位：`tax_<nodeId>_<male|female>_<front|back>.webp`；动作：`<libId>_0.webp`（起始位）、`<libId>_1.webp`（发力/峰值位）；风格锚点：`art_staging/style_anchor_<gender>_<view>_v1.jpg` |

## 2. 风格确定图（Style Anchor）生成计划

| 资产 | 数量 | 状态 | 说明 |
|---|---|---|---|
| `style_anchor_male_front_v1` | 1 | ✅ 首批样张已生成（`art_staging/sample_male_front_01.jpg`） | 男正面、短裤、白底、完整全身，作为风格基线候选 |
| `style_anchor_male_back_v1` | 1 | ⏳ Flow 已生成候选（项目内），待下载/复核命名 | 男背面 |
| `style_anchor_female_front_v1` | 1 | ⏳ 待生成 | 女性轮廓须自然、不过度性化；肩/骨盆/胸部/臀部按真实解剖比例 |
| `style_anchor_female_back_v1` | 1 | ⏳ 待生成 | 同上 |
| 风格说明板（可选） | 1 | 待做 | 把 4 张锚点拼一张带色板/视角说明的本地参考板（只作制作参考，禁止文字进入产品图） |

**Style Anchor Prompt（锁定文本，后续所有生成在此文本基础上只替换动作/肌群描述）**：
```
Flat 2D vector medical fitness illustration style anchor: full body [male/female] anatomical figure, [anterior/posterior] view, standing straight, arms slightly away from body, wearing plain muted terracotta athletic shorts, light skin tone #EFE3D8, muscles muted terracotta #D8B4A0, tendons light cream #F4EDE7, clean 2px dark brown outline #5B4636, pure white background, minimal flat cel shading, clean textbook vector style, symmetric, accurate anatomy and proportions, no text, no labels, no arrows, no watermark, no logo, no 3D render, no photorealistic, no sexualized features, 16:9 2K.
```
负面提示词沿用 `G3_MUSCLE_ART_TASKS.md` §3.3（text/letters/labels/arrows/watermark/logo/extra limbs/3D/photorealistic/sexualized 等）。

## 3. 动作正确性验收（每张动作图必须逐项通过）

动作图不是“好看的人体画”，首先要**动作正确、与动作库文案和主动肌一致**。生成后核对下列清单，任一项不过 → 重生成/改 Prompt，不允许带病入库：

1. **动作身份一致**：起始位图（`_0`）与峰值/发力位图（`_1`）是同一个动作、同一个视角、同一个模特，只是动作阶段不同；不能出现两帧方向/器械/动作不一致。
2. **关节角度与轨迹**：起始/结束关节角与动作文案 `steps` 一致（如弯举：肘贴近躯干、前臂屈曲；卧推：肩胛后缩、肘约 45~75°；深蹲：膝髋同步屈曲、膝盖不内扣；划船：躯干稳定、肘后拉）。
3. **握法/站位/朝向**：正握/反握/对握、宽握/窄握、站姿/坐姿/仰卧/俯身、单臂/双臂、左右侧别与 `exercises.json` 中 `name`/`equipment`/`steps` 一致。
4. **器械结构正确**：器械类型（固定推胸机、蝴蝶机、高位下拉、坐姿划船、史密斯机、倒蹬/哈克深蹲、腿屈伸/弯举、绳索、壶铃/弹力带、有氧器械等）轮廓可辨、把手/坐垫/滑轮/配重关系正确；禁止“器械与动作名称不符”。
5. **主动肌/协同肌合理**：目标肌肉与 `muscles`、`target`、肌肉权重不矛盾；不能把深蹲画成练胸、把下拉画成推举；肌肉高亮由 App 动态叠加，图片本体不做彩色的“高亮块”以免与动作阶段冲突。
6. **解剖与安全**：比例正常、无多余手指/肢体/扭曲关节；无危险动作（颈部过度后仰、腰椎反弓、关节锁死、器械压迫等）；拉伸/恢复类动作幅度温和并保持正确轴线。
7. **画面规范**：无文字/数字/箭头/水印/logo/品牌；白底干净；无截断脚/头（动作图默认全景）；短裤/着装符合统一规范。
8. **入库字段**：通过后写入 `imageKind="exact"`、`imageSource="google_flow_nano_banana3"`、`imagePromptVersion="g3-style-lock-v1"`、`imageReviewed=true`、`imageReviewedAt=YYYY-MM-DD`；未通过或暂用旧图保持原 `imageKind`，不覆盖旧文件直到替换测试通过。

## 4. Flow 批量流程（风格锚点 → 动作/肌肉图）

1. **先锁定**：生成/确认 4 张 style anchor → 人工复核 → 存入 `art_staging/style_anchor_*_v1.jpg`（同风格才进入下一步）。
2. **喂参考图**：Flow 新项目/提示框用「添加素材」上传对应锚点（男/女、正/背或动作所需视角）作为参考，Prompt 中明确“保持一致的角色、比例、配色、线宽与视角”；不要在同一批次混入不同画风的旧图。
3. **小批抽检**：先按优先批次生成 4~8 张（动作：从高频复合动作开始；肌肉：高频 12 个细分束）→ 按第 3 节逐项验收 → 通过率与失败原因记录后再放量。
4. **下载与处理**：Flow 生成结果（x2）逐张下载 → 选优 → 裁切/方图化/去底（按需）→ WebP 压缩（≤80KB，长边 1024）→ 入库 `app/src/main/assets/exercises/` 或 `assets/muscles/` → 更新 `muscle_art_manifest.json` / `exercises.json` 的 `imageSource`、`imagePromptVersion`、`imageReviewed` 等字段。
5. **回滚保护**：替换前旧图存 staging/备份；替换后跑图片存在性、尺寸、体积、哈希校验与模拟器/单元测试；动作图替换须至少人工抽检 1 轮（男女轮廓各 1 轮），未通过不做全量替换。
6. **动作库扩充**：新增动作先完成文本数据（名称/器械/步骤/肌肉权重/安全提示，来自 free-exercise-db Unlicense 或自写合规数据），再按同一风格锚点生成双帧示意图；新动作没有审核通过的图之前使用明确占位并标记 `imageKind="schematic"`，不伪装 exact。

## 5. 当前进度与后续
- Flow 已登录并生成：男正面样张（已下载到 `art_staging/sample_male_front_01.jpg`）；项目内另有男背面与第二版男正面候选（待下载/复核命名）。
- 下一步：补齐 4 张锚点 → 输出风格锁定确认 → 生成第一张动作示意样张（建议先做 `哑铃弯举`/`坐姿器械推胸` 等器械关系清晰的经典动作，按第 3 节核对）→ 再批量生成；同时扩充动作库文本条目。当前所有动作/肌肉图仍保持原资源与 `artStatus=pending_google_flow_generation`，直到风格锁定与审核完成。

## 6. 用户评审后的方向调整（2027-01-02）

- **风格锚点 4/4 已生成并复核**：`art_staging/style_anchor_male_front_v1.jpg`、`style_anchor_male_back_v1.jpg`、`style_anchor_female_front_v1.jpg`、`style_anchor_female_back_v1.jpg`（+ 备选 `alt_*` / `first_*`）。风格一致：扁平 2D 矢量医学示意，白底，完成头脚完整、无文字水印。
- **v1 动作样张被否**：已为 `0294 哑铃弯举` 生成 start/peak 双帧并短暂入库测试（236 项单测通过），但用户指出：动作图没有对发力肌做高亮，画风不够好看，并要求多参考竞品 App（如体序/训记的「白底线稿 + 橙红渐变目标肌高亮 + 器械同框」风格）。**已撤回 0294 入库资源与 JSON 元数据，恢复原图；暂停动作库出图/替换**。
- **竞争对标要点（来自 `COMPETITOR_UI_BENCHMARK.md` §2）**：白底大幅动作图，灰色人体肌肉线稿，目标发力肌用橙红渐变高亮，人物与器械同框；线稿+局部肌肉高亮的动作卡。用户要求动作必须正确、发力肌高亮、整体好看，宁缺毋滥，未过审不入包。
- **v2 候选方向（仅 staging，未入包）**：现代 2.5D 健身 App 插画，半写实卡通运动人物（深灰运动 T 恤、黑短裤、白鞋），干净的浅暖灰棚拍背景，**目标发力肌（如二头肌）用珊瑚红 `#FF4B3E` 柔光高亮**，器械为简洁深灰哑铃，人物 45° 前侧视角，全身头脚完整，无文字/水印/logo。已生成样张：
  - `art_staging/v2_0294_start_v1.jpg`（起始位：站姿双臂伸直握哑铃，二头肌高亮）
  - `art_staging/v2_0294_peak_v1.jpg`（峰值位：前臂弯举至肩，二头肌收缩高亮；以 start v1 作参考图保持同一角色/服装/视角）
  - 备选 `v2_0294_peak_v2.jpg`、`v2_0294_start_v2.jpg`；方形压缩预览 `art_staging/v2_review_0294_pair.png`。
- **动作正确性核对（v2 样张自查）**：① 双帧同角色/同视角/同器械 ② 起始手臂伸直、峰值肘贴身前臂弯举至肩 ③ 站姿双臂反握/掌心向前（示意画法，见下） ④ 器械为六角哑铃且双帧一致 ⑤ 主动肌二头肌有珊瑚红高亮、无多余高亮块 ⑥ 比例正常、无多余肢体，脊柱中立 ⑦ 浅暖灰底、无文字/水印/logo ⑧ 元数据待用户确认画风后再写入 `imageSource=google_flow_nano_banana3`、`imagePromptVersion=g3-style-v2-muscle-highlight`、`imageReviewed=true`。**风险备注**：哑铃握法以水平握把示意，生成模型对「掌心朝前 vs 对握」的区分不稳定，确认画风后需针对握法再做一轮约束/抽检。
- **暂停范围**：动作库/肌肉图批量出图、动作图替换、`0294` 入库；动作数据修正（如青蛙趴拉伸按次数、休息 0 秒、卡片分化）不属于动作图画风范围，已在 V2.17.0 正常修复。

## 7. 多风格研究与评审交付（2027-01-02）

- 按用户要求继续优化动作库画风：补充多方参考（本地竞对截图：训记/练练健身/体序/魔训 + 现有动作库实拍 + Bing 图片检索 30 张风格缩略图，存 `art_staging/refq2_* / refq3_* / refq4_*` 与 `action_style_review/references_web.json`），并用 Nano Banana 3 生成 **6 种风格**同题对照（统一动作：哑铃弯举 0294 峰值；Style A 额外生成起始帧与 0577 坐姿器械推胸）：
  - **Style A** 3D 灰白解剖灰模 + 橙红目标肌高亮（白底）— 综合 4.8，**首推**
  - **Style B** 极简黑白线稿 + 珊瑚红局部肌肉（白底）— 4.1，极简备选（第二张漂移成 3D，风格稳定性弱）
  - **Style C** 现代 2.5D 运动男孩 + 珊瑚红高亮（浅暖灰底）— 4.5，品牌备选
  - **Style D** 暗色科技 3D 石墨灰模 + 霓虹珊瑚发光（深黑底）— 4.4，仅深色模式/头图
  - **Style E** 扁平信息图/粗描边编辑插画 + 纯色珊瑚高亮 — 4.3，缩略图备选
  - **Style F** 风格化 3D 动画角色（Pixar-like）+ 珊瑚高亮 — 4.4，与 C 同源，角色 IP 备选
- 参考图喂图：C/F 用 `v2_0294_start_v1.jpg`；D 用 `style_A_3d_red_v2.jpg`；A 起始帧用 `style_A_3d_red_v2.jpg`。竞对/网页参考图带版权水印，仅作分析，不上传为素材、不入包。
- 交付：`art_staging/action_style_review/index.html`（交互评审页）、`candidates_board.png`、`reference_board.png`；完整研究报告 `docs/ACTION_ART_STYLE_RESEARCH_2027-01.md`。**当前动作库仍不改资源 / 不发版，等待用户对风格与专业度做判断。**
