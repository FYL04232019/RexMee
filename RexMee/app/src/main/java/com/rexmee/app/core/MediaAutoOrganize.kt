package com.rexmee.app.core

import android.content.Context
import com.rexmee.app.core.extensions.MovieOwnership
import com.rexmee.app.core.extensions.FilenameAnalysis
import java.util.Locale

/**
 * Movie-only metadata preview. Confirmed execution belongs to WorkSession.
 */
internal data class MediaAutoItem(
    val source: ScannedCloudItem,
    val title: String,
    val year: Int,
    val tmdbId: Int,
    val candidate: DiscoveryTitle?,
    val originalTitle: String,
    val selectedLocale: String = "original",
    val companions: List<MediaCompanionSelection> = emptyList(),
    val scrape: TmdbMovieMetadata? = null,
    val gallery: TmdbArtworkGallery? = null,
    val selectedPosterUrl: String? = null,
    val selectedBackdropUrl: String? = null,
    val approvedNaming: ScrapeReadyMovieName? = null
)
internal data class MediaAutoReview(
    val source: ScannedCloudItem,
    val hints: AutoMovieSearchHints?,
    val candidates: List<DiscoveryTitle>,
    val candidatePolicy: MovieCandidatePolicy? = null
)
internal data class MediaAutoPreview(
    val items: List<MediaAutoItem>,
    val skipped: List<String>,
    val inspected: Int,
    val truncated: Boolean,
    val reviews: List<MediaAutoReview> = emptyList(),
    val publication: com.rexmee.app.core.extensions.PublicationReview? = null,
    val organizePreviewHash: String? = null
)
internal data class MediaAutoOutcome(
    val finished: Int,
    val unchanged: Int,
    val writes: Int,
    val stopped: Boolean,
    val message: String,
    val reportLines: List<String> = emptyList(),
    val needsReview: Boolean = false, val uncertain: Boolean = false,
    val organizeCompletion: com.rexmee.app.core.extensions.OrganizeCompletion? = null
)

internal data class MediaAutoObjectProgress(
    val current: Int,
    val total: Int,
    val operation: String?,
    val verifiedWrites: Int,
    val plannedWrites: Int?,
    val completed: Boolean = false
)

internal object MediaAutoOrganize {
    internal fun eligibleFile(file: ScannedCloudItem): Boolean =
        file.area == "Media" && !file.folder && file.size != null &&
            file.size >= 0 && file.path.startsWith("/Media/") &&
            !file.path.split('/').any { it.startsWith("RexMee-") } &&
            MediaDirectoryRules.video(file.name) &&
            MediaNaming.episodeIdentity(file.name) == null

    /**
     * A scoped scan includes ancestor listings for navigation. Those siblings are
     * not selected. Walk only exact selected FIDs and their verified child chains.
     */
    internal fun selectedVideoFiles(media: ScannedArea,
                                    selectedResources: List<ScannedCloudItem>?,
                                    video: (String) -> Boolean = MediaDirectoryRules::video): List<ScannedCloudItem> {
        require(media.complete && media.rootFid != null)
        val entries = media.entries
        require(entries.map { it.fid }.distinct().size == entries.size) { "扫描存在重复 FID" }
        val selected = if (selectedResources == null) {
            require(media.recursive) { "必须完整读取本次整理范围" }
            entries
        } else {
            require(selectedResources.isNotEmpty()) { "尚未选择资源" }
            require(selectedResources.all { media.readable(it) }) {
                "选中资源与当前完整扫描不一致，禁止扩大整理范围"
            }
            require(selectedResources.map { it.fid }.distinct().size == selectedResources.size) {
                "选中资源包含重复 FID"
            }
            val children = entries.groupBy { it.parentFid }
            val visited = linkedMapOf<String, ScannedCloudItem>()
            val pending = java.util.ArrayDeque(selectedResources)
            while (pending.isNotEmpty()) {
                val item = pending.removeFirst()
                if (visited.putIfAbsent(item.fid, item) != null) continue
                if (item.folder) {
                    require(media.recursive || item.path in media.listedPaths) {
                        "选中目录读取不完整：" + item.path
                    }
                    for (child in children[item.fid].orEmpty()) {
                        // This parent's complete listing and unique FIDs were proved above.
                        require(child.area == media.name &&
                            MediaDirectoryRules.parentPath(child.path) == item.path) { "选中目录祖先身份不一致：" + child.path }
                        pending.add(child)
                    }
                }
            }
            visited.values.toList()
        }
        return selected.filter { !it.folder && video(it.name) }
            .sortedBy { it.path.lowercase(Locale.ROOT) }
    }

