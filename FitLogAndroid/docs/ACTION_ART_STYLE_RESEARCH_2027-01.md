# FitLog 动作库画风研究：6 种 Nano Banana 风格候选与专业度评估（2027-01-02）

> 状态：**第一轮 A–F 已作为历史参考；用户反馈 Style A 与竞品过近，第二轮（G–L）见 `ACTION_ART_STYLE_ROUND2_2027-01.md`，当前待用户判断。**
> 原状态：**待用户判断风格与专业度**。动作库出图/替换保持暂停，App 资源未改动；所有候选图仅在 `art_staging/action_style_review/`。交互式评审页：`art_staging/action_style_review/index.html`。
> 生成工具：Google Flow · **Nano Banana 3**（16:9 2K，x2 候选/次）。统一对照动作：`0294 哑铃弯举` 顶峰收缩（站立、肘贴身、前臂弯举至肩、掌心朝肩）；Style A 额外生成起始帧与 `0577 坐姿器械推胸` 验证稳定性。

## 1. 研究方法

1. **多方参考**：
   - 本地竞对截图（`docs/competitor_research_screens/`）：训记、练练健身、体序 TIXU、魔训、openGym、Keep。
   - 我们现有动作库：`app/src/main/assets/exercises` 实拍照片（风格不统一、背景杂乱、带品牌 logo）与 `MovementSchematic` 线稿、2.5D v2 样张。
   - 网络风格检索（Bing 图片，仅作风格研究，不直接使用成品图）：3 组关键词共采集 30 张参考缩略图（存 `art_staging/refq2_* / refq3_* / refq4_*`，元数据 `action_style_review/references_web.json`）：
     - `fitness app exercise illustration muscle highlight`（3D 解剖、Figma 3D fitness、健康 App UI）
     - `exercise anatomy illustration muscle highlight orange red white background`（白底橙红肌肉解剖）
     - `fitness app exercise illustration flat vector ui muscle highlight`（扁平矢量/UI）
     - `健身 动作 示意图 肌肉 高亮 插画 App`（中文健身插画、动作分解图）
   - 竞对风格拆解：训记/练练健身 = 白底 + 灰白 3D 肌肉模特 + 橙红目标肌高亮 + 深灰器械（最专业）；体序 TIXU = 白底黑灰极简线稿 + 干净 UI（无高亮）；魔训/Keep = 真人视频/照片为主。
   - 参考图板：`action_style_review/reference_board.png`（30 格：展示 26 张网络缩略图 + 训记/练练/体序/现有图库 4 张；另有 4 张 q2 缩略图存 staging）。
2. **参考图喂给 Nano Banana**：
   - Style C：以 `v2_0294_start_v1.jpg` 作参考图生成峰值帧并保持同角色/服装/视角。
   - Style D：以 Style A 的 `style_A_3d_red_v2.jpg` 作参考图做暗色科技重绘。
   - Style F：以 `v2_0294_start_v1.jpg` 作参考图做风格化 3D 动画角色重绘。
   - Style A 起始帧：以 `style_A_3d_red_v2.jpg` 作参考图保持同一灰模角色。
   - 注：竞对/网页参考图带版权与水印，仅用于风格分析与提示词描述，**不上传为生成素材、不直接入包**。
3. **同题对比**：6 种风格生成同一动作（哑铃弯举峰值）各 2 张；A 追加起始帧（x2）与 0577 坐姿器械推胸（x2）验证双帧一致性与器械复杂度。
4. **评分维度（满分 5）**：专业与解剖、目标肌高亮、动作/器械清晰、缩略图可读、品牌契合、一致性/稳定性。

## 2. 六种风格与评分

| 风格 | 名称 | 专业解剖 | 目标肌高亮 | 动作/器械 | 缩略图 | 品牌契合 | 一致性 | 综合 | 结论 |
|---|---|---:|---:|---:|---:|---:|---:|---:|---|
| A | 3D 灰白解剖灰模 + 橙红目标肌高亮（白底） | 5.0 | 5.0 | 4.7 | 4.7 | 4.5 | 4.8 | **4.8** | **首选**：最专业、最像头部健身 App 动作库；双帧/第二动作稳定 |
| B | 极简黑白线稿 + 珊瑚红局部肌肉（白底） | 4.0 | 4.5 | 4.0 | 4.8 | 4.3 | 3.0 | 4.1 | 极简备选；但第二张漂移成 3D（生成不稳定），解剖信息少 |
| C | 现代 2.5D 运动男孩 + 珊瑚红高亮（浅暖灰底） | 4.2 | 4.4 | 4.5 | 4.5 | 5.0 | 4.5 | 4.5 | **品牌备选**：最亲和、与 FitLog 图标/主题色最搭；解剖细节略简化 |
| D | 暗色科技 3D 石墨灰模 + 霓虹珊瑚发光（深黑底） | 4.7 | 5.0 | 4.3 | 3.8 | 4.0 | 4.6 | 4.4 | 只建议深色模式/详情页头图；与当前白色卡片 UI 冲突 |
| E | 扁平信息图 / 粗描边编辑插画 + 纯色珊瑚高亮 | 3.8 | 4.6 | 4.3 | 4.9 | 4.5 | 4.4 | 4.3 | 缩略图最清晰、体积友好；专业权威感略弱 |
| F | 风格化 3D 动画角色（Pixar-like）+ 珊瑚高亮 | 4.0 | 4.5 | 4.4 | 4.5 | 4.8 | 4.4 | 4.4 | 与 C 同源（略更精致），适合作为角色 IP；区分度低于 A/B/E |

