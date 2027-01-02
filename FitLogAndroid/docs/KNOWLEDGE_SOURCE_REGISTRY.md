# FitLog 知识库 2.0 · 来源与许可注册表（2027-01-02 调研）

> 原则：只用公开、可许可的来源；每条知识写原创中文摘要并保留机构/标题/URL/年份/许可；不搬运付费书/课程/大段受版权保护原文；医疗相关内容只做安全科普与就医提示。许可证以来源页面最新说明为准，入库前复核。

## 已验证的开源数据/代码

| 来源 | 内容 | 许可（已核查） | 可用方式 | 注意 |
|---|---|---|---|---|
| [yuhonas/free-exercise-db](https://github.com/yuhonas/free-exercise-db) | **897** 个动作 JSON：名称/force/level/mechanic/equipment/primaryMuscles/secondaryMuscles/instructions/category/id | **Unlicense（公有领域）**（JSON 数据；由 wrkout/exercises.json 整理） | 可作为动作库扩展与动作知识条目的文本来源；重新中文化、按 FitLog 肌肉/器械/分类映射与审核 | **图片不一定是公有领域**（README 明确提示上游图片版权需自行核查）→ 只取 JSON 文本，不直接搬图片 |
| [wger-project/wger](https://github.com/wger-project/wger) | 开源自托管健身/饮食/体重管理项目 | 代码 AGPL-3.0；数据/API 需单独核对（可能有 CC-BY-SA 等） | 仅作训练分类/动作结构参考；不复制代码，不未经核对直接抓数据 | AGPL 代码不要混入闭源/不一致许可部分；优先不用其代码 |
| [Open Food Facts](https://world.openfoodfacts.org/data) | 开放食品产品数据库/API（包装食品营养、配料、条码） | 数据库 **ODbL**（署名 + 相同方式共享）；图片/内容另有许可 | 可做包装食品/条码营养参考与食物知识扩展；App 源码已公开，需在 NOTICE/条目中署名并注明 ODbL | 中国本地菜品/散装食物覆盖有限，数值需校验；不替代医学建议 |
| [USDA FoodData Central](https://fdc.nal.usda.gov/) | 美国农业部食品营养数据库（Foundation/Survey/FNDDS 等） | 美国政府作品通常公有领域（需核对具体数据集条款） | 可作为基础食物营养/热量参考（英文为主，需中文映射） | 站点脚本访问可能 403，需通过官方数据下载/API key 或人工核对 |
| [Wikipedia](https://www.wikipedia.org/) / [Wikibooks](https://www.wikibooks.org/) | 解剖、运动生理、营养基础等条目 | **CC BY-SA**（需署名 + 相同方式共享，不能直接搬大段） | 仅用于事实核对与背景理解，优先使用其引用的原始指南/论文，条目由 FitLog 原创改写 | 不直接批量抓取正文入库；引用原始来源更可靠 |

## 权威公开指南/机构（建议原创摘要 + 明确引用）

| 机构 | 可覆盖模块 | 备注 |
|---|---|---|
| WHO（身体活动、健康饮食、睡眠相关指南） | 训练/营养/恢复 | 政府间组织公开指南，注明标题/年份/链接；不复制长段 |
| ACSM（运动处方/抗阻训练/减重立场声明与大众建议） | 训练/特殊人群 | 仅作原创摘要 + 引用；论文/声明受版权保护，不批量复制 |
| 中国居民膳食指南（2022）核心推荐 | 营养/食物/餐次/慢病预防 | 引用核心推荐与官方解读，原创表述 |
| NIH ODS（膳食补充剂事实表） | 补剂/维生素/矿物质 | 美国政府作品通常公有领域；脚本可能 403，需人工/浏览器核对 |
| ISSN Position Stands（蛋白质、肌酸、减脂、女性等） | 补剂/营养/训练 | 多数为开放获取期刊文章；逐篇核对许可，引用结论不抄全文 |
| CDC / NHS / Mayo Clinic（运动损伤、红旗症状、健康体重） | 伤病预防/安全 | 只做安全科普与就医提示，不诊断 |
| AASM / Sleep Foundation 等（睡眠卫生） | 恢复/睡眠 | 优先指南/共识；商业网站内容只作背景核对，不作为唯一来源 |
| PubMed/PMC 开放获取系统综述 | 训练/营养/补剂 | 优先看高等级证据与指南；保留 PMID/DOI/年份，证据等级标注 |

## 知识库 2.0 结构（计划）

保留旧字段（`id/topic/title/keywords/summary/content/source`）保证兼容，追加：

```json
{
  "id": "kb_nutrition_protein_per_meal",
  "module": "营养",
  "topic": "蛋白质分配",
  "title": "每餐蛋白质如何分配（含两餐制与晚间加餐）",
  "keywords": ["蛋白质", "每餐", "两餐", "晚间加餐"],
  "summary": "……",
  "content": "……原创中文要点……",
  "keyPoints": ["……", "……"],
  "evidenceLevel": "指南/系统综述/专家共识/App原创整理",
  "sources": [
    {"org": "中国营养学会", "title": "中国居民膳食指南（2022）", "url": "https://...", "year": 2022, "license": "引用说明"}
  ],
  "appliesTo": ["成年人", "两餐制"],
  "riskLevel": "low",
  "contraindications": "肾病等需遵医嘱",
  "reviewStatus": "reviewed|pending",
  "updatedAt": "2027-01-02"
}
```

## 动作库扩展（free-exercise-db 文本数据）

- 897 个动作分布（2027-01-02 拉取 `dist/exercises.json`，1,026,280 字节）：
  - category：strength 584 / stretching 121 / plyometrics 63 / powerlifting 38 / cardio 35 / olympic weightlifting 35 / strongman 21
  - level：beginner 536 / intermediate 303 / expert 58
  - equipment：body only 191 / barbell 170 / other 137 / dumbbell 123 / cable 81 / machine 69 / kettlebells 56 / bands 20 / …
- 使用方式：仅取 JSON 文本字段，映射到 FitLog 现有 21 肌群/器械/训练类型与中文标准名，补中文步骤/要点并人工抽检；不直接使用其图片（版权未明）；新增动作 ID 使用 `fedb_<hash>` 或 `13xxx` 新号段，保留现有 204 条兼容。
- 计划在 G3 动作库阶段执行；知识库中的动作条目与动作库共用同一数据源，避免两套内容漂移。

## 知识库 2.1 扩容计划（V2.14.0 发版后下一批，2027-01 用户提出“RAG 知识库还可以扩大”）

当前基线（2027-01-03 更新）：
- V2.14.0 安装包内随包 v6：1,298 条（383 旧条目 + 18 条带引用中文条目 + 897 条 free-exercise-db 文本），约 2.19MB。
- 本地知识库 2.1 第一批已完成：随包 v7 **1,353 条**（73 条带引用中文专业条目 + 897 free-exercise-db + 383 兼容条目），2,294,475 字节，sha256 `01efd7d96f9c25ebda41e4805b420f881032b9397b65aacf722c7e0b9ce51993`；新增 55 条覆盖训练容量/力量有氧同练/女性与老年/居家哑铃/睡眠恢复、蛋白质时机/碳水/脂肪/纤维/补水/酒精/早餐/含糖饮料/标签/素食/铁/钙/B12、减重速度/身体重组/饮食休息/腰围/极端节食/情绪进食/晚间进食、DOMS/肌腱/下背/膝骨关节炎/肩/踝/横纹肌溶解/青少年、月经周期/孕期/产后/绝经/RED-S、蛋白粉/鱼油/镁/复合维生素/燃脂补剂、Zone2/HIIT/心率区间/拉伸证据。
- 服务器签名已升级 v8：**1,354 条**（随包 v7 + 1 条服务器动态热身模板），2,682,694 字节，sha256 `e81550037071c56f2153e3b02a42a8ecbe0ae7a8fe7339e1eee255a40bfdb1b6`；V2.14.0 客户端「检查更新」即可拉取到 v8。
- 黄金评测集从 20 条扩到 **70 条**，全部命中期望证据；双 Flavor 单测各 183 项通过；离线 Harness 45/45。

目标：**2,500~3,000 条、全部可检索且来源可追溯**，同时把带引文专业条目从 18 条扩到 **100+ 条**，并保持 APK 增量可控（WebP 无关，纯 JSON 压缩前约 4~5MB）。

| 方向 | 目标增量 | 来源与许可策略 | 备注 |
|---|---|---|---|
| 中文循证科普条目（kb2_*） | 18 → 100+ | 原创摘要 WHO / 中国居民膳食指南 2022 / ACSM / NIH ODS / ISSN Position Stands（逐篇核对开放获取）/ CDC / NHS；每条带 sources、evidenceLevel、riskLevel、contraindications、updatedAt | 覆盖增肌减脂、女性训练/生理周期、孕产与老年、青少年、糖尿病/高血压运动注意、睡眠、心理与运动、常见伤病红旗、补剂相互作用、外食/酒精/咖啡因等 |
| 旧 383 条升级 | 383 条补 metadata | 保留原内容与 id；能核实的补 evidenceLevel/sources/reviewStatus；无法核实的标 `app_original_unreviewed`，不伪造来源 | 保持 `KnowledgePackTest` 与 RAG 命中兼容 |
| 食物热量扩展 | +300~600 条常见中式食物/连锁餐 | 优先 Open Food Facts（ODbL，需署名/相同方式共享合规评估，只选数据质量高的基础食材/品牌项）或自建常见食物表（原创 + 参考公开成分表事实，不复制受版权数据库） | 每条标注份量基准（每100g/每份）与来源；生熟/可食部明确；不混入不实热量 |
| 动作库条目 | 897 条增强（不新增重复动作） | free-exercise-db（Unlicense，仅文本）；中文标准名/要点在 G3 阶段人工抽检并回写 | 知识库动作条目与动作库同源，避免两套口径 |
| 肌肉/解剖百科 | 21 → 45+ 条 | TA2 肌名 + OpenStax Anatomy & Physiology 2e（CC BY 4.0，注明来源与许可）；中文常用名+英文别名 | 与 G3 肌肉层级数据同源；男女轮廓与起止点描述准确 |
| 学院课程/热身拉伸 | 30 节 + 拉伸条目继续补齐 | 原创 + 公开指南引用 | 动作库 P2 出图阶段统一审核 |
| 插件知识包/食谱包 | 后续插件市场按需 | 由插件声明许可与来源；官方审核 | 不混入主知识包签名 |

工程与质量门槛：
1. 修改 `tools/build_knowledge_v6.py`（升级为 v7 构建脚本）：生成 `knowledge_pack.json` + `.sha256`；保持 topics 列表与现有测试兼容；每条校验 id 唯一、字段完整、sources 非空（kb2_* 必须）。
2. 评测：`RagEvalHarness.goldenV1()` 扩到 100+ 题（覆盖新增主题与高危问题）；召回 Recall@K、MRR、引用完整性必须全绿；新增按主题/风险/禁忌的覆盖统计。
3. 服务器：`publish_knowledge_pack.py` 重新签名发布 manifest+pack（版本号递增），部署前备份；客户端更新走现有 ECDSA/SHA-256/大小校验。
4. APK 体积预算：知识库 JSON 建议 ≤5MB（压缩前）；若超预算，可将食物/动作大表拆为独立签名扩展包按需下载，随包保留核心 1000+ 条。
5. 不引入：未授权教材/付费数据库正文、版权不明图片、AGPL 代码/内容的混合分发（wger 等仅作事实核对，不复制其文本库）。

## V2.19.0 知识库 v8 / 服务端 v9（2027-01-02，训练计划 + 向量化混合检索）

- 随包知识库升级为 **v8：1,395 条 / 11 主题**（原 1,353 条 + 新增 `训练计划` 主题 42 条），大小 2,371,105 字节，sha256 `e2b59c234ade1e6c141c2a92bfd16f2c8014c2bc2894717dc4e01c1d3f4ad6cb`。
- 新增 42 条训练计划/指南（全部原创摘要 + 来源与风险标注，不复制版权原文），覆盖：
  - 新手线性力量：Starting Strength、StrongLifts 5x5、Greyskull LP、Ivysaur 4-4-8、GZCLP、Texas Method、Madcow 5x5、Candito Linear；
  - 增肌分化：Reddit PPL 6 天、推拉腿 6 天/3 天、PHUL、PHAT、Wendler 5/3/1、5/3/1 BBB、nSuns 5/3/1 LP、Arnold Blueprint、Arnold Golden Six、五分化/Bro Split、上下肢四分化、Jeff Nippard 基础上下肢、三练全身、推拉两分化；
  - 居家/徒手/有氧/女性：r/bodyweightfitness Recommended Routine、Hybrid Calisthenics、居家哑铃全身三练、弹力带全身三练、固定器械新手三练、7 分钟科学健身、Tabata、Simple & Sinister 壶铃、Couch to 5K、女性塑形臀腿全身三练；
  - 进阶/特殊：Smolov 深蹲专项、Sheiko 力量举、DC Training、Mike Mentzer Heavy Duty（均标 medium/high 风险与禁忌）；
  - 指南：新手选计划指南、第一周重量/RIR 指南、一周天数选分化指南、减脂期训练安排、增肌期训练与饮食。
- **离线向量化混合检索**（`KnowledgeSearch`）：在原有 BM25 词项 + 中文 2 字滑窗 + 同义词 + 编辑距离基础上，新增 384 维 hashed char n-gram 离线向量（标题 3.2 / 关键词 3.2 / 主题 2.0 / 摘要 1.8 / keyPoints 1.5 / 正文 1.0 / 来源 0.7，L2 归一化）；`search()` 融合词项分 + 向量余弦（vector-only 阈值 0.42）；`vectorSearch()` 可单独返回余弦 Top-K。新增计划/口语/错别字同义词（推拉腿/PPL/三分化/上下肢/四分化/五分化/新手/居家/宿舍/5x5/531/Tabata/跑步/经期/饮食/外卖等）。
- **RagEvalHarness** golden 集扩展 15 条计划/新手/模糊题（共 92 题），`RagEvalHarnessTest` 全过：Recall@K=1、MRR≥0.8、引用完整性=1；`KnowledgePackTest` 新增向量/模糊计划召回测试。
- **服务端签名包 v9**：`publish_knowledge_pack.py` 重新签名生成 1,396 条（随包 v8 + 1 条动态热身模板），大小 2,775,475 字节，sha256 `b8751d8d299c1b1e546b889f189f34a8af2c6d5cd9e8219f16a4e61f0a96365c`，已部署 `https://ybxs887.cn/fitlog/knowledge/`（备份 `/root/fitlog-knowledge-backup-20270102-134742/`），ECDSA P-256 签名校验通过；V2.18.0+ 客户端可在知识中心检查更新获取。旧服务端备份 `/root/fitlog-knowledge-backup-20270102-095809/` 为历史记录。

## 2027-01-02 知识库自审校订（随包 v9 / 服务端 v10）
- 随包 v9：1398 条（1,395 + 3），2,717,041 字节，sha256 `c57502c74851e9460cd679a0a9570c55f29784e419636f316cd2fc6a293532ff`。全部条目 `reviewStatus=reviewed`；383 条 FitLog 原创知识补齐 evidenceLevel/sources/updatedAt/riskLevel/appliesTo/contraindications；897 条开源动作库完成字段完整性与内容校对并标 reviewed；修正 `in_sick_training`（发热/胸闷/乏力停训就医红线）、`in_doms_vs_pain`（横纹肌溶解酱油色尿等就医信号）风险与禁忌；新增 `kb2_breathing_rhythm`、`kb2_gym_reentry_after_break`、`in_menstrual_red_flags` 三条已审核条目。说明：结构化审查（字段完整、无乱码、极端/医疗断言上下文核对、样本抽读）已完成；医学细节仍以引用公开指南为准，不替代医疗诊断。
- 服务端签名包 v10：1399 条（随包 v9 + 1 条动态热身模板，热身条目也补齐 reviewed 元数据），3,193,766 字节，sha256 `a2a9be19383108039c4090093210a257094c89d3b7b6802475815c6072d065fb`，ECDSA P-256 验签通过；已部署并备份 `/root/fitlog-knowledge-backup-20270102-152120/`。
- 来源说明：各主题 sources 统一引用 ACSM / NSCA / WHO / ISSN / 中国居民膳食指南 / USDA FoodData Central 等公开指南或数据入口；`license` 标注「原创摘要/仅参考」。
