package com.rexmee.app.core

import android.content.Context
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
    val selectedLocale: String = "original"
)
internal data class MediaAutoPreview(
    val items: List<MediaAutoItem>,
    val skipped: List<String>,
    val inspected: Int,
    val truncated: Boolean
)
internal data class MediaAutoOutcome(
    val finished: Int,
    val unchanged: Int,
    val writes: Int,
    val stopped: Boolean,
    val message: String
)

internal object MediaAutoOrganize {
    private const val MAX_MOVIES = 24
    private const val MAX_STEPS_PER_MOVIE = 4 // mkdir root -> work -> move -> rename
    private val busy = AtomicBoolean(false)
    private val punctuation = Regex("[^\\p{L}\\p{N}]")

    private fun normalized(value: String): String =
        punctuation.replace(value.lowercase(Locale.ROOT), "")

    /** Exact unique title AND exact year; never silently choose a fuzzy first result. */
    internal fun exactCandidate(
        hints: AutoMovieSearchHints, found: List<DiscoveryTitle>
    ): DiscoveryTitle? {
        val titles = hints.queries.map(::normalized).filter { it.isNotBlank() }.toSet()
        val eligible = found.filter { movie ->
            movie.mediaType == "movie" && movie.id > 0 &&
                movie.year == hints.year.toString() &&
                (normalized(movie.title) in titles ||
                    normalized(movie.originalTitle) in titles)
        }.distinctBy { it.id }
        return eligible.singleOrNull()
    }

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
        selectedResources: List<ScannedCloudItem>? = null
    ): MediaAutoPreview {
        require(media.name == "Media" && media.complete && media.rootFid != null) {
            "必须先完成 Media 全量只读扫描"
        }
        val bindings = MediaMovieBindingStore(ctx)
        // Null preserves the existing M6-34 all-Media preview unchanged.
        // Non-null means ONLY the exact user-selected files/folder descendants.
        if (selectedResources != null) {
            require(selectedResources.isNotEmpty()) { "尚未选择资源" }
            require(selectedResources.all { picked ->
                picked.area == "Media" &&
                    media.entries.count { it == picked } == 1
            }) { "选中资源与当前完整扫描不一致，禁止扩大整理范围" }
            require(selectedResources.map { it.fid }.distinct().size ==
                selectedResources.size) { "选中资源包含重复 FID" }
        }
        val all = media.entries.filter { file ->
            !file.folder && MediaDirectoryRules.video(file.name) &&
                (selectedResources == null || selectedResources.any { picked ->
                    if (picked.folder)
                        file.path.startsWith(picked.path + "/")
                    else file == picked
                })
        }.sortedBy { it.path.lowercase(Locale.ROOT) }
        val limited = all.take(MAX_MOVIES)
        val choices = mutableListOf<MediaAutoItem>()
        val skipped = mutableListOf<String>()
        for ((index, file) in limited.withIndex()) {
            if (cancelled()) break
            progress("准备整理计划 " + (index + 1) + "/" + limited.size + "：" + file.name)
            if (!eligibleFile(file)) {
                skipped.add(file.path + "：非安全单部电影，需人工处理")
                continue
            }
            val companions = MediaCompanionInspector.inspect(media, file)
            if (!companions.safeForSingleVideoWrite) {
                skipped.add(file.path + "：" + companions.reason.orEmpty())
                continue
            }
            val bound: MediaMovieMatch? = bindings.read(file)
            if (bound == null && bindings.hasStoredIdentity(file.fid)) {
                skipped.add(file.path + "：已有 TMDB 绑定与当前文件不一致，禁止自动覆盖")
                continue
            }
            val candidate: DiscoveryTitle?
            val title: String
            val originalTitle: String
            val selectedLocale: String
            val year: Int
            val tmdbId: Int
            if (bound != null) {
                candidate = null
                originalTitle = bound.originalTitle.ifBlank { bound.title }
                title = if (bound.namingLocale.startsWith("alt-")) originalTitle
                    else bound.namingTitle
                selectedLocale = when {
                    bound.namingLocale.startsWith("alt-") -> "original"
                    bound.namingLocale.startsWith("en-") -> "en"
                    else -> bound.namingLocale
                }
                year = bound.year
                tmdbId = bound.tmdbId
            } else {
                val hints = MediaAutoMovieQuery.infer(file.name,
                    MediaDirectoryRules.parentPath(file.path))
                if (hints == null) {
                    skipped.add(file.path + "：不能可靠解析电影名称与年份")
                    continue
                }
                if (tmdbToken.isNullOrBlank()) {
                    skipped.add(file.path + "：未配置 TMDB，无法自动确认作品")
                    continue
                }
                val found = try {
                    hints.queries.take(2).flatMap { query ->
                        if (cancelled()) emptyList() else
                            TmdbMovieLookup.search(MovieIdentity(query, hints.year), tmdbToken)
                    }
                } catch (_: Exception) {
                    skipped.add(file.path + "：TMDB 搜索失败，未自动猜测")
                    continue
                }
                candidate = exactCandidate(hints, found)
                if (candidate == null) {
                    skipped.add(file.path + "：TMDB 片名与年份不是严格唯一匹配")
                    continue
                }
                originalTitle = candidate.originalTitle.ifBlank { candidate.title }
                title = originalTitle
                selectedLocale = "original"
                year = candidate.year.toInt()
                tmdbId = candidate.id
            }
            try {
                val canonical = MediaScrapeNaming.safeTitle(title)
                val naming = MediaScrapeNaming.propose(file.name, canonical, year, tmdbId)
                // Already in the exact canonical destination? No write needed.
                if (file.path == MediaDirectoryRules.MOVIES + "/" +
                    naming.folder + "/" + naming.filename) {
                    skipped.add(file.path + "：已符合标准")
                    continue
                }
                // For a known binding, check the complete existing step planner as well.
                if (bound != null && bound.namingTitle == canonical &&
                    QuarkMediaMaintainer.prepare(ctx, media, file, canonical, year)
                        .operation == null) {
                    skipped.add(file.path + "：已符合标准")
                    continue
                }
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
        if (all.size > MAX_MOVIES)
            skipped.add("本次最多规划 " + MAX_MOVIES + " 个视频，其余资源本次未处理")
        return MediaAutoPreview(choices, skipped, limited.size, all.size > MAX_MOVIES)
    }

    /**
     * Requires prior explicit batch approval. Every step is prepared against a
     * new complete GET scan; executeMovie itself performs another fresh GET and
     * verifies the single write before we may continue.
     */
    fun run(
        ctx: Context,
        preview: MediaAutoPreview,
        cookie: String?,
        agent: String?,
        cancelled: () -> Boolean,
        progress: (String) -> Unit
    ): MediaAutoOutcome {
        if (!busy.compareAndSet(false, true))
            return MediaAutoOutcome(0, 0, 0, true, "已有自动整理正在执行")
        var finished = 0
        var unchanged = 0
        var writes = 0
        try {
            if (preview.items.isEmpty())
                return MediaAutoOutcome(0, 0, 0, false, "没有符合自动整理条件的电影")
            val bindings = MediaMovieBindingStore(ctx)
            for ((index, item) in preview.items.withIndex()) {
                if (cancelled()) return MediaAutoOutcome(finished, unchanged, writes,
                    true, "已停止；未继续提交下一项写入")
                if (QuarkMediaMaintainer.hasPending(ctx))
                    return MediaAutoOutcome(finished, unchanged, writes, true,
                        "有未决云端操作，已停止。只允许 GET 核实")
                var completedThisFile = false
                for (stepNo in 0..MAX_STEPS_PER_MOVIE) {
                    if (cancelled()) return MediaAutoOutcome(finished, unchanged, writes,
                        true, "已停止；当前操作核验结果保留")
                    progress("自动整理 " + (index + 1) + "/" + preview.items.size +
                        " · 第 " + (stepNo + 1) + " 步：" + item.source.name)
                    val area = QuarkDualLibraryScanner.scanSelected(ScanScope.MEDIA,
                        cookie, agent, cancelled, {}).media
                    if (!area.complete || area.rootFid == null)
                        return MediaAutoOutcome(finished, unchanged, writes, true,
                            "Media 云端扫描不完整，自动整理已停止")
                    val file = area.entries.singleOrNull {
                        !it.folder && it.fid == item.source.fid &&
                            it.size == item.source.size && it.area == "Media"
                    } ?: return MediaAutoOutcome(finished, unchanged, writes, true,
                        "文件 FID 或大小变化，自动整理停止：" + item.source.path)
                    if (stepNo == 0) {
                        // Preview snapshot must still name the same source before
                        // establishing an identity binding.
                        if (file != item.source) return MediaAutoOutcome(
                            finished, unchanged, writes, true, "预览后文件位置发生变化，已停止")
                        if (item.candidate != null) {
                            if (item.candidate.id != item.tmdbId ||
                                item.candidate.year != item.year.toString() ||
                                MediaScrapeNaming.safeTitle(
                                    item.candidate.originalTitle.ifBlank {
                                        item.candidate.title
                                    }) != MediaScrapeNaming.safeTitle(item.originalTitle))
                                return MediaAutoOutcome(finished, unchanged, writes,
                                    true, "预览的 TMDB 身份已变化，禁止自动写入")
                            val previous = bindings.read(file)
                            if (previous != null &&
                                (previous.tmdbId != item.tmdbId || previous.year != item.year))
                                return MediaAutoOutcome(finished, unchanged, writes,
                                    true, "现有 TMDB 绑定与预览不一致，停止")
                            if (previous == null) {
                                if (bindings.hasStoredIdentity(file.fid))
                                    return MediaAutoOutcome(finished, unchanged, writes,
                                        true, "旧 TMDB 绑定失效，禁止自动覆盖")
                                // Batch confirmation explicitly approves this
                                // exact unique movie ID in the displayed preview.
                                bindings.save(file, item.candidate,
                                    item.title, item.selectedLocale)
                            }
                        }
                        val current = bindings.read(file)
                        if (current == null || current.tmdbId != item.tmdbId ||
                            current.year != item.year)
                            return MediaAutoOutcome(finished, unchanged, writes, true,
                                "TMDB 绑定未核实，停止")
                        if (current.namingTitle != item.title ||
                            current.namingLocale != item.selectedLocale) {
                            if (!bindings.chooseNaming(file, item.tmdbId, item.year,
                                    item.title, item.selectedLocale))
                                return MediaAutoOutcome(finished, unchanged, writes, true,
                                    "片名选择保存失败，停止")
                        }
                    }
                    val step = try {
                        QuarkMediaMaintainer.prepare(ctx, area, file, item.title, item.year)
                    } catch (e: Exception) {
                        return MediaAutoOutcome(finished, unchanged, writes, true,
                            "计划被阻止：" + ((e as? MediaMaintainBlocked)?.reason
                                ?: e.message ?: "操作环境已变化"))
                    }
                    if (step.operation == null) {
                        if (stepNo == 0) unchanged++ else finished++
                        completedThisFile = true
                        break
                    }
                    if (stepNo == MAX_STEPS_PER_MOVIE) break
                    if (cancelled()) return MediaAutoOutcome(finished, unchanged, writes,
                        true, "已停止，下一步尚未写入")
                    // One existing guarded writer, NEVER a new ad-hoc POST.
                    val outcome = QuarkMediaMaintainer.executeMovie(ctx, area, file,
                        item.title, item.year, true, cookie, agent)
                    if (!outcome.verified) return MediaAutoOutcome(
                        finished, unchanged, writes, true,
                        "当前一步未核实，已停止：" + outcome.message)
                    writes++
                }
                if (!completedThisFile) return MediaAutoOutcome(finished,
                    unchanged, writes, true, "单部电影超过最多四步，已停止防止循环")
            }
            return MediaAutoOutcome(finished, unchanged, writes, false,
                "自动整理批次完成；其余未匹配或有配套文件的资源仍待核对")
        } catch (e: Exception) {
            return MediaAutoOutcome(finished, unchanged, writes, true,
                "自动整理已停止：" + (e.message ?: "网络或本机状态异常"))
        } finally {
            busy.set(false)
        }
    }
}
