# FitLog G3 动作库与肌肉图谱 · 出图与重绘任务清单（v1）

- 生成日期：2027-01-03
- 状态：`artStatus = pending_google_flow_generation`（Google Flow 自动化已暂停，等待用户重新启用后按本清单批量执行）
- 数据基线：`assets/muscle_taxonomy.json`（schema `fitlog.muscle.taxonomy/v1`，6 部位 / 23 肌群 / 57 细分束 = 86 节点）；旧 `body_map.json` 21 槽位、`muscle_catalog.json` 42 器械指南、`exercises.json` 204 动作保持兼容。

## 1. 现状审计（2027-01-03）

| 项目 | 现状 | 说明 |
|---|---|---|
| 动作库 | 204 个动作 | 插图类型：exact 159 / ref 30 / schematic 15；`img0/img1` 文件全部存在 |
| 动作插图目录 | `assets/exercises/` | 378 个图片文件（204 个动作中部分共用/单图，`img0` 全部存在）；当前混用 exact/ref/schematic 三种来源，风格不统一 |
| 器械指南 | 42 条器械条目 / 35 类线稿图标 | `EquipmentIconView` 以 Canvas 矢量线稿绘制，未使用位图资源 |
| 身体地图旧槽位 | 21 个旧 slug | `body_map.json` 男女正/背 4 套多边形（MIT MuscleMap 几何基线） |
| 肌群层级（新） | 6 部位 → 23 肌群 → 57 细分束 | 52 个细分束映射到旧 21 槽位；5 个深层节点无地图槽位（肩袖 4 + 盆底肌） |
| Google Flow | 自动化暂停 | 不自动启动；重新启用后按第 4 节批次执行 |

> 说明：长期目标 45+ 肌群/细分结构已经由 23 肌群 + 57 细分束（合计 80 个可学习肌群/亚部，另有 6 个部位）覆盖；若后续按「需要独立训练动作的肌群」口径统计，可在 `muscle_taxonomy.json` 上增补，不需改动旧 21 槽位。

## 2. 专业参考依据与边界

1. **解剖命名**：拉丁肌名参照 Terminologia Anatomica（TA2）；英文通用名参照 OpenStax *Anatomy & Physiology 2e*（CC BY 4.0）肌群章节；中文采用国内运动解剖常用名，细分束采用「肌名 + 上/中/下束、长/短头、内/外侧头」等通俗后缀，并在 `aliases` 记录别名（如 `上胸`、`臀中肌`、`三头长头`）。
2. **分组与层级**：`部位 (region) → 肌群 (group) → 肌/细分束 (muscle)`。区域分组沿用 FitLog 现有 6 个训练部位（胸/背/肩/手臂/核心/臀腿），不引入临床分科命名，避免训练场景理解成本。
3. **身体地图几何**：粗粒度渲染继续使用已集成的 MIT MuscleMap 21 槽位多边形作为基线，保证历史动作权重、课表生成、身体热力图、旧 UI 不回归；新细分束轮廓为原创绘制，**不直接描摹任何版权解剖图谱**，须按起止点/体表投影绘制并经双人复核。
4. **训练动作匹配**：优先使用动作库原始中文肌肉标签作为细分束「直接命中」（例如 `上胸`→胸大肌上束、`臀中肌`→臀中肌、`比目鱼肌`→比目鱼肌）；动作库未提供细分标签的细分束回退到旧 21 槽位权重（manifest 中记为 legacy fallback），避免出现「选了没动作」。
5. **科普边界**：所有插图仅用于健身发力示意与学习参考，不用于疾病诊断、手术定位或康复处方；深层/不可见结构（肩袖、盆底肌）在 UI 中以文字说明 + 简化深层示意表达，不伪装成体表可见肌肉。

## 3. Google Flow 统一出图规范

