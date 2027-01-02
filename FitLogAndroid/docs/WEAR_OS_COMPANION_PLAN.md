# FitLog 三星手表 / Wear OS 伴生 App 规划（后续计划）

> **G5 完整适配方案（2027-01-03）**：数据边界、同步协议/幂等、通知与后台、健康数据接入、发版范围、测试与风险详见 [G5_WEAR_OS_ADAPTATION.md](G5_WEAR_OS_ADAPTATION.md)。本文档保留为早期背景与功能规划；两篇均仅为文档，未开始实现。

> **优先级确认（2027-01-02，用户要求）**：Wear OS 手表伴生 App 放到最后阶段才实现；当前仅保留规划文档，不投入开发。

> 状态：规划文档（本文档不构成本次版本的构建内容）。归属路线图后续版本（V2.6/V3.x 可穿戴增强）。

## 1. 为什么做 & 定位

FitLog 手机端坚持 **本地优先**：数据存在手机私有目录，AI Key 与训练数据不上传服务器；手表端只做「采集 + 轻交互 + 本地直连手机」，不引入云端账号。

当前（V2.4.3）手机端已经通过 **Health Connect** 读取三星健康/Galaxy Watch 同步过来的数据：步数、活动消耗、总消耗、距离、运动时长、睡眠、心率（平均/最低/最高）、静息心率、HRV、血氧、体重、体脂，并保存到当日数据、首页展示、纳入 AI 分析。但 Health Connect 是「T+延迟」的汇总桥：
- 无法在训练中实时看心率区间 / 实时心率流；
- 无法从手表直接操作 FitLog 的组间休息计时、勾组、切换动作；
- 手表端独立记录的训练细节（动作/组次）无法回传；
- 部分三星健康字段不会同步到 Health Connect（或需要手动开关）。

因此需要一个 **三星 Galaxy Watch（Wear OS Powered by Samsung）伴生 App**，把手表传感器能力与 FitLog 训练流程打通。

## 2. MVP 功能范围（第一阶段）

### 手表端（Wear OS，Kotlin + Compose for Wear OS）

1. **训练中实时卡片**
   - 当前训练日名称、当前动作、第几组 / 总组数、目标次数与重量；
   - 实时心率（bpm）+ 心率区间（热身/燃脂/有氧/无氧/极限，按年龄估算最大心率）；
   - 组间休息倒计时（可 ±15/30 秒、跳过），手机端休息计时同步；
   - 一键「完成本组 / 勾选」→ 通过数据层同步回手机草稿。
2. **手表端快捷记录**
   - 快速开始自由训练 / 选择今日训练日；
   - 记录组次（重量、次数、RIR 可后补）；
   - 有氧：时长、距离、平均/最大心率、心率区间分布。
3. **全天健康采集**
   - 利用 Wear Health Services 读取后台心率、静息心率、HRV、睡眠、步数、活动能量、血氧（取决于手表硬件与授权）；
   - 周期性（如每 15 分钟）或事件驱动地通过 Data Layer 同步给手机（不经过云端）。
4. **表盘 Complication（可选）**
   - 今日训练进度 / 步数 / 心率 / 下次训练日。

### 手机端（FitLog Android）

1. **Wear 数据层服务**：监听手表节点，接收实时心率、休息计时状态、勾组事件、手表训练摘要；断线时本地排队、重连补传。
2. **实时训练页**：在专注训练页显示实时心率与区间；归档时把平均/最大心率、心率区间分布写入 `WorkoutSession`（末尾追加可选字段）。
3. **当日健康数据**：手表上报指标与 Health Connect 合并（优先保留更细粒度/更新鲜的数据），写入 `HealthDailyCache` 扩展字段，供首页卡片、饮食热量微调与 AI 分析使用。
4. **AI 上下文**：把手表训练中的平均/最大心率、心率恢复（训练后 1 分钟心率下降值）、HRV、睡眠纳入 `buildContextSummary` 与数据洞察（恢复/过度训练提示）。
5. **授权与隐私**：所有手表数据只在本机手机-手表之间通过 Wear Data Layer 传输；不上传服务器；用户可一键关闭手表同步/清除手表缓存。

## 3. 技术架构

