# RexMee M6-101 — 统一插件平台实施设计

状态：历史设计记录，不代表现行规范或验收通过。现行职责及退役能力见 [RexMee 架构规范](architecture/REXMEE_ARCHITECTURE_SPEC.md)。
基线：main 05229967406026cf305c57672ef2f6e72241d8f1 / 0.7.27（164）。
范围：让一个扩展包提供一项或多项可组合能力，支持安装、独立更新、停用、卸载与回退，保留既有业务流程。

## 1. 代码现状及设计边界

| 现有文件 | 已实现 | 缺口 |
| --- | --- | --- |
| core/SitePlugins.kt | 站点能力枚举、声明式清单和 Registry | 与站点 HTTPS URL 绑定，不能承载通用能力 |
| core/SitePluginRuntime.kt | 版本 ticket、过期回调失效、故障记录 | 只有站点操作；不是独立代码沙箱 |
| storage/SitePluginStore.kt | 导入 ZIP、启停、旧版回退 | 包内只有 manifest.json，无法独立运行算法 |
| core/DrivePlugins.kt 与 storage/DrivePluginStore.kt | 网盘 WEB_LOGIN 清单和存储 | 与站点插件割裂，不能多能力执行 |
| 现有媒体整理/云端模块 | 已验证的文件操作与恢复流程 | 不应在此阶段迁移或重写 |

当前外部插件本质是声明式规则，不是可以自由执行新代码的模块。新平台必须分别实现包管理、能力调度和执行运行时。

## 2. 已确定的合同

1. 保留统一 .rxp 扩展名，区分新包格式和 legacy site/drive manifest。
2. 一个包可以提供一项或者多项能力，不人为区分综合/独立两套插件系统。
3. 能力由稳定字符串 ID 和接口版本识别，例如 media.filename.parse@1、media.naming.suggest@1、media.stream.inspect@1。
4. 能力声明与运行权限是两回事。所有文件名解析可只传入字符串，不暗中开放账号、Cookie、文件流或网络。
5. 插件给出分析、建议或声明式操作意图；整理、移动、重命名、删除、上传及恢复，仍经 RexMee 原有执行机制。不得添加新的业务拦截条件。
6. 旧 .rxp/.rexplugin、已安装网站插件、网盘插件、启用配置和数据不自动迁移或重置。
7. 禁止外部 DEX/JAR/SO 直接注入主进程；可执行模块须另有已验收的隔离执行环境。

## 3. 新包协议草案

