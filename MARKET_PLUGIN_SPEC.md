# FitLog 公共插件市场（服务器静态目录）

- 地址：`https://ybxs887.cn/fitlog/market/plugins.json`（App V2.6.0 起默认拉取；自定义源优先）
- 索引：`index.json`（schema/version/updatedAt/file/sha256/sizeBytes/count/notes）
- 插件格式：JSON 数组或 `{"plugins":[...]}`，每项为 `PluginPackage`（id/name/version/author/summary/kind/tags/...）；纯 JSON 声明式沙箱，不执行外部代码、读不到 Key。
- 支持 kind：`calculator`（inputs/results/specialRenderer）、`plan_pack`（plans）、`meal_preset_pack`（presets）、`poster_theme`（posterColors）、`theme_pack`（themeColors）、`ai_prompt_pack`（promptAddition）。
- 校验：`PluginValidator.validate` 在客户端安装时再次校验；官方内置插件 ID 不可被公共市场同 ID 覆盖。
- 发布流程：编辑 `plugins.json` → 重新计算 `index.json` 的 sha256/sizeBytes/count → scp 到服务器 `/var/www/html/fitlog/market/` → 公网验证。
- 审核规范：禁止外部网络请求/读取 Key/医疗承诺/侵权素材；插件内容只影响本机数据，支持随时卸载回退。
- 后续（V2.6 完整版）：ECDSA 签名清单（与知识包/更新器一致）、插件提交审核、下载计数、版本更新检查。
