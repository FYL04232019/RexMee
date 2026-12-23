# RexMee 0.7.140 — v2.2 配色迁移与验证矩阵

本文件仅记录实施与验证入口，不增加设计规范。唯一规范为 UI-DESIGN-SPEC.md v2.2（#184）；基线 b2fb3c80fdf2292fc580bdc47598330e81a06a4a，保留 #185/#186 历史文档清理。

| 实际入口 | 实施依据 | 验证入口 |
| --- | --- | --- |
| 来源、网盘首页、插件管理/目录 | MainActivity 原导航、官方插件 ID（含 family）、书签 recordId；跨组统一窗口分配；保留状态徽标/原动作 | LibraryPublicationUiTest.settingsAndPluginMenusUseRealRows / catalog 原回归 |
| 夸克网盘文件和分页 | QuarkNativeBrowserPanel.addEntry 使用 fid；目录上下文，分页重绘不重新抽色 | nativeDrivePaginationUsesOneMulticolorAllocation / nativeDriveCardDropsLateChild，假目录元数据 |
| Library/Media 更多操作、状态、默认片名、资源列表 | LibraryMediaScanPanel fid；OrganizeWorkbenchPanel 原菜单共用 RexMeeDialogs；默认片名语言 key | MediaCleanupUiTest 原清理、刷新、取消与确认回归；LibraryPublicationUiTest 原完整入口回归 |
| 发现/搜索、来源选择、资源详情 | RexMeeFloatingSearch、MainActivity 原 hit.id/sourceId、分享原 payload 的内存散列 | expandedSearchSourcesUseSolidChoiceRowsAndKeepQuery、detailCardsCopyOnlyTheirOwnShareAndSourceMenuCanCancel |
| 整理/刮削/上下架、审核计划、结果、清理 | FlowViews.groupRow、HubWidgets.group/appendGroupRow/collapsible、ReviewedPlanRows、OrganizeResultSheet、TMDB 作品/图片候选 ID/路径；原名称/新名称两行不变 | LibraryPublicationUiTest.groupedLight/groupedDarkLarge 与全部原业务回归；MediaCleanupUiTest |
| 设置/配置/TMDB/AI、插件目录、更新/关于 | RexMeeDialogs 原动作与选项、ProviderPage profile ID/模型名、AppUpdates、PluginUpdateSheet 共用行；独立输入、品牌按钮、FlowTone 状态色不变 | settingsAndPluginMenusUseRealRows、模型/更新/目录原测试、check-global-solid-groups.py |
| 统一色池 | GroupColorPool 浅/深各 24 实色，同下标身份；以 D65 Lab 的 CIE76 ΔE≥22 检查两主题、normal/selected/disabled 各组合。按压朝与前景相反的端点混合，确保对比不会降低 | GroupColorPoolTest.themePoolsAndStateContrast、longListsRefreshPaginationAndLocalReallocation |
| 同屏分配 | GroupedRowColors 窗口树合并分组，保留已分配身份、使用稳定 ID 的散列和列表上下文；每 24 色无放回，上一块边界仍检查差异，优先远离上一次使用；回溯修复不能用完的尾部；仅弱 View 关联和有界内存颜色偏好，禁止持久化 | GroupedColorViewTest；320×568 明暗及 1.6 字体原测量、长路径完整；不使用渲染时间/位置作为 ID |

原来 v2.1 固定角色填充、同组同色相关静态/JVM 断言改为 v2.2 多彩身份、实际填充色和对比度；几何、回调、业务及权限断言保留。以真实 stable ID 优先；纯字段无单独 ID 时用语义字段键或实际值，静态菜单用动作 key。无独立可辨识 ID 的重复同名项仅能按分配约束避撞，不能承诺跨数据变更有不同的永久身份；不引入业务数据绑定。普通行与状态块分离，不变更任何已安装插件、根目录或计划。四张真实 0.7.139 图与一张参考生成图均经人工检查；生成图不是已实现实机图。

本文件列测试设计，不提前宣称 CI 或实机通过。须以该 PR 的实际完整 CI 和正式 Release 日志作为构建/签名证据；真机验收仍由 Owner 完成。没有访问实际网盘或读取网盘文件内容。
