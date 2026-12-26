# RexMee 正片命名与审核展示

整理、上架复用 Media Intelligence 的 `media.naming.plan`。只传正片原文件名和已确认的作品身份。版本信息只取自文件名。不得打开、下载或在内存读取网盘已有的正片、NFO、图片、字幕等内容。确认前和取消后均不写入。目录主干、标准 NFO 字段和整理写入规则保持原样。

## 规则来源

[官方签名包](../plugins/metadata/MediaIntelligence.rxp) 内的 `rules/filename.json → movieNaming.orderedFields[].values` 是别名表。每行是一个等价组。1.7.0 的 [发布输入](../RexMee/publisher-inputs/MediaIntelligence/1.7.0/unsigned.zip) 可用于逐行核对。更新词项时在插件维护，禁止界面另建识别表。旧包没有有序表时提示更新，禁止截取原文兜底。

[命名解释器](../RexMee/app/src/main/java/com/rexmee/app/core/extensions/MovieNamingRuleEngine.kt) 按边界忽略大小写、优先最长匹配，排除已确认片名和 TMDB 标识。按下表渲染。组内保留首次出现顺序，按完整规范值去重。未命中项和语言、字幕标记、修订版、发布组不输出、不借 NFO 转存。

|顺序|表字段|规范写法与组合|
|---|---|---|
|片源|source|BluRay 紧接 REMUX 合成 BluRay-REMUX，REMUX 不单列|
|分辨率|resolution|1080p、1080i、2160p。HD2160P 只保留 2160p|
|视频编码|videoCodec|AVC → H264，HEVC → H265。x264、x265 独立保留|
|位深|bitDepth|10Bit → 10bit|
|HDR|hdr|HDR10 等采用表内拼写|
|音频|audio|DD、AC-3、AC3 选同一行的 AC3 写法，明确声道原样保留。DTS-HD.MA.6.1 → DTS-HD-MA6.1。spatialAudio 仅修饰紧邻的前一个音频，归属不明则略去|

先绑定修饰，再分组。同一值用短杠连接修饰，声道小数点完整保留。文件名以点连接独立值，最后只加一个小写扩展名。审核和文件名共享同一组结果，每类一行，以顿号连接多个值，空类省略。

## 回归

- 大话西游之月光宝盒 `1080p.BluRay.Remux.AVC.DTS-HD.MA.6.1` → `BluRay-REMUX.1080p.H264.DTS-HD-MA6.1`。片源和音频各一个值。
- 庇护之地 `HD2160P.X265.10Bit.AC3.DDP5.1.Mandarin&English.CHS-ENG.MP4` → `2160p.x265.10bit.AC3.DDP5.1.mp4`。音频一行显示 AC3、DDP5.1。
- `DDP5.1-Atmos.AC3` 与 `AC3.DDP5.1-Atmos` 均保持原归属。再次整理不得漂移。

运行完整 release 单测。MediaM686Test、MediaM690Test 核对当前包与二次整理，LibraryPublicationUiTest 通过假网盘核对整理审核与取消。

## 剧集正片命名（0.7.167 起）

本节定义开发目标与验收规则，不代表旧版本已经提供完整剧集整理。剧集与电影共享上述六类参数的唯一签名词表、大小写、顺序及分隔规则，禁止复制另一套参数识别表。剧集身份、季集识别和规范名称由 Media Intelligence 的版本化契约提供，实际业务归属由 Media Organizer 确认；App 不维护独立命名规则。

- 作品身份：TMDB 类型为 TV（不与 movie ID 混用），确认剧集 ID、首次播出年份与全局片名语言。剧集目录沿用 `片名 (首播年) {tmdb-ID}`。年份仅在有权威数据时使用，不用季播出年替代，不凭名称相同推定作品。
- 规范季目录 `Season 01`、`Season 02`……；已明确匹配 TMDB 特别篇的为 `Season 00`。季数最少两位，不截断大于 99 的数字。
- 单集正片 `片名 (首播年) {tmdb-ID} S01E01 - 参数串.ext`，集数最少两位；例如 `绝命毒师 (2008) {tmdb-1396} S01E01 - BluRay.1080p.H265.mkv`。不加每集标题（保留在该集元数据），无已识别参数时不输出空分隔符；扩展名只保留一次。全局片名语言与电影共用。
- 识别只使用原文件名、目录名、已确认的 TMDB 作品/季/集信息，不能读取既有网盘文件内容。显式作品 ID 先进行 TV 类型核对；季集标记可接受常用原名表示，如 S01E02、1x02、Season 1/第1季及第2集。在同一作品和季的有效上下文中唯一匹配才确认；文件、季目录、TMDB 数据冲突须展示供审核，不依据排序、文件数或猜测补号。
- 缺集保留真实编号，不能顺延或补造文件。不同文件指向同一集，按现有规范参数识别真实多版本并分别保留，可能同名或归属不明时显示冲突，不擅自覆盖、删除或选胜者。
- 连集仅在确切、连续、同季且 TMDB 逐集核实后输出 `S01E01-E02` 范围（Jellyfin 及 Kodi v22 形式）；跨季、非连续、多段或编号含义不明的源文件维持原状并要求明确审核，不假设范围、不切割/合并媒体。Kodi v21 及此前连集格式不同，不宣称无条件兼容；支持目标版本须在测试记录中注明。特别篇只有 TMDB 对应关系明确才能赋 `S00Exx`，预告、样片、花絮不擅自当正片。
- 与现有视频同名且归属明确的字幕、外挂音轨等伴随项复用既有配套规则，保留合法语言后缀及其对应集；未知文件、无法确认的资料和额外内容保持原状。不得读取既有正片、NFO、图片、字幕、音轨内容来消除歧义。

参考：[Jellyfin 剧集目录及命名](https://jellyfin.org/docs/general/server/media/shows/) · [Kodi 剧集编号](https://kodi.wiki/view/Naming_video_files/Episodes) · [Kodi 作品标识](https://kodi.wiki/view/Naming_video_files/TV_shows) · [TMDB 季详情](https://developer.themoviedb.org/reference/tv-season-details)。规范中花括号 ID、参数顺序与分隔符为 RexMee 既有约定。
