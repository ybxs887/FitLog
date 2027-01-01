# FitLog 总路线图与阶段计划（截至 V2.7.0，2027-01-02）

> 本文件是「已完成 / 未完成」总清单与后续阶段划分；细化技术方案见 `PRODUCT_REVIEW_AND_ROADMAP_2027-01.md`、`WEAR_OS_COMPANION_PLAN.md`、`PLUGIN_ARCHITECTURE_V3.md`、`DYNAMIC_FEATURES_AND_MARKETPLACE.md`、`IOS_KMP_STRATEGY.md`、`server/DEPLOYED.md`。

> **最新状态（V2.7.0，2027-01-02）**：公共试用额度已**默认开启**并覆盖 AI 私教 + 拍照识菜 + 文字营养分析（`deepseek-flash` 支持看图，¥0.50/设备共用，按官方高峰/空闲、缓存命中/未命中价计费）；公共百度识菜接口与 30 次/设备限额已实现，待服务器补齐百度 Key 对（API Key + Secret Key）后启用，未启用/用完自动改用公共 AI 看图；训练中心 2.0 首屏/动作卡片/固定完成条已重做并修复底部留白。**用户确认：Wear OS 手表 App 与 iOS/KMP 放到最后阶段才实现，当前仅保留文档，不投入开发。**

## 一、已完成（已发布）

| 版本 | 内容 | 状态 |
|---|---|---|
| V1.0～V2.3.2 | 本地优先训练记录/课表/饮食/体测/打卡/海报/插件/学院/AI 私教基础 | 已发布 |
| V2.3.3 | 计划规范化命名、来源标签、内容感知查重、AI 精确映射 | 已发布 |
| V2.3.4 | 应用内更新器（update.json + SHA-256 + 签名校验 + FileProvider）、HTTPS 官方下载站、GitHub 开源脱敏 | 已发布 |
| V2.3.5 | P0：饮食渐进披露 + 新用户唯一「记第一餐」、临时动作「仅本次/同步模板」+归档兜底、动作库 204、富卡片、历史列表上提+纠偏折叠、术语统一 | 已发布 |
| V2.4.0 | 修复多组型卡片竖排；「你的数据洞察」离线规则引擎 + 深链；术语统一；AI 输出粒度标签（单日/多日/阶段）；缺失动作搜索反馈 | 已发布 |
| V2.4.1 | 富卡片二期（PR 角标、肌群分布 mini 条、容量趋势小图、再练一次载入草稿）；离线知识包 v1（41 条）+ 知识包页三栏 | 已发布 |
| V2.4.2 | 组次全量换行展示（去掉「+N 组型」）；知识包 v2（84 条）+ 服务器 ECDSA 签名版本化更新 v3（85 条）；AI 检索 Top-3；知识卡片有用/纠错/问私教 | 已发布 |
| V2.4.3 | Health Connect 12 类手表指标读取 + 首页今日手表卡片 + 手表对话框授权诊断/三星引导 + AI 上下文 `todayHealthWatch`；知识库 v3（383 条 / 10 主题，动作库 204/拉伸/食物热量 44/学院 30/肌肉百科 21/科普 84）+ 离线 RAG 模糊检索 + 在线 Top-5/离线引用；服务器 v4（384 条）；海报早餐餐次/插件皮肤修复；Wear OS 规划文档 | 已发布 |
| V2.4.4 | 修复悬浮 AI 私教键盘弹出时输入框被顶到顶部、下方大片空白的 IME 布局 bug（浮动面板外层 `imePadding`，内部不再重复加）；同步补齐总路线图 | 已发布 |
| V2.5.0 | 公共 API 试用额度（服务器网关 + App 试用模式、¥0.50/设备、按 tokens 计费、不存对话正文）；动作库数据修正（13007/13010/13008/13004）；审查与图像计划文档 | 已发布 |
| V2.5.1 | 默认主模型改为 `deepseek-flash`（支持看图）；公共试用网关按 DeepSeek 官方价目区分高峰/空闲与缓存命中；关闭思考模式 | 已发布 |
| V2.6.0 | 公共插件市场：服务器静态 `market/plugins.json` + 客户端默认拉取（HTTPS/校验/缓存/自定义源优先）；首批海报皮肤与餐食搭配包 | 已发布 |
| V2.7.0 | 公共额度默认开启 + 识菜/文字分析接入公共额度（图片转发）；公共百度识菜 30 次/设备（服务器配置后启用）；训练中心 2.0 UI/UX 重做；旧版无 Key 用户升级自动开启 | 当前版本 |