    /** Compatibility path only: existing publication / return review. */
    fun previewLegacy(
        ctx: Context,
        media: ScannedArea,
        tmdbToken: String?,
        cancelled: () -> Boolean,
        progress: (String) -> Unit,
        selectedResources: List<ScannedCloudItem>? = null,
        filenameAnalysis: (String) -> FilenameAnalysis? = { null },
        action: com.rexmee.app.core.extensions.WorkTransfer.Action
    ): MediaAutoPreview {
        // Both remaining callers are explicit single-file publication/return reviews.
        val publishing = action == com.rexmee.app.core.extensions.WorkTransfer.Action.PUBLISH
        require((publishing && media.name == "Library" ||
            action == com.rexmee.app.core.extensions.WorkTransfer.Action.RETURN && media.name == "Media") &&
            selectedResources?.singleOrNull()?.folder == false) { "旧识别入口仅用于单项流转审核" }
        require((media.name == "Media" || publishing) && media.complete && media.rootFid != null) {
            "必须完整读取本次整理范围"
        }
        val all = selectedVideoFiles(media, selectedResources)
        val limited = all
        val choices = mutableListOf<MediaAutoItem>()
        val reviews = mutableListOf<MediaAutoReview>()
        val skipped = mutableListOf<String>()
        for ((index, file) in limited.withIndex()) {
            if (cancelled()) break
            progress("准备整理计划 " + (index + 1) + "/" + limited.size + "：" + file.name)
            if (!publishing) {
                val blocked = LibraryResourcePolicy.publicationBlockReason(ctx, file)
                if (blocked != null) {
                    skipped.add(file.path + "：" + blocked)
                    continue
                }
            }
            if (publishing) {
                require(file.area == "Library" && media.readable(file) && file.path.startsWith("/Library/") &&
                    file.size != null && file.size >= 0 && file.path.split('/').none { it.startsWith("RexMee-") })
                LibraryResourcePolicy.inspect(ctx, file) // Read-only review also accepts marked sources.
            } else if (!eligibleFile(file)) {
                skipped.add(file.path + "：非安全单部电影，需人工处理")
                continue
            }
            try {
                val parsed = filenameAnalysis(file.name)?.let(MediaAutoMovieQuery::fromPlugin)
                val hints = if (parsed == null || parsed.primaryTitle.contains("][")) {
                    MovieOwnership.workTitle(media,file)?.let { filenameAnalysis(it + ".mkv") }
                        ?.let(MediaAutoMovieQuery::fromPlugin) ?: parsed
                } else parsed
                val byId = LinkedHashMap<Int, DiscoveryTitle>()
                if (hints != null && !tmdbToken.isNullOrBlank()) {
                    for (query in hints.queries) {
                        if (cancelled()) break
                        try {
                            for (movie in MetadataCapabilityHost.searchMovie(
                                    MovieIdentity(query, hints.year), tmdbToken)) {
                                if (movie.id > 0 && movie.mediaType == "movie")
                                    byId.putIfAbsent(movie.id, movie)
                            }
                        } catch (_: Exception) {
                            // Keep valid results from other terms and allow in-dialog retry.
                        }
                    }
                }
                if (cancelled()) break
                val candidates = if (hints != null) MediaAutoMovieQuery.rank(byId.values, hints)
                    else emptyList()
                reviews.add(MediaAutoReview(file, hints, candidates))
            } catch (e: Exception) { skipped.add(file.path + "：无法识别作品") }
        }
        if (selectedResources != null) {
            for (item in selectedResources.filter {
                !it.folder && !MediaDirectoryRules.video(it.name)
            }) skipped.add(item.path + "：不是受支持的视频文件")
            if (all.isEmpty())
                skipped.add("选中范围内没有可整理的电影视频")
        }
        return MediaAutoPreview(choices, skipped, limited.size, false, reviews)
    }

}
