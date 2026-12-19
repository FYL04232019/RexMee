package com.rexmee.app.core

import android.content.Context
import com.rexmee.app.core.extensions.MovieOwnership
import com.rexmee.app.core.extensions.FilenameAnalysis
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Bounded movie-only batch orchestration over the existing verified one-write engine.
 * Preview is GET-only. No implicit writes: run() is called only after a single
 * explicit approval of the complete preview. No automatic retry of a failed POST.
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
    val candidates: List<DiscoveryTitle>
)
internal data class MediaAutoPreview(
    val items: List<MediaAutoItem>,
    val skipped: List<String>,
    val inspected: Int,
    val truncated: Boolean,
    val reviews: List<MediaAutoReview> = emptyList(),
    val publication: com.rexmee.app.core.extensions.PublicationReview? = null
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
    // No arbitrary work-count business limit.
    private const val MAX_STEPS_PER_MOVIE = 4 // mkdir root -> work -> move -> rename

    /** Derived from the first verified cloud plan; absent operations do not count. */
    private fun remainingWrites(first: MediaMaintainStep, file: ScannedCloudItem): Int {
        val rename = if (file.name != first.filename) 1 else 0
        return when (first.operation) {
            "mkdir_root" -> 3 + rename
            "mkdir_work" -> 2 + rename
            "move" -> 1 + rename
            "rename" -> 1
            null -> 0
            else -> 0
        }
    }
    private val busy = AtomicBoolean(false)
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
                                    selectedResources: List<ScannedCloudItem>?): List<ScannedCloudItem> {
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
        return selected.filter { !it.folder && MediaDirectoryRules.video(it.name) }
            .sortedBy { it.path.lowercase(Locale.ROOT) }
    }

    fun preview(
        ctx: Context,
        media: ScannedArea,
        tmdbToken: String?,
        cancelled: () -> Boolean,
        progress: (String) -> Unit,
        selectedResources: List<ScannedCloudItem>? = null,
        filenameAnalysis: (String) -> FilenameAnalysis? = { null },
        sourceMovie: (ScannedCloudItem) -> MediaAutoItem? = { null }
    ): MediaAutoPreview {
        val publishing = media.name == "Library" && selectedResources?.size == 1 &&
            !selectedResources.single().folder
        require((media.name == "Media" || publishing) && media.complete && media.rootFid != null &&
            (selectedResources != null || media.recursive)) {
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
            val identified = try { sourceMovie(file) } catch (e: Exception) {
                skipped.add(file.path + "：" + (e.message ?: "作品身份无法确认"))
                continue
            }
            if (identified != null) {
                choices.add(identified)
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

    /**
     * Requires prior explicit batch approval. Every step is prepared against a
     * fresh operation-scoped GET; executeMovie itself revalidates the involved directories and
     * verifies the single write before we may continue.
     */
    fun run(
        ctx: Context,
        preview: MediaAutoPreview,
        cookie: String?,
        agent: String?,
        cancelled: () -> Boolean,
        objectProgress: ((MediaAutoObjectProgress) -> Unit)? = null,
        progress: (String) -> Unit,
        tmdbToken: String? = null
    ): MediaAutoOutcome {
        if (!busy.compareAndSet(false, true))
            return MediaAutoOutcome(0, 0, 0, true, "已有自动整理正在执行")
        var finished = 0
        var unchanged = 0
        var writes = 0
        val missingScrape = mutableListOf<String>()
        val reportLines = mutableListOf<String>()
        fun reported(f: Int, u: Int, w: Int, stopped: Boolean, message: String) =
            MediaAutoOutcome(f, u, w, stopped, message, reportLines.toList())
        try {
            if (preview.items.isEmpty())
                return reported(0, 0, 0, false, "没有符合自动整理条件的电影")
            for ((index, item) in preview.items.withIndex()) {
                reportLines.add("《" + item.title + "》（" + item.year + "）")
                val naming = item.approvedNaming ?: return reported(finished, unchanged, writes,
                    true, "缺少已审核的插件命名目标")
                MediaScrapeNaming.requireCurrent(naming)
                if (cancelled()) return reported(finished, unchanged, writes,
                    true, "已停止；未继续提交下一项写入")
                var completedThisFile = false
                var plannedWrites: Int? = null
                var verifiedWrites = 0
                fun emit(operation: String? = null, complete: Boolean = false) {
                    objectProgress?.invoke(MediaAutoObjectProgress(
                        index + 1, preview.items.size, operation,
                        verifiedWrites, plannedWrites, complete))
                }
                emit()
                for (stepNo in 0..MAX_STEPS_PER_MOVIE) {
                    if (cancelled()) return reported(finished, unchanged, writes,
                        true, "已停止；当前操作核验结果保留")
                    progress("自动整理 " + (index + 1) + "/" + preview.items.size +
                        " · 第 " + (stepNo + 1) + " 步：" + item.source.name)
                    emit()
                    val area = QuarkMediaMaintainer.movieArea(item.source,
                        cookie, agent, cancelled, approvedNaming = naming)
                    if (!area.complete || area.rootFid == null)
                        return reported(finished, unchanged, writes, true,
                            "电影涉及目录读取失败：" + area.message)
                    val file = area.entries.singleOrNull {
                        !it.folder && it.fid == item.source.fid &&
                            it.size == item.source.size && it.area == "Media"
                    } ?: return reported(finished, unchanged, writes, true,
                        "文件 FID 或大小变化，自动整理停止：" + item.source.path)
                    if (stepNo == 0) {
                        // Recheck the reviewed source before the first write.
                        if (file != item.source) return reported(
                            finished, unchanged, writes, true, "预览后文件位置发生变化，已停止")
                        if (item.candidate != null) {
                            if (item.candidate.id != item.tmdbId ||
                                item.candidate.year != item.year.toString() ||
                                MediaScrapeNaming.safeTitle(
                                    item.candidate.originalTitle.ifBlank {
                                        item.candidate.title
                                    }) != MediaScrapeNaming.safeTitle(item.originalTitle))
                                return reported(finished, unchanged, writes,
                                    true, "预览的 TMDB 身份已变化，禁止自动写入")
                        }
                        if (naming.metadataId != item.tmdbId || naming.originalFilename != file.name ||
                            naming.folder != "${item.title} (${item.year}) {tmdb-${item.tmdbId}}")
                            return reported(finished, unchanged, writes, true, "审核身份与命名不一致")
                    }
                    val step = try {
                        QuarkMediaMaintainer.prepare(ctx, area, file, item.title, item.year, naming)
                    } catch (e: Exception) {
                        return reported(finished, unchanged, writes, true,
                            "计划被阻止：" + ((e as? MediaMaintainBlocked)?.reason
                                ?: e.message ?: "操作环境已变化"))
                    }
                    if (plannedWrites == null) plannedWrites = remainingWrites(step, file)
                    if (step.operation == null) {
                        if (stepNo == 0) unchanged++ else finished++
                        completedThisFile = true
                        emit(complete = true)
                        reportLines.add(if (stepNo == 0)
                            "正片：原本已整理好，没有重复移动或改名"
                            else "正片：已整理并完成云端核验")
                        progress("正片核验完成：" + item.source.name + "；继续处理配套与刮削资料")
                        break
                    }
                    if (stepNo == MAX_STEPS_PER_MOVIE) break
                    if (cancelled()) return reported(finished, unchanged, writes,
                        true, "已停止，下一步尚未写入")
                    emit(operation = step.operation)
                    // One existing guarded writer, NEVER a new ad-hoc POST.
                    val outcome = QuarkMediaMaintainer.executeMovie(ctx, area, file,
                        item.title, item.year, true, cookie, agent, naming)
                    if (!outcome.verified) return reported(
                        finished, unchanged, writes, true,
                        "当前一步未核实，已停止：" + outcome.message)
                    writes++
                    verifiedWrites++
                    emit(operation = step.operation)
                }
                if (!completedThisFile) return reported(finished,
                    unchanged, writes, true, "正片超过最多四步，已停止核对")
                // The already-approved companions are a single logical resource group.
                // Reuse the same proven one-write engine and GET verification per file.
                if (item.companions.isEmpty())
                    reportLines.add("配套文件：本次没有勾选（未改动）")
                for (companion in item.companions) {
                    if (companion.source.parentFid != item.source.parentFid ||
                        MediaDirectoryRules.parentPath(companion.source.path) != MediaDirectoryRules.parentPath(item.source.path))
                        return reported(finished, unchanged, writes, true, "配套文件不在审核的正片目录")
                    progress("核验配套文件：" + companion.source.name)
                    var completedCompanion = false
                    var changedCompanion = false
                    for (partStep in 0..2) {
                        if (cancelled()) return reported(finished,
                            unchanged, writes, true, "整组整理已暂停，已完成操作可重新核对")
                        val area = QuarkMediaMaintainer.movieArea(item.source,
                            cookie, agent, cancelled, companion.source, naming)
                        if (!area.complete || area.rootFid == null)
                            return reported(finished, unchanged, writes, true,
                                "配套文件涉及目录读取失败：" + area.message)
                        val owner = area.entries.singleOrNull {
                            it.fid == item.source.fid && it.size == item.source.size && !it.folder
                        } ?: return reported(finished, unchanged, writes, true,
                            "正片身份变化，请重新审核整组")
                        val sidecar = area.entries.singleOrNull {
                            it.fid == companion.source.fid &&
                                it.size == companion.source.size && !it.folder
                        } ?: return reported(finished, unchanged, writes, true,
                            "配套文件身份变化，请重新审核整组")
                        if (partStep == 0 && sidecar != companion.source)
                            return reported(finished, unchanged, writes, true,
                                "配套文件与审核时的路径不同，请重新审核：" + sidecar.name)
                        val step = try {
                            QuarkMediaMaintainer.prepareCompanion(ctx, area, owner,
                                sidecar, companion.targetName, item.title, item.year, naming)
                        } catch (e: Exception) {
                            return reported(finished, unchanged, writes, true,
                                "配套文件核对失败：" + (e.message ?: "请重新审核"))
                        }
                        if (step.operation == null) {
                            completedCompanion = true
                            progress("配套文件核验完成：" + sidecar.name)
                            break
                        }
                        if (partStep == 2) break
                        progress("整理配套：" + sidecar.name + " · " + step.operation)
                        val outcome = QuarkMediaMaintainer.executeCompanion(ctx, area,
                            owner, sidecar, companion.targetName, item.title, item.year,
                            true, cookie, agent, naming)
                        if (!outcome.verified) return reported(finished,
                            unchanged, writes, true, "配套文件操作未核实：" + outcome.message)
                        writes++
                        changedCompanion = true
                    }
                    if (!completedCompanion) return reported(finished,
                        unchanged, writes, true, "配套文件整理未完成，请重新扫描核对")
                    reportLines.add("配套 " + companion.source.name + "：" +
                        (if (changedCompanion) "已整理并核验" else "原本已就绪"))
                }
                progress("开始刮削补全：" + item.source.name)
                MediaScrapeNaming.requireCurrent(naming)
                val scrapeResult = MediaScrapeExecution.complete(ctx, item,
                    cookie, agent, tmdbToken, cancelled, progress,
                    MediaDirectoryRules.MOVIES + "/" + naming.folder)
                writes += scrapeResult.verifiedWrites
                missingScrape.addAll(scrapeResult.missing)
                reportLines.addAll(scrapeResult.assetResults)
                if (scrapeResult.stoppedReason != null)
                    return reported(finished, unchanged, writes, true,
                        scrapeResult.stoppedReason)
                progress("本组刮削处理完成：" + item.source.name)
            }
            return reported(finished, unchanged, writes, false,
                "确认作品的正片、已勾选配套文件及可获取的刮削资料已执行。\n" +
                    missingScrape.take(20).joinToString("\n"))
        } catch (e: Exception) {
            return reported(finished, unchanged, writes, true,
                "自动整理已停止：" + (e.message ?: "网络或本机状态异常"))
        } finally {
            busy.set(false)
        }
    }
}
