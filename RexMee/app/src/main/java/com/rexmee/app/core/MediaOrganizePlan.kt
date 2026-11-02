package com.rexmee.app.core

/**
 * Read-only movie naming and destination proposal. Not an executable Move/Rename.
 * Preserve release tags and the original extension rather than silently discarding streams.
 */
data class MovieOrganizePlan(
    val suggestedName: String,
    val suggestedFolder: String,
    val folderExistingFid: String?,
    val namingRequired: Boolean,
    val needsNewFolder: Boolean,
    val conflict: Boolean,
    val note: String
)

object MediaOrganizePlan {
    /**
     * Prefer actual TMDB original English title; fallback is only for an
     * obviously ASCII movie title already present in the source filename.
     */
    internal fun englishTitle(
        match: com.rexmee.app.storage.ConfirmedMovieMatch,
        source: ScannedCloudItem
    ): String? = listOf(match.originalTitle,
        MediaNaming.movieIdentity(source.name)?.title.orEmpty(), match.title)
        .firstOrNull { candidate ->
            candidate.isNotBlank() && candidate.all { it.code in 32..126 } &&
                candidate.any { it in 'A'..'Z' || it in 'a'..'z' } &&
                MediaNaming.safeComponent(candidate).isNotBlank()
        }

    private val movieYear = Regex("(?:\\((?:19|20)\\d{2}\\)|(?:19|20)\\d{2})(?=[ ._\\-]|$)")
    private val extensions = setOf("mkv", "mp4", "avi", "mov", "m4v",
        "webm", "wmv", "m2ts", "ts", "mpg", "mpeg")
    private val invalid = Regex("[\\x00-\\x1f<>:\"/\\\\|?*]")

    fun preview(source: ScannedCloudItem, tmdbTitle: String, tmdbYear: Int,
                media: ScannedArea, selectedParent: ScannedCloudItem?): MovieOrganizePlan? {
        if (source.area != "Library" || source.folder ||
            tmdbYear !in 1900..2099 || tmdbTitle.isBlank() ||
            // Keep the actual Media directory tree English-only.
            tmdbTitle.any { it.code !in 32..126 } ||
            tmdbTitle.none { it in 'A'..'Z' || it in 'a'..'z' } ||
            source.name.length > 260) return null
        val ext = source.name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
        if (ext !in extensions) return null
        val original = MediaNaming.movieIdentity(source.name) ?: return null
        if (MediaNaming.episodeIdentity(source.name) != null) return null
        if (original.year != tmdbYear) return null // Explicitly resolve identity mismatch first.
        val raw = source.name.substringBeforeLast('.')
        val found = movieYear.find(raw) ?: return null
        if (!found.value.contains(tmdbYear.toString())) return null
        val remainder = raw.substring(found.range.last + 1).trim(' ', '.', '-', '_')
        if (remainder.length > 100 || invalid.containsMatchIn(remainder)) return null
        val title = MediaNaming.movieFolder(MovieIdentity(tmdbTitle, tmdbYear))
        if (MediaNaming.safeComponent(tmdbTitle).isBlank()) return null
        // Keep original release/codec/audio/source tags; never fabricate technical metadata.
        val suggested = title + if (remainder.isBlank()) "" else "." + remainder
        val finalName = suggested + "." + ext
        if (finalName.length > 220 || finalName == "." + ext) return null
        val parentValid = selectedParent != null && selectedParent.area == "Media" &&
            selectedParent.folder && media.complete &&
            MediaDirectoryRules.collectionRoot(
                selectedParent.path, MediaCollectionType.MOVIE)
        val expectedFolder = if (parentValid) selectedParent!!.path + "/" + title else title
        val child = if (parentValid)
            media.entries.filter {
                it.parentFid == selectedParent!!.fid && it.name == title
            }
        else emptyList()
        val existing = child.singleOrNull { it.folder }
        val nameConflict = child.size > 1 || child.any { !it.folder } ||
            (existing != null && media.entries.any {
                it.parentFid == existing.fid && it.name == finalName
            })
        return MovieOrganizePlan(
            finalName, expectedFolder, existing?.fid,
            source.name != finalName, parentValid && existing == null,
            nameConflict,
            if (!parentValid) "尚未选择已核实的 Media 目标父目录；仅展示文件名与建议目录"
            else if (nameConflict) "存在同名目标或目录冲突；不允许自动覆盖"
            else if (existing == null) "目标作品文件夹不存在；需明确确认一次 Create Folder，完成后重扫"
            else "现有作品文件夹已在扫描结果中识别；仍需真正执行前重新读取"
        )
    }
}
