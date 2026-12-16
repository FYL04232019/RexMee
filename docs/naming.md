# RexMee 正片命名与审核展示

整理、上架复用 Media Intelligence 的 `media.naming.plan`。只传正片原文件名和已确认的作品身份。版本信息只取自文件名。不得打开、下载或在内存读取网盘已有的正片、NFO、图片、字幕等内容。确认前和取消后均不写入。目录主干、标准 NFO 字段和整理写入规则保持原样。

## 规则来源

[官方签名包](../plugins/metadata/MediaIntelligence.rxp) 内的 `rules/filename.json → movieNaming.orderedFields[].values` 是别名表。每行是一个等价组。1.6.0 的 [发布输入](../RexMee/publisher-inputs/MediaIntelligence/1.6.0/unsigned.zip) 可用于逐行核对。更新词项时在插件维护，禁止界面另建识别表。旧包没有有序表时提示更新，禁止截取原文兜底。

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