ZIP 根目录候选：
- manifest.json（必选）
- rules/*.json（可选）
- module/extension.wasm（可选，执行环境验收前不开放）
- checksums.json（内容 SHA-256 列表）
- signatures/package.ed25519（包及发行者签名）

新 manifest 使用 packageType=rexmee.extension、formatVersion=1；原 site schema 1–6 和 drive kind=drive 的包仍由旧解析器处理。拒绝重复条目、ZIP Slip、压缩炸弹、未知可执行文件、无效 manifest 以及不支持的宿主 ABI。具体包大小、条目及资源限额需要在实测后冻结。

示例 manifest（声明式插件）：

    {
      "packageType": "rexmee.extension",
      "formatVersion": 1,
      "id": "org.rexmee.media-intelligence",
      "name": "Media Intelligence",
      "version": "1.0.0",
      "hostApi": {"min": 1, "max": 1},
      "publisherKeyId": "first-party-media-key",
      "runtime": {"type": "declarative", "rulesPath": "rules/filename.json"},
      "capabilities": [
        {"id": "media.filename.parse", "version": 1, "entry": "parseFilename"},
        {"id": "media.naming.suggest", "version": 1, "entry": "suggestName"}
      ],
      "permissions": {"networkDomains": [], "mediaBytes": false, "cloudWrite": false}
    }

插件升级必须保留 ID 和绑定发行者密钥；新增权限需明确展示。手动导入本地包优先于自动更新；同一版本但包内容不同不能静默覆盖。需要把发布者信任及密钥轮换做成独立可测试规则。

## 4. 能力调用与数据约定

逻辑接口（尚未进入源码）：

    interface ExtensionHost {
        fun providers(capability: String, version: Int): List<ProviderDescriptor>
        suspend fun invoke(providerId: String, request: CapabilityRequest): CapabilityResult
    }
    data class CapabilityRequest(
        val capability: String,
        val apiVersion: Int,
        val requestId: String,
        val inputJson: String
    )
    data class CapabilityResult(
        val requestId: String,
        val status: String,
        val outputJson: String?,
        val errorCode: String?
    )

实际 IPC、线程和错误处理以 Android 实现为准。输入输出必须通过版本化 schema、字段和大小校验；基本错误码：INVALID_INPUT、UNSUPPORTED_ABI、TIMEOUT、RUNTIME_ERROR、CANCELLED、INVALID_OUTPUT、PROVIDER_UNAVAILABLE。

示例输入：

    {"capability":"media.filename.parse","apiVersion":1,"requestId":"task-001",
     "input":{"filename":"Avatar.2009.2160p.WEB-DL.H265.DDP5.1.Atmos-NTb.mkv"}}

示例输出：

    {"title":"Avatar","year":2009,"resolution":"2160p","source":"WEB-DL",
     "videoCodec":"H.265","audioTag":"DDP5.1","spatialAudio":"Atmos",
     "releaseGroup":"NTb","unknownTokens":[],"evidence":"filename"}

结果必须携带实际来源及未知参数，不能把文件名推断冒充真实码流检测。媒体字节读取另走 media.stream.inspect，并需明确的数据访问授权。

若有多个插件提供同一 capability，用户可以选默认提供者，也能按任务指定；不可用安装时间覆盖优先级。每次操作记录 pluginId、pluginVersion、capabilityVersion 与 requestId；更新/停用后旧回调失效。

## 5. 执行层：先安全规则，再验证独立算法

A. 首个可交付运行时为声明式规则解释器；扩展包可独立新增规则、词表和字段映射，不能执行任意系统代码。规则集版本与插件版本独立，更新失败不替换现有规则。

B. 为支持独立算法插件，下一步做可行性验证：候选为受限 Wasm 解释器运行于 Android isolatedProcess Service，通过 Binder 交换数据。默认不允许 Android API、网络、文件系统、原始 Cookie 或宿主凭证；宿主按次提供获准的信息。限制 CPU、内存、并发与数据大小；崩溃后能够回收并恢复宿主。

B 是待验证路线，不能直接宣布已经具备安全代码隔离。必须检查 Android 8（当前 minSdk 26）、新 Android 系统兼容及 Google Play 动态代码政策。任何一项无法验证，则先发布 A，不改用直接 Dex 注入来绕过。

## 6. 安装、启停、更新和回退的准确行为

状态：IMPORTED → VERIFIED → STAGED → ACTIVE；新包首次安装默认停用，既有内置插件原状态保留。

- 安装前完成 ZIP、schema、权限、发布者签名、文件 SHA-256、Host API 验证。
- staging 在独立私有目录。验证所有文件后原子切换 active pointer；保留 previous 可回退版本。
- 失败保持原 active，绝不出现只替换了一半文件的状态。
- 升级、停用、回退和卸载统一废止在途 ticket；不让旧结果写回界面。
- 回退恢复插件实现与对应规则快照，但不得修改用户媒体文件或云端数据。
- 卸载只清理插件本体、其私有状态及授权，不清空宿主保存的电影、绑定或账号。
- 先手动导入 .rxp，再增加可校验的 HTTPS 更新源；不设计成必须依赖某个云服务器才能运行。

## 7. 新旧模块接入，避免重构现有稳定业务

建议新增：
- core/extensions/ExtensionManifest.kt、CapabilityRegistry.kt、CapabilityDispatcher.kt、CapabilityResult.kt
- storage/ExtensionPackageStore.kt、ExtensionVersionStore.kt
- runtime/DeclarativeRuleExecutor.kt
- 插件管理 UI 的共享能力、版本、更新和回退展示

现有 SitePluginStore、SitePluginRuntime、DrivePluginStore 保持功能与持久化格式。先通过 CompatibilityAdapter 在统一插件列表显示旧插件的现有能力，业务仍走旧调用路径。不合并旧存储文件，不自动改写旧站点 ID 或插件包。只有单独的迁移回归通过后，才逐类型替换原注册表。

## 8. 开发步骤与各自完成条件

**M6-101A 协议**：manifest JSON Schema、输入输出 schema、单能力和双能力示例 .rxp、解析与兼容性测试。禁止改动整理或网盘代码。

**M6-101B 管理**：安装、权限差异展示、能力索引、启停、升级、回退、崩溃恢复。完成后可在同一个 APK 中演示插件 1.0 → 1.1 → 1.0。

**M6-101C 第一个真实插件（历史记录）**：Media Intelligence 独立 .rxp，当时包含文件名解析与命名建议两项能力。0.7.151 后命名建议退役，现行职责见 [RexMee 架构规范](architecture/REXMEE_ARCHITECTURE_SPEC.md)。规则更新必须能产生可测变化，未知参数完整保留；支持一项能力不可用而另一项可用。

**M6-101D 执行能力技术验证**：Android 8+ 隔离执行、Wasm 工具链、Host API、资源限制、崩溃与权限边界、应用商店合规性；只有验证通过才允许发布执行型模块。

**M6-102 功能扩展**：媒体真实流参数、第三方元数据查询、不同插件协作；不在 M6-101 一次性迁移 TMDB/云盘业务。

## 9. 最低验收矩阵

1. 单能力包、多能力包均可独立安装，注册表显示真正已实现的能力。
2. 两个插件声明同一个 capability 时保持共存，需明确选择提供者，不静默覆盖。
3. 插件升级/回退可改变结果但无需重装 APK，老插件仍能运行。
4. 伪造签名、损坏归档、重复文件、错误权限、错误 API 版本、路径穿越及超额包均拒绝导入并保留旧有效插件。
5. 在途调用期间的停用/升级使旧结果失效，错误仅影响当前插件。
6. 启动/安装中断后仍能找回上一个 verified active。
7. Android 8、Android 16 真机或模拟器验证安装、调用、回退及崩溃恢复。
8. 原有来源搜索、站点登录、网盘浏览、电影整理、原签名和包名全回归。
9. 未获媒体流授权时，插件只能处理文件名；插件不能直接调用云端移动、删除和上传。

## 10. 本文不是完成声明

本文是实际源码基础上的设计文件。M6-101 目前只处于设计阶段，没有完成任何插件运行平台、真实可执行 .rxp 或已签名 APK。正式编码从 M6-101A 开始，以可测试的协议与最小示例包为第一交付件。方案中对可执行运行时的技术和政策可行性均须先验证后冻结。
