package com.rexmee.app.core

import android.content.Context
import com.rexmee.app.core.extensions.MovieOwnership
import com.rexmee.app.storage.MediaMovieBindingStore

/**
 * M6-89: a separate, review-only sidecar completion entry for an ALREADY
 * organized movie. It never calls the movie Move/Rename writer.
 */
internal data class ScrapeResumePreview(
    val item: MediaAutoItem,
    val existing: List<String>,
    val missing: List<String>,
    val unavailable: List<String>,
    val folderPath: String,
    val titleChoices: List<MovieTitleChoice> = emptyList(),
    val reviewedFiles: Set<ScannedCloudItem> = emptySet(),
    val retained: List<String> = emptyList()
)

internal object MediaScrapeRecovery {
    private val canonical = Regex("^(.+) \\(((?:19|20)\\d{2})\\) \\{tmdb-(\\d+)\\}$")
    private val artwork = Regex("^(poster|fanart)\\.(jpg|jpeg|png|webp)$",
        RegexOption.IGNORE_CASE)

    private fun currentMovie(area: ScannedArea,
                             chosen: ScannedCloudItem): Pair<ScannedCloudItem, ScannedCloudItem> {
        require(area.complete && area.name == "Media" && !area.rootFid.isNullOrBlank()) {
            "作品目录 GET 不完整：" + area.message
        }
        val movie = area.entries.singleOrNull {
            !it.folder && it == chosen && MediaDirectoryRules.video(it.name)
        } ?: throw IllegalStateException("正片 FID、路径、名称或大小与审核前不一致")
        val folder = area.entries.singleOrNull {
            it.folder && it.fid == movie.parentFid
        } ?: throw IllegalStateException("作品目录不存在，无法补全")
        require(MediaDirectoryRules.movieWorkFolder(folder.path) &&
            folder.path.startsWith(MediaDirectoryRules.MOVIES + "/") &&
            MediaDirectoryRules.movieVideoMatchesFolder(movie.name, folder.name)) {
            "必须选择已经整理到规范目录中的电影正片"
        }
        return movie to folder
    }

    /** GET + TMDB only. Caller must display the exact plan for manual approval. */
    fun preview(ctx: Context, chosen: ScannedCloudItem, cookie: String?,
                agent: String?, tmdbToken: String?): ScrapeResumePreview {
        LibraryResourcePolicy.guard(ctx, chosen.path)
        require(!tmdbToken.isNullOrBlank()) { "请先在设置中配置 TMDB 凭据" }
        val area = QuarkDualLibraryScanner.scanPaths("Media",
            setOf(MediaDirectoryRules.parentPath(chosen.path)), emptySet(), cookie, agent)
        val (movie, folder) = currentMovie(area, chosen)
        val identity = canonical.matchEntire(folder.name)
            ?: throw IllegalStateException("作品目录没有可核实的 TMDB 身份标签")
        val title = identity.groupValues[1]
        val year = identity.groupValues[2].toInt()
        val id = identity.groupValues[3].toInt()
        require(id > 0 && year in 1900..2099) { "目录里的作品身份无效" }
        val reviewedFiles = area.entries.filter { it.parentFid == folder.fid }
        val bundle = MovieOwnership.classify(movie, reviewedFiles, movie.name, id,
            folder.name, false)
        require(bundle.dedicated) { "当前目录有多部正片，不能确定共享资料归属" }
        val bound = MediaMovieBindingStore(ctx).read(movie)?.takeIf {
            it.tmdbId == id && it.year == year
        }
        val details = MetadataCapabilityHost.movieDetail(id, tmdbToken)
        check(details.id == id) { "TMDB 返回的身份与已审核目录不一致" }
        val siblings = area.entries.filter { !it.folder && it.parentFid == folder.fid }
            .map { it.name }
        val poster = siblings.any { artwork.matches(it) && it.startsWith("poster.", true) }
        val fanart = siblings.any { artwork.matches(it) && it.startsWith("fanart.", true) }
        val nfo = "movie.nfo" !in bundle.missing || siblings.any { it.equals("movie.nfo", true) }
        val already = listOfNotNull(if (poster) "poster" else null,
            if (fanart) "fanart" else null, if (nfo) "movie.nfo" else null)
        val missing = listOfNotNull(
            if (!poster && details.posterUrl != null) "poster" else null,
            if (!fanart && details.backdropUrl != null) "fanart" else null,
            if (!nfo) "movie.nfo" else null
        )
        val unavailable = listOfNotNull(
            if (!poster && details.posterUrl == null) "TMDB 没有封面" else null,
            if (!fanart && details.backdropUrl == null) "TMDB 没有背景图" else null
        )
        val item = MediaAutoItem(movie, title, year, id, null,
            details.originalTitle.ifBlank { title },
            selectedLocale = bound?.namingLocale ?: "original", scrape = details,
            gallery = try { MetadataCapabilityHost.movieImages(id, tmdbToken) }
                catch (_: Exception) { null })
        val choices = try { MetadataCapabilityHost.movieTitles(id,
            details.originalTitle.ifBlank { title }, tmdbToken) }
            catch (_: Exception) { emptyList() }
        return ScrapeResumePreview(item, already, missing, unavailable, folder.path, choices,
            reviewedFiles.toSet(), bundle.retained.map { it.name })
    }

    /** Only approved missing sidecars; cloud inventory and FID are rechecked. */
    fun execute(ctx: Context, approved: ScrapeResumePreview,
                cookie: String?, agent: String?,
                cancelled: () -> Boolean,
                progress: (String) -> Unit): MediaScrapeOutcome {
        val area = QuarkDualLibraryScanner.scanPaths("Media",
            setOf(approved.folderPath), emptySet(), cookie, agent, cancelled)
        val (movie, folder) = try { currentMovie(area, approved.item.source) }
            catch (e: Exception) {
                return MediaScrapeOutcome(stoppedReason =
                    "正片或目录状态已变化：" + (e.message ?: "请重新审核"))
            }
        if (movie != approved.item.source || folder.path != approved.folderPath)
            return MediaScrapeOutcome(stoppedReason = "审核时的目录身份已变化")
        if (area.entries.filter { it.parentFid == folder.fid }.toSet() != approved.reviewedFiles)
            return MediaScrapeOutcome(stoppedReason = "审核后目录内容已变化，请重新预览")
        // No source-video writer is reachable from this method.
        RexMeeDiagnostics.record("scrape-resume", "approved",
            "tmdb=" + approved.item.tmdbId)
        return MediaScrapeExecution.complete(ctx, approved.item, cookie,
            agent, null, cancelled, progress, approved.folderPath)
    }
}
