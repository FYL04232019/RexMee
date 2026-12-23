# RexMee 0.7.145 全局组件治理实施矩阵

基线正式 0.7.144（293）及先行 docs-only PR #197（UI v2.8 / ICON v1.5）。
用户授权四项治理，明确暂缓全局色调改造；保留既有业务、插件、云盘内容读取禁令、原签名。Media Organizer 1.7.0 不变。
本记录是源码范围及验证目标，不代表实机验收。

| 范围 | 共用入口 | 验证 |
| --- | --- | --- |
| 发现网格、详情、匹配审核、候选列表及大图预览 | ArtworkGeometry / RexMeeArtworkView | 8dp 实际显示矩形圆角，FIT_CENTER 原宽高比不裁图、CENTER_CROP 原行为，评分叠层尺寸不变 |
| 四类发现标签及评分 | DiscoveryPalette 固定色锚点，Diffusion.fixedBadge 使用原五点插值 | 橙/蓝/紫/绿身份、白字对比度、橙金评分；点击仅改变选中粗体、小条、页面；原场景与其他色池不变 |
| 来源、网盘、资源库/媒体库、整理/审核/结果、插件、设置、AI 配置、搜索组与状态卡 | CardGeometry / RexMeeCardColumn / HubWidgets.groupRow / flowBlock | 12dp 内边距及组件间距；独立文本行 4dp；不叠加已独立着色的子组、页面外壳或操作按钮间距。长内容和窄屏保留；同组 2dp、独立组 12dp 不变 |
| 单选复选（简单行、复杂行、单独触控槽） | RexMeeSelection 原生实际可见墨迹在完整 48dp 槽内近右端对齐 | checked/unchecked、enabled/disabled、明暗主题、不同密度和大字体均按实际像素检查，不丢失原生状态或像素 |
| 通用折叠行及服务商协议行 | foldIndicator / showFoldState | 现有 Material chevron 24dp，旋转、右端光学边距、完整内容、整行触达与辅助状态 |

核对基线 51 个 UI Kotlin 文件和 175 处独立 padding 表达式：卡片根和同语义内容用共享入口治理，非卡片场景（系统 Insets、顶部/底部导航、页面滚动、广告/浏览器、独立操作按钮、聊天输入及第三方网页）保留其原语义几何。不按字符串全局机械替换。
