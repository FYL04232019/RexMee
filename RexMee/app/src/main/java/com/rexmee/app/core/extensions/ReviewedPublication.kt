package com.rexmee.app.core.extensions

import android.content.Context
import com.rexmee.app.core.*
import com.rexmee.app.storage.LibraryMovieBindingStore
import com.rexmee.app.storage.MediaMovieBindingStore

/** Only direct children consumed by the movie scraper belong to the approval. */
internal data class PublicationAssets(val files: Set<ScannedCloudItem>) {
    private fun entries(slot: String) = files.filter { it.name.substringBeforeLast('.').equals(slot, true) }.toSet()
    fun matches(area: ScannedArea, owner: ScannedCloudItem, slot: String): Boolean =
        try { entries(slot) == read(area, owner.parentFid).entries(slot) }
        catch (_: IllegalArgumentException) { false }
    fun names(slot: String) = entries(slot)
        .map { it.name }.sorted()
    companion object {
        private val managed = Regex("""(?:(?:poster|fanart)\.(?:jpg|jpeg|png|webp)|movie\.nfo)""",
            RegexOption.IGNORE_CASE)
        fun read(area: ScannedArea, folderId: String?): PublicationAssets {
            val assets = area.entries.filter { it.parentFid == folderId && managed.matches(it.name) }
            require(assets.none { it.folder }) { "素材路径被同名文件夹占用，请处理后重新审核" }
            return PublicationAssets(assets.toSet())
        }
    }
}

internal data class PublicationReview(
    val source: ScannedCloudItem, val libraryRoot: String, val mediaRoot: String,
    val parent: ScannedCloudItem, val work: ScannedCloudItem?,
    val naming: ScrapeReadyMovieName, val packageHash: String,
    val organizerEpoch: Long, val driveEpoch: Long,
    val assets: PublicationAssets, val keepExisting: Boolean = false
) {
    val path get() = parent.path + "/" + naming.folder
}

internal typealias PublicationConflicts =
    (List<OrganizeConflictTarget>, ScannedArea) -> List<OrganizeConflictStatus>?

internal fun MediaOrganizerRules.reviewMovie(item: MediaAutoItem, library: ScannedArea,
    media: ScannedArea, organizerEpoch: Long, driveEpoch: Long): PublicationReview {
    val source = item.source
    require(library.complete && library.readable(source) && source.area == sourceArea &&
        !source.folder && source.name.substringAfterLast('.').lowercase() in extensions) {
        "Library 来源已变化或上架插件不支持该格式"
    }
    require(media.complete) { media.message }
    val parent = MediaDirectoryRules.collectionRoots(media, MediaCollectionType.MOVIE)
        .singleOrNull() ?: error("未找到唯一的 " + MediaDirectoryRules.MOVIES + " 分类目录")
    val naming = requireNotNull(item.approvedNaming)
    MediaScrapeNaming.requireCurrent(naming)
    val path = parent.path + "/" + naming.folder
    guardPath(path)
    require(acceptsDestination(PublishMediaType.MOVIE, path) &&
        naming.originalFilename == source.name && naming.metadataId == item.tmdbId) {
        "Media Organizer 无法确认命名插件给出的电影目标 $path"
    }
    val matches = media.entries.filter { it.path.equals(path, true) }
    require(matches.size <= 1 && matches.all { it.folder && it.path == path &&
        it.parentFid == parent.fid }) { "目标作品目录存在歧义或同名文件" }
    require(media.recursive || parent.path in media.listedPaths &&
        (matches.isEmpty() || path in media.listedPaths)) { "未完整读取电影目标目录" }
    require(library.entries.none { it.parentFid == source.parentFid &&
        it.fid != source.fid && it.name.equals(naming.filename, true) }) { "来源目录已有同名文件" }
    return PublicationReview(source, requireNotNull(library.rootFid), requireNotNull(media.rootFid),
        parent, matches.singleOrNull(), naming, packageHash, organizerEpoch, driveEpoch,
        PublicationAssets.read(media, matches.singleOrNull()?.fid))
}

