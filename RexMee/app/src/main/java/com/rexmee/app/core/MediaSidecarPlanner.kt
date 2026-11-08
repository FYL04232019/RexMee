package com.rexmee.app.core

import java.util.Locale

/** One candidate is always shown; uncertain association is reviewed, never a reason to skip a movie. */
internal enum class MediaSidecarKind(val label: String) {
    SUBTITLE("字幕"), AUDIO("外挂音轨"), POSTER("封面"), BACKDROP("背景图"),
    SCREENSHOT("截图"), NFO("NFO"), EXTRA("花絮"), OTHER("其他配套项"), FOLDER("配套目录")
}
internal data class MediaSidecarCandidate(
    val source: ScannedCloudItem,
    val kind: MediaSidecarKind,
    val suggested: Boolean,
    val reason: String,
    val selectable: Boolean = true
)
internal data class MediaCompanionSelection(
    val source: ScannedCloudItem, val targetName: String, val kind: MediaSidecarKind
)

/** Source files are never discarded or guessed to be another movie. */
internal object MediaSidecarPlanner {
    private val subtitles = setOf("srt", "ass", "ssa", "vtt", "sub", "idx", "sup", "smi", "sami")
    private val sounds = setOf("mka", "aac", "ac3", "eac3", "dts", "flac", "m4a", "mp3", "opus", "wav")
    private val pics = setOf("jpg", "jpeg", "png", "webp", "bmp", "tif", "tiff")
    private val extras = Regex("(?i)(?:^|[ ._-])(trailer|sample|featurette|deletedscene|behindthescenes)(?=$|[ ._-])")
    private val generic = setOf("poster", "cover", "folder", "movie", "fanart", "backdrop", "background",
        "landscape", "banner", "clearlogo", "clearart", "logo", "thumb")
    private fun stem(value: String) = value.substringBeforeLast('.', value).lowercase(Locale.ROOT)
    private fun ext(value: String) = value.substringAfterLast('.', "").lowercase(Locale.ROOT)
    private fun kind(row: ScannedCloudItem): MediaSidecarKind {
        if (row.folder) return MediaSidecarKind.FOLDER
        val base = stem(row.name)
        val extension = ext(row.name)
        return when {
            extension in subtitles -> MediaSidecarKind.SUBTITLE
            extension in sounds -> MediaSidecarKind.AUDIO
            extension == "nfo" -> MediaSidecarKind.NFO
            extension in pics && base in setOf("poster", "cover", "folder", "movie", "thumb") ->
                MediaSidecarKind.POSTER
            extension in pics && base in setOf("fanart", "backdrop", "background", "landscape") ->
                MediaSidecarKind.BACKDROP
            extension in pics && (base.startsWith("screenshot") || base.startsWith("screen") ||
                base.startsWith("still")) -> MediaSidecarKind.SCREENSHOT
            extension in pics -> MediaSidecarKind.POSTER
            MediaDirectoryRules.video(row.name) && extras.containsMatchIn(base) -> MediaSidecarKind.EXTRA
            else -> MediaSidecarKind.OTHER
        }
    }

    fun candidates(media: ScannedArea, video: ScannedCloudItem): List<MediaSidecarCandidate> {
        if (!media.complete || media.name != "Media" ||
            media.entries.count { it == video } != 1 || !MediaDirectoryRules.video(video.name))
            return emptyList()
        val siblings = media.entries.filter {
            it.parentFid == video.parentFid && it.fid != video.fid
        }
        val primary = siblings.filter { !it.folder && MediaDirectoryRules.video(it.name) &&
            !extras.containsMatchIn(stem(it.name)) }
        val singleMovie = primary.isEmpty()
        val videoStem = stem(video.name)
        val id = MediaNaming.movieIdentity(video.name)
        return siblings.map { row ->
            val rowStem = stem(row.name)
            val category = kind(row)
            val explicit = rowStem == videoStem ||
                listOf(".", "_", "-", " ").any { rowStem.startsWith(videoStem + it) } ||
                (id != null && rowStem.startsWith(
                    (id.title + " (" + id.year + ")").lowercase(Locale.ROOT)))
            val genericSidecar = rowStem in generic || category in setOf(
                MediaSidecarKind.NFO, MediaSidecarKind.POSTER, MediaSidecarKind.BACKDROP,
                MediaSidecarKind.SCREENSHOT, MediaSidecarKind.FOLDER)
            val isOtherPrimary = !row.folder && MediaDirectoryRules.video(row.name) &&
                category != MediaSidecarKind.EXTRA
            val selected = !isOtherPrimary && category != MediaSidecarKind.OTHER &&
                (explicit || singleMovie)
            MediaSidecarCandidate(row, category, selected,
                when {
                    isOtherPrimary -> "同目录其他视频，需单独匹配作品"
                    explicit -> "文件名与正片相符"
                    selected && genericSidecar -> "同目录唯一主视频，按配套项建议归组"
                    selected -> "同目录唯一主视频，建议关联，请审核"
                    else -> "归属未确定，请审核"
                }, selectable = !row.folder && !isOtherPrimary)
        }.sortedWith(compareBy<MediaSidecarCandidate> { it.kind.ordinal }
            .thenBy { it.source.name.lowercase(Locale.ROOT) })
    }

    /** Standard same-stem subtitle/audio names and Kodi/Jellyfin artwork/NFO convention. */
    fun targetName(videoFilename: String, candidate: MediaSidecarCandidate): String {
        val source = candidate.source.name
        val extension = ext(source)
        val videoStem = videoFilename.substringBeforeLast('.', videoFilename)
        val old = stem(source)
        val tags = Regex("(?i)(?:zh[-_.]?(?:hans|hant|cn|tw)?|chs|cht|en|eng|ja|jpn|ko|kor|fr|es|forced|sdh|cc)")
            .findAll(old).map { it.value.lowercase(Locale.ROOT).replace('_', '-') }.distinct().take(5)
            .toList()
        val language = tags.joinToString(".").ifBlank { "und" }
        val originalBase = source.substringBeforeLast('.', source)
            .replace(Regex("[\\x00-\\x1f<>:\"/\\\\|?*]"), "_")
            .trim(' ', '.', '_').take(150).ifBlank { "extra" }
        val output = when (candidate.kind) {
            MediaSidecarKind.SUBTITLE -> "$videoStem.$language.$extension"
            MediaSidecarKind.AUDIO -> "$videoStem.audio.$language.$extension"
            MediaSidecarKind.POSTER -> "poster.$extension"
            MediaSidecarKind.BACKDROP -> "fanart.$extension"
            MediaSidecarKind.NFO -> "movie.nfo"
            MediaSidecarKind.SCREENSHOT -> "$originalBase.$extension"
            MediaSidecarKind.EXTRA -> "$originalBase.$extension"
            MediaSidecarKind.OTHER, MediaSidecarKind.FOLDER -> "$originalBase.$extension"
        }
        return output.take(240)
    }
}
