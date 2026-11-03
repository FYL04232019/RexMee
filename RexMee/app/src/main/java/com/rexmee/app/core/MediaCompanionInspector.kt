package com.rexmee.app.core

import java.util.Locale

/** Complete-scan-only, conservatively identifies sidecars that must stay with a video. */
data class MediaCompanionReport(
    val paths: List<String>,
    val reason: String?,
    val sameFolderVideos: Int
) {
    val safeForSingleVideoWrite: Boolean get() = reason == null
}

object MediaCompanionInspector {
    private val companions = setOf("srt", "ass", "ssa", "vtt", "sub", "idx",
        "sup", "aac", "ac3", "dts", "flac", "mka", "nfo", "jpg", "jpeg", "png", "webp")
    private val artwork = setOf("poster", "folder", "fanart", "backdrop",
        "cover", "movie", "clearlogo", "logo", "landscape")
    private val compound = setOf("BDMV", "VIDEO_TS", "CERTIFICATE")
    private val parts = Regex("(?i)(?:^|[._\\- ])(?:cd|dvd|part|pt|disc|disk)[1-9](?=[._\\- ]|$)")

    fun inspect(media: ScannedArea, file: ScannedCloudItem): MediaCompanionReport {
        if (!media.complete || media.name != "Media" ||
            file.folder || file.area != "Media" || file !in media.entries)
            return MediaCompanionReport(emptyList(), "必须先完整扫描 Media 才能识别配套文件", 0)
        if (file.path.split('/').any { it in compound })
            return MediaCompanionReport(emptyList(), "BDMV／VIDEO_TS 原盘目录不能作为普通视频移动", 0)
        if (parts.containsMatchIn(file.name))
            return MediaCompanionReport(emptyList(), "多段视频必须作为整体处理", 0)
        val siblings = media.entries.filter {
            it.parentFid == file.parentFid && it.fid != file.fid
        }
        val videos = siblings.count { !it.folder && MediaDirectoryRules.video(it.name) }
        val stem = file.name.substringBeforeLast('.').lowercase(Locale.ROOT)
        val titleYear = MediaNaming.movieIdentity(file.name)?.let {
            it.title.lowercase(Locale.ROOT) + " (" + it.year + ")"
        }
        val matched = siblings.filter { other ->
            val extension = other.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val name = other.name.lowercase(Locale.ROOT)
            val base = other.name.substringBeforeLast('.').lowercase(Locale.ROOT)
            if (other.folder) other.name in compound
            else extension in companions && (
                name.startsWith(stem + ".") ||
                name.startsWith(stem + " -") ||
                (titleYear != null && name.startsWith(titleYear + ".")) ||
                (videos == 0 && base in artwork)
            )
        }.map { it.path }.sorted()
        return MediaCompanionReport(matched,
            if (matched.isEmpty()) null
            else "发现 " + matched.size + " 个可能关联的字幕／音轨／图片／NFO／原盘文件，" +
                "本版禁止孤立 Move 或 Rename；需先建立整组资源操作",
            videos + 1)
    }
}