### 3.1 统一风格
- 画风：扁平化医学示意矢量风（flat medical illustration），2D 正面解剖学体位，细而均匀的轮廓线（2px 等效），无写实皮肤纹理、无 3D 渲染、无阴影渐变。
- 配色：中性肤色底 `#EFE3D8`（明）/ `#D9C7B8`（暗）；未选中肌肉填充 `#D8B4A0`；肌腱/筋膜 `#F4EDE7`；轮廓线 `#5B4636`。**选中高亮颜色不烘焙进图片**，由 App 依据多边形/遮罩实时叠加，避免为每个状态重复出图。
- 背景：纯白或透明（推荐透明 PNG，便于深色模式叠加）。
- 禁止：任何文字/数字/字母/水印/logo/箭头/标注线；禁止多余肢体、截断头脚、错误肌肉数量；禁止色情化或夸张性别特征；禁止照搬版权图谱的构图与线条。
- 视角：男性/女性各一套；正面（anterior）与背面（posterior）成对；头朝向一致、比例一致（同一性别正背面身高占画布比例相同，便于切换）。

### 3.2 规格与命名
- 生成规格：Google Flow 方图最高可用分辨率（建议 ≥1024×1024），PNG 原图存 staging 目录不进 APK。
- 入包规格：人工复核 → 裁切/对齐 → WebP 长边 1024，单张 ≤80KB（肌肉区域图可 ≤60KB）；如需在 Android 端叠加遮罩，同时保留同名 PNG 遮罩用于生成轮廓校验（可选）。
- 命名：`tax_<nodeId>_<male|female>_<front|back>.webp`；基础轮廓 `base_<male|female>_<front|back>.webp`；器械线稿沿用 `EquipmentIconView` 矢量而非位图，动作图沿用 `exercises/<libId>_0.webp` / `_1.webp`。
- 落盘位置：最终 WebP 放 `app/src/main/assets/muscles/`（新建），资源 manifest `assets/muscle_art_manifest.json` 记录 nodeId/gender/view/file/sha256/reviewedBy/reviewedAt；`muscle_taxonomy.json` 的 `artStatus` 始终与 manifest 保持一致。

### 3.3 Prompt 模板（英文主用，中文参考）
```
Flat 2D medical illustration of a [male/female] human body, [anterior/posterior] view, full body head to toe,
anatomical position, neutral light skin tone #EFE3D8, muscles in muted terracotta #D8B4A0, clean 2px brown outline #5B4636,
plain pure white background, even lighting, no text, no labels, no arrows, no watermark, no logo, no shading, no 3D render,
textbook vector style, symmetric, accurate anatomy, [region / specific muscle name] region only clearly delineated with clean boundaries,
no sexualized features, no exaggerated proportions, educational fitness anatomy chart style.
```
```
负面提示词：text, letters, numbers, labels, arrows, watermark, logo, extra limbs, extra fingers, deformed, cropped feet, cropped head,
photorealistic, 3d render, wet skin, shiny, exaggerated genitals, sexualized, fantasy armor, tattoo, clothing, background objects, blurry,
asymmetric, duplicated muscle, wrong anatomy.
```

### 3.4 出图流程与复核
1. Flow 按 Batch 生成 → 人工初筛（构图/风格/比例）→ 丢弃不合格图并记录原因。
2. 解剖复核（对照第 2 节参考依据）：起止点/体表投影/左右对称/男女差异（肩宽、骨盆宽、胸部轮廓、臀部轮廓按生理差异自然表达，不夸张）。
3. 对齐复核：与 `body_map.json` 旧 21 槽位叠加检查（新图可用作美术参考，不改变旧多边形坐标；如需替换旧槽位，另开 task 并跑 `G3MuscleTaxonomyTest` 与身体地图回归）。
4. 压缩入包 → 更新 manifest/taxonomy → 跑资源测试与模拟器走查。

## 4. 任务批次清单（Google Flow 出图）

