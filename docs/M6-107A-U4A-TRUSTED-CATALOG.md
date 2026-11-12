# RexMee M6-107A / U4a — 签名 APK 内的可信插件目录

> 目标版本：RexMee 0.7.47 / versionCode 184。当前已验收基线：0.7.46。CI、原签名 Release、实机验收完成前不得标记 PASS。U4 尚未整体完成。

## 现实分发边界

RexMee 原 GitHub 仓库 FYL04232019/RexMee 目前为 **private**，没有公开 Pages。普通 Android App 不具备 GitHub 私有仓库读取凭据。即使使用 HTTPS 和不可变 Git 提交，直接向 raw.githubusercontent.com 下载私有 .rxp 也会被拒绝。因此 **U4a 不能声称已经完成匿名在线下载或动态在线更新**；不应要求用户输入 GitHub Token。

本轮可交付的是 **从已签名 APK 内直接安装仓库官方插件快照，完全支持离线运行**。后续 U4b 要建立具有独立签名与公开可达分发源的在线目录，才可对设备提供新插件版本的远程发现与下载。不能为方便而把私有仓库伪装成公网下载源，更不能把凭据放在 App 内。

## 唯一官方目录

- 保留 plugins/sites、plugins/drives、plugins/metadata、plugins/samples 原分类、稳定 PascalCase.rxp 命名和所有原插件 ID。
- plugins/catalog-v1.json 由仓库八个发布 .rxp **真实字节**生成，含分类、原 ID/name/version、Host API、能力、声明权限、文件大小与 SHA-256、原发行者公钥指纹；无自行编造的版本。
- 仓库 index、APK 内置 app/src/main/assets/plugin_catalog/catalog-v1.json、JVM fixture 三份字节完全相同。原 .rxp 通过 Android Gradle assets sourceSets **直接引用仓库 plugins/ 源目录**而被动包含于 APK，无第二套可变存储或独立插件发布附件。发布 GitHub Release 仍严格 APK、SHA-256 与签名报告三项。
- 样例插件保留 samples 身份，不自动启用，不伪装为生产系统能力。

## App 目录与受控安装

- 插件管理中原外露“导入插件”改为一个省略号菜单：「浏览插件目录」「导入本地 .rxp」。目录按站点、网盘、元数据、示例显示真实名称、版本和安装/可更新/身份待核对状态；无新外露按钮或大段说明。
- 用户选择要安装或更新的条目后，App 在工作线程读取签名 APK 内的**原始插件字节**（assets/sites、assets/drives、assets/metadata、assets/samples），严格检查与 APK 签名保护的目录条目相符：路径、文件大小、SHA-256、类型、ID、版本、能力、扩展 P-256 发布者身份和原签名。
- 然后继续调用原 UnifiedPluginManager.previewInstall / install 和每类型 SitePluginStore、DrivePluginStore、ExtensionPackageStore 的当前校验与原子切换，只有用户明确确认才安装/更新。publisher recovery 仍需要另一层明确身份迁移确认；未知身份不因目录列表存在而自动信任。
- 原已启用状态、回退包、配置、登录 Cookie、夸克电脑版网页、TMDB Token、媒体数据、Wasm 沙箱、所有云端文件规则不变。目录预览、离线或被篡改的包不能覆盖现有插件。原本地 SAF 导入没有删减。

## 网络下载的有意边界

TrustedPluginCatalog 含固定来源、合法路径和不可变仓库提交的纯数据 URL 验证；TrustedCatalogInstaller 对下载字节的校验 API 与原 Store 一样严格。但 **0.7.47 的实际 UI 不调用私有仓库的匿名网络下载**，只用 APK 内置快照。此处不能记为动态在线更新 PASS。U4b 的公网/可信索引应由官方签名发布、带版本序列/防回滚与撤销信息，且用户不需要保存任何密钥。

## 回归与实机验收

- build-u4a-catalog.py --verify 重算八个官方文件的 manifest、完整 SHA-256，验证三份目录字节一致。
- Kotlin JVM：目录权限/身份/路径/来源篡改、错版/错包拒绝、真实签名 MediaIntelligence 1.0.0→1.1.0 的原 Store 安装升级/回退、网络错误/哈希不符不修改旧插件。
- **APK 成品校验**：检查完整构建的 app-release-unsigned.apk 中实际存在八个来自仓库的字节完全一致 .rxp 和正确目录资产；不只依靠静态字符串。
- 原有所有 Python 回归、JVM、Lint、Release assemble、原证书签名/apksigner 身份校验、SHA-256 和 APK-only 交付继续。
- 实机：在已验收 0.7.46 上直接覆盖安装；检查插件管理的单一菜单、本地导入保留、目录八项准确分类/版本；未安装插件可直接安装，已有旧版本可经确认更新，同版不重复安装，停用/回退不影响 Cookie/Token/其他插件。离线仍能用目录及安装。复测来源搜索/回复、Quark 电脑版、TMDB、媒体、Wasm。

**U4a 成功只是目录快照与离线直装通过；不代表完成 U4 的动态在线更新与完整来源签名治理，更不是整个插件统一专项 DONE。**
