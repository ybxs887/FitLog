# FitLog G5 可穿戴适配方案（一）：Wear OS / Galaxy Watch 伴生 App

> 状态：**G5.1 方案文档（仅文档，不构建、不加依赖、不改 Manifest、不发版）** · 编制：2027-01-03（基于 V2.15.0 本地架构）
> 适用范围：Wear OS 4+（Galaxy Watch 5/6/7/Ultra 等）；Wear OS 3 / Watch4 作为可选降级兼容，需真机验证后再决定。
> 关联文档：[WEAR_OS_COMPANION_PLAN.md](WEAR_OS_COMPANION_PLAN.md)（早期规划与背景）、[G5_IOS_ADAPTATION.md](G5_IOS_ADAPTATION.md)（iOS 篇）、[HEALTH_AND_DEVICES.md](HEALTH_AND_DEVICES.md)、[DATA_SCHEMA.md](DATA_SCHEMA.md)。
> 启动条件：用户明确同意进入 G5 实现阶段；且至少具备一台 Galaxy Watch 真机或可配对的 Wear OS 模拟器用于验证。当前顺序要求：先完成 G3 剩余出图/重绘（等待 Google Flow 重新启用），G5 仅做文档与架构准备。

---

## 1. 定位、边界与原则

- **伴生而非独立 App**：手表端只做「训练中采集 + 轻交互 + 本机健康采集」，手机端 `AppState` 是唯一事实来源（Single Source of Truth）。手表不保存完整训练历史、不保存动作库全量、不安装插件、不持有任何 API Key。
- **本地直连，不引入账号与云同步**：手机 ↔ 手表只通过 Google Play Services Wearable Data Layer（蓝牙/Wi-Fi 直连，不经 FitLog 服务器、不经公网）。不新增登录、不新增云端训练/健康存储。
- **写入边界**：手表只能产生「训练意图事件」（完成组、休息计时操作、结束训练、心率采样、健康日聚合），由手机端幂等应用并广播权威状态；手表不能直接改 `AppState`、不能应用 AI 写入、不能执行插件写入。
- **与现有 AI/插件体系的关系**：
  - AI 只有手机端可用；手表端 P2 可选展示手机生成的只读洞察摘要（数值与短文本，不展示原始对话/证据链接），不提供手表端 AI 对话与写入。
  - 插件仅手机端安装/管理；`cycle_tracker`、`habit_tracker`、`aiMemories`、`SavedCoachMsg` 等隐私/敏感数据**不下发手表**。
  - `FitCommandBus` 的「预览 → 确认 → 单事务 → 持久撤销」只在手机端；若手表训练中手机端课表被 AI 写入/撤销/手动改动，手机会广播新快照使旧会话快照失效（见 §3.4）。
- **省电优先**：实时心率仅在训练会话前台期间高频采样（1~5s）；非训练时段只做系统允许的被动监测/低频批量同步；不常驻常开传感器。

---

## 2. 功能范围（分期）

| 阶段 | 手表端 | 手机端 | 验收 |
|---|---|---|---|
| **P0（MVP，G5.1-A）** | Compose for Wear OS 训练卡片：当前训练日/动作/第几组/目标次数与重量；实时心率 bpm + 心率区间（由手机下发区间口径）；组间休息倒计时（+15s/+30s/跳过/暂停）；「完成本组」；结束训练并回传摘要 | Wear Data Layer 监听服务；快照下发；幂等应用完成组/休息操作到 `draft`；结束训练归档到 `history`；训练页/通知同步休息状态；设置「手表同步」开关 | 真机配对完成一次完整训练；断线重连不丢不重；AI/手动改课表后手表不脏写 |
| **P1（G5.1-B）** | 手表快捷自由训练/选择今日训练日；有氧快捷记录（时长、距离/配速或阻力，平均/最大心率）；被动健康采集批量上报（步数、活动/总消耗、距离、睡眠、静息心率、HRV、血氧、体重/体脂按硬件与授权可用） | `HealthDailyCache` 合并（手表优先、Health Connect 兜底）；设置页「手表数据来源/最近同步」；表盘入口配置 | 手表独立记录一次有氧并同步到手机历史/健康缓存；未装手表 App 时 Health Connect 仍正常 |
| **P2（G5.1-C，可选）** | 表盘 Complication / Tile（今日训练进度/步数/心率）；训练后心率恢复摘要；只读 AI 恢复提示摘要（手机生成） | 手表离线时手机端提示「有 N 条手表记录待同步」；可选训练后心率恢复 1 分钟下降值写入 `WorkoutSession` | 数据洞察出现恢复/强度卡片；表盘/ Tile 可刷新 |

