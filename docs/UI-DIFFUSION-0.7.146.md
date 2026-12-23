# RexMee 0.7.146｜单色系弥散生成治理

现行规范：UI 设计规范 v2.9（#199，先行文档）。App 0.7.145 为基线；不改页面及公共容器多色场、不改色池、分配身份、版式、原业务、插件或 CI。用户 23:46 暂缓背景配色修改，23:48 授权本版。

| 实际入口 | 共用生成 | 核对范围 |
|---|---|---|
| 发现四分类固定语义标签 | Diffusion.single，白字，固定分类色相 | 固定色不随机，选中/未选中不换底色，小条/背景联动原样 |
| 普通操作按钮、独立语义操作、AI 发送及取消、输入框 | Diffusion.single | SurfaceInk.semanticAction、flatActionButton、styleFlowButtons、flowActions、AiComposer、flatTextInput |
| 列表/分组及普通条目卡片 | Diffusion.single | GroupedRowColors、SurfaceInk.ordinary；插件、来源、网盘、AI、整理及复用卡片 |
| 对象图标圆底 | Diffusion.single | ObjectCardIcon；原图案、尺寸、色池与位置不改，保留原全域前景对比约束 |
| 导航选中普通色 | Diffusion.single | MainActivity；导航公共容器不变 |
| 海报评分 | Diffusion.fixedBadge | 原橙金五锚点、白字、同一插值，实测色差，不改已确认效果 |
| 页面、公共容器 | Diffusion.page / panel、DiscoveryPalette.field | 不参与此轮强度修正；五点的位置、权重、插值、所有原锚点与背景/小条联动不变 |

单色场实际内区九点量化 L* 跨度 ≥6、CIE76 最大色差 ≥8；符合者保留原场，弱场以同一算法逐级微调亮暗锚点，保留中点及同色相；文字全域 ≥4.5:1，图案 ≥3:1，通过原有对比约束共同实现。禁用态仍沿用弱化规则。评分只应用已批准的橙金色差与对比约束。
测试覆盖正常、选中、按压、禁用状态、全主题色池、实际分类和语义按钮、圆底像素、图案对比、原页面/容器避撞；CI 与实机验收独立。