### 已完成的基础设施与规范

- 正式签名证书 `bc4b85d2…` 固定，同包名覆盖升级、不卸载；Release 包自动校验（`package_release.py`）与哈希回填。
- 官方下载站 `https://ybxs887.cn/fitlog/` + `update.json` + 签名知识包 `knowledge/manifest.json`；每次发版备份旧文件。
- 双 Flavor JVM 单测基线 **153+/Flavor**，模拟器 UI 走查归档 `verification/ui_audit_v23x / v24x`；升级链路（含数据与 AI 对话保留）实测通过。
- 公开源码脱敏（无作者基线数据/无 keystore/无私钥），备份在本地 `private-backup/`。

## 二、待办（未完成）——按阶段划分

### 阶段 A：V2.5 体验收口（近期，纯客户端 + 文档）

来自两轮子代理评审（UI/UX 全局评审 + 竞品对标）的高 ROI 项：

1. **P0 全局悬浮 AI 把手遮挡**：默认停靠右下/贴边半隐藏、热区≥48dp、长按才可拖动，避免压正文与左缘返回手势冲突。
2. **P0 今日训练首屏减负**：轮换提示单行化、动作说明/递进建议默认折叠、工具行合并，保证首屏可见第 1 组输入。
3. **海报 2.0**：预览全宽可滚动 + 点击全屏缩放；无数据不出周报；训练海报增加「今日亮点 + PR」；1:1 / 4:5 / 9:16 多画幅；正文/字号在缩略图可读；长图 JPG 与规范文件名；页脚品牌条/可选署名；修 `wechatInstalled` 默认值等。
4. **知识库页功能补全**：浏览「加载更多/全部目录」、卡片默认摘要可展开、触控热区≥48dp、纠错笔记导出/复制；「命中：rir」文案打磨。
5. **数据洞察提权与去重**：训练记录页顶部摘要（Top 2 + 查看全部），合并/移除重复肌群平衡卡；比例约分、统一蛋白目标口径、小样本弱化措辞。
6. **饮食首屏压缩**：模式说明合并、步数入口图标化、饮水卡半高化去重复单位，保证账本首条露出。
7. **视觉与格式一致性**：主流程 emoji → Material 图标；千分位/单位/日期格式统一；`计时 90s` 文案改「休息计时」并只在今日训练显示；0 值状态文案。
8. **鲁棒性专项**：深色硬编码修复（如热身组 `0xFFFEF3C7`）、按钮 `heightIn(min=48.dp)`、TagPill 省略号、平台 AlertDialog 统一 `SafeFormDialog`，360dp + fontScale 1.3/1.5/2.0 + 三键导航回归。
9. **健康/手表细节**：Health Connect 去重（多来源/重叠睡眠）、运动记录读取导入与写入类型区分、诊断信息更细、必要时升级 connect-client 稳定版。
10. **数据可迁移 2.0**：ZIP 导出补充健康缓存/知识包版本/草稿/模板/皮肤；教程笔记纳入备份或明确说明。

### 阶段 B：V2.6 插件体系与公共插件市场（服务器 + 客户端）（V2.6.0 已上线公共插件市场首批；后续做 ECDSA 签名清单/审核/更新）

**插件定位**：
- FitLog 插件 = 声明式扩展包（纯 JSON，无外部代码执行），用于承载**课表包、饮食搭配包、计算器/工具箱、海报主题、AI 提示词/知识包**；与 App 核心解耦，保持「本地优先、无广告、无会员墙」。
- 三档分层：Tier-0 数据包（现有 plan_pack / meal_preset_pack / poster_theme / ai_prompt_pack / calculator）；Tier-1 SDUI 卡片（受限 JSON 组件，与未来 AiBlock 共用渲染器）；Tier-2 沙箱脚本（可选，需强沙箱与审核，优先级低）。