**明确不做**：手表端独立注册/登录、手表端 AI 对话/API Key、手表端插件市场/脚本、手表直接写入 Health Connect（避免与手机重复写入）、手表保存经期/习惯/对话历史、云端同步。

---

## 3. 数据边界（Data Boundary）

### 3.1 数据分类与流向

| 数据 | 手机端（权威） | 手表端 | 说明 |
|---|---|---|---|
| 当前训练草稿 `draft`（动作、组次、已勾组） | 读写（`FitRepository`） | 只读快照 + 产生意图事件 | 手表不直接改；意图事件经手机校验/幂等后应用并回推最新快照 |
| 训练历史 `history` | 读写 | 不保存全量；仅当前会话摘要 | 结束训练时手表发 `SESSION_FINISH`，手机归档 `WorkoutSession`；手表只留最近 1 条本机摘要（可清除） |
| 计划/课表库 `plans`、动作库 `exercises.json`、肌肉层级 `muscle_taxonomy` | 全量 | 不下发全量 | 训练快照只带本次课表所需动作（≤ 约 12 个动作的轻量结构） |
| 健康日缓存 `healthDaily`（12 类指标） | 合并写入 `HealthDailyCache` | 采集并上报当日聚合/批次 | 手表不落长期历史；手机按 §5 优先级与 Health Connect 合并 |
| 训练中心率 | 会话摘要（平均/最大/区间分钟/恢复） | 训练中本地采样、结束后上报聚合 | 原始心率流默认只留在手表当次会话内存/临时缓冲，不上传、不长期保存；P2 才评估是否存 1~5s 采样到手机（需单独开关） |
| 设置 `settings`（单位/触觉/告警/手表同步开关） | 读写（`AppState.settings`） | 接收最小运行子集 | 手表端修改仅限本机显示偏好；同步开关、健康授权只在手机端控制 |
| `aiKey` / `aiVisionKey` / `baidu*` | 仅本机私有数据（ZIP 默认剥离） | **永不下发** | 协议层白名单序列化，禁止透传 `AppSettings` 整对象 |
| `cycleTracker`（含 `sharePhaseWithAi`）、`habitTracker`、`aiMemories`、`SavedCoachMsg`、`lastAiUndo`、`appliedAiKeys` | 仅手机本地 | **永不下发** | 手表页面/协议无字段可承载；`cycleContext` 仅手机端 AI 上下文按用户 opt-in 使用 |
| 已安装插件 `installedPlugins`、SDUI 屏幕、插件信封/签名 | 手机端管理 | 不下发 | 手表不渲染 SDUI、不执行插件；如需手表端功能，后续走原生手表模块重新实现并单独评估 |
| 照片/体测照片/海报/备份文件 | 手机私有目录 | 不涉及 | 手表不请求存储/相册权限 |
| 手表本机数据 | — | 当前会话快照、最多 200 条待发事件 outbox、最近会话摘要、本机设置、能力信息 | 卸载手表 App / 取消配对即清除；手机设置可发 `WATCH_DATA_CLEAR` 清空 |

### 3.2 数据保留与清除
- 手表 outbox 上限 **200 条事件或 7 天**（先到者为准）；超过时优先保留 `SESSION_FINISH`、`SET_DONE`、`REST_ACTION`，健康批次可丢弃最旧并打点记录 `droppedHealthBatches`（仅本机调试展示）。
- 手机端接收后按 `msgId` 幂等去重并 ACK；ACK 后手表删除对应 outbox 项。
- 手机设置页新增「可穿戴设备」区块（实现时）：显示配对节点名、连接状态、最近同步时间、待同步条数、「关闭手表同步」「清除手表缓存」；关闭后手机不广播快照、不应用手表事件（手表显示「手机同步已关闭」）。
- 不向服务器上传任何手表/健康数据；AI 上下文仍走现有手机端 `buildContextSummary`（仅 `todayHealthWatch` 聚合指标，随用户主动发起的 AI 请求发送）。

### 3.3 隐私与安全
- 传输安全：Data Layer 由 Google Play services 在已配对的手机-手表间直连传输（蓝牙/Wi-Fi），FitLog 不落公网中转。
- 最少字段：所有协议消息使用**显式 DTO**（白名单字段），禁止直接序列化 `AppState`/`AppSettings`；日志与崩溃上报不打印心率明细、不打印健康值。
- 手表端不请求位置、通讯录、麦克风、相机、相册权限；仅请求训练/健康/通知所需权限（实现时逐项在 Manifest 与运行时说明）。
- 健康高频告警（如 P2 心率过高提示）只做本地阈值提醒，文案固定注明「非医疗诊断，如有胸闷头晕等不适请停止并就医」。

