# RexMee M6-106B — U3b 持久化能力提供者选择

- 目标版本：**0.7.44** / versionCode **181**。
- 基线：主线 `5bdae514097888ac522e9db864110adc0b683d16`，0.7.43/U3a 已完成编译、原签名及 APK-only 发布；实机验收尚无全量证据。
- 状态：**代码候选，未完成本版 CI、正式发布及实机验收**；不代表 U3 全阶段 DONE。

## 为什么需要本版

U3a 已通过 `HostCapabilityDispatcher` 封装既有站点、网盘登录、TMDB、文件名、选中流和隔离 Wasm 的调用边界，但搜索站点选择仅留在 Activity 内存里，多提供者媒体分析每次需要重新选。同名/同版本不同签名包的身份变化必须不能绕过选择保护或“最后安装者优先”。

## 落地

`HostProviderPreferences` 定义共享、可测试、宿主拥有的单一提供者选择合同：

- 以 `capabilityId@apiVersion` 单独记录明确选择，记录 `family:legacyId`、**完整版本**、发布者公钥 SHA-256、**活动完整签名包 SHA-256**（仅 extension）；网站/网盘不伪造其不存在的签名摘要。
- 只存公开身份信息；不储存密码、私钥、API Token、Cookie、网盘 URL、文件内容或用户文件路径。
- 仅允许选择**已启用且通过宿主允许表**的真实 provider；扩展必须取到当前 `ExtensionPackageStore` 实际检验过的有效活动包摘要。
- `NONE`（未选择）、`READY`（完全一致）、`REVIEW_REQUIRED`（插件丢失/停用/版本、能力、签名或 ZIP 身份变化/保存数据损坏）。任何 `REVIEW_REQUIRED` 不得悄悄绑定另一 provider；只允许用户重新选。
- 通用 `HostCapabilityDispatcher.authorize` 在请求没有显式指定 provider 时读取有效偏好；身份已变更返回 `PROVIDER_REVIEW_REQUIRED` 固定错误，而不是自动选择候选中的第一项。显式指定的宿主操作仍独立过能力/权限检查。
- Android `SharedPreferences` 使用单独的 `rexmee_host_provider_choices_v1` 文件，`commit()` 同步保存一项偏好，避免双写旧站点/网盘 Store；异常保存绝不伪报成功。
- 来源搜索：只有用户通过原“来源切换”“前往搜索”主动选站点才更新该项偏好；重启时恢复相同已启用、相同版本站点；选中站点更新、停用或卸载后必须重新选，不自动改选其他站点。首次使用时原默认站点行为保留。
- 云盘所选媒体：多候选时明确选择一次并保存，后续可由当前已选文件调用该**原签名身份**的媒体分析插件；发生更新、停用、回退或身份漂移，即使只剩一个候选也要用户确认。只有一个候选且无历史选择时沿用原直接执行。
- UI 沿用已有搜索来源切换和媒体插件选择弹窗；没有新增权限设置界面、冗长说明或新按钮。

## 禁止改变的现有行为

SitePluginRuntime 原站点搜索/原帖/人工回复/验证码；Quark 电脑版强制策略、会话 Cookie、已有云盘文件能力、原媒体整理、文件覆盖规则、TMDB Token、插件安装/卸载/回退机制、签名来源、已装插件 ID；**不新增云端拦截策略**，不允许自由的插件网络或云端写入权限。

## 测试门槛

- JVM：保存选择后重建 store 还能解析；站点 version/enable 改变需重新确认；扩展完整 package digest、signer、能力声明变化需重新确认；伪造/损坏偏好、非法或未知提供者拒绝；Dispatcher 多提供者无声自动回退禁止，明确提供者仍按原权限运行。
- 代码回归：真实 MainActivity/Dispatcher 已通过共同接口连接、 `commit` 持久化、没有新增危险 capability。
- 全部历史 Python 规则、完整 Kotlin JVM、Lint、Release assemble；正式主线使用原 APK 证书签名、证书指纹校验、SHA-256、APK-only 私有发布。
- 实机覆盖安装不丢原插件/配置/登录；搜索明确选择站点→退出重开→保留、站点升级停用需重选；媒体文件明确选择插件→退出重开→同一插件自动用于本次明确选中的媒体文件；回退或替换后不擅自执行另一插件。

## 仍属于 U3 的未完成项

完整跨 Adapter 的 typed input/output schema 和所有业务场景的权限失效矩阵仍需核实；U3 不能因 U3b 发布就整体标为 PASS；**U4 未开始**。
