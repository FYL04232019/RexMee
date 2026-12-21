package com.rexmee.app.core

import java.util.Locale
import com.rexmee.app.core.extensions.MovieOwnership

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
    private fun stem(value: String) = value.substringBeforeLast('.', value).lowercase(Locale.ROOT)
    private fun ext(value: String) = value.substringAfterLast('.', "").lowercase(Locale.ROOT)

    fun candidates(media: ScannedArea, video: ScannedCloudItem, publishingId: Int? = null): List<MediaSidecarCandidate> {
        if (!media.complete || (media.name != "Media" && !(media.name == "Library" && publishingId != null)) ||
            media.entries.count { it == video } != 1 || !MediaDirectoryRules.video(video.name))
            return emptyList()
        val siblings = media.entries.filter {
            !it.folder && it.area == video.area && it.parentFid == video.parentFid && it.fid != video.fid
        }
        val shared = siblings.any { MediaDirectoryRules.video(it.name) && stem(it.name) == stem(video.name) }
        val dedicated = if (media.name == "Library")
            MovieOwnership.libraryDedicated(media,video,requireNotNull(publishingId))
        else MovieOwnership.mediaFolder(media,video) != null
        val nfo = MovieOwnership.ownedNfo(video,siblings,dedicated,shared)
        val artwork = siblings.filter { MovieOwnership.artwork.matches(it.name) }
            .groupBy { stem(it.name) }
        return siblings.map { row ->
            val category = when {
                row == nfo -> MediaSidecarKind.NFO
                !shared && MovieOwnership.subtitleSuffix(video,row) != null -> MediaSidecarKind.SUBTITLE
                dedicated && artwork[stem(row.name)]?.singleOrNull() == row ->
                    if (stem(row.name) == "poster") MediaSidecarKind.POSTER else MediaSidecarKind.BACKDROP
                else -> MediaSidecarKind.OTHER
            }
            val selected = category != MediaSidecarKind.OTHER
            MediaSidecarCandidate(row, category, selected,
                if (selected) "与正片或专属作品目录相符" else "未确认归属，留在原位",
                selectable = selected)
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
