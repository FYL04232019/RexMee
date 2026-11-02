# RexMee M6-20 — Library 电影 TMDB 人工匹配（0.6.46）

> 主架构为 [Library / Media 生命周期](architecture/LIBRARY_MEDIA_LIFECYCLE.md)，不另起权限规范。

- versionName `0.6.46-m6-20-tmdb-match`、versionCode 83，包名 `com.rexmee.app`、RexMee 名称、原签名与 Release-only 流程保留。
- 复用设置页 TMDB Read Access Token；仅以 HTTPS GET 搜索 TMDB 官方 `/3/search/movie`，显示最多 12 条电影候选。
- 识别起点来自 Library 选中文件的电影名、年份。候选必须由用户点选并再次确认，年份不一致单独提示；不会自动选择匹配。
- 本机绑定 TMDB ID、名称、年份；再次读取时须校验实际文件 FID、父目录、完整路径、名称及大小。支持重新匹配、解除绑定、重启后恢复。
- 展示作品目录建议，但**不对云盘进行创建、重命名、移动、复制、删除、上架、自动分类或生成播放索引**。
- 本阶段只处理电影，剧集季集识别、英文目录自动映射和真正整理动作留给后续。
- TMDB 元数据不能解除 Library 的保全／受限状态，不能自动给予 Media 上架资格，不更改现有人工 Move 流程与防重锁。
- 元数据只在本机保存，无跨设备同步保证；软件数据重置会清除绑定。

## 实机验收

1. 在现有设置页配置 TMDB Token，扫描 Library / Media，点选 Library 的电影文件。
2. 搜索电影，选择正确候选并完成二次确认；检查 TMDB ID、年份以及仅供参考的目录预览。
3. 关闭重启 App 后重新扫描该文件，应显示原绑定。清除绑定后回到文件名推测。
4. 缺年份的文件不得直接匹配，错误年份应有醒目提示。
5. 保全或受限文件即便绑定元数据也必须保持上架硬拦截；云盘原文件路径、文件名、数量均无变化。
6. 构建门禁包含源代码检查、Release UnitTest、Lint、固定签名、包名和版本核验；CI 结果不替代真机测试。
