# RexMee 0.7.142（291）弥散 UI 实施矩阵

基于 #191 的 UI-DESIGN v2.5、UI-ICON-01 v1.2 和架构规范。范围为 Android 呈现层，保留 20/4dp 分组圆角、2dp 露底、48/24/12dp 对象图标几何、原有字号和操作。下表记录实现路径，真机视觉及手势验收另计。

| 用户入口 | 公共表面及条目 | 保留与替换 |
|---|---|---|
| 左上主菜单 → 隐藏目的地、插件管理、设置、关于 | MainActivity → RexMeeDialogs.actions → optionSheet | 删除抽屉、遮罩和左缘拦截。可见导航排除，按原配置顺序，关闭后原回调 |
| 首页顶部、底部导航、返回、横三点、AI 分离按钮 | PageBackdrop、顶部三容器、导航、选中项、选择操作区 | 保留悬浮结构、触达、系统 Insets，移除双层投影 |
| 发现 → 分类、搜索 → 资源详情 | DiscoveryPanel、RexMeeFloatingSearch、SearchWidgets、MainActivity | 分类和评分用同一渲染器，保留海报、评分、筛选与复制 |
| 来源、网盘 → 文件夹 / 搜索 / 分页 / 转存 | HubWidgets、QuarkNativeBrowserPanel、QuarkTransferDialog | 普通行及对象图标按稳定 ID，搜索与路径独立。保留授权页面网页内容 |
| 整理 → 资源库 / 媒体库、上架工作区、多选 | OrganizeWorkbenchPanel、LibraryMediaScanPanel、LibraryPublishPanel | 同一分组分配器，复用对象与操作，保留勾选、确认和路径 |
| 插件管理 → 官方目录、更新 | pluginCard、ExtensionPluginManagementPanel、showTrustedPluginCatalog、PluginUpdateSheet | 保留真实状态、版本、安装来源及品牌 |
| AI → 对话、模型列表、服务商与编辑页 | AiComposer、ProviderPage、HubWidgets | 复用输入与操作，保留模型、发送和停止 |
| 设置 → 主题、导航、TMDB、登录、关于 | RexMeeDialogs、RexMeeAlertBuilder、SourceAuthDialog | 原配置、系统输入与真实品牌不染色 |
| 整理、匹配、刮削、上下架、清理 → 审核、选择、进度、完成 | bottomSheet、ReviewContent、FlowFooter、flowActions、styleFlowButtons、GroupedRowColors | 壳体与固定操作区独立多色。保留主次、危险、错误、警告、折叠和全宽名称行 |

不改插件、文件计划、整夹层级、权限及账号。验证使用模拟条目与本地 Android 渲染，禁止读取既有网盘文件或执行真实写操作。
