# RexMee 0.7.141 四层多彩 UI 实施矩阵

依据：UI-DESIGN-SPEC v2.4、UI-ICON-SYSTEM v1.1。代码基线 main 417d944caf1c37ca3a46494572cda97fa37f8672（#187 正式 0.7.140，#188/#189 规范）。仅 App UI；Media Organizer 1.7.0 不变。

| 真实入口 / 当前实现 | 连续页面背景 | 已存在对象图标 / 普通卡片 | 保留的特殊表面和行为 |
|---|---|---|---|
| 发现 MainActivity.showSearch / DiscoveryPanel | DISCOVER | 海报为内容图像，不改图像或新增行图标 | 原搜索入口、导航、海报、标签 |
| 资源搜索 MainActivity.showSearch / SearchPage | RESOURCE_SEARCH | 原无对象图标的卡片不新增 | 过滤器、搜索框、加载、导航 |
| 资源详情 MainActivity.showResourceDetail | RESOURCE_DETAIL | 原内容及动作视觉保持 | 下载/复制/登录等原回调 |
| 来源 MainActivity.showSourceHome | SOURCES | ms_language：52/13 方块改共享 48/24 圆形 | 点击来源操作、原名称及文字策略 |
| 网盘 MainActivity.showDriveHome | DRIVES | ms_cloud：同上 | 点击详情、账号、操作 |
| 夸克网盘 QuarkNativeBrowserPanel.reload/addEntry | DRIVE_ROOT / DRIVE_FOLDER / DRIVE_SEARCH | 原文件夹及各文件类型图标改共享圆形；同一列表含分页 | 选择、导航、加载和搜索操作原样 |
| 整理 MainActivity.showOrganize / OrganizeWorkbenchPanel | ORGANIZE | Library / Media 对象卡原 52/13 改共享圆形 | 原网盘选择、批量流程、原状态进度 |
| 资源库/媒体库 LibraryMediaScanPanel.addBrowserItem/addItem | LIBRARY / MEDIA | 文件夹/文件图标改共享圆形；同实例及稳定云条目 ID | 选择勾选独立 48dp、长名及路径、筛选、翻页 |
| 上架工作区 MainActivity.onPublicationPageChanged | PUBLICATION，退出回相应资源库 | 既有文件卡共享；无对象图标的审核/名称行不新增 | 原审核、原新名称整宽、上下架、确认及取消，无业务变更 |
| 插件管理 MainActivity.showSourcePluginManagement / HubWidgets.pluginCard | PLUGINS | 各插件组共享 48/24 圆形与原语义资产；原稳定插件 ID | 状态标签、真实菜单、插件包与版本 |
| 官方目录 MainActivity.showTrustedPluginCatalog | CATALOG | 原无对象图标的目录卡不新增；原多彩卡片保留 | 安装验证、版本和状态展示 |
| AI MainActivity.showAi | AI | 原无对象图标的会话/配置卡保留 | 输入、发送、原 AI 功能 |
| ProviderPage 服务商与详情 | PROVIDERS / PROVIDER_DETAIL | 原无对象图标的参数/服务商/模型行保留 | 配置字段、选中、刷新、原网络操作 |
| 设置、TMDB、关于、诊断、插件菜单、账户/主题/导航配置及授权 | 原底部弹窗/专用外壳（非普通全屏页面） | 普通卡片仍用现有颜色；不增加装饰图标 | 保留真实弹窗、输入框、语义状态、品牌图标 |
| 整理/上下架/审核/冲突/预览等弹窗 | 原底部弹窗，不配置 section 背景 | 已存在普通文件对象行使用共享组件；无图标的审核名称行仍无图标 | 原确认、全宽名称、标签、审查与实际执行 |
| QuarkTransferDialog 原文件/目标目录 | 原底部弹窗 | 文件类型、文件夹普通对象卡统一共享圆形 | 目标选择、跨页、取消、原操作 |
| 顶/底导航、独立图标动作、选中/禁用、加载、系统 Insets、登录 WebView | 保持原表面；内容下方露底为页面背景 | 保持原资源、触达与状态；不随机品牌/状态 | 所有交互回调不变 |

## 公共实现与约束

- PageColorPool：12 对低饱和实色、17 语义 route；共用关系图、确定性分配、相连页面双主题 CIE76 ΔE ≥12。页面/正常卡片 ΔE ≥22，选中/禁用保持可辨，原卡片 24 色/每主题与分配不变。
- PageBackdrop：整页根容器、滚动 viewport、加载背景一个连续色；不递归重染不透明卡片、输入、按钮、弹窗或导航。Owner 于 11:24 批准浅色裸露辅助文字加深；12:03 另批准明确标记的页面裸露「停止」（batchStop）、「刷新」（ModelRows）两处蓝字明度补偿。仅原 accent 在当前页面不足 4.5:1 时应用独立 token（浅 #1052C0、深 #72B6FF），恢复可读背景或进入带表面区恢复原 accent；不调整其他蓝字、状态、卡片、输入、独立按钮或弹窗。
- ObjectCardIcon：48dp 正圆、24dp Material Symbols Outlined 图案、12dp 正文间距；对象图标无新点击入口。ObjectIconPool 24 组彩色圆底/彩色图案，双主题均验证图案/圆底 ≥3:1、圆底/卡片及相邻圆底/图案 ΔE ≥22，并检查原选中、禁用及按压变体；不以黑白兜底。普通对象图标非独立控件，不作为控件边界。
- GroupedRowColors：已有 card allocation 不改，独立图标分配复用稳定 key，跨组/分页/相关页面优先保留，池耗尽才按相邻约束与低频复用；只用界面内存、不新增持久化。无足够兼容唯一色时优先保留可读性和相邻区分。
- 保留原测试；仅因新组件替代旧颜色/尺寸断言而更新对应静态检查。新增对象配色、页面背景约束、实际来源/网盘/插件/整理入口及分页、320×568dp 与 1.6 字号回归；两处裸露蓝色操作在全部页面/明暗主题检查对比、蓝色色相、原回调、带表面恢复与未标记控件不变，并对真实模型选择弹窗/服务商详情和假网盘整理停止入口补强断言。

真实手机明暗主题、系统手势、旋转、视觉效果及用户实际账号场景需 Owner 验收；CI/自动化结果不是实机截图。无任何真实网盘文件内容读取或写入。