| 批次 | 内容 | 数量 | 优先级 | 状态 | 验收 |
|---|---|---|---|---|---|
| G3-A1 | 男女基础轮廓（male/female × front/back） | 4 | P0 | 待 Flow 启用 | 头脚完整、比例一致、无文字、深浅色均可叠加 |
| G3-A2 | 6 部位区域参考图（6 × 2 性别 × 2 面） | 24 | P1 | 待 Flow 启用 | 区域边界清晰、与基础轮廓同源 |
| G3-B | 23 肌群图（23 × 2 性别 × 2 面） | 92 | P1（高频 8 组 P0） | 待 Flow 启用 | 每张只突出一个肌群，边界准确 |
| G3-C | 52 个有旧槽位映射的细分束（52 × 2 × 2） | 208 | P2（上胸/臀中肌/比目鱼肌/腹直肌上下部等 12 个高频优先 P1） | 待 Flow 启用 | 与所属肌群图层次一致，细分边界可辨 |
| G3-D | 5 个深层节点（肩袖 4 + 盆底肌）深层示意（5 × 2 性别，正或背单面） | 10 | P2 | 待 Flow 启用 | 简化示意、带「深层结构」说明，不伪装为体表可见 |
| G3-E | 动作插图统一重绘（见第 6 节） | 204 × 2（分批） | P0: 15 schematic；P1: 30 ref；P2: 159 exact | 待 Flow 启用 | 起始/峰值双图风格与肌群图一致、器械正确、无文字 |

**合计上限**：肌群/轮廓类 4 + 24 + 92 + 208 + 10 = **338 张**。若采用「App 用旧多边形高亮 + 仅出细分束差异图」的降本方案，可把 G3-A2/G3-B 合并为参考图，优先保障 G3-A1 与 G3-C 的高频 12 个细分束。

**高频优先细分束 12 个**：`pec_major_clavicular`（上胸）、`pec_major_abdominal`（下胸）、`deltoid_lateral`（肩中束）、`deltoid_posterior`（肩后束）、`latissimus_dorsi`（背阔肌）、`trapezius_upper`（上斜方）、`gluteus_medius`（臀中肌）、`gluteus_maximus`（臀大肌）、`vastus_medialis`（股内侧肌）、`rectus_femoris`（股直肌）、`biceps_femoris`（股二头肌）、`gastrocnemius_medial`（腓肠肌内侧头）。

## 5. 器械重绘任务清单（42 条器械 / 36 类图标）

### 5.1 重绘规范
- 统一 24×24 设计网格、1.5~2px 圆端描边、线性单色 `currentColor`（继承 palette，不烘焙颜色），器械固定 3/4 视角、自由重量侧面视角，同一类器械共享同一视觉语言。
- 输出为 `EquipmentIconView` 内 Canvas 矢量路径（不是位图），每类图标补充 `contentDescription` 语义名；48dp 必须可辨认，96dp 细节清晰；浅色/深色主题对比度 ≥4.5:1。
- 新增缺失图标（`preacher_curl_machine` 等已存在但未被器械条目引用者一并纳入成套检查）；旧 42 条 `equipment` 的 `icon` 字段保持不变或仅做兼容映射，必须通过既有肌肉/器械单测。

### 5.2 器械索引与重绘状态

