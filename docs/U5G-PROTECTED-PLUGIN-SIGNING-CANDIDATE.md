# RexMee 0.7.58 · TMDB 发布者恢复

TMDB 旧签名私钥没有可用备份。TMDB 1.2.0 延续原插件 ID、声明和规则，使用新建的独立 P-256 发布者密钥。APK 通过内置的恢复记录核验旧指纹、新指纹、插件 ID、版本和完整包 SHA-256。用户确认后才切换发布者，原包仍可回退。内置的 TMDB 1.0.0 和回归用的 1.1.0 原包保留。

## 发布

- 新包位于 `plugins/metadata/TMDB.rxp`，SHA-256 为 `3a5224c53c1837ab21471efd47b0d7057058949e8f80523fda2c75a8bafc55fa`。三个目录副本同步，公开 feed 序号由 1 增至 2。
- 私钥和口令由仓库所有者分别配置为 `REXMEE_PLUGIN_PUBLISHER_KEY_BASE64` 和 `REXMEE_PLUGIN_KEY_PASSPHRASE`。发布 job 在主线使用这两个 Secret 推导并比对公开指纹，匹配后才签署、发布目录。
- PR 使用原有 Android 及轻量 feed 验证。合并后走现有签名 APK Release 和独立 feed publisher。两个正式运行分别验收，不增加工作流或 runner job。

## 后续同发布者升级

现有 feed workflow 的 `prepare-plugin` 模式仅在主线手动执行。它从 `RexMee/publisher-requests/PluginName.json` 读取经审核的请求，同时核验输入包、当前目录和序号。以插件 Secret 签署后，输出可审查的变更包和公开摘要，保留 7 天。审核后仍通过正常 PR 发布。其他插件同发布者升级需要各自对应的密钥。

## 实机验收

先覆盖安装新版 APK。进入插件管理，检查 TMDB 更新，关闭迁移提示后确认仍为旧版；再次打开并确认迁移，检查 TMDB 1.2.0、原启用状态及现有搜索或刮削结果。回退应恢复迁移前的插件及发布者。
