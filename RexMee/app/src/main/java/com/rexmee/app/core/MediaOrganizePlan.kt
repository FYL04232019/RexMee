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
    val note: String,
    val approvedNaming: ScrapeReadyMovieName
)

object MediaOrganizePlan {
    /**
     * Prefer actual TMDB original English title; fallback is only for an
     * obviously ASCII movie title already present in the source filename.
     */
    internal fun englishTitle(
        match: com.rexmee.app.storage.ConfirmedMovieMatch,
        source: ScannedCloudItem
    ): String? = try {
        // Confirmed TMDB identity, never inferred from a mismatching release filename.
        MediaScrapeNaming.safeTitle(match.originalTitle.ifBlank { match.title })
    } catch (_: IllegalArgumentException) { null }

    private val movieYear = Regex("(?:\\((?:19|20)\\d{2}\\)|(?:19|20)\\d{2})(?=[ ._\\-]|$)")
    private val extensions = setOf("mkv", "mp4", "avi", "mov", "m4v",
        "webm", "wmv", "m2ts", "ts", "mpg", "mpeg")
    private val invalid = Regex("[\\x00-\\x1f<>:\"/\\\\|?*]")

    fun preview(source: ScannedCloudItem, tmdbTitle: String, tmdbYear: Int,
                media: ScannedArea, selectedParent: ScannedCloudItem?,
                tmdbId: Int, approvedNaming: ScrapeReadyMovieName? = null): MovieOrganizePlan? {
        if (source.area != "Library" || source.folder || source.name.length > 260 ||
            source.path.split('/').any { it.startsWith("RexMee-") }) return null
        val proposal = try {
            (approvedNaming ?: MediaScrapeNaming.propose(source.name, tmdbTitle, tmdbYear, tmdbId))
                .also {
                    MediaScrapeNaming.requireCurrent(it)
                    require(it.originalFilename == source.name && it.metadataId == tmdbId)
                }
        } catch (_: IllegalArgumentException) { return null }
        val title = proposal.folder
        val finalName = proposal.filename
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
            else "现有作品文件夹已在扫描结果中识别；仍需真正执行前重新读取",
            proposal
        )
    }
}
