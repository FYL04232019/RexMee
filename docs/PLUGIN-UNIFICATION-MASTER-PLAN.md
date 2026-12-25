# RexMee 插件体系统一专项 — 完整实施方案

> 状态：**已确认范围 / 正式实施方案**（不是实现完成或实机验收声明）
>
> 基线：RexMee main  `fedb3cab510bf014dff211e681159acbbeb60e54`，0.7.36 M6-103B 已构建发布，实机尚未确认。
>
> 范围授权：用户要求依照此前完整新旧对比方案**彻底统一**，不压缩成 TMDB 密钥小修、不限定一个或几个版本；各阶段实际开发、回归和实机验收决定推进。
>
> 治理原则：原有插件名称/ID/配置/功能和云盘会话保护优先；不把稳定业务逻辑重写成另一个引擎；用户只负责正常安装和使用，**绝不要求用户持有发布者私钥或解密口令**。

## 1. 统一目标与明确不做

统一 `.rxp` 发布规范、清单与能力协议、插件目录、安装来源、更新发现、启用/停用、卸载、回退、运行调度、权限、发布者身份/签名校验及安全迁移。在 App 多个现有入口按能力调用独立插件，一个插件可提供多种能力。

保持 `plugins/sites/`、`plugins/drives/`、`plugins/metadata/`、`plugins/samples/` 当前分类和稳定文件名；插件目录可在确有功能类别时扩充。固定发布文件名 `PascalCase.rxp`，**不能**带版本号、日期、里程碑或 `latest`。APK Release 只含 APK、SHA-256、签名报告，插件仍在仓库 `plugins/`。旧版测试包只进 fixtures。

**禁止**：无授权更改站点/网盘业务；把插件变成打开本地文件的工具；要求用户管理密钥；悄悄更改插件 ID/信任主体；把“已构建”当成“实机 PASS”；给 Wasm/扩展开放任意 DEX/JAR/SO、文件系统、Cookie、网络或云盘写入权限；为统一顺带添加云端整理/覆盖的新拦截策略。

## 2. 当前真实基线和差异

| 项目 | 现状（0.7.36） | 统一后的验收状态 |
|---|---|---|
| 发布文件 | 全部对外以 `.rxp` 发布，但内部存在多个格式，内置站点另有 `.rexplugin` | **新发布包**统一定义标准 manifest + 分类 payload；旧 ZIP/内置格式继续可识别，兼容期不强制重包 |
| 命名/目录 | `plugins/{sites,drives,metadata,samples}/PluginName.rxp` | 原样保留，目录单插件当前版唯一 |
| 插件 ID | site/drive 为短横线 ID，extension 为反向域名 ID | 统一内部 identity/alias，**原 ID 不更改**；命名空间冲突必须可见解决 |
| 版本 | 三段数字版本号；规则分散 | 一套 SemVer 三段数字比较器/兼容性校验 |
| 管理入口 | 来源站点、网盘、Extension 三套导入/状态接口 | 同一插件管理页/入口；卡片按分类分组，统一操作语义 |
| 安装 | SAF 手动导入，需先选类型 | 单一导入入口，App 从**内容**识别类型，不靠扩展名猜测执行权限 |
| 目录安装 | 主要从仓库手动下载 | 可信插件目录：浏览、下载、校验、安装；保留离线导入 |
| 更新 | 手动导入、格式不一 | 检测版本 → 显示变更/权限 → 确认 → 下载/校验 → 原子切换，失败保留旧版 |
| 密钥/签名 | site/drive 无发布者签名，Extension/TMDB 要求 P-256 发布者绑定 | 新包走统一发行者验证；旧包经兼容来源策略逐步迁移；**不要求用户持有私钥/口令** |
| 密钥轮换 | Extension 严格锁定原公钥，无恢复协议 | 交叉签名优先；旧钥丢失时仅通过经过认证的来源及明确用户确认的特殊身份迁移 |
| 启停/卸载/回退 | Site/Drive/Extension 各自管理；Drive 无同等回退 | 一套生命周期语义、状态可观测；所有可更新插件至少保留一个已验证前版 |
| 能力声明 | site 枚举、drive WEB_LOGIN、extension 字符串 capability | 全部映射成 `capabilityId@apiVersion`，独立权限、独立提供者 |
| 执行 | SiteRuntime、Drive 行为、Extension declarative/isolated Wasm、TMDB host delegate | 同一 Host Dispatch 表/请求身份，仍调用原受限 Adapter；**不合并不可信执行环境** |
| 配置数据 | 各存储各有启用状态/目录/会话/业务数据 | 兼容读取、迁移记账、可恢复，保留所有用户数据和已选择提供者 |
| APK 签名 | 固定 RexMee APK 签名 | 不变；与插件发布者签名分离 |