---

## 4. 同步（Sync）

### 4.1 传输与协议格式
- 传输：Wearable Data Layer API（手机端依赖 `com.google.android.gms:play-services-wearable`）：
  - `MessageClient`：低延迟小包（心率批量、休息控制、实时状态确认），单包 payload 控制 ≤ 32KB，超限改用 `ChannelClient`；
  - `DataClient`：少量持久状态（最近快照版本 `snapshotVersion`、节点能力 `WATCH_HELLO`、最近 ACK 游标）；
  - `ChannelClient`：结束训练摘要/较大 JSON（若未来带心率区间明细）。
- 协议信封（版本化，`wearProtocolVersion = 1`）：
  ```json
  {"v":1,"msgId":"w_<watchInstallId>_<seq>","sessionId":"<draftSessionId or health date>","type":"SET_DONE","sentAtMs":1790000000000,"seq":12,"payload":{...}}
  ```
  `msgId` 全局唯一用于幂等；`seq` 单调递增用于乱序检测；`sessionId` 绑定当前手机训练会话（每次开始训练/重置草稿/切换训练日由手机生成新 `sessionId`）。
- 时钟：所有时间戳为 UTC epoch ms；日期键 `YYYY-MM-DD` 由**手机本地时区**决定；休息倒计时以手机权威状态 `(startedAtMs, totalSec, pausedAtMs, pausedTotalSec)` 表达，手表用本机时钟换算剩余秒，不依赖逐秒消息同步。

### 4.2 消息类型（白名单）

**手机 → 手表**
| 类型 | 通道 | 载荷（显式字段） | 触发 |
|---|---|---|---|
| `SESSION_SNAPSHOT` | DataClient + MessageClient 通知 | `sessionId, snapshotVersion, planName, exerciseIndex, exercises[{idx,name,libId,setsDone,minReps,maxReps,weightKg,restSec,isDuration,metrics...}], restState{startedAtMs,totalSec,pausedAtMs,paused}, settings{units,haptics,hrMax,hrZones[]}, updatedAtMs` | 开始训练、勾组/改重量/切动作、手机改课表/AI 写入/撤销后 |
| `SESSION_ENDED` | MessageClient | `sessionId, snapshotVersion, archivedSessionId` | 手机已归档（含手表发起的结束） |
| `REST_STATE` | MessageClient | `sessionId, snapshotVersion, restState{...}` | 手机端开始/暂停/继续/+15/+30/跳过休息后广播 |
| `ACK_UP_TO` | DataClient | `watchInstallId, ackSeq, acceptedMsgIds[]` | 手机应用事件后 |
| `SYNC_DISABLED` / `WATCH_DATA_CLEAR` | MessageClient | `reason` | 用户在手机设置关闭同步/清除手表缓存 |
| `AI_INSIGHT_SNIPPET`（P2） | MessageClient | `sessionId, text(≤120 字), createdAtMs` | 手机端生成只读恢复提示摘要（无原始数据） |

**手表 → 手机**
| 类型 | 通道 | 载荷 | 说明 |
|---|---|---|---|
| `WATCH_HELLO` | DataClient | `watchInstallId, protocolVersion, watchModel, apiLevel, capabilities{sensors[], healthServicesVersion}, appVersionCode` | 连接/重连时上报，手机判断兼容性 |
| `SET_DONE` | MessageClient（离线入 outbox） | `sessionId, snapshotVersion, exerciseIndex, setIndex, clientEventId, kg?, reps?, rir?, isWarmup?, completedAtMs` | 完成本组（含手表侧改重量/次数时带 kg/reps，只允许对当前动作/下一未完成组操作，手机校验范围） |
| `SET_UNDONE` | 同上 | `sessionId, snapshotVersion, exerciseIndex, setIndex, clientEventId` | 取消完成（仅当该组由手表完成且尚未开始下一组，手机校验） |
| `REST_ACTION` | 同上 | `sessionId, snapshotVersion, action(pause\|resume\|add15\|add30\|skip), clientEventId, occurredAtMs` | 休息控制意图，手机 `RestTimerService` 执行 |
| `SESSION_FINISH` | 同上（关键事件不丢弃） | `sessionId, snapshotVersion, clientEventId, endedAtMs, avgHeartRate?, maxHeartRate?, zoneMinutes?{z1..z5}, activeKcal?, manualNote?` | 结束训练，手机确认后归档；若手机端已结束则幂等忽略并回 `SESSION_ENDED` |
| `SESSION_ABORT` | 同上 | `sessionId, clientEventId, occurredAtMs` | 放弃本次（需二次确认），手机不归档只清草稿 |
| `HR_BATCH` | MessageClient（不入持久 outbox，断线即丢有上限缓冲） | `sessionId, samples[{tMs,bpm}]`（每批 ≤ 60 点，1~5s/点） | 训练中实时心率；手机只实时显示与聚合，不长期保存原始流 |
| `HEALTH_BATCH` | MessageClient（离线入 outbox） | `date, measuredAtMs, metrics{steps,activeKcal,totalKcal,distanceKm,exerciseMin,restingHeartRate,hrvRmssd,spo2Avg,sleepMinutes,weightKg,bodyFatPct}, samplesMeta`（仅非空字段） | 非训练/训练后聚合上报（按数据源可用性） |
| `OUTBOX_REPLAY` | DataClient/MessageClient | 启动/重连时按序重发 outbox（不额外包装，逐条原 `msgId` 重发） | 重连幂等 |