| 优先级 | 器械 key | 名称 | 图标 id | 状态 |
|---|---|---|---|---|
| P0 | `chest-press` | 坐姿推胸训练器 | `press_machine` | 待重绘评审 |
| P0 | `pec-deck` | 蝴蝶机 / 夹胸飞鸟机 | `pec_deck` | 待重绘评审 |
| P0 | `shoulder-press` | 坐姿器械推肩机 | `shoulder_press_machine` | 待重绘评审 |
| P0 | `lateral-raise` | 器械侧平举机 | `lateral_raise_machine` | 待重绘评审 |
| P0 | `lat-pulldown` | 高位下拉训练器 | `pulldown` | 待重绘评审 |
| P0 | `seated-row` | 坐姿划船训练器 | `row_machine` | 待重绘评审 |
| P0 | `leg-press` | 坐姿腿举机（45°/水平） | `leg_press` | 待重绘评审 |
| P0 | `hack-squat` | 哈克深蹲机 | `leg_press` | 待重绘评审 |
| P0 | `leg-curl` | 腿弯举机（腘绳肌） | `leg_curl_machine` | 待重绘评审 |
| P0 | `leg-extension` | 腿屈伸机（股四头肌） | `leg_extension_machine` | 待重绘评审 |
| P2 | `hip-abduction` | 髋外展 / 内收训练器 | `abduction_machine` | 待重绘评审 |
| P2 | `calf-raise` | 提踵机（小腿训练器） | `calf_raise_machine` | 待重绘评审 |
| P0 | `biceps-curl` | 二头弯举机 / 牧师凳 | `preacher_curl_machine` | 待重绘评审 |
| P0 | `triceps-machine` | 三头下压 / 臂屈伸器械 | `arm_machine` | 待重绘评审 |
| P2 | `ab-machine` | 腹肌卷腹训练器 | `ab_machine` | 待重绘评审 |
| P0 | `smith` | 史密斯机（固定轨道杠铃） | `smith_machine` | 待重绘评审 |
| P0 | `cable` | 龙门架绳索训练器 | `cable_machine` | 待重绘评审 |
| P0 | `barbell` | 杠铃（配深蹲架/卧推架） | `barbell` | 待重绘评审 |
| P0 | `dumbbell` | 哑铃（配可调哑铃凳） | `dumbbell` | 待重绘评审 |
| P1 | `pullup_bar` | 单杠 / 引体向上架 | `pullup_bar` | 待重绘评审 |
| P1 | `dip_bar` | 双杠臂屈伸架 | `dip_bar` | 待重绘评审 |
| P1 | `bodyweight` | 徒手自重训练（无需器械） | `body_mat` | 待重绘评审 |
| P2 | `stretch_mat` | 瑜伽垫拉伸与放松位 | `body_mat` | 待重绘评审 |
| P2 | `foam_roller` | 泡沫轴（自我筋膜放松） | `foam_roller` | 待重绘评审 |
| P1 | `treadmill` | 跑步机 | `cardio_treadmill` | 待重绘评审 |
| P1 | `elliptical` | 椭圆机（交叉训练机） | `cardio_elliptical` | 待重绘评审 |
| P1 | `bike` | 动感单车 / 健身车 | `cardio_bike` | 待重绘评审 |
| P1 | `rower` | 划船测功仪（风阻划船机） | `rower_machine` | 待重绘评审 |
| P1 | `stair_machine` | 爬楼机（楼梯机 / StairMaster） | `cardio_stairs` | 待重绘评审 |
| P1 | `stepper` | 登山踏步机 / 迷你踏步器 | `cardio_stairs` | 待重绘评审 |
| P1 | `skierg` | 风阻滑雪机（SkiErg） | `skierg` | 待重绘评审 |
| P1 | `jump_rope` | 跳绳 | `jump_rope` | 待重绘评审 |
| P2 | `band` | 弹力带（阻力带） | `band` | 待重绘评审 |
| P2 | `medicine_ball` | 药球（重力训练球） | `ball` | 待重绘评审 |
| P2 | `ab_wheel` | 健腹轮 | `ab_wheel` | 待重绘评审 |
| P2 | `romanchair` | 罗马椅 / 山羊挺身凳 | `romanchair` | 待重绘评审 |
| P2 | `pullup_generic` | 固定横杆 / 引体架 | `pullup_bar` | 待重绘评审 |
| P2 | `chair_bench` | 训练凳 / 稳固椅凳 | `bench` | 待重绘评审 |
| P2 | `wall_door` | 墙面 / 门框支撑拉伸位 | `wall` | 待重绘评审 |
| P2 | `stairs` | 楼梯台阶（有氧爬楼） | `cardio_stairs` | 待重绘评审 |
| P2 | `leverage_generic` | 固定器械训练机（插片/挂片） | `press_machine` | 待重绘评审 |
| P2 | `cardio_generic` | 有氧训练器械 | `cardio_treadmill` | 待重绘评审 |

## 6. 动作插图（204 个动作）统一任务