## 3. 统一模型和身份语义

- `PluginIdentity` = stable id + category + trusted origin/publisher reference；`PluginVersion` = three numeric segments；`PluginPackage` = manifest + payload + integrity proof；`CapabilityDescriptor` = ID/version/entry；`PermissionDescriptor` = 声明权限 + 实际宿主可授予权限。
- 新格式的单一规范定义为 `rexmee.plugin` 下一协议版本（具体数字经兼容测试冻结），**不能把旧 extension v1 原地解释为新协议**。保留 `site schemaVersion 1..6`、`drive kind=drive schemaVersion 1`、`rexmee.extension formatVersion 1` 的独立读取适配器。
- 统一包格式要求：受限 ZIP、根 manifest、版本/类型、能力和 permission、Host API 兼容范围、payload 哈希、发布者证明。禁止 ZIP 路径穿越、大小/重复/别名冲突、未知可执行载荷；签名必须覆盖整个 manifest 和 payload 映射。
- 旧 ID **不重命名**，通过映射保存原 `site:filmy-hub`、`site:hmxz`、`drive:quark` 以及 `extension:org.rexmee.tmdb` 等已在设备中的身份。映射只在宿主 Registry 使用，历史文件和业务引用保持不变。
- 单插件可提供多项能力，不要求一个入口只能使用一个插件。同一 `capability@version` 多提供者共存，用户指定或显式默认；绝不能“最后安装者胜出”。
- `samples/` 属于可验证实验包，默认不冒充生产目录的官方插件。
- 任何能力声明不等于已运行：注册表必须区分 **declared / supported / enabled / callable**，UI 显示真实状态，不出现“列出了能力却不能执行”的假成功。

## 4. 统一管理与兼容层（**先做**）

定义 `UnifiedPluginRegistry` / `UnifiedPluginManager` / `UnifiedPluginInstaller` 等共享接口作为**只读聚合+统一命令协调器**，由 `SitePluginStore`、`DrivePluginStore`、`ExtensionPackageStore` 的 Adapter 提供实现。

- 首阶段不改已有私有文件目录、不移动 Cookie/Token、不将扩展包直接传给旧解析器；先聚合只读列表并验证三类安装格式。
- 统一状态：`DISCOVERED`、`INSTALLED_DISABLED`、`ENABLED`、`UPDATE_AVAILABLE`、`BROKEN`（有原因）及滚回信息；不伪造每个插件都有“更新可用”。
- 统一操作合同：`previewInstall`、`install`、`enable`、`disable`、`uninstall`、`rollback`、`checkUpdate`。实现能力不支持时在 UI 明确标明，不做无动作按钮。
- **数据不迁移为前提的兼容模式**：统一管理器调用原 store 的原子操作，不拷贝旧状态造成双写双权威；后续确有必要才按每类型独立事务迁移，先写迁移表和回滚测试。
- 站点内置 HMXZ 的默认/恢复内置规则行为保留，独立站点 FilmyHub 与已有页面搜索、登录、按需回复、验证码行为不变；夸克必须继续只使用桌面网页；TMDB Token 和原媒体匹配/刮削业务不变。
- 统一导入通过 ZIP manifest 的字段识别 legacy-site / drive / signed-extension / canonical 新包，拒绝含糊双格式、非受支持格式。首次导入不主动触发外部副作用。

## 5. 升级、回退与迁移事务

