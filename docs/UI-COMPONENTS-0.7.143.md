# RexMee 0.7.143 全局组件治理

以《RexMee UI 设计规范》v2.6 为依据。本记录说明实现范围，不替代规范。

| 治理项 | 公共实现与接入 |
| --- | --- |
| 固定操作区 | `FlowFooter` 只负责布局；`ReviewContent` 间距；底部随父面绘制，保留原操作与监听器。 |
| 分组间距 | `HubWidgets.group`、`groupRow`、`addSection`；连续组 2dp，独立组 12dp，操作按钮 8dp。 |
| 主导航排序 | `NavigationPolicy.moveVisibleTo` 与自定义主导航长按拖动；隐藏位置、默认入口以及保存/取消语义保留。 |
| 输入控件 | `flatTextInput` 独立弥散表面；服务商字段直接使用父行表面；保留输入、密码及焦点行为。 |
| 连接组 | `ProviderPage` 连接字段与行内协议选项共同分组，模型独立分组。 |
| 选择状态 | `RexMeeSelection` 原生单选与复选后置；接入主导航、模型、协议、媒体候选、网盘与资源选择。 |
| 路径 | `RexMeePathBar` 统一表面、当前段强调和横向滚动；保留各入口允许的目录导航回调。 |

回归检查：新增 `GlobalComponentsTest`，扩充 `LibraryPublicationUiTest`；迁移已变更外观对应的静态断言，保留业务与安全断言。完整 PR CI 和正式发布以实际运行结果为准；本记录不代表实机验收。