### 4.3 状态归属与冲突规则
1. **手机权威**：`draft`、`plans`、`RestTimerService` 状态以手机为准；手表为乐观 UI（本地先显示已勾/倒计时，收到 `SESSION_SNAPSHOT`/`REST_STATE` 后校正；若 5 秒内无 ACK 或收到更新快照则回滚/重放）。
2. **快照版本**：手机每次修改 `draft`/课表/休息状态递增 `snapshotVersion`；手表本地有 `activeSessionId + snapshotVersion`。收到更高版本快照直接替换；收到更低版本忽略；`sessionId` 变化（手机新开/切换训练日/恢复备份/AI `replace_plans` 等导致草稿重建）时手表丢弃旧会话未发送事件并清空旧会话 outbox，弹「手机端训练已更新，已重新同步」。
3. **幂等应用**：手机端为本次会话维护 `appliedWearEventIds: List<String>`（追加到 `AppState` 末尾的可选字段，默认空，上限 300 条，旧 JSON 兼容；或由独立 `WearAckStore` 存偏好，需在实现时定稿并加清洗测试）与 `lastWatchSeq`（按 `watchInstallId`）。同一 `clientEventId` 重复到达只 ACK 不重复应用。
4. **乱序**：同一会话内以 `seq` 判断；若收到 `seq` 小于已处理值则只 ACK；缺失 seq 时等待 500ms 重排或触发 `SESSION_SNAPSHOT` 重发。`SET_DONE` 若目标组已完成且 `clientEventId` 相同则幂等；若被其他来源（手机手动/AI）先完成，则保留手机结果，回 `EVENT_REJECTED`（P1 可加）并 toast 提示。
5. **AI/手动写入交互**：AI 写入（`FitCommandBus`）只发生在手机；写入成功或撤销后手机 `draft` 变化 → 递增快照版本并广播；手表旧快照事件（旧 `snapshotVersion`）到达手机后按第 2 条处理：若 `sessionId` 相同但版本落后，`SET_DONE` 允许在仍存在对应动作/组时按 `(exerciseIndex,setIndex)` 幂等应用（成功后广播新快照），否则拒绝并 ACK；`REST_ACTION` 过期版本只 ACK 不执行。
6. **健康合并规则**（按字段独立合并，`HealthDailyCache.source` 保留来源）：
   - 同一日期同一字段优先级：**用户手动填写 > 手表 `wear_watch`（measuredAtMs 更新者优先） > Health Connect 聚合（T+ 延迟数据，做兜底/缺失补齐）**；
   - 睡眠重叠去重：优先手表主睡眠段；Health Connect 已有实际睡眠分钟时，仅当手表值更新鲜（`measuredAtMs` > `syncedAtMs`）才覆盖；
   - 活动消耗/总消耗不累加，只取单一来源值，防止双计；字段保留 `source`（`wear_watch` / `health_connect` / `manual` / 既有默认 `health_connect` 兼容）与 `syncedAtMs`；
   - 体重/体脂：手表上报值与 Health Connect 同优先级比较时间戳，更新者胜出；`bodyScans` 手工体测记录不受手表自动覆盖。
7. **Outbox 重放**：手表按 `seq` 顺序重发，手机逐条幂等应用并返回 `ACK_UP_TO(ackSeq)`；手表删除 `seq <= ackSeq` 的事件；`SESSION_FINISH` 永不因队列满丢弃；`OUTBOX_REPLAY` 期间手机先广播最新 `SESSION_SNAPSHOT` 避免手表基于旧状态继续产生事件。

