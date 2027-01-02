<div align="center">

# FitLog · 你的本地健身私教与训练账本

**练 · 吃 · 测 · 记 · 问 AI，一个 App 全搞定；数据默认只存在你自己手机里。**

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.x-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-UI-4285F4?logo=jetpackcompose&logoColor=white)
![Version](https://img.shields.io/badge/version-2.16.0%20(code%2033)-2EA043)-2EA043)
![License](https://img.shields.io/badge/License-AGPL--3.0-blue)
![Privacy](https://img.shields.io/badge/无广告-无社区-无会员-important)

<p>
  <img src="product-intro-images/01-home.jpg" width="180" />
  <img src="product-intro-images/03-train-today.jpg" width="180" />
  <img src="product-intro-images/02-diet.jpg" width="180" />
  <img src="product-intro-images/17-coach.jpg" width="180" />
</p>

[📥 下载安装](#-下载与安装) · [✨ 功能特性](#-功能特性) · [🛠 从源码构建](#-从源码构建) · [📖 完整产品介绍](FitLog产品介绍.md) · [🔒 隐私与数据](#-隐私与数据)

</div>

---

## 这是什么

FitLog 是一款**纯本地优先（Local-first）的原生 Android 健身记录 + AI 营养/私教助手**，用 Kotlin + Jetpack Compose 开发。它把健身者每天要用的几件事收进同一个 App：

- 🏋️ **训练**：训练日模板、204 个动作库、肌肉地图组课、组次/重量/RIR 记录、休息计时、容量与进步曲线；
- 🍱 **饮食**：三餐记账、热量与三大营养素、饮水/补剂、**AI 拍照识菜**与营养快照存档；
- 📏 **体测**：体重、体脂、腰围、骨骼肌等档案与趋势；
- ✅ **打卡汇报**：热力图、周报、可分享海报；
- 🤖 **AI 私教**：自带 Key 的在线模型 + **无需 Key、完全离线的规则私教**，能直接生成课表并加入「训练日」。

它**没有账号体系、没有社区 Feed、没有排行榜、没有广告、没有会员墙、没有商城**，底部永远只有「首页 / 训练 / 饮食 / 汇报 / 我的」5 个 Tab。

> 公开分发统一为单一 App（owner 包 `com.personal.fitlog`）；源码中保留 `friend` 构建变体用于双 Flavor 单测，不再公开分发。两个变体使用同一签名证书。

---

## ✨ 功能特性

| 模块 | 能力 |
|---|---|
| V2.16.0 新能力 | AI 中心统一入口 + 新手引导可重看；官方插件食谱与便当包/拉伸与放松流程/首页速览卡/周报复盘块；第三方插件生态：举报记录、吊销清单自动停用与一键回滚、投稿发布包（SHA-256/审核摘要）、服务端多版本市场索引与投稿校验工具 |
| V2.15.0 新能力 | AI 主动洞察卡 + RAG 证据/反馈 + AI 本地记忆 + 识菜/体测多模态草稿守卫；插件市场信任确认 + SDUI 屏幕 + preview_* 确认/撤销 + 官方练前自检/周期/习惯/间歇计时插件；肌肉图谱 6 部位/23 肌群/57 细分束粗/细选择与组课；内置知识库 v7 1353 条 |
| 训练记录 | 组次/次数区间/重量、热身组、RIR 余力、有氧分钟+公里、组级休息计时器（±15/30s、通知镜像）、专注模式、完成总结、容量统计 |
| 课表计划 | P1/P2/自定义分组、计划编辑器、示例模板、肌肉地图组课、自由训练/历史训练存模板、插件课表包 |
| 计划规范化（v2.3.3） | `<方案> · <训练日>` 统一命名（≤30 字）、来源标签、方案/日期元信息、**内容感知查重**、同名不同内容自动 `（2）（3）`、卡片内快速改名、AI 消息 `changeIdx\|planIdx\|planId` 精确映射 |
| 应用内更新（v2.3.4） | 启动/手动检查服务器 `update.json`、应用内下载带进度、**SHA-256 + 发布证书双校验**、FileProvider 调起系统安装器；静态清单托管在官方下载站，后续版本可在 App 内更新 |
| 体验优化（v2.3.5） | 饮食渐进披露（空餐次一行、4 个常用搭配 + 搭配库、新用户单一「记第一餐」）、临时动作「仅本次 / 同步模板」回写训练日模板 + 归档兜底、训练记录/日期详情动作富卡片、动作库扩至 204 条、术语统一为「训练日 / 训练日模板」 |
| 数据洞察与修复（v2.4.0） | 修复多组型记录卡片「每组明细」竖排挤压；新增离线「你的数据洞察」（推拉平衡/蛋白/频率/容量趋势/力量/体重/节奏，带依据+建议+深链）；训练日术语彻底统一；AI 输出「单日课表/多日方案/阶段计划」粒度标签；动作库缺失搜索词本地反馈 |
| 富卡片二期与知识包（v2.4.1） | 动作 PR 角标（重量/1RM/容量/次数/时长/距离）、历史卡片肌群分布 mini 条、同训练日容量趋势小图、「再练一次（载入为新草稿）」；离线知识包 41 条（拉伸/动作/营养/补剂/伤病预防/训练原则）+ SHA-256 校验 + 关键词/主题检索（AI 私教页「知识包」） |
| 知识库 v2 与组次展示（v2.4.2） | 动作卡片自动换行展示全部组型（不再隐藏「+N 组型」）；内置知识包扩至 84 条，新增服务器 ECDSA 签名版本化知识包（检查更新 v3 85 条）、AI 私教在线提问端上检索 Top-3 注入上下文、知识卡片「有用 / 纠错（本机）/ 问私教」 |
| 手表数据与大型知识库（v2.4.3） | Health Connect 扩展读取 12 类指标（步数/活动与总消耗/距离/运动/睡眠/心率均低高/静息心率/HRV/血氧/体重/体脂）+ 首页今日手表卡片 + AI 上下文；知识库 v3 383 条 / 10 主题 + 离线 RAG 模糊检索（同义词/容错/IDF）+ RAG 综合要点 + 在线 Top-5/离线引用；服务器签名知识包 v4 384 条；海报早餐餐次与插件皮肤修复；Wear OS 手表伴生 App 规划 |
| 公共 API 试用额度（v2.5.0/2.5.1/2.7.0） | 默认开启，AI 私教 + 拍照识菜 + 文字营养分析共用 ¥0.50/设备；经作者服务器网关转发 `deepseek-flash`（支持看图），Provider Key 不进 APK、不保存对话正文；按官方价目区分高峰/空闲与缓存命中/未命中；额度用完可切回自己的 Key；公共百度识菜每设备 30 次（服务器配置后启用，未启用自动 AI 看图） |
| 公共插件市场（v2.6.0） | 插件商店默认拉取 `ybxs887.cn/fitlog/market/plugins.json`，纯 JSON 声明式沙箱、客户端二次校验、本地缓存、自定义源优先 |
| 训练中心 2.0（v2.7.0） | 今日训练聚焦大卡 + 计划切换弹窗 + 动作卡片重排 + 底部固定完成条；修复底部大块空白；三步上手引导 |
| 数据修正（v2.5.0） | 重复动作 13007/13010 改为胫骨前肌拉伸/大腿内收肌站姿拉伸；13008 归练后静态拉伸；13004 农夫行走归核心；知识库内置 v4 383 条 / 服务器 v5 384 条 |
| 体验修复（v2.7.1） | 悬浮 AI 私教输入框紧贴键盘、消除与键盘间空白格；Health Connect 不可用改为最顶层对话框提示并提供「打开健康设置」；应用内更新支持 Range 断点续传、自动重试与回前台静默续传 |
| 设置中心重构（v2.8.0） | 两层面板（分类仪表盘 → 聚焦子页）：外观与主题 / AI 与识菜 / 健康与手表 / 训练与提醒 / 数据与备份 / 插件与扩展；新增海报配色管理（内置 4 套 + 插件海报皮肤如晨雾薄荷），选择持久化并与汇报页同步；修复插件海报皮肤安装后在设置找不到 |
| AI 个人评估与节律画像（v2.10.0） | 独立问卷：目标/经验/每周天数/场地/伤病/饮食偏好/入睡起床/每日餐次/晚间零食；AI 私教、识菜、离线速评自动引用并回答「参考了你的…」；自动读取最近 8 次完整体测 |
| 后台更新与 UI/UX（v2.9.0） | 应用内更新前台服务后台下载（锁屏/切 App 继续、状态栏进度、完成通知）；悬浮 AI 把手右侧贴边 48dp 长按拖动；知识库加载更多/展开；热力图三色区分（综合绿/训练蓝/饮食橙） |
| 动作库 | 204 个真实动作、21 个肌肉部位、42 种器械、搜索与多维筛选、步骤/要点/示意图/参考图、进步曲线 |
| AI 私教 | 在线 OpenAI 兼容接口（自带 Key、发送前白名单确认）、**离线规则引擎排课**、训练证据面板、课表 diff 预览、自动入计划/一键撤销、应用内悬浮窗、多会话历史 |
| 饮食 | 热量环、四餐分组、饮水与一水肌酸目标联动、AI 拍照/相册/文字识菜、克重校准与整餐重算、四层 JSON 容错、营养分析随餐存档 |
| 汇报 | 打卡热力图、训练/饮食/体测周报、多模板周报海报（可存相册/分享） |
| 扩展 | 纯 JSON 声明式插件市场（计算器/课表包/饮食包/海报/主题/AI 风格）、主题皮肤、约 30 节离线健身学院 |
| 数据 | 本地 JSON 原子写入、ZIP 备份/恢复（照片+数据，Key 默认剥离）、升级前快照、Health Connect 可选同步 |

### 截图速览

<p align="center">
  <img src="product-intro-images/10-session.jpg" width="200" />
  <img src="product-intro-images/11-rest-timer.jpg" width="200" />
  <img src="product-intro-images/06-plans.jpg" width="200" />
  <img src="product-intro-images/08-rename.jpg" width="200" />
</p>

<p align="center">
  <img src="product-intro-images/19-coach-dedupe.jpg" width="200" />
  <img src="product-intro-images/20-coach-suffix.jpg" width="200" />
  <img src="product-intro-images/21-ai-meal.jpg" width="200" />
  <img src="product-intro-images/22-meal-detail.jpg" width="200" />
</p>

<p align="center">
  <img src="product-intro-images/14-muscle-map.jpg" width="200" />
  <img src="product-intro-images/15-exercise-library.jpg" width="200" />
  <img src="product-intro-images/04-poster.jpg" width="200" />
  <img src="product-intro-images/28-body.jpg" width="200" />
</p>

更多图文介绍见 **[`FitLog产品介绍.md`](FitLog产品介绍.md)**（含 30+ 张完整截图与功能详解）。

---

## 📥 下载与安装

- **普通用户**：前往 [Releases](../../releases) 下载最新 APK（`FitLog-vX.Y.Z-owner.apk`）。
- **当前版本**：V2.16.0（`versionName=2.16.0`，`versionCode=33`），Android 8.0（API 26）及以上。
- **安装方式**：手机浏览器打开官方下载页 `https://ybxs887.cn/fitlog/`，或把 APK 传到手机覆盖安装；也可 `adb install -r FitLog-v2.16.0-owner.apk`。V2.3.4 起支持 App 内检查更新（更早版本需手动覆盖一次）。
- ⚠️ **覆盖安装不会丢失数据；请不要先卸载旧版**（卸载会清除本机数据）。
- 安装包使用固定签名证书，证书 SHA-256：
  `bc4b85d2fbf31de51c43508c1cf6f274c1060d49f7b1497815790ea90f0a1a41`
- 公开发布仅提供 owner 包（`com.personal.fitlog`），全新安装为干净状态 + 新手引导，不含作者个人数据与 Key。
- 详细安装步骤、各版本大小与 SHA-256 见 [`安装与使用说明-V2.16.0.md`](安装与使用说明-V2.16.0.md)（历史版本说明同目录保留）。

---

## 🛠 从源码构建

环境要求：

- **JDK 17+**（开发与验证使用 JDK 21）
- **Android SDK**：`compileSdk/targetSdk = 35`，`minSdk = 26`，Build-Tools 35.0.0
- 推荐使用 Android Studio 最新稳定版，或命令行 + 本机 Gradle Wrapper（离线构建可加 `--offline`）

```powershell
cd FitLogAndroid

# 自用版 Debug（包名带 .debug 后缀，可与正式版共存）
.\gradlew.bat assembleOwnerDebug

# 朋友版 Debug
.\gradlew.bat assembleFriendDebug

# 产物位置
# app/build/outputs/apk/owner/debug/app-owner-debug.apk
# app/build/outputs/apk/friend/debug/app-friend-debug.apk
```

运行单元测试与仪器测试：

```powershell
.\gradlew.bat testOwnerDebugUnitTest testFriendDebugUnitTest
.\gradlew.bat connectedOwnerDebugAndroidTest   # 需连接模拟器/真机
```

> 当前主干验证基线：owner / friend 两个 Flavor 各 **153 个 JVM 单元测试全部通过**，`connectedOwnerDebugAndroidTest` **4/4 通过**。

### 构建 Release 包

官方 Release 使用作者本人的 `fitlog-release.keystore` 签名，**该密钥不随源码公开**。自行构建 Release 时使用你自己的密钥：

```powershell
copy FitLogAndroid\keystore.properties.example FitLogAndroid\keystore.properties
# 编辑 keystore.properties，填入你自己的 keystore 路径、密码与 alias
.\gradlew.bat assembleOwnerRelease assembleFriendRelease
```

> 自签名 Release 包**无法覆盖安装**官方签名包（签名不一致），反之亦然；日常自用直接装官方 Release 或 Debug 包即可。

---

## 📖 文档

| 文档 | 内容 |
|---|---|
| [`FitLog产品介绍.md`](FitLog产品介绍.md) | 面向用户的完整图文产品介绍（官网/应用商店风格） |
| [`安装与使用说明-V2.14.0.md`](安装与使用说明-V2.14.0.md) | 安装步骤、校验哈希、V2.14.0 特性（AI 预览确认/持久撤销、Harness、时间轴覆盖率、有氧单位、知识中心；历史说明同目录保留） |
| [`FitLogAndroid/README.md`](FitLogAndroid/README.md) | 工程模块速查与测试基线 |
| [`FitLogAndroid/ARCHITECTURE.md`](FitLogAndroid/ARCHITECTURE.md) | 分层架构、状态持久化与并发模型、导航 |
| [`FitLogAndroid/docs/BUILD_RELEASE_AND_TEST.md`](FitLogAndroid/docs/BUILD_RELEASE_AND_TEST.md) | 发版 SOP、签名、测试、覆盖升级与踩坑手册 |
| [`FitLogAndroid/docs/DYNAMIC_FEATURES_AND_MARKETPLACE.md`](FitLogAndroid/docs/DYNAMIC_FEATURES_AND_MARKETPLACE.md) | 热更新分层、三级插件体系（SDUI/JS/原生）、插件市场服务端与成本、版本路线 |
| [`FitLogAndroid/docs/IOS_KMP_STRATEGY.md`](FitLogAndroid/docs/IOS_KMP_STRATEGY.md) | 未来 iOS 支持：KMP 复用度、CMP vs SwiftUI、App Store/备案/HealthKit 差异 |
| [`FitLogAndroid/docs/DATA_SCHEMA.md`](FitLogAndroid/docs/DATA_SCHEMA.md) | 数据模型、计量类型、迁移链、ZIP 备份格式 |
| [`FitLogAndroid/docs/AI_AND_NUTRITION.md`](FitLogAndroid/docs/AI_AND_NUTRITION.md) | AI 私教/识菜契约、Prompt、容错与安全边界 |
| [`FitLogAndroid/PLUGIN_ARCHITECTURE_V3.md`](FitLogAndroid/PLUGIN_ARCHITECTURE_V3.md) | 插件 JSON 规范、校验器、沙箱与开发工具 |
| [`FitLogAndroid/NOTICE.md`](FitLogAndroid/NOTICE.md) | 开源许可与第三方资源声明（动作数据 Unlicense / 图片版权说明 / MuscleMap MIT） |

---

## 🔒 隐私与数据

- **无账号、无自建后端**：所有训练、饮食、体测、打卡、课表数据保存在 App 私有目录的 `fitlog_state.json`（原子写入 + `.bak` 兜底 + 升级前快照）。
- **API Key 只存本机**：仅在你主动发起 AI 请求时通过 HTTPS 发送给你配置的接口方；默认 ZIP 备份会剥离所有 Key。
- **AI 上下文最小化**：只发送训练/体测/饮食均值与课表摘要，**不发送**昵称、Key、训练/打卡照片。
- **AI 私教聊天记录**独立保存在 `ai_coach_history.json`，不含 Key，默认不进入 ZIP 备份。
- **插件为纯 JSON 声明**（公式、课表、饮食模板、海报、主题、提示词），不执行外部代码，读不到 Key。
- **Health Connect 为可选授权**，关闭对应模块会联动关闭自动读写。

---

## 🔌 插件生态

内置插件市场（官方源 + 可配置在线源 + 本地 `.json` 导入），支持：

- 计算器：TDEE 热量建议、Navy 围度体脂、三大营养素分配、心率区间、1RM、杠铃挂片器等；
- 课表包：六周推拉腿、臀腿核心、居家徒手、晨间灵活、膝盖友好、办公室体态、宿舍徒手等；
- 饮食包、周报海报模板、主题皮肤、AI 风格包。

插件卸载只移除插件自身内容，**不会按 ID 前缀或同名删除你的课表**；被你修改过的插件内容会保留。

---

## ⚠️ 许可证与第三方资源

- 本项目**原始代码**以 **[GNU AGPL-3.0](FitLogAndroid/LICENSE)** 开源（详见 `FitLogAndroid/LICENSE`）。
- 项目使用的开源库（Jetpack Compose、OkHttp、kotlinx.serialization、Health Connect、Material Icons 等）遵循其各自许可证；肌肉图谱来自 MIT 许可的 MuscleMap，声明见 `FitLogAndroid/NOTICE.md` 与 `app/src/main/assets/THIRD_PARTY_NOTICES.txt`。
- 动作**数据 JSON** 来自公有领域（The Unlicense，源自 wrkout/exercises.json 与 free-exercise-db）。其中 189 个动作的 **378 张真人参考图版权状态上游未完全澄清**（free-exercise-db 明确提示不可假定为公有领域，见其 issue #2/#13）。本项目在**教育/参考与个人自用**目的下保留这些图片并在此与 `THIRD_PARTY_NOTICES.txt` 中署名来源；**图片版权归原权利人所有，本说明不构成授权**。若你是权利人或计划商用分发，请使用已授权图库，或直接删除 `app/src/main/assets/exercises/*.webp`——App 会自动回退到全部由代码绘制的原创「发力轨迹示意图」，功能与编译不受影响。如权利人提出异议，我们会在核实后第一时间移除（可通过 GitHub Issues 联系）。

---

## 🩺 免责声明

FitLog 提供的训练、营养、体脂与 AI 建议均为**信息记录与估算参考**，不构成医疗诊断、治疗或康复方案。开始新的训练/饮食计划前，尤其是有伤病、心血管或代谢疾病、孕产等情况，请咨询合格的医生或专业教练；运动中如感不适应立即停止。

---

<p align="center">
  <b>如果它帮你坚持训练，欢迎 ⭐ Star 支持；也欢迎在 Issues 反馈问题与建议。</b>
</p>
