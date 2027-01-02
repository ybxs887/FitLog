# 竞品实机补充评估：openGym 与国产健身 App（2027-01-02）

> 本地文档，不纳入 Git。环境：`emulator-5554`，1080×2340，Android 15，x86_64 + ARM 转译，无网络。iOS 商店资料仅作官方功能证据，不等于 Android 实机。

## 1. 实机范围与限制
- **完整实机**：FitLog V2.21.1、openGym Offline 1.4.7。
- **仅到门槛页**：训记 8.00.011、练练健身 26.12.28（均为应用宝 APK 可装；分别停在登录墙、离线报错页）。
- **未体验**：Keep 9.1.180 官方 APK 已下且 MD5 一致，但仅 `armeabi-v7a`，x86_64 模拟器报 `NO_MATCHING_ABIS`；魔训 4.2.2.7 从应用宝 CDN 两次下载均中断（185.6/279.4 MB，MD5 不符），未保留；体序在 CN App Store（体序/体序 健身/tixu/体序训练）及应用宝均无匹配，未找到官网/官方 APK。
- Keep/训记/练练 APK 存于 `competitor_apks/`，MD5 与应用宝详情一致。

## 2. openGym 体验卡
- **上手**：启动“Let's go”→选“只训练/训练+身体/全部”→可跳过 1 分钟导览；载入 PPL 模板即可练；首次训练选“一次一个/整页列表”。约 15 秒到首页，约 2 分钟完成 1 组并保存，全程免登录、无自托管服务器。
- **亮点**：黑底荧光绿、字号层级强、卡片语言统一；首页“本周+今日+模板”路径短，周计划卡带迷你肌群图；训练页有重量/次数步进、滑动复制提示、常驻休息计时（±15s/跳过）；“What this session hits”显示前后肌群已练/待练与每肌群组数进度；5632 个动画动作，详情含激活占比（胸 56%/三头 22%/前束 22%）、最佳成绩；单位页可设 Epley 1RM、热身/自重计入容量；支持 JSON/PDF/CSV 导出、自动备份及 Strong/Hevy/FitNotes/Fitbod/StrongLifts/JEFIT 导入。
- **槽点**：无中文（语言列表至 Català，多语言仅译 UI、动作说明仍英文）；APK 312 MB 偏重；<1 分钟总结显示 Duration 0 min；等级/积分/徽章/挑战/冻结卡偏多。aapt 证实无 `INTERNET` 权限，离线/隐私强，但中文与体积门槛明显。
- **对比 FitLog**（`13_fitlog_home`、`14_fitlog_workout`）：现代感 openGym 约 9、FitLog 约 7。FitLog 首屏同时出现“AI 还差 9 项”、长段本地规则、建议卡和打卡，openGym 只留一个主 CTA。核心任务 openGym 点击更少、引导更强；FitLog 同页呈现 RIR、备注、有氧更全，但灰底低对比控件多、字密。专业性 openGym 的肌肉量化/动作数据更深；FitLog 有 RIR、中文内容和饮食/AI 模块。隐私离线二者都免登录，openGym 以“无网络权限+本地备份”更可验证。

