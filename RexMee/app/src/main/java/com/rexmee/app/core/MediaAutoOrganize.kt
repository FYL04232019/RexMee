package com.rexmee.app.core

import android.content.Context
import com.rexmee.app.core.extensions.MovieOwnership
import com.rexmee.app.core.extensions.FilenameAnalysis
import com.rexmee.app.storage.MediaMovieBindingStore
import com.rexmee.app.storage.MediaMovieMatch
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
    val needsReview: Boolean = false, val uncertain: Boolean = false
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
        val bindings = MediaMovieBindingStore(ctx)
        // Null selects the complete, explicitly scanned Media library.
        // Non-null means ONLY the exact user-selected files/folder descendants.
        if (selectedResources != null) {
            require(selectedResources.isNotEmpty()) { "尚未选择资源" }
            require(selectedResources.all { picked ->
                picked.area == media.name &&
                    media.entries.count { it == picked } == 1
            }) { "选中资源与当前完整扫描不一致，禁止扩大整理范围" }
            require(selectedResources.map { it.fid }.distinct().size ==
                selectedResources.size) { "选中资源包含重复 FID" }
        }
        val all = media.entries.filter { file ->
            !file.folder && MediaDirectoryRules.video(file.name) &&
                (selectedResources == null || selectedResources.any { picked ->
                    if (picked.folder)
                        file.parentFid == picked.fid && file.path.startsWith(picked.path + "/")
                    else file == picked
                })
        }.sortedBy { it.path.lowercase(Locale.ROOT) }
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
            val identified = sourceMovie(file)
            if (identified != null) {
                choices.add(identified)
                continue
            }
            // Companion inventory is descriptive, never a TMDB matching precondition.
            val bound: MediaMovieMatch? = bindings.read(file) ?: if (!publishing) null else
                com.rexmee.app.storage.LibraryMovieBindingStore(ctx).read(file)?.let {
                    MediaMovieMatch(it.id, it.title, it.originalTitle, it.year.toInt(),
                        it.originalTitle.ifBlank { it.title }, "original")
                }
            // Stale stored identity is reviewed again by the original TMDB selector.
            if (bound == null) {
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
                continue
            }
            // An existing user-approved FID/ID binding is not silently replaced
            // by another scored candidate.
            val candidate: DiscoveryTitle? = null
            val originalTitle = bound.originalTitle.ifBlank { bound.title }
            val title = if (bound.namingLocale.startsWith("alt-")) originalTitle
                else bound.namingTitle
            val selectedLocale = when {
                bound.namingLocale.startsWith("alt-") -> "original"
                bound.namingLocale.startsWith("en-") -> "en"
                else -> bound.namingLocale
            }
            val year = bound.year
            val tmdbId = bound.tmdbId
            try {
                val canonical = MediaScrapeNaming.safeTitle(title)
                choices.add(MediaAutoItem(file, canonical, year, tmdbId, candidate,
                    originalTitle, selectedLocale))
            } catch (e: Exception) {
                skipped.add(file.path + "：命名或目标路径不安全（" +
                    ((e as? MediaMaintainBlocked)?.reason ?: e.message ?: "无法规划") + "）")
            }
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
            val bindings = MediaMovieBindingStore(ctx)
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
                        // Preview snapshot must still name the same source before
                        // establishing an identity binding.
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
                            val previous = bindings.read(file)
                            if (previous != null &&
                                (previous.tmdbId != item.tmdbId || previous.year != item.year))
                                return reported(finished, unchanged, writes,
                                    true, "现有 TMDB 绑定与预览不一致，停止")
                            if (previous == null) {
                                // Re-review is permitted when the same FID/size
                                // has an obsolete local path binding.
                                if (bindings.hasStoredIdentity(file.fid)) {
                                    if (!bindings.replaceAfterReview(file, item.candidate,
                                            item.title, item.selectedLocale))
                                        return reported(finished, unchanged, writes,
                                            true, "原绑定文件身份无法核实，需核对云端 FID")
                                } else {
                                    bindings.save(file, item.candidate,
                                        item.title, item.selectedLocale)
                                }
                            }
                        }
                        val current = bindings.read(file)
                        if (current == null || current.tmdbId != item.tmdbId ||
                            current.year != item.year)
                            return reported(finished, unchanged, writes, true,
                                "TMDB 绑定未核实，停止")
                        if (current.namingTitle != item.title ||
                            current.namingLocale != item.selectedLocale) {
                            if (!bindings.chooseNaming(file, item.tmdbId, item.year,
                                    item.title, item.selectedLocale))
                                return reported(finished, unchanged, writes, true,
                                    "片名选择保存失败，停止")
                        }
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
