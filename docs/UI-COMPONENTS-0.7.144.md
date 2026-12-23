# RexMee 0.7.144 选择控件与发现页配色

基于《RexMee UI 设计规范》v2.7、图标体系 v1.4（PR #195）。

- 公共选择控件：保留原生状态 drawable、固有绘制尺寸，通过 InsetDrawable 在统一至少 48dp 槽位居中；单行带文字、复杂行、媒体列表、全选、自定义导航、分享文件选择统一使用 RexMeeSelection 公共组件。禁止固定 24dp 子 View 裁切；不更改列表业务状态及点击/浏览分离。
- 发现页：DiscoveryPalette 以类别稳定身份分配协调色组，复用五点 Diffusion.Field。PageBackdrop 联动页面与选中分类小条/背景，同一主题及类别下保持稳定，200ms 同步插值，退出页面取消旧动画。保留原有分类、非选中项、文字样式、海报内容、布局及业务。
- 回归：ChoiceRenderingTest 对照实际原生 drawable 无裁切绘制的像素边界和面积，覆盖单/复选及状态、浅深主题、不同密度和字体放大；DiscoveryCategoryPaletteTest 验证色彩/对比/真实点击与切换取消；保留现有业务测试及完整 CI。旧源码断言从固定子 View 尺寸迁移为共享槽位测量。
- 只修改 App 公共呈现和对应验证；不增加业务规则、云盘内容读取或插件发布。实际 CI 及实机验收以独立证据记录为准。