| 批次 | 范围 | 数量 | 说明 |
|---|---|---|---|
| G3-E1 | `imageKind=schematic` 动作 | 15 | 当前为简图/占位示意图，优先用 Flow 重绘为统一风格双图 |
| G3-E2 | `imageKind=ref` 动作 | 30 | 参考图/非统一来源，复核后替换 |
| G3-E3 | `imageKind=exact` 动作 | 159 | 与 Flow 新风格统一重绘（可按高频肌群/复合动作分批） |

- 动作图统一要求：每个动作 2 张（0=起始位，1=发力/峰值位），同一模特（与肌群图同风格）、同一视角、同一画布比例；器械与人体交互关系准确；无文字/箭头/数字。
- 文件命名与尺寸沿用现有：`assets/exercises/<libId>_0.webp`、`<libId>_1.webp`；新图替换前保留旧图到 staging；替换后跑图片存在性校验（`exercises.json` 全部 img0/img1 可解析）与模拟器抽查。
- 器械动作优先核对：史密斯机、坐姿推胸、蝴蝶机、高位下拉、坐姿划船、倒蹬/哈克深蹲、腿屈伸/腿弯举、绳索、哑铃/杠铃、跑步机/椭圆机/单车/划船机/爬楼机/跳绳。

## 7. 接入与验收门禁

1. **资源校验准备（2027-01-03 已落地元数据校验）**：`assets/muscle_art_manifest.json`（schema `fitlog.muscle.art.manifest/v1`，当前 `status=pending_google_flow_generation`、items 为空）+ `core/muscle/MuscleArtManifest.kt`（解析/命名规则 `expectedFile`/`validate`/`missingKeys`/`coverage`）+ `G3MuscleArtManifestTest` 4 项（pending 空清单合法、命名与范围计数 334 张=81 体表节点×4+5 深层面×2、4 类图全覆盖=100%、非法条目/重复/坏 sha/深层背面拒绝）。**文件存在性、体积上限、sha256 与磁盘一致、真实入包检查待出图后追加**；`artStatus` 只有在全部 P0 批次复核后才可从 `pending_google_flow_generation` 推进。
2. **回归**：`G3MuscleTaxonomyTest`（层级、旧 21 槽位覆盖、粗/细选择、动作匹配、非法数据拒绝）+ 既有 `ReviewRegressionTest` 身体地图/动作库回归 + 离线 Harness `G3 肌肉层级分类与动作匹配` 套件。
3. **模拟器走查**：男/女轮廓切换、正/背面热力图、粗选部位/肌群/细分束、深浅主题、48dp 触控。
4. **发版节奏**：属于 V2.15.0 本地开发批次；不单独为出图发版，待 G3 完整里程碑（数据模型 + 出图 + 层级选择 UI + 器械/动作图）走查后再统一发版同步。

## 8. 层级总表（由 `muscle_taxonomy.json` 生成）

### 胸部（`chest`，Chest）

| 肌群 | 细分束（legacy 槽位） |
|---|---|
| 胸大肌 `group_chest_pec_major` | 胸大肌上束（chest）；胸大肌中束（chest）；胸大肌下束（chest） |
| 胸小肌 `group_chest_pec_minor` | 胸小肌（chest） |
| 前锯肌 `group_chest_serratus` | 前锯肌（serratus） |

### 背部（`back`，Back）

| 肌群 | 细分束（legacy 槽位） |
|---|---|
| 背阔肌 `group_back_lats` | 背阔肌（lats）；大圆肌（lats,upper-back） |
| 斜方肌 `group_back_trapezius` | 斜方肌上束（trapezius）；斜方肌中束（trapezius,upper-back）；斜方肌下束（trapezius,upper-back） |
| 菱形肌与肩胛提肌 `group_back_scapular` | 菱形肌（upper-back）；肩胛提肌（upper-back） |
| 下背竖脊肌群 `group_back_erectors` | 竖脊肌（lower-back）；多裂肌（lower-back）；腰方肌（lower-back） |

### 肩部（`shoulders`，Shoulders）

