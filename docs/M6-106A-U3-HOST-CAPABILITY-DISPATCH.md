# M6-106A / U3a — RexMee 0.7.43 统一宿主能力派发

> 状态：U3 第一阶段实现，尚未 CI / 正式签名发布 / 实机验收；不得写为 PASS 或 U3 全部 DONE。
>
> 当前冻结基础：U2b 0.7.42，`main`，PR #37 已合并；WasmDemo 安装以及 v1.0.0 / v1.1.0 两种隔离算法实机验证已通过。

## U3 目标与本阶段范围

遵循 `docs/PLUGIN-UNIFICATION-MASTER-PLAN.md`。U3 统一能力路由和宿主权限，不改变站点/网盘/TMDB/媒体/Wasm 的原执行适配器，不改变原有插件身份、数据路径、云端读写行为和签名证书。

新增 `HostCapabilityDispatcher`：
- `capabilityId@apiVersion` + 显式 `family:legacyId` 选择路由。一个 provider 可提供多个能力；多 provider 并列且无显式选择时返回 `AMBIGUOUS_PROVIDER`，禁止按安装先后选择。
- 受信宿主静态允许表；没有 Host Adapter 的清单声明不可调用。无任意 DEX/JAR/SO、网络/Cookie/网盘写入权限；清单 permissions 不能自行扩权。
- 由 RexMee 现有宿主调用点授予权限：站点浏览/人工回复、网盘 WEB_LOGIN、TMDB 宿主只读、文件名分析、用户选择的媒体读取、隔离 Wasm。站点回复、登录、云端所选媒体、Wasm 要求明确用户交互。
- `declared/supported/enabled/callable` 四层诊断；扩展插件必须能从原 `ExtensionPackageStore` 重新取到有效的签名包摘要。
- 每个异步调用包含 request ID、提供者、版本、发布者指纹、活动包 SHA-256、宿主权限、启动时 epoch、有限时长。执行完成且 UI 应用结果前复查状态；取消、超时、禁用、升级、回退和同版本不同内容全部拒绝旧结果。
- 固定错误码包括 `NO_PROVIDER`、`AMBIGUOUS_PROVIDER`、`ABI_MISMATCH`、`NOT_ENABLED`、`UNSUPPORTED`、`PERMISSION_DENIED`、`UNVERIFIED`、`STALE`、`TIMEOUT`、`INVALID_OUTPUT`。不给禁用插件伪报网络失败。

接入真实宿主调用：
1. `SitePluginRuntime` 既有 WebView ticket 前增加 `HostCapabilityDispatcher.authorize`。原网页 URL 域名限制、回复手势和过期 WebView callback 规则不变。
2. 网盘 `WEB_LOGIN` 入口增加显式 host admission；Quark 仍只允许应用内电脑版，文件和分享 API 不因 WEB_LOGIN 新增权限；单纯用户添加的网盘网址 fallback 仍原样保留。
3. `MetadataCapabilityHost` 六项签名 TMDB 宿主能力统一受控，token 始终只进入可信 TMDB adapter，不进入通用 dispatcher 或扩展 ZIP；原 packageHash 重检继续保留。
4. 只读文件名分析和 Wasm 的演示入口显式申请能力；在 worker 返回后、UI 提交前校验 ticket 和数据协议。Wasm 始终在 Android isolatedProcess 中执行。
5. 网盘内“选择具体媒体 → 读取真实流信息”由用户操作开启一张 `media.stream.inspect` ticket。Cloud cookie 和 URL 仍仅用于宿主读取；extension 只接收先前的受限摘要；响应包 SHA 和来源在 UI 提交前复核。

## 测试与限制

- `HostCapabilityDispatcherU3Test`：多个 provider / 指定 provider / 版本不符 / 不支持能力 / 无宿主权限 / 无手势 / 未验签 / 超时 / 取消 / 失效 / 同版本包切换 / 非法输出 / 已授权正确结果。
- `HostCapabilityIntegrationU3Test`：使用真实带 P-256 签名的 MediaIntelligence 1.1.0 fixture，经真实 `ExtensionPackageStore` 安装、启用、执行既有 `runMediaCapability` 并将结果交给统一路由；停用后拒绝老结果。
- 原有所有回归脚本、JVM、Lint、Release assemble、原证书 apksigner 和 APK-only 发布门槛继续。
- **U3 本阶段不新增独立提供者偏好数据存储**：站点沿用当前选中来源、云端媒体沿用显式插件选择、TMDB 仍为独立受信宿主 provider、Wasm/文件名沿用当前插件菜单。不能宣称新提供者选择的偏好跨重启统一持久化。
- **没有做完**：所有站点/网盘业务操作的实际端到端权限矩阵和跨重启 provider 选择 / host API schema 的完整统一；后续需沿用相同 dispatcher 扩展，不另建第二引擎。U3 未整体验收，U4 不应开始。

## 实机验收目标

签名 APK 覆盖安装并保留数据；检查既有站点搜索、原帖、按需回复、Quark 桌面登录、云端所选流读取、TMDB 六项宿主能力、MediaIntelligence 文件名分析、Wasm v1.0.0/v1.1.0 算法；停用/回退后旧请求不得错误显示成功，权限与提供者不一致应明确拒绝。签名构建 PASS 不等于实机 PASS。
