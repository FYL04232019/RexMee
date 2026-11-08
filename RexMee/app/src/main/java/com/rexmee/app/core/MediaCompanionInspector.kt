package com.rexmee.app.core

import java.util.Locale

/** Read-only file relationship; MATCHED is a filename inference, not an ownership grant. */
enum class MediaCompanionKind(val display: String) {
    SUBTITLE("字幕"), AUDIO("外挂音轨"), ARTWORK("封面／背景图"),
    SCREENSHOT("截图"), METADATA("NFO"), EXTRA("花絮／附加视频"),
    FOLDER("配套目录"), DISC("原盘目录")
}

enum class MediaCompanionState { MATCHED, AMBIGUOUS, UNASSIGNED }

data class MediaCompanionLink(
    val path: String,
    val kind: MediaCompanionKind,
    val state: MediaCompanionState,
    val videoPaths: List<String>
)

data class MediaCompanionReport(
    val paths: List<String>,
    val reason: String?,
    val sameFolderVideos: Int,
    val links: List<MediaCompanionLink> = emptyList()
) {
    /** Never enable single-video writes when there is any possible companion. */
    val safeForSingleVideoWrite: Boolean get() = reason == null
}

data class MediaCompanionOverview(
    val complete: Boolean,
    val message: String,
    val videos: Int,
    val matched: Int,
    val ambiguous: Int,
    val unassigned: Int,
    val exampleLinks: List<MediaCompanionLink>,
    val omittedExamples: Int,
    val multiVersionGroups: Int = 0
)

/**
 * Only uses a complete /Media snapshot. Links are deterministic, bounded for UI,
 * and never authorize moving, renaming, deleting or publishing a video or sidecar.
 * One generic poster/NFO is not guessed onto one of several movie versions.
 */
object MediaCompanionInspector {
    private val subtitle = setOf("srt", "ass", "ssa", "vtt", "sub", "idx", "sup", "smi", "sami", "ttml")
    private val audio = setOf("aac", "ac3", "eac3", "dts", "flac", "mka", "m4a", "mp3", "opus", "wav", "thd", "truehd")
    private val images = setOf("jpg", "jpeg", "png", "webp", "bmp", "tif", "tiff")
    private val artwork = setOf("poster", "folder", "fanart", "backdrop", "background", "cover",
        "movie", "clearlogo", "clearart", "logo", "landscape", "banner", "discart", "thumb")
    private val compound = setOf("bdmv", "video_ts", "certificate")
    private val supportFolders = setOf("extras", "featurettes", "artwork", "art", "screenshots",
        "subs", "subtitles", "trailers", "behind the scenes")
    private val parts = Regex("(?i)(?:^|[._\\- ])(?:cd|dvd|part|pt|disc|disk)[1-9](?=[._\\- ]|$)")
    private val screenshot = Regex("^(?:screenshots?|screens?|snapshots?|stills?)(?:[ ._\\-]?\\d+)?$", RegexOption.IGNORE_CASE)
    private val seasonArtwork = Regex("^season\\d{1,2}(?:[-_. ]?(?:poster|banner|thumb|fanart))?$", RegexOption.IGNORE_CASE)
    private val extra = Regex("(?:^|[ ._\\-])(?:trailer|sample|featurette|deletedscene|behindthescenes|extras)(?=$|[ ._\\-])", RegexOption.IGNORE_CASE)

    private fun extension(name: String): String = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
    private fun stem(name: String): String = name.substringBeforeLast('.', name).lowercase(Locale.ROOT)
    private fun isExtraVideo(item: ScannedCloudItem): Boolean =
        !item.folder && MediaDirectoryRules.video(item.name) && extra.containsMatchIn(stem(item.name))
    private fun primaryVideos(rows: List<ScannedCloudItem>): List<ScannedCloudItem> =
        rows.filter { !it.folder && MediaDirectoryRules.video(it.name) && !isExtraVideo(it) }
    private fun workKey(item: ScannedCloudItem): String {
        val identity = MediaNaming.movieIdentity(item.name)
        return if (identity != null)
            identity.title.lowercase(Locale.ROOT).trim() + ":" + identity.year
        else stem(item.name)
    }

    private fun kind(item: ScannedCloudItem): MediaCompanionKind? {
        val lower = item.name.lowercase(Locale.ROOT)
        if (item.folder) return when (lower) {
            in compound -> MediaCompanionKind.DISC
            in supportFolders -> MediaCompanionKind.FOLDER
            else -> null
        }
        if (isExtraVideo(item)) return MediaCompanionKind.EXTRA
        val ext = extension(item.name)
        return when {
            ext in subtitle -> MediaCompanionKind.SUBTITLE
            ext in audio -> MediaCompanionKind.AUDIO
            ext == "nfo" -> MediaCompanionKind.METADATA
            ext in images && screenshot.matches(stem(item.name)) -> MediaCompanionKind.SCREENSHOT
            ext in images -> MediaCompanionKind.ARTWORK
            else -> null
        }
    }

    /** Explicit filename relations; longer exact stems win for multi-version folders. */
    private fun score(video: ScannedCloudItem, item: ScannedCloudItem): Int {
        if (item.folder) return 0
        val videoStem = stem(video.name)
        val sidecarStem = stem(item.name)
        if (sidecarStem == videoStem) return 100_000 + videoStem.length
        if (listOf(".", "_", " - ", "-").any { sidecarStem.startsWith(videoStem + it) })
            return 10_000 + videoStem.length
        val identity = MediaNaming.movieIdentity(video.name)
        if (identity != null) {
            val root = (identity.title + " (" + identity.year + ")").lowercase(Locale.ROOT)
            if (sidecarStem == root || sidecarStem.startsWith(root + ".") ||
                sidecarStem.startsWith(root + " - ")) return 1_000 + root.length
        }
        return 0
    }

