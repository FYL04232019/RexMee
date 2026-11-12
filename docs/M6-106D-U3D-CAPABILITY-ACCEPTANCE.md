# RexMee M6-106D / U3d — 能力权限及真实适配器验收矩阵

状态：0.7.46 开发候选；在 CI、正式主线固定原证书签名发布、用户实机确认以前，不得写为整体验收 PASS。当前已验收基线是 0.7.45 / versionCode 182。

## 当前目标

U3 是共享宿主能力路由、选择、权限和失效机制，不重写各类原执行器，也不新增独立“安全拦截策略”。本轮目标版本 0.7.46 / versionCode 183，补齐 U3c 的 ABI v1 已具备但端到端验收覆盖不足的真实适配器矩阵，并处理更新时被废弃的票据长期滞留问题。

## 实际代码

`HostCapabilityDispatcher.invalidate(providerKey)` 除了增量 epoch，还按同一个 providerKey 回收历史在途 `HostInvocationTicket` 和 `HostCapabilityInput`，防止被停用、更新、回退的 WebView 或工作线程不再返回时残留请求。不能影响别的 provider；旧票据的 `completeTyped` 继续返回 `STALE`，新操作仍可执行。本修改不引入任意新限制，不扩大可访问域名，不修改文件整理/删除/覆盖权限。

## 真实端到端与权限矩阵

新增纯 JVM `HostCapabilityAcceptanceU3dTest`：

1. 真实 P-256 签名 `MediaIntelligence-1.0.0.rxp` 从原 `ExtensionPackageStore` 安装，第一次默认停用，不发放解析能力；启用后走原 `runMediaCapability` 解析实际文件名，输出由类型化 `HostCapabilityDispatcher` 复核来源、版本和原始输入。
2. 原签名 `MediaIntelligence-1.1.0.rxp` 升级保留启用和旧版本。升级前在途请求返回 `STALE`；新版本解析成功。回退后原 v1.1 请求失效，v1.0 继续可执行；停用时拒绝，重新启用/进程存储重新打开后包、版本及启用状态仍正确；显式 `invalidate` 清理废弃 ticket。
3. 真实 `SitePluginSpec` / `SitePluginRegistry` / `SitePluginRuntime` 和同一 `HostCapabilityDispatcher` 联用，站点域名与搜索模板仍由原层校验；禁用与版本切换使回调失效，不把失效请求计为网站网络故障。仅原有需要规则声明的能力可运行。
4. 真实 `DrivePluginSpec` 的 `WEB_LOGIN` 只在用户手势和宿主显式授权后允许打开 HTTPS 官网；`DriveLoginGuard` 的网页报告不是文件授权，绝不授予插件网盘文件写入、Cookie 或账号凭据。
5. 显式遍历 **17 项**现有 Host ABI v1 能力：每项绑定唯一 family、固定宿主权限、有效 typed 输入、未知 ABI / 跨 family 不能越权。每个可执行入口在缺少宿主权限时必须拒绝，需要手势的能力无手势不得执行；不开放任意 DEX/JAR/SO、网络能力、云盘删除/写入或 Cookie 导出。
6. 宿主可信适配器抛错时不伪造成功结果、不自动停用插件；取消的票据再次完成仍报 `STALE`，而不是网络异常。

这些是 JVM 真实签名插件/原适配器测试，不是 Android 端实机导航、网盘联网或 Wasm isolatedProcess 的替代证据；移动端仍需用户覆盖安装验收。

## 固定边界与验收门禁

- 原应用 `com.rexmee.app`、原证书、已有 `.rxp` 插件格式、官方分类路径及安装/卸载、升级、回退、权限主体全部不变。
- 不清理插件、站点 Cookie、夸克电脑版登录、TMDB Token、电影绑定、网盘文件与用户配置。**不新增云端操作拦截**。
- 不引入新用户可见说明或按钮。
- GitHub 全历史 Python + Kotlin JVM + Lint + Release assemble，固定证书签名与证书 SHA-256 校验、APK-only Release。
- 实机：0.7.45 上直接覆盖安装 0.7.46；实际站点搜索与按需回复、Quark 电脑版登录、TMDB、Media Intelligence 本地解析、Stream Intelligence 明确选中后只读分析、Wasm 加法/减法两个版本；禁用/升级/回退后没有失效成功结果；原登录和配置保留。

## 阶段决策

只有 CI 与设备证据均 PASS、权限矩阵无遗漏后才有条件宣布 U3 DONE 并由用户决定是否进入 U4。当前分支 PR 的成功不等于 U3 实机通过；不从 U3d 随意扩展新功能。
