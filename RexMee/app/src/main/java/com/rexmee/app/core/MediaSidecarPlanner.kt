package com.rexmee.app.core

import java.util.Locale
import com.rexmee.app.core.extensions.MovieOwnership
import com.rexmee.app.core.extensions.WorkBusinessPolicy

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
    val selectable: Boolean = true,
    val ruleHash: String? = null
)
internal data class MediaCompanionSelection(
    val source: ScannedCloudItem, val targetName: String, val kind: MediaSidecarKind
)

/** Source files are never discarded or guessed to be another movie. */
internal class MediaSidecarPlanner(private val ownership: MovieOwnership,
    private val rules: WorkBusinessPolicy.Companions, private val hash: String) {
    private fun stem(value: String) = value.substringBeforeLast('.', value).lowercase(Locale.ROOT)
    private fun ext(value: String) = value.substringAfterLast('.', "").lowercase(Locale.ROOT)

    fun candidates(media: ScannedArea, video: ScannedCloudItem, publishingId: Int? = null): List<MediaSidecarCandidate> {
        if (!media.complete || (media.name !in rules.candidateAreas || media.name == "Library" && rules.libraryRequiresIdentity && publishingId == null) ||
            media.entries.count { it == video } != 1 || !ownership.video(video.name))
            return emptyList()
        val siblings = media.entries.filter {
            !it.folder && it.area == video.area && it.parentFid == video.parentFid && it.fid != video.fid
        }
        val shared = siblings.any { ownership.video(it.name) && stem(it.name) == stem(video.name) }
        val dedicated = if (media.name == "Library" && publishingId != null)
            ownership.libraryDedicated(media,video,publishingId)
        else ownership.mediaFolder(media,video) != null
        val nfo = ownership.ownedNfo(video,siblings,dedicated,shared)
        val artwork = siblings.filter { ownership.artwork.matches(it.name) }
            .groupBy { stem(it.name) }
        return siblings.map { row ->
            val category = rules.priority.firstNotNullOf { mode ->
                when (mode) {
                    "NFO" -> MediaSidecarKind.NFO.takeIf { row == nfo }
                    "SUBTITLE" -> MediaSidecarKind.SUBTITLE.takeIf { !shared && ownership.subtitleSuffix(video,row) != null }
                    "ARTWORK" -> rules.artworkKinds[stem(row.name)].takeIf {
                        dedicated && artwork[stem(row.name)]?.singleOrNull() == row
                    }
                    "OTHER" -> MediaSidecarKind.OTHER
                    else -> error("配套类型不受支持")
                }
            }
            val selected = category != MediaSidecarKind.OTHER
            MediaSidecarCandidate(row, category, selected,
                if (selected) "与正片或专属作品目录相符" else "未确认归属，留在原位",
                selectable = selected, ruleHash = hash)
        }.sortedWith(compareBy<MediaSidecarCandidate> { rules.order.indexOf(it.kind) }
            .thenBy { it.source.name.lowercase(Locale.ROOT) })
    }

    /** Standard same-stem subtitle/audio names and Kodi/Jellyfin artwork/NFO convention. */
    fun targetName(videoFilename: String, candidate: MediaSidecarCandidate): String {
        val source = candidate.source.name
        val extension = ext(source)
        val videoStem = videoFilename.substringBeforeLast('.', videoFilename)
        val old = stem(source)
        val tags = rules.language.findAll(old).map { it.value.lowercase(Locale.ROOT).replace('_', '-') }
            .distinct().take(rules.maxTags).toList()
        val language = tags.joinToString(".").ifBlank { rules.defaultLanguage }
        val originalBase = source.substringBeforeLast('.', source)
            .replace(rules.sanitizeBase, "_")
            .trim(' ', '.', '_').take(rules.maxBase).ifBlank { rules.defaultBase }
        val values = mapOf("videoStem" to videoStem, "language" to language,
            "extension" to extension, "originalBase" to originalBase)
        require(candidate.ruleHash == null || candidate.ruleHash == hash) { "配套规则已变化，请重新审核" }
        return Regex("\\{(videoStem|language|extension|originalBase)\\}")
            .replace(rules.templates.getValue(candidate.kind)) { values.getValue(it.groupValues[1]) }
            .take(rules.maxName)

    }
}
