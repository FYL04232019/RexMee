package com.rexmee.app.core.extensions

import android.content.Context
import com.rexmee.app.core.DualScanResult
import com.rexmee.app.core.LibraryCareBlocked
import com.rexmee.app.core.LibraryPublishBlocked
import com.rexmee.app.core.LibraryPublishDraft
import com.rexmee.app.core.LibraryPublishResult
import com.rexmee.app.core.LibraryResourcePolicy
import com.rexmee.app.core.MediaNaming
import com.rexmee.app.core.PublishFolder
import com.rexmee.app.core.QuarkDriveBrowser
import com.rexmee.app.core.QuarkDrivePage
import com.rexmee.app.core.QuarkDualLibraryScanner
import com.rexmee.app.core.QuarkFileMove
import com.rexmee.app.core.QuarkLibraryPublisher
import com.rexmee.app.core.QuarkMoveProbe
import com.rexmee.app.core.QuarkMovieOrganizer
import com.rexmee.app.core.ScannedArea
import com.rexmee.app.core.ScannedCloudItem
import com.rexmee.app.core.MediaDirectoryRules
import com.rexmee.app.core.PublishMediaType
import org.json.JSONObject

/** Declarative single-file publication recipe. Cloud operations are dispatched by the host. */
internal class MediaOrganizerRules private constructor(
    val packageHash: String,
    val sourceArea: String,
    val targetArea: String,
    val driveProvider: String,
    val extensions: Set<String>,
    private val destinations: Map<PublishMediaType, String>
) {
    fun acceptsDestination(type: PublishMediaType, path: String): Boolean =
        when (destinations.getValue(type)) {
            "movieWork" -> MediaDirectoryRules.movieWorkFolder(path)
            "seriesSeason" -> MediaDirectoryRules.season(path) != null &&
                MediaDirectoryRules.seriesWorkFolder(MediaDirectoryRules.parentPath(path))
            else -> false
        }

    private fun need(condition: Boolean, message: String) {
        if (!condition) throw LibraryPublishBlocked(message)
    }

    private fun pathOf(parts: List<PublishFolder>) =
        parts.joinToString(separator = "/", prefix = "/") { it.name }

    private fun parents(area: ScannedArea, folderId: String): List<PublishFolder> {
        need(area.complete && area.rootFid != null, "目录扫描不完整，禁止上架")
        val root = area.rootFid ?: throw LibraryPublishBlocked("缺少根目录 ID")
        val byId = area.entries.associateBy { it.fid }
        val route = ArrayList<PublishFolder>()
        val seen = HashSet<String>()
        var at = folderId
        while (at != root) {
            need(seen.add(at) && seen.size <= 32, "目录存在循环或深度异常")
            val row = byId[at]
            need(row != null && row.folder && row.area == area.name,
                "源或目标父目录不属于已扫描目录树")
            val folder = row ?: throw LibraryPublishBlocked("目录不可核实")
            need(folder.name.isNotBlank() && !folder.name.contains('/'),
                "目录名称包含非法路径分隔符")
            route.add(PublishFolder(folder.fid, folder.name))
            at = folder.parentFid
        }
        route.reverse()
        return listOf(PublishFolder(root, area.name)) + route
    }

    fun readScope(source: ScannedCloudItem, target: ScannedCloudItem, type: PublishMediaType,
                  cookie: String?, ua: String?, cancelled: () -> Boolean,
                  reader: (String, Int, String?, String?) -> QuarkDrivePage): DualScanResult {
        need(source.area == sourceArea && !source.folder &&
            target.area == targetArea && target.folder && acceptsDestination(type, target.path),
            "上架只读取选中文件和现有目标目录")
        val from = QuarkDualLibraryScanner.scanPaths(sourceArea,
            setOf(MediaDirectoryRules.parentPath(source.path)), emptySet(),
            cookie, ua, cancelled, reader)
        val to = QuarkDualLibraryScanner.scanPaths(targetArea, setOf(target.path), emptySet(),
            cookie, ua, cancelled, reader)
        return DualScanResult(from, to, operationScoped = from.complete && to.complete)
    }

    /** All selected IDs must belong to the same COMPLETE scanner snapshot. */
    fun plan(snapshot: DualScanResult, source: ScannedCloudItem,
             target: ScannedCloudItem, type: PublishMediaType, reviewed: com.rexmee.app.core.ScrapeReadyMovieName? = null): LibraryPublishDraft {
        need(snapshot.coversOperation(source, target),
            "需要本次来源与目标目录的真实读取结果")
        need(source.area == sourceArea && !source.folder &&
            snapshot.library.entries.count { it.fid == source.fid && it == source } == 1,
            "必须选择已扫描的 Library 单个文件")
        need(target.area == targetArea && target.folder &&
            snapshot.media.entries.count { it.fid == target.fid && it == target } == 1,
            "必须选择已扫描的 Media 现有文件夹")
        need(QuarkDriveBrowser.validFolderId(source.fid) &&
            QuarkDriveBrowser.validFolderId(target.fid) &&
            source.name.isNotBlank() && !source.name.contains('/') &&
            !source.name.startsWith(QuarkMoveProbe.FILE_PREFIX),
            "测试文件或异常文件名禁止正式上架")
        val ext = source.name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
        need(ext in extensions, "本版仅支持单个视频文件，不能上架文件夹或配套文件")
        val episode = MediaNaming.episodeIdentity(source.name)
        val movie = MediaNaming.movieIdentity(source.name)
        val suggested = when (type) {
            PublishMediaType.MOVIE -> {
                if (reviewed != null) {
                    com.rexmee.app.core.MediaScrapeNaming.requireCurrent(reviewed)
                    need(source.name == reviewed.filename && target.name == reviewed.folder,
                        "文件或作品目录与审核不符")
                    reviewed.folder
                } else {
                need(movie != null && episode == null, "电影必须能从文件名提取标题与年份，且不能包含剧集标记")
                MediaNaming.movieFolder(movie!!)
                }
            }
            PublishMediaType.SERIES -> {
                need(episode != null, "剧集必须能从文件名识别 SxxExx 季集信息")
                MediaNaming.episodeBase(episode!!)
            }
        }
        val from = parents(snapshot.library, source.parentFid)
        val to = parents(snapshot.media, target.fid)
        need(source.path == pathOf(from) + "/" + source.name,
            "Library 文件原始路径与 ID 链不一致")
        need(target.path == pathOf(to) && acceptsDestination(type, target.path),
            "仅允许移动至现有 Media 电影／剧集分类目录")
        need(from.none { it.name == QuarkMoveProbe.FOLDER } &&
            to.none { it.name == QuarkMoveProbe.FOLDER } &&
            source.parentFid != target.fid, "禁止测试目录或相同父目录")
        return LibraryPublishDraft(source, target, type, from, to, suggested, packageHash, reviewedName = reviewed)
    }

    /** Execute a confirmed v1 recipe with the authorized drive adapter. */
    fun execute(ctx: Context, draft: LibraryPublishDraft,
                cookie: String?, ua: String?, onReadback: (() -> Unit)? = null,
                authorizationIsCurrent: () -> Boolean): LibraryPublishResult {
        if (draft.organizerPackageHash != packageHash || !authorizationIsCurrent())
            return LibraryPublishResult(false, "上架插件状态已变化，请重新预览并确认")
        if (QuarkLibraryPublisher.hasConflictingMove(ctx))
            return LibraryPublishResult(false, "仍有未核实的 Move 操作；请先处理后再上架")
        try {
            checkPublication(ctx, draft)
            QuarkLibraryPublisher.inspect(draft, cookie, ua, after = false)
        } catch (error: Exception) {
            val detail = (error as? LibraryPublishBlocked)?.description
                ?: (error as? LibraryCareBlocked)?.detail ?: "未知错误"
            return LibraryPublishResult(false, "未提交：状态／来源预检查未通过；" + detail)
        }
        val reservationFailure = QuarkLibraryPublisher.reserveMove(ctx, draft, authorizationIsCurrent) {
            checkPublication(ctx, draft)
        }
        if (reservationFailure != null) return reservationFailure
        try {
            val issue = QuarkFileMove.moveAndWait(draft.source.fid, draft.target.fid, cookie, ua)
            // Reporting must never interrupt the GET after a submitted move.
            runCatching { onReadback?.invoke() }
            val outcome = try { QuarkLibraryPublisher.inspect(draft, cookie, ua, after = true) }
                catch (_: Exception) {
                    LibraryPublishResult(false, "未能完整回读两个目录")
                }
            if (outcome.published) {
                return if (QuarkLibraryPublisher.publishRecord(ctx, draft)) outcome else
                    LibraryPublishResult(false, "移动成功但本机发布记录未能保存，保留防重锁")
            }
            return LibraryPublishResult(false, outcome.message +
                (if (issue.isNotBlank()) "；" + issue else "") +
                "；请使用只读核实功能，禁止重复提交")
        } finally {
            QuarkLibraryPublisher.releaseMove()
        }
    }

    private fun checkPublication(ctx: Context, draft: LibraryPublishDraft) {
        LibraryResourcePolicy.requirePublishable(ctx, draft.source)
        need(QuarkMovieOrganizer.readyForPublication(ctx, draft),
            "电影尚未完成 TMDB 绑定、规范命名和作品目录检查")
    }

    companion object {
        const val PLUGIN_ID = "org.rexmee.media-organizer"
        const val CAPABILITY = "organize.library.publish"
        const val ENTRY = "publishLibraryFile"
        const val OFFICIAL_PUBLISHER =
            "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61"

        fun parse(json: String, packageHash: String): MediaOrganizerRules {
            val rules = JSONObject(json)
            require(rules.keys().asSequence().toSet() == setOf(
                "schemaVersion", "sourceArea", "targetArea", "driveProvider",
                "extensions", "destinations", "steps"
            ) && rules.get("schemaVersion") == 1) { "Media Organizer 规则版本无效" }
            val sourceArea = rules.getString("sourceArea")
            val targetArea = rules.getString("targetArea")
            val provider = rules.getString("driveProvider")
            require(sourceArea == "Library" && targetArea == "Media" && provider == "quark") {
                "Media Organizer 上架范围无效"
            }
            val extensions = rules.getJSONArray("extensions")
            require(extensions.length() in 1..32)
            val formats = (0 until extensions.length()).map(extensions::getString)
            require(formats.distinct().size == formats.size &&
                formats.all { it.matches(Regex("[a-z0-9]{1,8}")) })
            val destinations = rules.getJSONObject("destinations")
            require(destinations.keys().asSequence().toSet() == setOf("MOVIE", "SERIES"))
            val targetTypes = PublishMediaType.entries.associateWith { destinations.getString(it.name) }
            require(targetTypes.getValue(PublishMediaType.MOVIE) == "movieWork" &&
                targetTypes.getValue(PublishMediaType.SERIES) == "seriesSeason")
            val steps = rules.getJSONArray("steps")
            require((0 until steps.length()).map(steps::getString) == listOf(
                "verifySourceAndDestination", "recordPending", "moveFile", "verifyMove", "recordPublished"
            )) { "Media Organizer 上架步骤无效" }
            return MediaOrganizerRules(packageHash, sourceArea, targetArea, provider, formats.toSet(), targetTypes)
        }
    }
}