/** Per-confirmation evidence, including verified steps before a later failure. */
internal class PublicationTrace {
    val verified = mutableListOf<String>()
    var placementWrites = 0
    var moved = false
    var uncertain = false
    var stage = "复核来源、目标与素材"
    fun failed(error: Exception): MediaAutoOutcome {
        val detail = (error as? LibraryPublishBlocked)?.description
            ?: (error as? LibraryCareBlocked)?.detail ?: error.message ?: "操作中止"
        return MediaAutoOutcome(if (moved) 1 else 0, 0, placementWrites, true,
            "$stage：$detail", verified.toList(), uncertain = uncertain)
    }
}

/** Each mutation has its own durable guard and independent readback. Never retry an unknown result. */
internal fun MediaOrganizerRules.publishMovie(ctx: Context, review: PublicationReview,
    item: MediaAutoItem, cookie: String?, agent: String?, token: String?,
    reader: (String, Int, String?, String?) -> QuarkDrivePage,
    conflicts: PublicationConflicts, current: () -> Boolean, progress: (String) -> Unit,
    trace: PublicationTrace = PublicationTrace()
): MediaAutoOutcome = try {
    publishReviewed(ctx, review, item, cookie, agent, token, reader, conflicts, current, trace) {
        trace.stage = it.substringBefore("：")
        progress(it)
    }
} catch (e: Exception) {
    trace.failed(e)
}