- 版本升级必须保护插件 ID、来源、能力集合（新增能力需要批准）、权限边界和启用状态。首次安装默认停用，已有明确启用记录不改。
- 下载阶段/预览阶段无状态修改；验证全部内容后进入私有 staging，原子切换 active，保留上一已验证 snapshot；安装失败自动保留旧 active。
- 站点/网盘/媒体按现有 runtime/token 做在途调用失效；插件状态变更不得让旧回调污染 UI 或写云端。
- 回退恢复插件逻辑和规则快照，不改变用户账号、Cookie、TMDB API Token、保存的电影绑定、网盘文件及原文件名。
- 卸载仅清理插件自身和授予该插件的权限；明确保留或删除插件私有数据的选择；宿主业务数据不删除。内置默认插件遵循专用禁用/恢复规则，不伪装成普通外部卸载。
- 迁移清单按 `oldStore + oldId -> newRegistryRef` 建立；使用测试夹具涵盖旧版安装/启停、旧版崩溃中断、安装重复、冲突 ID、失败恢复、升级/回退后的状态保全。设备上不强制重新登录/卸载 App/清数据。

## 6. 目录、安装与在线更新

插件仍从 GitHub 仓库 `plugins/` 分发，不在 APK Release 附件中放 `.rxp`。建立**可验证的仓库目录索引**，每项包含稳定 ID、分类、固定文件相对路径、版本、Host API、能力、权限、包 SHA-256、发布者证明和更新来源。插件目录的下载地址由受信索引解析，不允许插件自定义任意可跳转 URL。

App 可以：目录浏览/搜索 → 查看描述及已安装版本 → 直接安装；已有插件点击“检查更新” → 与已验证版本比较 → 显示变更/新增权限 → 用户确认 → 下载 → 校验 → 原子切换。仍允许本地 SAF 导入和离线启动；网络失败不得影响已安装插件。

目录元数据防篡改：**仅 HTTPS 不足以验证发布者**。官方目录通过 App 固定的受信发布索引/签名验证和包哈希绑定；第三方来源须用户明确批准及签名验证。缓存必须防止无声降级、错误覆盖及过期状态被当成已验证最新。

官方在线获取统一使用 GitHub Contents API（`api.github.com`，原始文件媒体类型 `application/vnd.github.raw+json`）。在线目录、分离签名及插件包仅从 `FYL04232019/RexMee-Plugin-Feed` 的白名单路径获取；APK 自带索引的远程包仅从源码仓库索引对应的不可变提交获取；后续索引变化时同步固定到包含全部对应包字节的已合入提交。请求不携带凭据、不跟随重定向，不解析网络提供的下载地址，不使用第三方镜像。传输返回原始字节；原证书验签、序列防回退、包大小/SHA-256、清单、权限与发布者身份校验保持不变。服务不可用时仅允许现有同一已验证快照机制，不把缓存报告为最新。


## 7. 发布者签名与密钥轮换（用户零密钥操作）

- **绝不要求最终用户持有、下载、上传或输入插件私钥/加密口令**。APK 签名体系仍独立存在。
- 新版官方插件签名应由专用受控发布流程完成；私钥保存在发布方受保护的签名环境，不提交仓库、不写 CI 日志、不出现在 App/聊天交付。第三方开发者管理自己的签名凭据。
- 每次安装/更新验证包签名、完整性、来源、版本及权限。已有绑定发布者身份不得因同名文件或新 ID 说明而静默更换。
- 正常轮换：优先由旧签名者授权新公钥并验证双签名与连续性；旧钥已失时，**不伪造连续签名**，仅在 App 可信目录独立证明新包来源、显示旧/新身份和风险并由用户**明确确认**后实行一次受控迁移。失败不丢旧版和业务数据。
- 0.7.36 TMDB 的加密签名文件与解密口令已经在聊天中同时交付，不应继续作为长期秘密依赖；要按轮换规则整改。原签名的实验包（如 WasmDemo/StreamIntelligence）部分旧发布者私钥已无法恢复；不得通过伪造或静默替换来绕过身份绑定。
- 信任根、第三方来源审计、恢复策略、撤销/吊销与迁移案例必须可测试后才能发布，不允许为了“方便更新”取消必要身份验证。