    private fun generic(item: ScannedCloudItem, kind: MediaCompanionKind): Boolean {
        val base = stem(item.name)
        return when (kind) {
            MediaCompanionKind.ARTWORK -> base in artwork || seasonArtwork.matches(base)
            MediaCompanionKind.SCREENSHOT -> true
            MediaCompanionKind.METADATA -> base in setOf("movie", "tvshow", "season") ||
                Regex("^season\\d{1,2}$").matches(base)
            MediaCompanionKind.FOLDER, MediaCompanionKind.DISC -> true
            else -> false
        }
    }

    private fun linksForFolder(rows: List<ScannedCloudItem>): List<MediaCompanionLink> {
        val videos = primaryVideos(rows)
        val result = ArrayList<MediaCompanionLink>()
        for (item in rows) {
            val itemKind = kind(item) ?: continue
            val ranked = videos.map { it to score(it, item) }.filter { it.second > 0 }
            val max = ranked.maxOfOrNull { it.second } ?: 0
            val best = ranked.filter { it.second == max }.map { it.first.path }
            val owners = when {
                best.isNotEmpty() -> best
                generic(item, itemKind) -> videos.map { it.path }
                else -> emptyList()
            }.sorted()
            val state = when {
                owners.isEmpty() -> MediaCompanionState.UNASSIGNED
                owners.size == 1 -> MediaCompanionState.MATCHED
                else -> MediaCompanionState.AMBIGUOUS
            }
            result.add(MediaCompanionLink(item.path, itemKind, state, owners))
        }
        return result.sortedBy { it.path.lowercase(Locale.ROOT) }
    }

    private fun valid(media: ScannedArea): Boolean =
        media.name == "Media" && media.complete && !media.rootFid.isNullOrBlank()

    fun inspect(media: ScannedArea, file: ScannedCloudItem): MediaCompanionReport {
        if (!valid(media) || file.area != "Media" || file.folder ||
            !MediaDirectoryRules.video(file.name) || !file.path.startsWith("/Media/") ||
            media.entries.count { it == file } != 1)
            return MediaCompanionReport(emptyList(), "必须先完整扫描 Media 并核对唯一视频身份", 0)
        val siblings = media.entries.filter { it.parentFid == file.parentFid }
        val videos = primaryVideos(siblings)
        if (file.path.split('/').any { it.lowercase(Locale.ROOT) in compound })
            return MediaCompanionReport(emptyList(), "原盘目录必须整体处理", videos.size)
        if (parts.containsMatchIn(file.name))
            return MediaCompanionReport(emptyList(), "多段视频必须作为整体处理", videos.size)
        val links = linksForFolder(siblings)
        // Even unassigned sidecars in this folder must not be stranded by a solo move.
        val matching = links.filter { it.state == MediaCompanionState.MATCHED && file.path in it.videoPaths }
        val possible = links.filter { it.state != MediaCompanionState.MATCHED || file.path in it.videoPaths }
        val variants = videos.filter { it.fid != file.fid && workKey(it) == workKey(file) }
        val blockers = mutableListOf<String>()
        if (isExtraVideo(file)) blockers.add("预告／花絮不能作为主电影单独整理")
        if (variants.isNotEmpty()) blockers.add("同作品存在 " + (variants.size + 1) + " 个视频版本，需整组审核")
        if (possible.isNotEmpty()) blockers.add("发现 " + matching.size + " 个明确关联、" +
            possible.count { it.state == MediaCompanionState.AMBIGUOUS } + " 个归属不明、" +
            possible.count { it.state == MediaCompanionState.UNASSIGNED } + " 个未归类配套项")
        val reason = if (blockers.isEmpty()) null else
            blockers.joinToString("；") + "；禁止单独 Move／Rename，需人工核对整组资源"
        return MediaCompanionReport(matching.map { it.path }, reason, videos.size, possible)
    }

    /** Global read-only inventory; UI examples are capped, counts cover the whole snapshot. */
    fun summarize(media: ScannedArea, maxExamples: Int = 50): MediaCompanionOverview {
        if (!valid(media)) return MediaCompanionOverview(false,
            "Media 全量扫描不完整，不能建立可信关联：" + media.message,
            0, 0, 0, 0, emptyList(), 0)
        val groups = media.entries.groupBy { it.parentFid }
        val all = groups.values.flatMap { linksForFolder(it) }
        val ordered = all.sortedWith(compareBy<MediaCompanionLink> { it.state.ordinal }
            .thenBy { it.path.lowercase(Locale.ROOT) })
        val versionGroups = groups.values.sumOf { rows ->
            primaryVideos(rows).groupBy { workKey(it) }.values.count { it.size > 1 }
        }
        val count = maxExamples.coerceIn(0, 100)
        return MediaCompanionOverview(true, "仅基于本次完整 Media 扫描推断文件名关系；并非已刮削或允许写入",
            media.entries.count { !it.folder && MediaDirectoryRules.video(it.name) && !isExtraVideo(it) },
            all.count { it.state == MediaCompanionState.MATCHED },
            all.count { it.state == MediaCompanionState.AMBIGUOUS },
            all.count { it.state == MediaCompanionState.UNASSIGNED },
            ordered.take(count), (all.size - count).coerceAtLeast(0), versionGroups)
    }
}
