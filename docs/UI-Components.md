> **历史记录（已归并，非现行规范）**：2026-12-22 起，全局设计、颜色、组件、分组与验收统一遵循 [《RexMee UI 设计规范》](UI-DESIGN-SPEC.md)。以下内容保留 0.7.111—0.7.116 的实施记录，不作为新开发依据；冲突处以现行规范为准。

# RexMee Views · 0.7.111

用 HubWidgets.groupRow(row, index, count) 给同一语义组的可点击行施加背景并取得布局参数。各组独立编号。外角 20dp，相邻角 4dp，行间露出 2dp 容器底色，点击区至少 48dp。分节标题隔开插件类别。插件保留 Material Symbols 与既有 pill 状态色。设置、动作菜单、片名选择、资源状态、站点／网盘／扩展管理和官方目录使用同一规则。资源状态仍需确认。首页独立卡、文件行、导航和发现标签保持原样。

RexMeeAlertBuilder(host, tone) 复用原生按钮及滚动正文和 RexMeeDialogs 底部容器。flowHeading 与 flowBlock 使用同一明暗色角色。预览 PREVIEW、处理中 ACTIVE、完成 DONE、冲突及部分完成 WARNING、失败 ERROR 均须配文字。审批用原有回调，停止转交原批次控制。整理及上架的匹配、命名、目录审核，下架整夹计划，刮削补全及相应结果从已有模型展示。目录计划优先列出改名和目的地，详情可展开。未核实及错误保持展开。仅有步骤时不用百分比。

LibraryPublicationUiTest 包含 320×568 的组件测量、状态弹窗和假网盘入口测试。手机仍需核对系统字体、明暗主题、手势导航和长文件名下的实际滚动及按钮。

## 0.7.116 入口核对

|入口|共用实现与边界|
|---|---|
|资源搜索的登录、来源管理，详情的来源与转存多选一，插件管理及 AI API 列表和详情|RexMeeDialogs.actions / options → optionSheet → groupRow。选择资源仅进入 QuarkDirectTransfer 的预览。|
|Library/Media 状态、TMDB 数据源|嵌入表单的文字选项用 groupRow。状态选择保留 selected，确认前不执行。|
|插件安装、授权、更新、卸载，TMDB 令牌，AI 保存、删除、清空，夸克确认，下架及整理审核|RexMeeAlertBuilder → installAlertSheet → styleFlowButtons，保留系统按钮实例与监听。|
|状态确认、转存预览、登录继续、批量停止、关于检查更新、网站回复返回|flowActions 与系统按钮共用 paintFlowAction、FlowFooter。|
|普通控件|保留导航、资源复制卡、失败重试、路径更改、编辑模板、网站前进后退、整理选择工具栏和嵌入状态行。AI 输入栏独立于滚动正文，位于底栏上方。|

快捷回复先检查完整表单。只有用户所选的有效项触发一次网站 change。原帖页面保留网站手动提交及验证，网站已发起的 POST 只观察方法和路径。返回检查重新 GET，登录后不重放选择。未验证真实站点行为。
