# 0.7.139 全局实色分组实施与验证矩阵

规范权威：[UI-DESIGN-SPEC.md v2.1](UI-DESIGN-SPEC.md)；本文仅记录实施及验证入口，不是另一套规范。基线 v0.7.138 (287), PR #182, f8cf4e978b1c4155b528fdf3b3a1c9261f929325。用户反馈的图 1 是资源库列表与「更多操作」，图 2 是插件目录与「已是最新」结果。两张原图均已读取。基线实机未通过；本版不假定真机通过。

## 实际渲染与全局覆盖

每一个分组行实际由 FlowViews.groupRow 生成不透明角色色、统一内容前景、20/4dp 角及 2dp 露底间隔。HubWidgets.group / appendGroupRow / collapsible 共用同一实现；组间 12dp；不再存在 GroupRole.NEUTRAL 角色。行内独立状态徽标、实际图片、输入控件和独立按钮保留自身合法表面；无背景的文本、提示、矢量图标及复选框采用角色前景。FlowTone 实际状态块共用集中不透明状态色。选中、禁用使用同一语义角色的加深 token 和原选择/禁用标志，非位置随机色。原回调及完整数据保留。

| 用户实际入口 | 渲染路径及迁移 | 自动验证（执行结果看 CI） |
|---|---|---|
| Library / Media → 更多操作（图1）、默认片名、状态、选择、批量 | OrganizeWorkbenchPanel.showMoreActions → RexMeeDialogs.actions/options → ACTION/CHOICE；LibraryCarePanel 选择使用 CHOICE，列表 LibraryMediaScanPanel.appendGroupRow；去 browserCard 白壳；长名称全文；选中圈及原状态 | MediaCleanupUiTest cleanupLibrary/cleanupMedia/cleanupLibraryDarkLarge 实际菜单色、前景、圆角、间距、清理取消与假网盘核验；LibraryPublicationUiTest 默认语言/保全/选择/翻页/上架 |
| 发现 → 作品详情及搜索 | DiscoveryPanel 海报网格和作品详情自身形态保留；MainActivity.showSearch 的站点结果由 listRow+groupRow LIST，搜索状态独立分组；浮层展开的来源候选列表采用 CHOICE，保留输入及过滤按钮胶囊 | DiscoveryDetailTest、LibraryPublicationUiTest 发现到搜索路径及 expandedSearchSourcesUseSolidChoiceRowsAndKeepQuery 暗色选项与回调；搜索列表源审计 |
| 搜索 → 资源详情/获取、复制与转存菜单 | showResourceDetail 平台记录、share copyTile 同类行组；实际原链接与提取码不改；RexMeeDialogs ACTION | LibraryPublicationUiTest.detailCardsCopyOnlyTheirOwnShareAndSourceMenuCanCancel 原剪贴板 payload、取消；平台列表源审计 |
| 来源、网盘主页 | MainActivity.showSourceHome/showDriveHome → groupRow LIST，原菜单、状态、独立图标徽标维护 | 源审计、既有导航测试；未独立真机 |
| 网盘 → 文件、文件夹及搜索、分页 | QuarkNativeBrowserPanel.addEntry → appendGroupRow LIST；移除 filesCard 旧白壳与行末旧箭头；独立搜索和面包屑保留 | LibraryPublicationUiTest nativeDriveCardDropsLateChild 等假网盘读目录/导航；静态路径检查 |
| 转存 → 分享列表、目标目录、确认、反馈 | QuarkTransferDialog.renderShare/chooseDestination → CHOICE；targetRow TARGET；transferPreview 目标与计划；TransferResultOverlay 真实 DONE/WARNING/ERROR | 原 directPreviewKeepsEveryNameAndCancelNeverSaves；原转存测试；分享选择路径源码检查 |
| 整理主页 / 选文件 / 文件状态 / 详情 | OrganizeWorkbenchPanel.init/showSelectedActions/showResourceInfo → LIST、ORIGINAL、ACTION；不复活旧页 | LibraryPublicationUiTest 实际选择、标记、回退；源审计 |
| 整理、刮削、上架、下架（文件/整夹/批量）→ TMDB 匹配、配套选择、审核 | MovieCandidatePosterRows CHOICE、TmdbCandidateReview 原候选及搜索共享折叠；配套候选 CHOICE；review 目标/计划/参数/原始/配套 ASSET 角色原有；配套原名/新名整宽独立行；图片候选选择实色，保留大图及选择回调 | LibraryPublicationUiTest 原假网盘完整审核、选图、取消、执行计划、冲突、冻结输入、单项与批量、返回 |
| 整理/清理/上下架进度及结果 | flowHeading/flowBlock → 实色状态；工作台执行明细 ACTIVE；OrganizeResultSheet 原真实计数、原因、结果行与独立折叠；清理目标与计数 | MediaCleanupUiTest；LibraryPublicationUiTest 状态、未核实、停止、结果位置、逐项和长路径 |
| Media 审计/列表 | MediaInventoryAuditPanel、LibraryMediaScanPanel 现有 appendGroupRow LIST 与统一折叠 | 源审计，非独立实机 |
| 插件管理/旧版配置/扩展管理/目录（图2） | MainActivity.showUnifiedPluginOverview ACTION；showSitePluginManager/drive/extension/catalog LIST；legacy 配置真实 CRUD 回调；catalogRowRefresh 原状态徽标；showCatalogSummary 实色 DONE/ACTIVE/WARNING；PluginUpdateSheet TARGET/ORIGINAL/ERROR | LibraryPublicationUiTest.actualCatalogUpdateKeepsRowAndPublisherAndDoesNotClaimCancelledSuccess（实际目录行、色与原回调、身份、未安装与取消）；verifiedCatalogStatusKeepsReviewWarnings；pluginUpdateDetailsFoldButRiskRemainsVisible |
| 设置/配置/TMDB/主题/导航 | RexMeeDialogs options/actions；导航显示顺序与默认项，checkbox、radio；TmdbSettingsDialog ACTION；独立输入与凭据处理不改 | 现有导航/主题、静态 TMDB 配置入口；未单独实机 |
| AI 服务商/协议/模型 | ProviderPage 服务商 LIST、参数 PARAMETER、协议 CHOICE 共享折叠；ModelRows CHOICE，当前/失效状态；输入框及 AI 气泡独立 | LibraryPublicationUiTest 服务商/模型入口、协议展开、刷新、保存/取消、小屏大字体、模型排序/选择；不做真实 AI 请求 |
| 关于/更新 | MainActivity.showAbout 共享版本详情 ORIGINAL 折叠（移除旧箭头/分割线）；AppUpdates TARGET/实色状态；原 Release/签名机制 | AppUpdatesTest 实际更新入口、版本/安装包分组、状态、大小、回调；不做真实安装 |
| 例外 | 导航、海报网格、对话气泡、真实图片、独立输入/按钮、单独空态/警示文本、系统窗体、诊断/历史未暴露路径保留不同形态；不恢复废弃入口 | 原测试保留；无业务或权限改动 |

新增治理：check-global-solid-groups.py 直接登记于既有 canonical Release 测试清单（PR 同步执行同一清单），校验实际路由、非浅色角色、状态色、前景、间距、旧白卡和折叠旁路。现有静态断言只针对已废弃的旧白卡、箭头及语法更新，并保留原数据、回调和权限断言。增强现有组件测量覆盖所有角色、选中/禁用/状态对比；实际菜单和目录测试核查实色。原测试均不删、不跳过。未进行物理机实测；正式发布及准确 CI 结果以实际运行记录为准。

业务边界：App UI、版本、规范和测试；core、插件包/签名、CI/发布策略、登录与权限不改（只在既有 Release 清单登记新增回归）。没有访问真实网盘；仅假网盘目录元数据及模拟结果，严禁读取任何既有网盘内容或实际写入。