## 8. 能力调用和运行权限

统一 `HostCapabilityDispatcher` 以 `capabilityId@apiVersion`、provider ID、request ID、版本快照、结构化输入/输出实现派发和错误处理；状态变化/超时/取消会令旧结果失效。使用固定错误码（无提供者、ABI 不符、权限不足、失效、超时、执行错误、输出无效等），不把插件停用报成网络连接失败。

但**执行环境保持类型适配**：
- Site：沿用现有 SitePluginRuntime 网页搜索/解析/验证码/按需回复流程。
- Drive：沿用 WEB_LOGIN 受限协议；夸克的实际文件功能仍由 App 的可信宿主实现，插件只声明批准的能力。
- TMDB：沿用已验收宿主代执行的六项元数据能力；API Token 不进入插件包。
- Media declarative：文件名分析/规则分析；真实媒体字节读取必须显式用户操作并经 Host 审核，不增加云盘改名/移动/覆盖限制。
- Wasm：保留隔离进程的受限 ABI；不能注入未隔离可执行文件。

每项能力声明要绑定 input/output schema、版本、执行状态和可测试端到端入口。宿主权限实施与插件声明分离，新增权限明确确认。多个提供者的选择和默认值持久化，更新后按版本/指纹验证，异常回退至用户可见的不可用状态。

## 9. 验收矩阵（全部完成才称“统一完成”）

| 验收组 | 必须通过 |
|---|---|
| 发布/布局 | 每类稳定 `.rxp` 文件名与唯一当前版本；旧 fixtures 字节不变；Release APK-only |
| 三类旧格式 | Site `.rexplugin/.rxp`、Drive `.rxp`、Extension `.rxp` 均可识别，安装既有配置不丢 |
| 统一 UI | 单一安装入口+管理列表；分类、能力、状态、版本、权限、更新/回退均准确，网盘和站点不出现重复项 |
| 离线/在线 | 本地导入、目录直接安装、版本发现、离线保留旧版、下载失败原有插件不变 |
| 生命周期 | 三类存储启停、升级、回退、卸载行为一致，崩溃/中断原子恢复 |
| 身份/权限 | 假签名、损坏/替换、错误版本、意外能力/权限、来源变更均按协议处理；安全轮换需主动确认 |
| 配置保护 | Site 登录/Cookie、Quark 桌面会话、TMDB Token、已有媒体识别绑定、用户收藏与云端文件全部保留 |
| 能力调度 | 多能力、多入口、多提供者显式选择、禁用拒绝执行、在途任务失效、错误清晰 |
| Android | 目标 Android 8+ 兼容测试、Android 16 实机校验；原包名 `com.rexmee.app` 和原 APK 证书不变 |
| 发布 | Python 全历史测试、Kotlin JVM、Lint、Release assemble、固定签名/证书校验、SHA-256、APK-only，用户实机 PASS |

**禁止**以静态字符串检查代替真实安装/更新/回退的端到端测试；禁止把 CI success 写成实机 PASS。每个提交应保留可追溯报告和失败说明。

## 10. 实施阶段与门槛（不限制版本数量）

1. **U1 — 统一清单/兼容 Registry**：先核对旧存储及目录，建统一只读聚合、身份和兼容解析；回归通过，旧写路径原样保留。
2. **U2 — 统一安装/生命周期**：单一导入分发、启停、卸载、升级回退协调；原子性与兼容数据矩阵全通过。
3. **U3 — 统一能力路由/权限**：共享 dispatcher、明确提供者选择、按原 Adapter 执行、权限/错误/失效验收。
4. **U4 — 插件目录与更新**：远程可信索引、安装、检查更新、离线和失败回退。
5. **U5 — 发布者身份治理**：官方自动签名发布、第三方来源、密钥轮换、历史丢失密钥迁移验证。
6. **U6 — 全量迁移和收尾**：清理实际已替换的重复机制、保护历史配置并验收所有端到端场景。