## 3. 各风格要点、Prompt 摘要与参考输入

- **Style A（首选）**：灰白哑光 3D 解剖男模、深灰短裤、纯白背景；二头肌橙红 `#FF4B2E` 发光渐变；起始/峰值同角色稳定；`0577` 坐姿器械推胸胸大肌高亮 + 三角肌前束/三头琥珀色次高亮，器械（座椅、靠垫、把手、配重片、滑轮架）可辨。
  - Prompt 摘要：`Professional 3D fitness app exercise illustration: grey-white matte 3D anatomical muscular male mannequin, dark charcoal shorts, pure white background … biceps brachii vividly highlighted in glowing orange-red (#FF4B2E) with soft red gradient glow … 45-degree front-side view, full body centered … no text/labels/watermark/logo, 16:9 2K.`
  - 风险：无面部略医学感；器械结构偶有泛化（0577 v2 更接近蝴蝶机/汇聚推胸混合体），批量前需逐动作人工核对器械与握法。
- **Style B**：黑墨线稿 + 浅暖灰平涂 + 珊瑚高亮；v1 很干净；v2 自动漂移成 3D 灰模（风格控制弱）。
- **Style C**：深灰 T 恤 + 黑短裤 + 白鞋年轻运动男孩；半写实 2.5D；二头肌珊瑚红发光；`v2_0294_start_v1` / `v2_0294_peak_v1` 与 `style_F_*` 同源。
- **Style D**：深炭黑背景 `#0E1015` + 石墨灰 3D 模型 + 枪灰哑铃 + 霓虹珊瑚高亮；以 `style_A_3d_red_v2` 为参考图；暗色场景高级。
- **Style E**：粗均匀描边 + 暖米白肤色 + 炭黑短裤 + 纯色珊瑚红目标肌；白底信息图，缩略图最清晰。
- **Style F**：以 `v2_0294_start_v1` 为参考图升级的动画电影感 3D 角色（炭灰 T 恤/黑短裤/白鞋）+ 珊瑚高亮；与 C 接近但光影更精致。

## 4. 推荐与待你判断

- **我的推荐**：首选 **Style A** 作为动作库主画风（专业度与目标肌高亮最平衡，白底适配现有 UI，双帧稳定）；**Style C/F** 作为品牌角色/首页与私教入口的补充画风；**Style E** 可作为超小缩略图/列表省流版备选；Style D 仅深色模式；Style B 仅当你想走极简杂志风并愿意加强风格约束。
- **需要你确认**：
  1. 选 A / C-F / E / B / D，或组合（如 A 主画风 + C 品牌图）？
  2. Style A 的无面部灰模、短裤造型是否接受？需不需要加运动背心/面部？
  3. 选定后是否要我在 4–6 个代表动作（深蹲、卧推、高位下拉、平板支撑、拉伸、器械推胸）各出 2 帧做第二轮专业度抽检？
- **未入包**：本轮只生成候选并评估，`app/src/main/assets` 与 `exercises.json` 未改动；确认画风后再走「小批抽检 → 半自动批量 → 压缩入库 → manifest/字段更新 → 测试与走查」。

## 5. 产物清单（staging）

- `art_staging/action_style_review/index.html`：交互评审页（已用应用内浏览器打开）
- `art_staging/action_style_review/candidates_board.png`、`reference_board.png`
- `art_staging/action_style_review/A_*.jpg`、`B_*.jpg`、`C_*.jpg`、`D_*.jpg`、`E_*.jpg`、`F_*.jpg`（精选副本）
- 原图：`art_staging/style_A_3d_red_*`、`style_A_3d_red_start_*`、`style_A_chestpress_0577_*`、`style_B_lineart_coral_*`、`v2_0294_*`、`style_D_dark_3d_*`、`style_E_flat_vector_*`、`style_F_3d_cartoon_*`
- 网络参考缩略图与元数据：`art_staging/refq2_*`、`refq3_*`、`refq4_*`、`action_style_review/references_web.json`
