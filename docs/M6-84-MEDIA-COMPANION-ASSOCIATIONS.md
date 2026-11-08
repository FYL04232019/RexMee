# RexMee M6-84 — Media 伴随文件关联（只读）

## 基线与范围

- 基线：M6-82 / versionCode 146 / 0.7.9，已通过用户的空目录清理验收。
- 本次目标：M6-84 / versionCode 147 / 0.7.10-m6-84-companion-links。
- 所有文件关系均来自当次完整 Media 扫描的 FID、parentFid、路径与文件名，不通过网络解析媒体内容，不产生云端写入。
- 沿用既有 MediaCompanionInspector.inspect 安全拦截；任何可能配套文件都不得单独移动或重命名视频。

## 识别类型与归属状态

1. 字幕：.srt、.ass、.ssa、.vtt、.sub、.idx、.sup 等。
2. 外挂音轨：.mka、.aac、.ac3、.dts、.flac 等。
3. 封面、背景图、Logo、横幅、季海报以及按视频名命名的图片。
4. 截图：screenshot*、screen*、snapshot*、still* 等命名。
5. .nfo 元数据，以及 Extras、Subtitles、Artwork、Screenshots、BDMV / VIDEO_TS 目录。
6. 花絮、预告和示例片段；多版本视频按各自完整文件名前缀优先识别。

同作品不同清晰度或编码版本在同一目录时，单视频自动整理会被阻止；预告／花絮也不得被误识别为主电影。完整 Media 概览会显示多版本资源组数。

状态：MATCHED 只是文件名推断，需核对；AMBIGUOUS 表示多个候选视频或共享文件；UNASSIGNED 表示没有可靠候选视频。共享的 poster.jpg、movie.nfo 不会在一个目录有多个主视频时被静默分配给某一版本。

## UI

在「整理 → Media → 更多操作」增加“核对伴随文件（只读）”，显示完整扫描的数量、归属状态及前 35 条路径；选中单个视频后，在选择操作和更多操作中也能查看对应关系。样例有上限，但统计覆盖完整快照。

## 边界与验证

- 不进行 Move、Rename、Delete、下载、NFO 生成、TMDB 刮削或媒体流解析；不发起写请求，不复制文件。
- 无可靠身份、扫描不完整、已有文件关系或归属不明时，不解除现有自动整理拦截。
- MediaCompanionInspectorTest 覆盖字幕、音轨、图片、NFO、多版本、共享文件、未匹配配套、跨身份失效和多段电影。
- check-m6-84-companion-links.py 校验只读门禁、UI 接口、包身份和发布版本。
- 编译、lint、原固定签名、Android 真机交互须以 GitHub Actions 与用户验收为准。代码提交不代表真实云端验证成功。

## 后续独立阶段

有了只读关联后，才适合开发整组资源的可审核改名／移动计划；刮削与媒体流验证仍需后续独立实现，不能把本阶段的文件名推断当成实际媒体内容确认。