顺序可在证据支持下调整，**不承诺版本数量、期限或全部完成的假状态**。每阶段只合并有实际行为/测试证明的变更；中间 APK 仍按项目常规发布、原签名和实机验收流程推进。整个专项按本文件全部验收矩阵完成后才标记 DONE，随后回归 RexMee 其他主线工作。

### 当前交付范围

0.7.58 已通过 Android 实机验收。当前禁止接入第三方插件及第三方在线目录，第三方发布范围暂停。官方插件使用现有签名配置，下一次真实的插件更新再验证受控签名到 App 更新的完整链路。

U6a（0.7.59，[PR #62 实机通过](https://github.com/FYL04232019/RexMee/pull/62)）合并旧的站点、网盘和扩展导入结果路径。所有入口进入统一文件选择器，旧版仍待返回的结果也进入统一预览和安装确认。站点 Cookie、夸克会话、TMDB Token、插件历史包和回退状态沿用现有存储。实机验收覆盖旧版覆盖安装、来源及网盘入口打开同一个选择器、取消不改状态，以及已有站点和网盘会话与 TMDB 配置持续可用。

### 0.7.59 收尾核对

| 验收范围 | 已有证据与缺项 |
|---|---|
| 发布与布局、签名 | 0.7.59 全量 CI、原证书和 APK-only Release 通过。0.7.58 的 TMDB 丢钥恢复已由用户实机确认，正式 Feed 已独立核验。 |
| 导入、目录、配置 | [U4 实机记录](https://github.com/FYL04232019/RexMee/issues/45)覆盖官方在线目录、断网恢复和既有能力。0.7.59 覆盖三个导入入口取消及既有站点、夸克和 TMDB 配置。 |
| 生命周期、身份和能力 | U1/U2、U3d、U4a–c 和扩展生命周期测试覆盖三类包识别、签名包安装升级回退、异常目录、权限和能力失效。已有回归保留。 |
| 发现的交互缺口 | 现行 Filmy-Hub 正式包可以合并已安装的 `filmy-hub-catalog`。本地导入已显示被合并的 ID，官方目录未显示。U6b（0.7.60）统一两处提示，仍由原安装流程校验和提交。 |
| 待单独补证 | Android 8（API 26）有最低版本配置，未找到对应设备或模拟器的兼容运行记录。正式受控插件签名链路留给下一次实际官方插件更新。第三方接入暂停。 |

Android 8 运行证据和实际受控签名发布保留为独立待补项，不能从 0.7.59 的 CI 或实机验收推断通过。U6b 验收只针对旧 Filmy-Hub 的合并提示，已确认过的登录与插件治理场景沿用现有记录。

## 11. 代码落点及工作记录

当前需接入的实际模块：
- `RexMee/app/src/main/java/com/rexmee/app/storage/SitePluginStore.kt`
- `RexMee/app/src/main/java/com/rexmee/app/storage/DrivePluginStore.kt`
- `RexMee/app/src/main/java/com/rexmee/app/storage/ExtensionPackageStore.kt`
- `RexMee/app/src/main/java/com/rexmee/app/core/SitePluginRuntime.kt`
- `RexMee/app/src/main/java/com/rexmee/app/core/MetadataCapabilityHost.kt`
- `RexMee/app/src/main/java/com/rexmee/app/ui/MainActivity.kt`
- `RexMee/app/src/main/java/com/rexmee/app/ui/ExtensionPluginManagementPanel.kt`

当前约束及不可误称：
- `docs/M6-101-UNIFIED-PLUGIN-PLATFORM-DESIGN.md` 是**旧设计候选**，不是本次完整方案或落地验收。
- `docs/PLUGIN-DISTRIBUTION-POLICY.md` 是现行目录命名及分发政策，必须保留。
- 本文件是本次确认的**完整实施方案**，状态为「待实施/分阶段开发」，不是“全部实现”。
- 每阶段在 GitHub PR/Commit/CI 与文件记录实现项目、可复现测试结果、偏差、剩余工作；不因某阶段交付而缩减本方案总范围。