| 肌群 | 细分束（legacy 槽位） |
|---|---|
| 三角肌 `group_shoulders_deltoid` | 三角肌前束（front-delts）；三角肌中束（side-delts）；三角肌后束（rear-delts） |
| 肩袖肌群 `group_shoulders_rotator` | 冈上肌（deep/无旧槽位）；冈下肌（deep/无旧槽位）；小圆肌（deep/无旧槽位）；肩胛下肌（deep/无旧槽位） |

### 手臂（`arms`，Arms）

| 肌群 | 细分束（legacy 槽位） |
|---|---|
| 肱二头肌 `group_arms_biceps` | 肱二头肌长头（biceps）；肱二头肌短头（biceps） |
| 肱肌 `group_arms_brachialis` | 肱肌（biceps） |
| 肱三头肌 `group_arms_triceps` | 肱三头肌长头（triceps）；肱三头肌外侧头（triceps）；肱三头肌内侧头（triceps） |
| 前臂肌群 `group_arms_forearm` | 肱桡肌（forearm）；前臂屈肌群（forearm）；前臂伸肌群（forearm） |

### 核心（`core`，Core）

| 肌群 | 细分束（legacy 槽位） |
|---|---|
| 腹直肌 `group_core_rectus` | 腹直肌上部（abs）；腹直肌下部（abs） |
| 腹斜肌 `group_core_obliques` | 腹外斜肌（obliques）；腹内斜肌（obliques） |
| 深层核心 `group_core_deep` | 腹横肌（abs）；盆底肌（deep/无旧槽位） |

### 臀腿（`legs`，Glutes & Legs）

| 肌群 | 细分束（legacy 槽位） |
|---|---|
| 臀肌与髋外侧 `group_legs_glutes` | 臀大肌（gluteal）；臀中肌（gluteal）；臀小肌（gluteal）；阔筋膜张肌（gluteal） |
| 髋屈肌 `group_legs_hipflexors` | 髂腰肌（hip-flexors） |
| 股四头肌 `group_legs_quads` | 股直肌（quadriceps）；股外侧肌（quadriceps）；股内侧肌（quadriceps）；股中间肌（quadriceps） |
| 腘绳肌 `group_legs_hamstrings` | 股二头肌（hamstring）；半腱肌（hamstring）；半膜肌（hamstring） |
| 内收肌群 `group_legs_adductors` | 内收长肌（adductors）；大收肌（adductors）；股薄肌（adductors） |
| 小腿三头肌 `group_legs_calves` | 腓肠肌内侧头（calves）；腓肠肌外侧头（calves）；比目鱼肌（calves） |
| 小腿前外侧肌群 `group_legs_shin` | 胫骨前肌（tibialis）；腓骨长肌（tibialis） |

> 深层/无旧槽位节点：冈上肌（`supraspinatus`）、冈下肌（`infraspinatus`）、小圆肌（`teres_minor`）、肩胛下肌（`subscapularis`）、盆底肌（`pelvic_floor`）；`artRequirement=deep_not_rendered_requires_dedicated_art_review`。

## 9. 进度追加（2027-01-03 续6）
- **本机可推进部分**：肌肉探索器已接入 `MuscleCatalogRepo.taxonomy`，实现「按肌群层级选择」树（部位→肌群→细分束）、粗/细粒度切换、搜索（中/英/拉丁/别名）、清除选择，并按 `matchScore` 过滤动作列表与组课候选池；模拟器走查通过（细节见 `GOALS_RECURSIVE.md` 续6）。
- **仍未执行（等待 Flow）**：G3-A1/A2/B/C/D 出图批次、器械 36 类线稿重绘、204 动作图统一替换；`artStatus` 保持 `pending_google_flow_generation`。
- **资源校验准备（已落地，2027-01-03 续8）**：`assets/muscle_art_manifest.json`（空清单，pending）+ `MuscleArtManifest` 解析/校验/覆盖率 + `G3MuscleArtManifestTest` 4 项；双 Flavor 单测各 219 项；出图后只需填 manifest 与图片文件并追加磁盘校验，不改业务逻辑。