```
Galaxy Watch (Wear OS)
  ├─ Compose for Wear OS UI（训练卡片、倒计时、心率、记录）
  ├─ Wear Health Services（ExerciseClient / MeasureClient / PassiveMonitoring）
  │    └─ 实时心率、步数、卡路里、血氧、睡眠等
  ├─ Data Layer API（MessageClient / DataClient / ChannelClient）
  │    └─ 训练状态、勾组事件、休息计时、实时 HR（小包高频）、训练摘要
  └─ 本地 Room/DataStore 缓存（断网/断开时排队）
          ⇅ 蓝牙 / Wi-Fi 直连（Wear Data Layer，不经服务器）
FitLog Phone
  ├─ WearableListenerService（接收消息/数据变更）
  ├─ WearRepository（状态合并、去重、断线重传）
  ├─ FitRepository（AppState 落盘：HealthDailyCache / draft / history 扩展字段）
  ├─ Health Connect 兼容层（未装手表 App 或非三星设备仍可用）
  └─ AI 上下文/数据洞察（心率恢复、HRV、睡眠、训练强度）
```

### 关键技术选型

- **Wear OS 版本**：Wear OS 4+（Galaxy Watch 5/6/7/Ultra 等；Watch4 可降级兼容 API 30+）。
- **手机-手表传输**：Google Play Services Wearable Data Layer API（`MessageClient` 用于实时小包，`DataClient` 用于状态同步，`ChannelClient` 用于大文件如训练摘要）。
- **手表传感器**：Wear Health Services（`androidx.health:health-services-client`）读取实时心率与运动会话；睡眠/血氧/HRV 通过手表端传感器或三星健康数据授权读取（视设备与地区可用性）。
- **手机端健康兜底**：保留并增强 Health Connect 读取（V2.4.3 已读 12 类数据），手表 App 未连接时自动用 Health Connect 数据。
- **数据协议**：版本化 JSON（`wearProtocolVersion`），每条消息带 `msgId`/`sentAtMs`/`sessionId`；手机端幂等去重，保证断线重连不丢不重。
- **省电**：实时心率仅在训练中高频（1~5 秒）；非训练时段采用系统被动监测/批量同步，不常驻前台服务。
- **安全**：Data Layer 仅在用户已配对的手机-手表间传输；不带 API Key；手表端不存训练历史全量，只保留当前会话与最近摘要。

## 4. 数据模型增量（全部末尾追加默认值，兼容旧 JSON）

- `HealthDailyCache` 追加（已部分在 V2.4.3 落地）：`heartRateAvg/Min/Max`、`restingHeartRate`、`hrvRmssd`、`spo2Avg`、`totalKcal`、`distanceKm`、`exerciseMin`、`bodyFatPct`、`source`；后续可加 `hrZones`、`wearSyncedAtMs`。
- `WorkoutSession` 追加可选：`avgHeartRate`（已有）、`maxHeartRate`、`hrZoneMinutes`、`hrRecovery1min`、`wearSource`。
- 独立 `WearSessionSummary`（如需）只存在手机私有目录/AppState 末尾字段，不改变既有表结构。

## 5. 分阶段计划

| 阶段 | 内容 | 验收 |
|---|---|---|
| P0（本次 V2.4.3 已完成基础） | 手机端 Health Connect 扩展读取（心率/静息/HRV/血氧/总消耗/距离/运动时长/体脂）+ 当日数据展示与 AI 上下文；三星健康→Health Connect 授权引导 | 手机端能看到并保存这些数据、AI 摘要包含今日手表指标 |
| P1（后续 V2.6） | Wear OS 手机端 Data Layer 服务 + 手表端 MVP（实时心率、组间倒计时、勾组、训练摘要回传）；手机端专注训练页显示实时心率 | 真机 Galaxy Watch 配对跑通一次完整训练；断线重连不丢数据 |
| P2 | 手表端快捷记录（重量/次数/RIR、有氧）、睡眠/HRV/血氧补充、表盘 Complication、手表端训练历史摘要 | 手表可独立记录并同步到手机历史 |
| P3 | AI 恢复建议（心率恢复、HRV 趋势、睡眠联动）、训练强度/心率区间洞察、可选 Wear OS 表盘与 Tile | 数据洞察出现恢复/强度卡片 |

## 6. 风险与注意

- **机型碎片化**：三星手表硬件与 Wear OS 版本差异大，实时心率/血氧/HRV 能力需运行时检测与降级。
- **国内网络**：Wear OS 手机端配对与 Play 服务可用性因机型/地区而异；三星国行手表可能使用 One UI Watch 自己的健康体系 → 优先保留 Health Connect + 三星健康兜底，同时推进 Data Layer 直连（同局域网/蓝牙不依赖外网）。
- **功耗与后台限制**：Android 14+ 前台服务与 Wear 后台限制严格，实时心率只在训练会话前台运行。
- **合规**：手表健康数据属于敏感个人数据，坚持仅本机存储、不上传；如需云端同步必须单独显式授权并端到端加密。
