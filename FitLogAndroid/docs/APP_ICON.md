# FitLog App 图标规范（V2.16.1 起）

- **来源**：Nano Banana 3（Google Flow，16:9 / 2K，x2 候选）生成；选定 `icon_candidate_b.jpg`（`D:\code\gym_app\art_staging\icon_candidate_b.jpg`）。
- **设计含义**：珊瑚红到暖橙渐变底 + 奶白缎带字母 **F**（FitLog）+ 右下角对勾（打卡 / Log），代表「练了就算数」；替换此前与 OpenGym 相似的绿色哑铃图标。
- **颜色**：渐变 `#FE2343 → #FF4A52 → #FF7858`；标记奶白 `#FFF8F5` 带柔和投影。
- **构图**：从 2720×1530 原图取中心 1688×1688（垂直反射补边 78px 保渐变连续），标记高度约占画布 48%，位于 Android 自适应图标 66dp 安全圆内（半对角 33.2dp ≤ 33dp 附近，圆形 / 圆角 / 方形遮罩均完整显示）。
- **资源**：
  - `res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher_foreground.png`（108 / 162 / 216 / 324 / 432 px，满画布渐变 + 标记，作为自适应图标前景）
  - `res/mipmap-{...}/ic_launcher.png` / `ic_launcher_round.png`（48 / 72 / 96 / 144 / 192 px，legacy 圆角方形 / 圆形）
  - `res/drawable/ic_launcher_background.xml`（315° 珊瑚橙渐变，用于自适应背景 / 视差）
  - `res/mipmap-anydpi-v26/ic_launcher.xml`、`ic_launcher_round.xml`（background = `@drawable/ic_launcher_background`，foreground = `@mipmap/ic_launcher_foreground`）
  - Web：`server/web/product-images/app-icon.png`（512）、`app-icon-192.png`（192），用于下载页品牌 logo、页尾 mark 与 favicon。
- **再生成**：参考 `D:\dev-tools\gen_new_icon.py`（裁剪/缩放/遮罩/预览）。修改原图后需跑 `assembleOwnerRelease assembleFriendRelease` 并复核 `aapt2 dump badging` 中 `application-icon` 与 APK 内 `res/*.png`。
- **禁止**：再使用哑铃 / 杠铃 / 健身房器械作为 App 主图标；主图标必须包含 F + 对勾品牌记号或其后继设计。