---

## 5. 通知与后台（Notifications & Background）

### 5.1 通知清单

| 通知 | 设备 | 触发 | 渠道/级别 | 交互与去重 |
|---|---|---|---|---|
| 组间休息进行中 | 手机（已有 `RestTimerService`） | 开始休息 | `fitlog_rest_timer` · IMPORTANCE_LOW · 常驻进度条 | 现有 +15/+30/跳过；手表端 `REST_ACTION` 直接驱动同一服务；通知 id 固定不重复 |
| 组间休息结束 | 手机（已有） | 计时到点 | `fitlog_rest_done` · IMPORTANCE_HIGH · 振动/声音 | 与手表本地提醒二选一可配（默认：手表已连接则由手表振动 + 手机通知照发但静音? 实现时设为「已连接手表时手机用低打扰」并在设置说明） |
| 手表训练进行中 | 手表 | 开始训练/进入前台会话 | 手表本地前台通知（`CATEGORY_STOPWATCH`，`setOngoing(true)`，`setOnlyAlertOnce(true)`） | 显示当前动作+休息剩余，动作按钮「+30s / 跳过 / 完成本组」；不重复弹 heads-up |
| 组间休息倒计时（手表） | 手表 | 手机 `REST_STATE` 或手表发起 | 手表本地通知/常驻卡片（随前台服务更新） | 本地时钟换算，不逐秒依赖手机 |
| 组间休息结束（手表） | 手表 | 本地倒计时到点 | 手表高频/振动渠道（`IMPORTANCE_HIGH`，只振动/短提示，遵循系统 DND 不越权） | 若连接断开仍本地提醒，显示「未连接手机，恢复后同步」 |
| 手表断连/待同步 | 手机 | 30s 无心跳/有 outbox 未同步 | 应用内横幅优先；不单独发系统通知（避免打扰） | 设置页「可穿戴设备」常驻状态 |
| 心率过高提醒（P2） | 手表 | 训练中心率超过用户阈值（若开启） | 手表本地提醒 + 振动 | 默认关闭；固定非医疗免责声明；不自动结束训练 |
| 日常补水/练前/晚间提醒（现有 `ReminderScheduler`） | 手机（保持现状，不迁移到手表） | 每日 3 个时段（`ReminderConfig`） | 现有 `ReminderScheduler` 渠道（IMPORTANCE_DEFAULT） | 手表端 P2 才评估镜像，避免手机+手表双响 |

### 5.2 权限与前台服务
- 手机端（实现时追加，当前未加）：
  - `com.google.android.gms.wearable.BIND_LISTENER`（`WearableListenerService` 声明）与 Play Services Wearable 依赖；
  - 现有 `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE`（`RestTimerService` 已使用 specialUse）；是否需额外类型在实现时按 Android 14/15 要求与商店审核说明核定；
  - 现有 `POST_NOTIFICATIONS` 运行时请求已覆盖 Android 13+ 通知权限；不新增敏感权限用于手机端接收手表消息。
- 手表端（独立模块，实现时声明）：
  - `android.permission.BODY_SENSORS`（运行时）、`BODY_SENSORS_BACKGROUND`（仅当实现被动监测时，按 `health-services-client` 版本要求校验）；
  - `android.permission.ACTIVITY_RECOGNITION`（步数/活动，若由手表直接读取）；
  - `android.permission.POST_NOTIFICATIONS`（Wear OS 4 / API 33+ 运行时）与 `VIBRATE`；
  - `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_HEALTH`（Android 14+ 运动会话前台服务；具体类型名与 Health Services 要求以实现时官方文档为准）；
  - 不申请 `INTERNET`（若某些库需要再评估，原则是不直连服务器）。
- 后台策略：
  - 训练中：Wear Health Services `ExerciseClient` 运动会话 + 前台服务/常驻通知；结束即停止传感器。
  - 非训练：仅使用系统被动监测/低频批量（具体能力按设备与 `health-services-client` 支持情况运行时检测）；不在后台常驻心率/血氧。
  - 休息倒计时：手机端由既有 `RestTimerService` 前台服务计时；手表端倒计时依据 `restState` 绝对时间本地换算，不依赖后台长驻；手表若退出训练页面则回落到通知倒计时。
  - Doze/断连：手机端不做轮询拉取（Data Layer 回调驱动）；重连由 `WearableListenerService` 与 `WATCH_HELLO` 触发快照重发 + outbox 重放。

