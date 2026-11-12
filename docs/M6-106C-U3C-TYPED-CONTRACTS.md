# RexMee 0.7.45 — M6-106C / U3c 宿主能力类型协议与请求票据完整性

状态：开发候选；仅在全部 CI、原证书签名发布、设备实测通过后才能记录正式验收 PASS。0.7.44 / versionCode 181 是用户已确认的当前验收基线，不修改它。

## 目标

完善既有 U3a Dispatcher + U3b Preferences，不建立第二套插件系统，不改原 .rxp ABI、站点规则、云盘文件/会话 Cookie、TMDB Token、Wasm 沙箱或已有插件签名。当前目标版本 **0.7.45** / versionCode **182**。

## 实现范围

新增宿主唯一的 `HostCapabilityContracts`：封闭的 ABI v1 `HostCapabilityInput` / `HostCapabilityOutput` 类型集合，覆盖已允许的站点读/回帖、网盘 HTTPS 登录、六项 TMDB 可信宿主读、文件名解析与命名建议、用户手选视频流分析、独立 Wasm i32 算法。能力的标识和版本、输入类型、输出类型与绑定字段都由 RexMee 宿主代码定义；导入包无法通过 JSON 自行扩展权限。校验内容包含文件名和所选媒体长度/合法字符、Quark FID 边界、输出包 ID/版本/SHA-256/原文件名一致性、Wasm 隔离 PID/UID 有效、结果数量上限。

在原 `HostCapabilityDispatcher` 上补强 ticket 的原始身份：由只保存 request ID 的集合改为完整不可变快照映射，`complete`、`cancel`、`isCurrent` 必须使用**整张原始 ticket 等值**；伪造相同 ID 延长超时、改提供者/指纹/epoch、取消另一请求和重复完成均不能成功。Typed ticket 额外绑定原输入，输出需对应同一个活动签名包及同一次手动操作。超时和插件禁用、升级、回退、同版本不同包变化照旧失败，不把错误当成功返回。

实际入口：
- 站点：`beginAuthorizedSiteAction` 保留 `SitePluginRuntime` 回调 ticket，之前额外进行类型和宿主授权校验；原网页回复、验证码、浏览器焦点逻辑不动。
- 网盘：官方 HTTPS WEB_LOGIN 前检查类型和权限；Quark 原有电脑版强制、移动版黑名单与网页会话行为不动；不授予媒体读取/云端写入。
- TMDB：依然由既有可信 Java/Kotlin 提供者解析复杂服务响应，仅给统一派发器传操作标识，不传 Token；执行前和结果返回后校验原签名身份。
- 本地媒体文件名：真实 `FilenameAnalysis` 返回后先转换为有类型的结果证据，校验 capability、文件名、provider、版本、数量，再显示已有分析结果。
- Quark 已选媒体：原宿主从选定文件读取轨道，再验证插件报告的 ID、包哈希、轨道/比较条数以及文件名，没有新建自动扫描能力。
- Wasm：UI 交互输入整型在沙箱执行之前登记；验证结果 PID/UID 和原版本 SHA，不更改 v1.0.0 / v1.1.0 签名包。

## 测试

新增 JVM 用例对已允许路由的输入正反例、非法能力/ABI、权限/手势缺失、输出跨文件/跨 provider/跨签名混用、Wasm 无隔离身份、同 ID 票据伪造延长超时、取消他人的 ticket、重复完成、超时、云端写入/远程代码拒绝进行验证。已有媒体实际签名 ZIP 集成测试及 U1/U2/U3a/U3b 测试继续跑。

严格边界：这不是重新开放插件执行、任意网络或写入，也不是修改云端文件。已有复杂站点、TMDB、媒体适配器自己的字段级校验仍是必要的，不以 receipt 替代；**完成本版不能据此认定整个 U3 业务回归或 Android 实机 PASS**。

## 发布/验收

所有旧版 Python + JVM、Lint、Release assemble；主线构建使用固定原证书、apksigner 身份验证、APK-only 私有 Release。

设备测试重点：直接覆盖 0.7.44，站点搜索/按需回帖、夸克电脑版网页登录、TMDB、Media Intelligence 文件名解析、Stream Intelligence 用户手选媒体、Wasm 两版本执行（5/7→12、-2）。关闭 UI 或停用/更新插件后不能出现过期的成功结果。不清理数据、不重新导入旧 .rxp、不新增说明文字与按钮。

U4 未开始；U3 整体验收依据仍以完备的操作权限矩阵和用户手机实际回归为准。
