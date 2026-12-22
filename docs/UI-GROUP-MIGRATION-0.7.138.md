# 0.7.138 全局分组 UI 实施与验证矩阵

本文件是实施记录，不是第二套 UI 规范。权威为 UI-DESIGN-SPEC.md v2.0 和 REXMEE_ARCHITECTURE_SPEC.md。基于 main 8a13ad916206fdbd59d1f5f005159c6cf0ae4a9b。只使用现有业务数据和原回调；不修改插件、计划或云盘 I/O。以下“迁移”表示代码层改造，不代表实机或独立验收通过。

| 实际入口与路径 | 处理 | 现有/修订验证 |
|---|---|---|
| Library / Media → 更多操作、默认片名、状态 | 复用 RexMeeDialogs.options/actions、groupRow；状态警告复用 FlowTone | LibraryPublicationUiTest、MediaCleanupUiTest |
| Library / Media → 列表、选中、分页、搜索 | LibraryMediaScanPanel.addBrowserItem/addItem → appendGroupRow → groupRow；选中圈 48dp；长名称换行 | LibraryPublicationUiTest 假网盘真实资源选择，导航、翻页、选择和源检查 |
| Library 单正片/整夹 → 上架；Media 单项/批量 → 整理；Media 下架识别流程 | OrganizeWorkbenchPanel.showScrapeReview → group/groupRow、field、collapsible、showReviewedPlan；目标、路径、计划、参数、原始信息、资料分别表达 | LibraryPublicationUiTest 上架/整理/下架、确认/取消、真实 plan 回调、假网盘最终清单及写操作、独立折叠与刷新 |
| 已规范目录/整夹直接审核 → 上架/下架 | reviewFolder → 同一结构化计划组件；执行与原批准对象不变 | LibraryPublicationUiTest canonical folder、round trip |
| Media → 刮削（补全/洗版） → 选图 | previewMissingScrape → 共享字段/资料组；TmdbArtworkPicker.showChoices 独立底部弹窗，原选中回调 | LibraryPublicationUiTest scrape/replace/cancel/changed |
| 整理/上架/下架结果 | OrganizeResultSheet、reviewFolder → 共享分组、折叠、真实状态；异常始终可见 | LibraryPublicationUiTest result/partial/longPath |
| Library/Media → 清理 | cleanArea 结果目标与已核实计数分组；保留原自动扫描/清理、停止机制 | MediaCleanupUiTest |
| Media 审计问题 / 预览列表 | MediaInventoryAuditPanel.more / LibraryMediaScanPanel.addPreview → appendGroupRow | 源检查；未独立执行实际审计界面 |
| 搜索 → 资源详情 → 每条资源复制/转存 | MainActivity.showResourceDetail copyTile → groupRow；保留原复制 payload 与转存回调 | LibraryPublicationUiTest.detailCardsCopyOnlyTheirOwnShareAndSourceMenuCanCancel 实际界面点击及剪贴板精确值；未实机 |
| 发现作品详情 | 海报、片名、标签、简介独立视觉结构保留，相关菜单走 RexMeeDialogs | DiscoveryDetailTest；不套分组文件行 |
| 转存确认 → QuarkDirectTransfer、QuarkTransferDialog | transferPreview → 共享目标与逐文件计划组 | LibraryPublicationUiTest.directPreviewKeepsEveryNameAndCancelNeverSaves 假插件验证取消零写入 |
| 来源、网盘主页 → 卡片操作 | showSourceHome/showDriveHome → groupRow；既有菜单继续复用 RexMeeDialogs | 源检查；独立设备入口未验证 |
| 网盘 → 文件浏览/搜索 | QuarkNativeBrowserPanel.addEntry → appendGroupRow；原文件动作和数据不变 | 既有导航、源检查；真实网盘未接触 |
| 设置 → 导航/主题/配置/TMDB | 导航选项迁移，主题/配置复用 RexMeeDialogs，TMDB 已有 groupRow | 源检查；导航实机未验证 |
| 官方插件、已安装插件、更新 | 原目录/卡片 groupRow、RexMeeDialogs 和 FlowFooter 保留；PluginUpdateSheet 复用 collapsible | LibraryPublicationUiTest 插件 fixture；未更新真实插件 |
| AI → 服务商 / 模型 / 配置 | ProviderPage 既有 groupRow，修复协议候选连续组角；ModelRows 保留 | 源检查；不发真实 AI 请求 |
| 对话、海报网格、导航栏、固定输入框、独立主按钮 | 不同内容形态，不机械套分组 | 原测试保留 |

共享几何测试：LibraryPublicationUiTest.groupedLight/groupedDarkLarge；320×568、1.6 字体缩放、真实圆角/细缝/组间距、五角色不透明与对比、长字段无截断。实际测试结果必须以本版 CI 为准。未运行的入口不标 PASS；物理设备验收需 Owner。历史未接入路径不恢复。 
