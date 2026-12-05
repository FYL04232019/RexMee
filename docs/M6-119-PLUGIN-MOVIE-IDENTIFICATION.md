# RexMee 0.7.68 · 整理电影的插件识别

这份候选把整理页和单文件维护里的自动电影搜索词改为由已启用、已验证的 Media Intelligence 提供。App 根据插件结果调用现有 TMDB 入口、去重和排序，保持原审核及云端写入流程。插件未启用、调用失败或缺少片名／年份时，保留手动 TMDB 搜索。App 不从原文件名或文件夹名另行推断查询。既有人工确认的电影绑定继续可用。

Media Intelligence 1.2.0 使用与 TMDB 相同的官方发布者，保留原插件 ID。App 内置准确的迁移记录，绑定旧指纹、新指纹、版本及签名包 SHA-256 `a14e1076ed2bad065761a83b5f7c30913fd2dd93fea704c5824d7758d7474a0d`。安装时需确认迁移，保留原启用状态和回退包。官方目录序号升至 4。未知方括号内容保留，搜索词规则和命名建议各自核验。

实机验收覆盖：

- 启用 Media Intelligence，打开未绑定的 `Zootopia.2.2025.2160p.x265.10bit.DDP5.1.English.Cantonese.Taiwanes.CHS.ENG.mp4`，搜索框显示 `Zootopia 2`，年份使用 `2025`。
- 启用 Media Intelligence，打开未绑定的 `[x265 高码]红海龟.La tortue rouge.2016.BluRay.1080P.H265.10bit.mp4`，使用 `红海龟` 与 `La tortue rouge` 查询 `2016` 的电影。
- 停用 Media Intelligence，选中同一未绑定电影。搜索框留空，提示插件未启用，可以手动搜索。已有绑定依旧可用。