---

## 6. 健康数据接入（Health Data）

### 6.1 双通道
1. **手表通道（实时/新鲜）**：Wear Health Services（`ExerciseClient` 训练心率/卡路里；`MeasureClient` 按需心率/血氧若硬件支持；被动监测类能力按依赖版本与设备支持启用）。训练中 1~5 秒采样并每 10~30 秒批量打包 `HR_BATCH`；训练结束计算 `avgHeartRate/maxHeartRate/zoneMinutes`（区间口径由手机 `SESSION_SNAPSHOT` 下发，保证与手机端一致）。
2. **手机 Health Connect 通道（兜底/非三星设备）**：保持现有 `HealthConnectHelper` 读取的 12 类记录与 1 类写入：
   - 读：`ActiveCaloriesBurned`、`TotalCaloriesBurned`、`Steps`、`Distance`、`SleepSession`、`HeartRate`、`RestingHeartRate`、`HeartRateVariabilityRmssd`、`OxygenSaturation`、`Weight`、`BodyFat`、`ExerciseSession`；
   - 写：`ExerciseSession`（受 `AppSettings.autoWriteHealthConnect` 控制，默认 true；归档时写并记录 `WorkoutSession.hcRecordId` 防重复）。
   - 未安装手表 App / 非三星设备 / 手表未授权时自动仅走该通道，行为与当前版本一致。

### 6.2 字段映射

| FitLog 字段（`HealthDailyCache`） | 手表来源（Wear Health Services / 三星健康经 Health Connect） | 手机 Health Connect 兜底 | 合并说明 |
|---|---|---|---|
| `steps` | 步数/活动 | `StepsRecord` | 当天累计；取更新鲜来源 |
| `activeKcal` | 活动热量 | `ActiveCaloriesBurnedRecord` | 不累加 |
| `totalKcal` | 总消耗（若设备提供） | `TotalCaloriesBurnedRecord` | 不累加 |
| `distanceKm` | 步行/跑步距离 | `DistanceRecord` | 当天累计 |
| `exerciseMin` | 运动时长 | `ExerciseSessionRecord` 汇总 | 取较大且来源一致者，避免双计 |
| `sleepHours` | 睡眠时长（主睡眠） | `SleepSessionRecord`（重叠段去重） | 手表优先（更新鲜） |
| `heartRateAvg/Min/Max` | 训练/全天心率（按可用） | `HeartRateRecord` 聚合 | 当日聚合；训练中心率写入 `WorkoutSession.avgHeartRate` 等 |
| `restingHeartRate` | 静息心率 | `RestingHeartRateRecord` | 更新者胜出 |
| `hrvRmssd` | RMSSD（设备/健康服务若提供） | `HeartRateVariabilityRmssdRecord` | 单位 ms；若只提供 SDNN 不写入本字段（不混口径） |
| `spo2Avg` | 血氧平均 | `OxygenSaturationRecord` | 百分比 |
| `weightKg` / `bodyFatPct` | 体重/体脂（若授权与硬件支持） | `WeightRecord` / `BodyFatRecord` | 更新者胜出；不覆盖手工 `bodyScans` |
| `source` / `syncedAtMs` | `wear_watch` / watch `measuredAtMs` | `health_connect` / 读取时间 | `source` 作为字段来源审计；旧缓存默认 `health_connect` 兼容 |

- **训练会话摘要**（`WorkoutSession` 末尾追加可选字段，均带默认值兼容旧 JSON）：
  - 已有：`avgHeartRate: Int?`、`hcRecordId: String`；
  - 计划追加：`maxHeartRate: Int? = null`、`hrZoneMinutes: Map<String, Int> = emptyMap()`（`z1..z5`）、`hrRecovery1min: Int? = null`（P2，训练后 1 分钟心率下降值，需用户开启）、`wearSource: String = ""`（手表型号/来源，仅作说明）、`wearSessionId: String = ""`（幂等去重）。
- **原始心率流**：默认不写入 `AppState`、不进入备份 ZIP、不进入 AI 上下文；AI 只读取当日聚合与训练摘要字段。
- **AI 上下文**：沿用 `buildContextSummary` 的 `todayHealthWatch` 聚合结构（`hrvRmssdMs`、`source` 等已有字段），不新增原始数据；苹果/三星等来源差异通过 `source` 与文档说明，不改变现有 AI 规则（无记录 ≠ 0、覆盖不足不下结论）。