**开发方式**：
- 插件规范文档 + JSON Schema + `PluginValidator`（现有）+ 开发者工具（插件开发/预览/导入导出，现有 `PluginDevToolDialog` 增强）；
- 插件包格式：`*.fitplug`（ZIP 或单 JSON）含 `manifest.json`（id/name/version/kind/minAppVersion/author/license/hash/signature）+ 资源 + 变更日志；
- 签名信任链：官方签名（内置公钥校验，同知识包 ECDSA P-256）与社区未签名包区分提示；支持按 id 更新、卸载回退、本地导出分享。

**公共插件市场放服务器**：
- 复用 `/var/www/html/fitlog/` 静态托管：`market/marketplace.json`（索引：插件列表/版本/大小/sha256/签名/下载地址/兼容版本/标签/截图）+ `market/packages/<id>/<version>.fitplug`；
- 客户端插件市场页拉取索引 → 校验签名与 hash → 下载安装 → 本地插件列表；支持检查更新、举报/下架、离线缓存已安装包；
- 服务器侧：发版脚本打包签名索引；Nginx 静态（无需新进程）；访问统计可只记下载计数（不收集用户数据）；审核规则：禁止网络请求/读取 Key/医疗承诺/侵权素材；后续可加用户投稿仓库（GitHub PR + 自动校验 + 人工审核）。

### 阶段 C：V2.7 公共 Key 试用额度网关（你的服务器上）（V2.7.0 已上线并默认开启；剩余：公共百度 Key 对、节假日表）

**结论：必须在你的服务器上加一个轻量额度网关，Key 绝不能打进 APK**（APK 可被反编译提取 Key，无法按人限额）。

架构（2C2G 服务器可承载，与 SiYuan/Nginx 端口隔离）：

```
FitLog App（无 Provider Key，选择「试用模式」）
   └─ HTTPS POST https://ybxs887.cn/ai-gateway/v1/chat
        Nginx location /ai-gateway/ → 127.0.0.1:8787（systemd 常驻，Go/Node/Python 均可）
          ├─ 校验 install_id（App 首次生成 UUID 存私有目录）+ HMAC/完整性
          ├─ 限流：单 install 每分钟/每天上限；同 IP 多 install 异常风控；全局日/月预算熔断
          ├─ 读取 SQLite：install_id_hash、已花费(分)、token 用量、状态、last_seen
          ├─ 用服务器环境变量中的 DEEPSEEK_API_KEY 转发到 DeepSeek 官方 API（模型如 deepseek-flash/当前官方名，以官方文档为准）
          ├─ 强制 max_tokens、上下文截断、超时与重试；按响应 usage × 官方单价实时扣费，每 install_id 预算上限 ¥0.50（50 分）
          └─ 返回内容 + 剩余额度；超额返回 QUOTA_EXHAUSTED；不存对话正文
App 侧：
   - 我的 → AI 接口：试用模式 / 自带 Key 模式切换；显示剩余试用额度与重置/耗尽提示；
   - 耗尽或超额：引导填写自己的 DeepSeek Key（现有直连模式，Key 只存本机，绕过网关）；
   - 敏感/危险问题可本地先做安全提示；发送前仍保留用户同意；网关只做转发与计费。
运维：
   - 密钥只放服务器 `/etc/fitlog-gateway.env`（chmod 600，不进仓库/聊天/APK）；提供充值/查询/封禁 CLI 或简单管理页；
   - 预算硬顶（如全站日预算 ¥50、月预算 ¥500），触发熔断并告警；日志仅记录 install_id 哈希、时间、token、成本、状态码；
   - 合规：面向公众的生成式 AI 服务需评估备案与内容安全要求；早期建议小范围邀请试用 + 自带 Key 为主。
```

- 成本估算：以 DeepSeek 官方当前输入/输出单价与每次请求 usage 为准；¥0.5/人约可支撑 10~40 轮轻量问答（取决于上下文长度与模型），网关必须截断上下文与控制 max_tokens，避免把 204 动作库整段塞入。
- 服务器前置条件：需要你提供 Provider API Key 并同意月度预算上限；Nginx 变更前备份并 `nginx -t`，不动 SiYuan。

### 阶段 D：V3.0 架构升级（更长期）