## 3. 国产竞对获取结果
| App | 尝试渠道与结果 | 体验/官方 iOS 证据 |
|---|---|---|
| **Keep** | 官网+应用宝 v9.1.180；CDN APK 142.2 MB、MD5 一致；仅 armeabi-v7a，安装报 `NO_MATCHING_ABIS` | 未实机。iOS 4.87/294.7 万评；AI 教练“卡卡”、万节课程、力量记录、拍照识热量。Aptoide 搜 keep/gotokeep 仅见第三方 `appstvcommunity` 的 `com.gotokeep.keep.intl` v1.5.2（0 评分）；无国内版 `com.gotokeep.keep`，无官方条目 |
| **训记** | 应用宝 v8.00.011；CDN APK 430.3 MB、MD5 一致；可装 | 首启英文“Welcome to SynFit”协议；同意后仅见“Log in via WeChat/User Login”，无游客/离线入口（`23`、`24`）。iOS 4.66/1.14 万评；官方图：计划库、按日容量历史（`15`、`16`） |
| **练练健身** | 应用宝 26.12.28；CDN APK 172.2 MB、MD5 一致；可装 | 无网启动仅“Request failed...network”/Retry/Email，无离线模式（`25`）。iOS 4.81/3147 评；计划/饮食/手表/教练助手需会员，训练记录/身体数据免费；官方图：训练+手表、统计雷达、3D/视频/技术要点（`20`–`22`） |
| **魔训** | 应用宝 v4.2.2.7；CDN 两次中断（185.6/279.4 MB），无完整 APK | 未实机。iOS 4.53/374 评；官方图：私教 M、按目标生成计划（哑铃/杠铃/弹力带/热身）、饮食打卡（`17`–`19`） |
| **体序** | CN App Store Search 与 iTunes 搜索无匹配；应用宝无结果；未找到官网 | 未获得官方 APK，未实机验证 |

## 4. 对 FitLog 的改进建议
1. **P0 首屏减法**：只留“今日训练”主 CTA + 一个次级入口；把“AI 还差 9 项”和长规则收进二级页/折叠（对比 `03` 与 `13`）。
2. **P0 肌肉可视化**：训练中显示前后肌群、已练/待练、每肌群组数进度；结束后复用同图，动作详情加激活占比（`07`、`08`、`10`）。
3. **P0 首启模块化**：先选“只训练/训练+身体/全部”，导览可跳过；提供 3–5 个可立即加载、带肌群图的模板（`02`、`04`、`05`）。
4. **P1 训练页提效**：重量/次数步进、滑动复制/删除、常驻休息计时（±15s/跳过）、未完成组结束确认；提高控件对比度（`06` 对比 `14`）。
5. **P1 动作专业性**：补齐动画/多角度演示、技术要点、难度/热度、个人最佳与统一 1RM 口径（`10`、`22`）。
6. **P1 数据可携带**：JSON/CSV/PDF 导出、本地自动备份、第三方导入兼容清单放到显眼入口（`12`）。
7. **P0 信任状前置**：坚持免登录、离线可用；在首启和首页明示“无需账号/数据在本机”。训记的英文协议+微信登录墙、练练的无网报错是现成反例（`24`、`25`）。

## 5. 截图索引
目录：`FitLogAndroid/docs/eval/competitor_hands_on_cn_2027-01/`（15–22 为官方 App Store 图，非 Android 实机；其余为本机截图）。
- openGym：`01_opengym_launch.png`、`02_opengym_onboarding.png`、`03_opengym_home.png`、`04_opengym_plan_setup.png`、`05_opengym_plan.png`、`06_opengym_set_logged.png`、`07_opengym_muscle_map.png`、`08_opengym_summary.png`、`09_opengym_exercises.png`、`10_opengym_exercise_detail.png`、`11_opengym_stats.png`、`12_opengym_import_sources.png`（依次：启动/离线声明、首启、首页、模板库、周计划、记录一组+休息计时、训练肌群图、总结、动作库、动作详情、统计、数据与导入）。
- FitLog：`13_fitlog_home.png`、`14_fitlog_workout.png`。
- 官方 App Store：`15_xunji_appstore_plan.jpg`、`16_xunji_appstore_history.jpg`、`17_moxun_appstore_coach.jpg`、`18_moxun_appstore_plan.jpg`、`19_moxun_appstore_diet.jpg`、`20_lianlian_appstore_workout.jpg`、`21_lianlian_appstore_stats.jpg`、`22_lianlian_appstore_exercise.jpg`。
- 国产实机：`23_xunji_welcome.png`、`24_xunji_login_gate.png`、`25_lianlian_offline_error.png`。