### 6.3 权限、知情与合规
- 首次连接手表/开启同步时显示独立说明：采集哪些指标、仅存本机手机-手表直连、不传服务器、可随时在系统/应用内关闭、清除缓存方法。
- 运行时按需请求：先训练心率 → 再问被动健康；拒绝任一项仍可用训练核心功能（手动记录）与 Health Connect 兜底；请求前显示 rationale（Health Connect 既有 `ACTION_SHOW_PERMISSIONS_RATIONALE` 保持）。
- 写入 Health Connect：只写 `ExerciseSession`；若用户关闭 `autoWriteHealthConnect` 则不写；删除训练是否同步删除 Health Connect 记录须在实现时明确（默认不自动删除第三方健康记录并在 UI 说明，避免误删用户健康档案）。
- 非医疗声明：所有恢复/心率提示均为健身参考，不用于诊断；出现胸痛、晕厥、明显心悸等立即停止并就医。

---

## 7. 发版范围与分发（Release Scope）

### 7.1 产物与版本
- **手机端**：现有 `owner`（`com.personal.fitlog`）与 `friend`（`com.personal.fitlog.friend`）继续独立 APK；后续版本加入 Wear Data Layer 监听（仅当用户有手表时生效，无手表零影响）。签名证书 SHA-256 保持 `bc4b85d2fbf31de51c43508c1cf6f274c1060d49f7b1497815790ea90f0a1a41`，同包覆盖安装永不卸载。
- **手表端**：新增独立 `wear` 模块（Kotlin + Compose for Wear OS），**包名**拟 `com.personal.fitlog.wear`（正式实现时确认），独立 `versionCode`（如 1 起）与 `wearProtocolVersion`；APK 产物如 `FitLog-wear-<versionName>.apk`（AAB 用于 Play 时另出），与手机 APK 同证书签名但可独立安装/升级/卸载。
- **协议兼容**：`wearProtocolVersion = 1`；手表 `WATCH_HELLO` 上报 `minPhoneVersionCode` 需求，手机端检查自身 `BuildConfig.VERSION_CODE` 并在不兼容时提示升级手机端（手机端忽略未知消息类型/字段，使用 `JSONObject.opt*` 或 `ignoreUnknownKeys`）；手表端同样忽略未知字段。

### 7.2 分发路径
- **当前自有分发（主要）**：手机端继续走现有服务器 `update.json` + GitHub Release 更新（`UpdateManager`/`UpdateDownloadService`）；**手表端不接入手机更新器**，作为独立 APK 发布在同一个 GitHub Release 附加资产与服务器下载目录（如 `/fitlog/wear/`），安装方式：
  1. 开发/自用：手表开启开发者选项与无线调试后 `adb install -r FitLog-wear-*.apk`（或通过 Wear OS 配对工具）；
  2. 普通用户：如后续上架 Google Play，则手机 App 与手表 App 使用同一 Play 开发者账号、同一应用条目下的 Wear OS 模块（Play 审核通过后由 Play 商店安装/更新）；未上架前提供图文安装说明与版本号核对。
- **Google Play 备选**：若未来上架 Play，手机与手表以 Android App Bundle（含 Wear 模块）提交；内部测试轨道用于自用/朋友分发；国内 Google Play 不可用地区不依赖 Play。
- **更新提示**：手机设置「可穿戴设备」显示手表 App 版本、协议版本与「有新版本」说明（不自动下载安装手表 APK；如实现下载也只提供 APK 文件由用户/系统确认安装，不静默安装）。
- **朋友版**：`friend` 手机 APK 同样内置 Wear Data Layer 支持，可用于配对同一手表 App（手表端不区分 owner/friend，权限与功能一致，不含 owner 专属个人配置）。

### 7.3 发版检查清单（实现阶段使用）
1. 手机端双 Flavor 单测与离线 Harness 全绿（新增可穿戴协议/合并/幂等测试）；手表端单元测试（纯 JVM 状态机）与 Wear 模拟器/真机走查。
2. 权限审计：手机仅新增必要的 Wear 接收声明；手表仅健康/通知/前台服务；无 INTERNET（若需例外必须单独评审）。
3. 安全审计：协议 DTO 白名单确认不含 `aiKey/aiVisionKey/baidu*`、`cycleTracker`、`habitTracker`、`aiMemories`、`SavedCoachMsg`、`lastAiUndo`、`installedPlugins`、照片路径；日志无健康值。
4. 回归：未配对/未装手表 App/Play Services 不可用/权限拒绝时，手机端所有既有功能与 Health Connect 兜底正常。
5. 兼容：旧版 `data.json` 无新增字段可读；旧手机版本对新消息忽略不崩溃；备份 ZIP 兼容（新增字段末尾默认值）。
6. 版本说明/安装说明更新；不改变发版证书；仍按「完整本地里程碑 + 走查 + 风险汇总后统一发版」节奏，不因单个手表功能频繁发版。

