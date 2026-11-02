# RexMee M6-24 — Media 优先：统一目录规则与存量审计

版本：`0.6.50-m6-24-media-audit` / `versionCode 87`。正式签名、应用名 RexMee、包名 `com.rexmee.app` 均保持不变。

## 目标与事实边界

1. Media 是已上架、允许浏览与播放的媒体库；Library 是转存／中转／保全的暂存库，不提供播放。资源跨库按人工授权的同一份文件 Move，不复制；Media 无资源删除权限。
2. **两个库都允许整理**，但上架准备与已发布资源维护为不同权限上下文。统一文件夹和命名识别规则，拒绝把两个库的改名／迁移动作合并成自动批量写入。
3. 用户实际 Media 根下可能已有 `/Media/Videos/Movies`、`/Media/Videos/TV Shows`，或直接 `/Media/Movies`、`/Media/TV Shows`。两种分类层级都识别，但不擅自重新组织存量；分类根目录要在完整扫描中真实存在。任何其它路径需人工确认，不做模糊“包含 Movies”猜测。

## 参考命名标准

- [Plex: Naming and Organizing Movie Files](https://support.plex.tv/articles/naming-and-organizing-your-movie-media-files/) 建议每部影片独立文件夹 `Title (Year)`，可携带 `{tmdb-123}`。
- [Jellyfin: Movies](https://jellyfin.org/docs/general/server/media/movies/) 支持电影独立文件夹与版本命名；版本文件以前缀识别。
- [Jellyfin: TV Shows](https://jellyfin.org/docs/general/server/media/shows/) 支持剧集作品目录、`Season 01` 等季目录、`S01E01` 等文件标记。

此处是 RexMee 的**保守兼容约定**，不是声称各播放器必须采用同一套目录根名称。视频发布或重命名之前必须核对真实资源身份／元数据，审计结果只是预览，不是修改授权。

## v0.6.50 完成功能

- 新增 `MediaDirectoryRules` 作为单一目录类别识别入口：Movie、Series 直接分类根或 Videos 下分类根；检测电影作品文件夹、剧集季目录、视频文件名是否以作品名为前缀（保留清晰的版本／发布组后缀）。
- 新增 `MediaInventoryAuditor`：完整 Media 快照统计视频总数、符合当前保守命名规则数、待审核数、未归类数；提示散落电影、缺失季目录、SxxExx 与 Season 不一致、重名、电影作品文件夹名称异常等；问题明细最多 600 条，超出部分明确计数，不假称完整展示。
- 整理页顶端的 Media 独立只读审计入口；可独立扫描 Media，也可接收下方扫描器本轮真正扫描过的 Media，不接受 Library-only 重用的 Media 浏览缓存作为新审计。
- Library → Media 原流程中的电影分类识别、建目录、Rename 后校验、最终 Move 的目标目录判断统一复用此规则。实测出现的 `/Media/Videos/Movies` 与 `/Media/Movies` 的前后端不一致得到修正。
- 保留实验隔离测试、单操作防重、实际发布记录、保全限制与全链 GET 回读。

## 暂不开启的写入能力

已发布 Media 文件的 Rename／Move 可能改变媒体索引、播放器直链、STRM 路径与发布／回库记录。**本版不自动修改 Media 存量**，不自动生成修复任务的 POST，不清理、不删除、不做批量迁移。下一阶段应从存量审计中选择一条具体问题，设计发布记录与播放索引同步事务、明确恢复步骤，再开放 Media 内真实维护。

## 真机验收

1. 安装 v0.6.50（覆盖、固定签名），打开整理页顶部「Media · 存量资源审计」，点击「扫描并审计 Media（只读）」；确认真实电影分类根目录，如 `/Media/Videos/Movies`，真实识别而非生成空目录。
2. 检查统计与问题明细，特别是散放视频、作品文件夹、电影文件名前缀、同名冲突、季目录与 SxxExx 标记；仅查看，不改变网盘。
3. 使用下方「扫描全部」，确认 Library 上架前正式整理可选择真实 `/Media/Videos/Movies`；不会再因旧硬编码目录直接拒绝。
4. 使用一个可替换的测试电影，逐步确认新建作品目录和 Rename（若确有必要），每步成功后再完整扫描，最后选择具体作品文件夹人工 Move；任何异常只允许只读核实。
5. 若出现任何失效直链、异常上架门禁或遗漏的 Media 结构，先停止真实写入并提交对应目录示例；**不把 CI PASS 当作实机 PASS**。