1. **AiBlock 原生卡片协议**：AI 输出结构化 JSON blocks（text/exercise_card/plan_card/insight_card/action_row…），本地校验（libId/planId 存在）→ Compose 渲染；与插件 Tier-1 SDUI 共用渲染器；`exercise_card` 先做端到端样板。
2. **全量用户数据本地检索**：训练/饮食/体测/计划/历史对话的本地倒排/FTS 索引，按问题取 Top-K 拼上下文；继续白名单与知情同意，Key 不入上下文。
3. **知识库规模化与 RAG v2**：从 383 条扩到 3,000~5,000 条校对文本（分模块签名扩展包：营养/女性/老年/康复/补剂/行为等）+ 结构化食物库（500~3,000 种，生熟/可食部）+ 标准引用 `chunkId/source/evidenceLevel/riskLevel`；离线稀疏检索保留，可选端侧小 embedding 混合重排；建议评测集与纠错反馈导出/主动上传。
4. **Program 聚合模型**：方案→阶段→训练日→动作三级导航；旧 `WorkoutPlan` 兼容迁移。
5. **Wear OS 手表伴生 App（三星优先）**：见 `WEAR_OS_COMPANION_PLAN.md`；先做 GMS/Data Layer 真机验证，再 MVP（实时心率、组间倒计时、勾组、离线 Outbox、摘要回传）。 **（用户确认：放到最后阶段才实现，当前只保留文档）**
6. **训练负荷/恢复规则版**：结合容量/RPE/心率/睡眠/HRV 给可解释区间与证据，不造黑盒分数。
7. **iOS 支持（长期，分阶段）**： **（用户确认：放到最后阶段才实现，当前不构建，仅保留文档）**
   - 现有纯 JVM 核心（Engine、LogicV2、InsightEngine、PlanTemplateMerger、KnowledgeSearch/RAG、CoachOfflinePlanner、PlanStandards 等）逐步抽为 **KMP shared module**（无 Android 依赖的单测已具备基础）；
   - UI 路线：Compose Multiplatform（复用率高但 iOS 体验/HealthKit/字体需适配）vs 原生 SwiftUI（体验最佳、双端维护成本高）——详见 `IOS_KMP_STRATEGY.md`，建议先用 KMP 共享业务核心 + SwiftUI 写 UI；
   - 数据层：iOS 用 Keychain/文件容器替代 SharedPreferences/私有目录；HealthKit 映射（步数/活动能量/睡眠/心率/HRV/体重/体脂/运动）；AI 仍 BYOK/试用网关；
   - 合规：App Store 审核、健康数据隐私声明、国内备案；**当前不构建 iOS，仅保留文档与架构准备**。
8. **额度网关与试用体系**：见阶段 C。
9. **不建议做**：社区 Feed、好友排行、UGC 计划市场（改审核制插件市场）、会员墙、广告、自建大模型/本地 LLM、全量云同步。

### 阶段 E：长期维护与小项

- Mac Nativefier 外壳本地重启确认（待用户操作）；Git 邮箱拼写 `1789671077@qqc.com` 修正；服务器 6806 端口可选防火墙收敛；`connectedOwnerDebugAndroidTest` 纳入每次发版；`BUILD_RELEASE_AND_TEST.md` 历史段落清理；文档/截图随版本持续归档。
- Google Flow 自动化与素材按用户要求暂停，未恢复。

## 三、推荐推进顺序（按用户确认调整）

1. **V2.7.x 体验收口（当前）**：公共额度默认开启与识菜/百度公共额度收尾；训练中心 2.0 真机回归；P0 全局悬浮 AI 把手遮挡；后续继续海报 2.0 / 知识库页 / 数据洞察去重 / 饮食首屏压缩。
2. **动作库与肌肉图谱 P1/P2/P3**：肌肉目录 21 → 约 45 肌群并重映射 204 条动作；统一文案与数据校验；Google Flow / Nano Banana 3 生成两帧示意图替换 15 条 Canvas + 30 条 ref 并人工审核；动作库 UI/UX。
3. **插件市场完整版（V2.6.x）**：ECDSA 签名清单、插件提交/审核、下载计数、详情页检查更新、更多公共插件（计划包/计算器/主题）。
4. **V3.0 长期 Android 项**：AiBlock 原生卡片协议、本地全量数据检索、知识库规模化 RAG v2、Program 聚合模型、训练负荷/恢复规则。
5. **最后阶段（用户明确要求）**：Wear OS 手表伴生 App、iOS/KMP 支持——当前只保留规划文档，不投入实现。