---

## 8. 测试与验收矩阵（实现阶段）

- **纯 JVM 单测（必须先写）**：协议信封序列化/未知字段忽略；`SET_DONE` 幂等与越界拒绝；`sessionId/snapshotVersion` 过期规则；outbox 排序/重放/满队列丢弃优先级；`REST_ACTION` 状态机（开始/暂停/继续/+15/+30/跳过）与手机 `RestTimerService` 语义等价；健康字段合并优先级与睡眠防双计；心率区间计算（与手机端同一纯 Kotlin 实现/共享测试向量）；AI 写入后快照失效。
- **模拟器**：Wear OS 模拟器 + 手机模拟器配对（如环境支持 Data Layer 配对），走查快照/完成组/休息/结束/断连重连。
- **真机（需用户/设备）**：Galaxy Watch + 三星手机/非三星 Android（含无 GMS 设备降级到 Health Connect）完整训练 1 次、有氧 1 次、断连 10 分钟重连、手表重启、手机重启、AI 修改课表后手表同步、权限拒绝、夜间睡眠同步。
- **隐私/安全**：抓取协议日志核对无敏感字段；关闭手表同步后无消息流出；卸载手表 App 后手机无异常。

---

## 9. 主要风险与待验证点
| 风险 | 影响 | 缓解 |
|---|---|---|
| 国内设备 Play Services/Wear 配对差异（三星国行 One UI Watch） | 配对失败或 Data Layer 不可用 | 保留 Health Connect/三星健康兜底；Data Layer 失败自动降级不影响手机；文档列明支持机型/系统 |
| 健康传感器硬件差异（血氧/HRV/静息心率/睡眠） | 字段缺失或口径不一致 | 运行时能力检测；缺字段留空不造假；`source` 标注；不混 RMSSD/SDNN |
| Android 14/15 前台服务与传感器后台限制 | 后台采集被限制/审核风险 | 训练中才前台采集；非训练被动低频；权限按官方要求实现时核对 |
| 手表端电量 | 用户关闭同步/卸载 | 采样频率限制；非训练不常驻；设置可关闭 |
| 协议/版本碎片（旧手机 + 新手表、旧手表 + 新手机） | 事件丢失/崩溃 | `wearProtocolVersion` + `WATCH_HELLO` 版本门禁；未知字段忽略 |
| Galaxy Watch 真机验证依赖 | 无法完成 P0 验收 | 文档阶段不启动；实现前确认用户可提供真机或接受 Wear OS 模拟器先行 |

---

## 10. 实现阶段建议任务拆分（待用户批准后启动）
1. **G5.1-A 协议与纯逻辑**（先不接硬件）：`WearProtocol`（DTO + 信封 + 版本）、`WearMergePolicy`（健康合并/幂等/快照规则）、`WearOutbox` 排序/丢弃策略、`HrZoneCalculator` 纯 JVM + 单测与离线 Harness 套件。
2. **G5.1-B 手机端接收**：`WearableListenerService`、`WearRepository`、`AppState` 追加字段（`wearAppliedEventIds`/`lastWatchSeq` 或独立 ack store 定稿）、`RestTimerService` 与手表事件双向、设置页「可穿戴设备」卡片与授权说明。
3. **G5.1-C 手表端 MVP**：`wear` 模块 Compose UI（训练卡片/休息/完成组/结束）、Data Layer 客户端、Wear Health Services 训练心率、本地通知与前台服务、断线本地倒计时。
4. **G5.1-D 健康被动采集与合并**：手表被动指标批量上报（按硬件能力）、手机 `HealthDailyCache` 合并与 `WorkoutSession` 追加摘要字段、AI 上下文验证（沿用 Harness 检查无原始心率流泄漏）。
5. **G5.1-E P2**：表盘 Complication/Tile、训练后心率恢复、只读 AI 洞察摘要。
6. **发布**：仅在完整里程碑 + 真机走查 + 风险汇总后，与手机端同批次更新说明；手表 APK 独立发布资产；证书与手机端一致。

> 当前结论：G5.1 方案文档完成；**未开始任何 Wear OS 代码/依赖/Manifest 改动**。等用户明确启动后再按 §10 顺序进入实现；期间沿用「不频繁发版、完整里程碑后统一发版」原则。
