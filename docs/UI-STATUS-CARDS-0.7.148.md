# RexMee 0.7.148｜全局固定语义状态卡

依据先行 UI 设计规范 v2.11（#203）。0.7.147 真机发现 App「已是最新版」蓝色实色卡、插件「已是最新」绿色实色卡，两处实际通过 flowBlock 使用 roundedFill；App 成功终态误标为 ACTIVE。Owner 01:30 授权全局治理。

## 唯一共享入口
flowBlock：固定语义基色 → 共享 Diffusion.single（固定白字） → DiffuseDrawable；不参加普通随机色池。释放被复用 View 的普通分组/装饰色绑定，保持真正状态语义；子项继承实际状态背景时使用固定白色文字/图案，不进入普通图案颜色分配，独立绘制的嵌套控件照旧处理。
单色弥散沿用 v2.9 强度与全域对比标准，状态卡形状 20dp、现有几何、文字和交互保持。

| 源码入口 | 涉及状态卡 |
| --- | --- |
| AppUpdates | 已是最新版改用 DONE 绿色；发布、更新、安装、校验机制保持 |
| MainActivity.showCatalogSummary / RexMeeDialogs.showStatus | 可更新、已是最新、身份待核对等真实状态；成功 DONE |
| RexMeeAlertBuilder / FlowViews.flowHeading | 审核、进度、预览、警告、失败等带语义标题 |
| OrganizeWorkbenchPanel / OrganizeResultSheet | 整理、刮削/补全、上架、下架审核，执行进度、冲突和完成/未完成结果 |
| TransferResultOverlay / transferPreview | 已转存、转存失败、状态待确认、转存预览警告 |
| LibraryCarePanel | 继承状态警告 |
| PluginUpdateSheet | 插件更新风险提示 |

五个固定基色完全保留（PREVIEW #00776C、ACTIVE #1669F2、DONE #18753B、WARNING #9D5104、ERROR #B72B43）。真实状态徽标、选择小条、拖柄、图像底、停止图标等其他 roundedFill 非状态卡，按原职责保留；页面背景/公共容器/普通卡片/图标色池不改。业务、权限、插件和 CI 工作流不改。
回归：实际 App 检查更新/插件目录最新提示均为共用 DONE；错误/待核实/可更新语义保留；五状态原生像素、色差、全域对比、复用 View 的语义固定色和白色真实图案，以及转存结果/审核标题验证。真机验收独立。
