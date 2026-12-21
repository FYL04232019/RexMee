package com.rexmee.app.core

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
    val candidatePolicy: MovieCandidatePolicy,
    val manualPolicy: MovieManualSearchPolicy? = null
)
internal data class MediaAutoPreview(
    val items: List<MediaAutoItem>,
    val skipped: List<String>,
    val inspected: Int,
    val truncated: Boolean,
    val reviews: List<MediaAutoReview> = emptyList(),
    val publication: com.rexmee.app.core.extensions.PublicationReview? = null,
    val organizePreviewHash: String? = null,
    val transferRecognitionHash: String? = null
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

}