private fun MediaOrganizerRules.publishReviewed(ctx: Context, review: PublicationReview,
    item: MediaAutoItem, cookie: String?, agent: String?, token: String?,
    reader: (String, Int, String?, String?) -> QuarkDrivePage,
    conflicts: PublicationConflicts, current: () -> Boolean, trace: PublicationTrace,
    progress: (String) -> Unit
): MediaAutoOutcome {
    progress("复核来源、目标与素材")
    val name = review.naming
    require(item.source == review.source && item.approvedNaming == name &&
        item.tmdbId == name.metadataId && item.scrape?.id == item.tmdbId &&
        item.companions.isEmpty() && packageHash == review.packageHash)
    var source = review.source
    val bindings = LibraryMovieBindingStore(ctx)
    fun guard() {
        check(current()) { "操作已取消或插件授权已变化，请重新核实" }
        MediaScrapeNaming.requireCurrent(name)
    }
    fun scan(): DualScanResult {
        guard()
        val from = QuarkDualLibraryScanner.scanPaths(sourceArea,
            setOf(MediaDirectoryRules.parentPath(source.path)), emptySet(), cookie, agent,
            { !current() }, reader)
        val to = QuarkDualLibraryScanner.scanPaths(targetArea, setOf(review.parent.path),
            setOf(review.path), cookie, agent, { !current() }, reader)
        check(from.complete && to.complete && from.rootFid == review.libraryRoot &&
            to.rootFid == review.mediaRoot && from.readable(source) && to.readable(review.parent)) {
            "来源或目标已变化，刷新后重新审核"
        }
        val target = OrganizeConflictTarget(review.path + "/" + name.filename, source.fid)
        check(conflicts(listOf(target), to)?.singleOrNull() == OrganizeConflictStatus.AVAILABLE &&
            to.entries.none { it.path.equals(target.path, true) }) { "目标冲突或冲突检查未完成" }
        val workId = to.entries.singleOrNull { it.path == review.path && it.folder }?.fid
        check(PublicationAssets.read(to, workId) == review.assets) {
            "目标海报、背景图或 NFO 已变化"
        }
        guard()
        return DualScanResult(from, to, operationScoped = true)
    }
    // Only this read-only phase may request a new review. Never replay a write.
    var snapshot = try {
        check(review.assets.files.isEmpty() || review.keepExisting) { "请先确认保留已有素材" }
        check((review.assets.names("poster").isEmpty() || item.selectedPosterUrl == null) &&
            (review.assets.names("fanart").isEmpty() || item.selectedBackdropUrl == null)) {
            "新选图片与已有素材冲突，上架不会覆盖原图"
        }
        scan().also {
            guardPath(source.path)
            check(reviewMovie(item, it.library, it.media, review.organizerEpoch,
                review.driveEpoch) == review.copy(keepExisting = false)) { "目标目录已变化" }
        }
    } catch (e: Exception) {
        if (!current()) throw e
        return MediaAutoOutcome(0, 0, 0, true,
            (e.message ?: "无法核实目标") + "，未写入网盘，请重新审核。", needsReview = true)
    }
    LibraryResourcePolicy.requirePublishable(ctx, source)
    val bound = bindings.read(source)
    if (bound == null) {
        val movie = requireNotNull(item.candidate) { "原绑定已变化" }
        require(movie.id == item.tmdbId && movie.year == item.year.toString())
        bindings.save(source, movie)
    } else require(bound.id == item.tmdbId && bound.year == item.year.toString()) { "TMDB 绑定已变化" }
    fun work() = snapshot.media.entries.singleOrNull { it.path == review.path &&
        it.folder && it.parentFid == review.parent.fid } ?: error("未核实唯一作品目录")
    fun prepare(operation: String) {
        val step = QuarkMovieOrganizer.prepare(ctx, snapshot, source, review.parent, name)
        check(step.operation == operation && step.plan.suggestedFolder == review.path &&
            step.plan.suggestedName == name.filename) { "整理计划发生变化" }
        guard()
        val result = QuarkMovieOrganizer.execute(ctx, snapshot, source, review.parent,
            true, cookie, agent, step, current)
        check(result.verified) { result.message }
        trace.placementWrites++
    }
    if (review.work == null) {
        progress("创建并核实作品目录")
        prepare("mkdir")
        trace.verified.add("目录已核实：" + review.path)
        snapshot = scan()
    }
    val folder = work()
    if (source.name != name.filename) {
        progress("改名并核实文件名")
        prepare("rename")
        source = source.copy(name = name.filename,
            path = MediaDirectoryRules.parentPath(source.path) + "/" + name.filename)
        trace.verified.add("改名已核实：" + source.path)
        snapshot = scan()
        check(work() == folder) { "作品目录身份已变化" }
    }
    guard()
    val draft = plan(snapshot, source, folder, PublishMediaType.MOVIE, name)
    progress("移动正片至作品目录")
    val move = execute(ctx, draft, cookie, agent, { progress("回读来源与最终位置") }, current)
    trace.uncertain = move.uncertain
    check(move.published) { move.message }
    val moved = source.copy(area = targetArea, parentFid = folder.fid,
        path = review.path + "/" + name.filename)
    trace.moved = true
    trace.placementWrites++
    trace.verified.clear()
    trace.verified.add("正片已核实：" + moved.path)
    check(MediaMovieBindingStore(ctx).chooseNaming(moved, item.tmdbId, item.year,
        item.title, item.selectedLocale)) { "正片已上架，命名语言保存失败" }
    val assets = MediaScrapeExecution.complete(ctx, item.copy(source = moved), cookie,
        agent, token, { !current() }, { message ->
            // The scanner reports the same directory for every asset. Keep its actual stage visible.
            if (!message.startsWith("核验云端目录：")) progress(message.substringBefore("：")
                .replace("poster", "海报").replace("fanart", "背景图").replace("movie.nfo", "NFO"))
        }, review.path, publicationAssets = review.assets)
    trace.verified.addAll(assets.assetResults)
    progress("收尾核验 · 汇总回读结果")
    val incomplete = assets.stoppedReason != null || assets.missing.isNotEmpty()
    val lines = trace.verified.toList()
    return MediaAutoOutcome(1, 0, trace.placementWrites + assets.verifiedWrites, incomplete,
        assets.stoppedReason ?: if (incomplete) "部分资料未补全" else move.message, lines)
}
