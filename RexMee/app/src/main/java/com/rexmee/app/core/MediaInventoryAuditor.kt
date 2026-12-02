package com.rexmee.app.core

/**
 * Bounded, GET-snapshot-only audit. A proposal is a human review hint,
 * not an executable Rename/Move or an authorization to edit published files.
 */
enum class MediaAuditLevel { REVIEW, OK }
data class MediaAuditFinding(
    val code: String,
    val path: String,
    val message: String,
    val suggestion: String? = null,
    val level: MediaAuditLevel = MediaAuditLevel.REVIEW
)
data class MediaInventoryReport(
    val complete: Boolean,
    val message: String,
    val movieRoots: List<String>,
    val seriesRoots: List<String>,
    val videoCount: Int,
    val conformingCount: Int,
    val reviewCount: Int,
    val unclassifiedCount: Int,
    val findings: List<MediaAuditFinding>,
    val omittedFindings: Int
)

object MediaInventoryAuditor {
    private const val MAX_FINDINGS = 600
    private val extras = setOf("trailer", "sample", "featurette", "behindthescenes")

    fun audit(area: ScannedArea): MediaInventoryReport {
        if (!area.complete || !area.recursive || area.name != "Media" || area.rootFid == null) {
            return MediaInventoryReport(false, "Media 扫描不完整，不能输出可信审计结论；" +
                area.message, emptyList(), emptyList(), 0, 0, 0, 0, emptyList(), 0)
        }
        val movies = MediaDirectoryRules.collectionRoots(area, MediaCollectionType.MOVIE)
        val shows = MediaDirectoryRules.collectionRoots(area, MediaCollectionType.SERIES)
        val oldMovies = MediaDirectoryRules.legacyRoots(area, MediaCollectionType.MOVIE)
        val oldShows = MediaDirectoryRules.legacyRoots(area, MediaCollectionType.SERIES)
        val byId = area.entries.associateBy { it.fid }
        val siblingNames = area.entries.groupBy { it.parentFid to it.name }
        var videoCount = 0
        var good = 0
        var review = 0
        var unknown = 0
        var dropped = 0
        val findings = ArrayList<MediaAuditFinding>()

        fun legacyUnder(path: String, type: MediaCollectionType): Boolean {
            var parent = path
            repeat(24) {
                if (MediaDirectoryRules.legacyCollectionRoot(parent, type) &&
                    !MediaDirectoryRules.collectionRoot(parent, type)) return true
                if (parent == "/Media" || parent == "") return false
                parent = MediaDirectoryRules.parentPath(parent)
            }
            return false
        }

        fun note(code: String, path: String, reason: String, proposed: String? = null) {
            review++
            if (findings.size >= MAX_FINDINGS) { dropped++; return }
            findings.add(MediaAuditFinding(code, path, reason, proposed))
        }
        for (row in area.entries) {
            if (!row.folder && !MediaDirectoryRules.video(row.name)) continue
            val parent = byId[row.parentFid]
            val parentPath = parent?.path ?: "/Media"
            if (row.folder) {
                if (oldMovies.any { it.fid == row.fid })
                    note("LEGACY_MOVIE_ROOT", row.path,
                        "旧电影分类根必须迁移至固定 /Media/Movies，不能继续作为整理目标",
                        MediaDirectoryRules.MOVIES)
                if (oldShows.any { it.fid == row.fid })
                    note("LEGACY_SERIES_ROOT", row.path,
                        "旧剧集分类根必须迁移至固定 /Media/TV Shows",
                        MediaDirectoryRules.SHOWS)
                if (siblingNames[row.parentFid to row.name].orEmpty().size > 1) {
                    note("DUPLICATE_FOLDER", row.path,
                        "同一父目录存在多个同名文件夹，禁止自动合并")
                }
                val isMovieFolder = MediaDirectoryRules.inCollectionWorkFolder(
                    row.path, MediaCollectionType.MOVIE)
                if (isMovieFolder && !MediaDirectoryRules.movieFolderName(row.name)) {
                    note("MOVIE_FOLDER", row.path,
                        "电影作品文件夹应使用英文片名和年份，例如 Title (2020)；仅供人工核对")
                }
                val insideShow = MediaDirectoryRules.seriesWorkFolder(parentPath)
                if (insideShow && MediaDirectoryRules.season(row.path) == null) {
                    note("SEASON_FOLDER", row.path,
                        "剧集季目录通常采用 Season 01 或 Specials；需人工检查")
                }
                continue
            }

            videoCount++
            val directMovies = MediaDirectoryRules.collectionRoot(
                parentPath, MediaCollectionType.MOVIE)
            val directSeries = MediaDirectoryRules.collectionRoot(
                parentPath, MediaCollectionType.SERIES)
            val movieWork = MediaDirectoryRules.movieWorkFolder(parentPath)
            val seriesWork = MediaDirectoryRules.seriesWorkFolder(parentPath)
            val season = MediaDirectoryRules.season(parentPath)
            val seriesFolder = if (parent != null) byId[parent.parentFid] else null
            val inSeason = season != null && seriesFolder != null &&
                MediaDirectoryRules.seriesWorkFolder(seriesFolder.path)
            val stem = row.name.substringBeforeLast('.')
            val isExtra = stem.lowercase(java.util.Locale.ROOT).replace("-", "")
                .replace("_", "") in extras

            when {
                siblingNames[row.parentFid to row.name].orEmpty().size > 1 ->
                    note("DUPLICATE_NAME", row.path,
                        "同一父目录存在重复名称；禁止自动覆盖")
                legacyUnder(parentPath, MediaCollectionType.MOVIE) -> {
                    val film = MediaNaming.movieIdentity(row.name)
                    val expected = film?.let { identity ->
                        val work = MediaNaming.movieFolder(identity)
                        if (MediaDirectoryRules.movieFolderName(work))
                            MediaDirectoryRules.MOVIES + "/" + work + "/" + row.name
                        else null
                    }
                    note("LEGACY_MOVIE", row.path,
                        "视频仍在旧电影树下，需核对身份后真实 Move 到 /Media/Movies", expected)
                }
                legacyUnder(parentPath, MediaCollectionType.SERIES) ->
                    note("LEGACY_SERIES", row.path,
                        "剧集仍在旧分类树下，目标为 /Media/TV Shows/作品/Season 01")
                directMovies -> {
                    val film = MediaNaming.movieIdentity(row.name)
                    val proposed = film?.let { identity ->
                        val folder = MediaNaming.movieFolder(identity)
                        if (MediaDirectoryRules.movieFolderName(folder))
                            parentPath + "/" + folder + "/" + row.name else null
                    }
                    note("FLAT_MOVIE", row.path,
                        "电影视频直接位于分类目录，建议核对独立作品文件夹", proposed)
                }
                directSeries -> note("FLAT_SERIES", row.path,
                    "剧集文件直接位于剧集分类目录，需识别作品与季集")
                movieWork -> {
                    val folder = parent!!.name
                    if (isExtra) good++
                    else if (MediaDirectoryRules.movieVideoMatchesFolder(row.name, folder)) good++
                    else note("MOVIE_FILENAME", row.path,
                        "文件名未以实际电影作品文件夹名开头；请核对版本／字幕关系")
                }
                inSeason -> {
                    val ep = MediaDirectoryRules.episode(row.name)
                    if (isExtra) good++
                    else if (ep == null) note("EPISODE_MARK", row.path,
                        "剧集文件名没有可靠的 SxxExx 季集标记")
                    else if (ep.first != season) note("EPISODE_SEASON", row.path,
                        "季目录与文件名的 Sxx 不一致")
                    else good++
                }
                seriesWork -> note("MISSING_SEASON", row.path,
                    "剧集视频直接放在作品目录，建议确认 Season 01 等季目录")
                else -> unknown++
            }
        }
        if (movies.isEmpty()) note("MISSING_STANDARD_MOVIES", "/Media",
            "不存在固定标准 /Media/Movies，应先执行真实 Create Folder",
            MediaDirectoryRules.MOVIES)
        if (shows.isEmpty()) note("MISSING_STANDARD_SHOWS", "/Media",
            "不存在固定标准 /Media/TV Shows，应先执行真实 Create Folder",
            MediaDirectoryRules.SHOWS)
        return MediaInventoryReport(true, "已基于完整 Media 快照完成只读审计",
            movies.map { it.path }, shows.map { it.path },
            videoCount, good, review, unknown, findings, dropped)
    }
}
