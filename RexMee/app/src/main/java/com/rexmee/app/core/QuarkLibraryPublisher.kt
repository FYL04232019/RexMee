package com.rexmee.app.core

import android.content.Context
import com.rexmee.app.storage.LibraryMovieBindingStore
import com.rexmee.app.storage.MediaMovieBindingStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Cross-feature lock to prevent simultaneous experimental and production Move. */
internal object QuarkMoveGate {
    val monitor = Any()
    var active = false
}

/** Manual classification is required; TMDB and actual cloud renaming are not claimed. */
enum class PublishMediaType { MOVIE, SERIES }
data class PublishFolder(val id: String, val name: String)
data class LibraryPublishDraft(
    val source: ScannedCloudItem,
    val target: ScannedCloudItem,
    val type: PublishMediaType,
    val from: List<PublishFolder>,
    val to: List<PublishFolder>,
    val namingPreview: String
)
data class LibraryPublishResult(val published: Boolean, val message: String)
internal class LibraryPublishBlocked(val description: String) : Exception()

/**
 * M6-17 single-file manual Library -> Media publication.
 * No folder moves, copies, deletes, renames, directory creation or automatic playback.
 * Fail-closed for stale tree paths, incomplete pagination, ambiguous identity, or unknown POST.
 */
object QuarkLibraryPublisher {
    private const val PREF = "rexmee_quark_publication_v1"
    private const val PENDING = "pending"
    private const val POST_URL = "https://drive-pc.quark.cn/1/clouddrive/file/move?pr=ucpro&fr=pc"
    private const val API_HOST = "drive-pc.quark.cn"
    private const val MAX_PAGE = 100
    private const val MAX_RESPONSE = 64 * 1024
    private val movieExtensions = setOf("mkv", "mp4", "avi", "mov", "m4v",
        "webm", "wmv", "m2ts", "mts", "ts", "mpg", "mpeg")
    @Volatile private var moving = false

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun hasPending(ctx: Context): Boolean = !prefs(ctx).getString(PENDING, null).isNullOrEmpty()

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

    /** Read legacy published records too: old Media files must remain returnable. */
    fun targetMatches(type: PublishMediaType, path: String): Boolean {
        val segments = MediaDirectoryRules.segments(path)
        if (segments.firstOrNull() != "Media" || segments.size < 2) return false
        if (segments.any { it.startsWith("RexMee-") }) return false
        val category = if (type == PublishMediaType.MOVIE)
            MediaCollectionType.MOVIE else MediaCollectionType.SERIES
        var parent = path
        repeat(4) {
            if (MediaDirectoryRules.legacyCollectionRoot(parent, category)) return true
            parent = MediaDirectoryRules.parentPath(parent)
        }
        return false
    }

    /** New writes can target only the fixed canonical published hierarchy. */
    fun targetForNewPublication(type: PublishMediaType, path: String): Boolean =
        when (type) {
            PublishMediaType.MOVIE -> MediaDirectoryRules.movieWorkFolder(path)
            PublishMediaType.SERIES -> MediaDirectoryRules.season(path) != null &&
                MediaDirectoryRules.seriesWorkFolder(MediaDirectoryRules.parentPath(path))
        }

    /** All selected IDs must belong to the same COMPLETE scanner snapshot. */
    fun plan(snapshot: DualScanResult, source: ScannedCloudItem,
             target: ScannedCloudItem, type: PublishMediaType): LibraryPublishDraft {
        need(snapshot.jointlyScanned && snapshot.library.complete && snapshot.media.complete,
            "需要同一次完整扫描 Library 和 Media，禁止用分次缓存上架")
        need(source.area == "Library" && !source.folder &&
            snapshot.library.entries.count { it.fid == source.fid && it == source } == 1,
            "必须选择已扫描的 Library 单个文件")
        need(target.area == "Media" && target.folder &&
            snapshot.media.entries.count { it.fid == target.fid && it == target } == 1,
            "必须选择已扫描的 Media 现有文件夹")
        need(QuarkDriveBrowser.validFolderId(source.fid) &&
            QuarkDriveBrowser.validFolderId(target.fid) &&
            source.name.isNotBlank() && !source.name.contains('/') &&
            !source.name.startsWith(QuarkMoveProbe.FILE_PREFIX),
            "测试文件或异常文件名禁止正式上架")
        val ext = source.name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
        need(ext in movieExtensions, "本版仅支持单个视频文件，不能上架文件夹或配套文件")
        val episode = MediaNaming.episodeIdentity(source.name)
        val movie = MediaNaming.movieIdentity(source.name)
        val suggested = when (type) {
            PublishMediaType.MOVIE -> {
                need(movie != null && episode == null, "电影必须能从文件名提取标题与年份，且不能包含剧集标记")
                MediaNaming.movieFolder(movie!!)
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
        need(target.path == pathOf(to) && targetForNewPublication(type, target.path),
            "仅允许移动至现有 Media 电影／剧集分类目录")
        need(from.none { it.name == QuarkMoveProbe.FOLDER } &&
            to.none { it.name == QuarkMoveProbe.FOLDER } &&
            source.parentFid != target.fid, "禁止测试目录或相同父目录")
        return LibraryPublishDraft(source, target, type, from, to, suggested)
    }

    /** Bounded, COMPLETE GET listing; never trust a partial source or target result. */
    private fun list(fid: String, cookie: String?, ua: String?): List<QuarkDriveEntry> {
        need(QuarkDriveBrowser.validFolderId(fid), "无效目录 ID")
        val found = ArrayList<QuarkDriveEntry>()
        val seen = HashSet<String>()
        for (page in 1..MAX_PAGE) {
            val chunk = QuarkDriveBrowser.listFolder(fid, page, cookie, ua)
            need(chunk.status == QuarkWebReadStatus.VERIFIED_READ,
                "云端目录读取失败：" + chunk.status)
            for (item in chunk.entries) {
                need(seen.add(item.fid), "分页出现重复 ID，不能确认文件列表")
                found.add(item)
            }
            if (!chunk.hasMore) {
                need(chunk.total == null || found.size == chunk.total,
                    "分页项目数与云端总数不符")
                return found
            }
        }
        throw LibraryPublishBlocked("目录分页超过上限，禁止上架")
    }

    private fun verifyChain(route: List<PublishFolder>, cookie: String?, ua: String?) {
        need(route.isNotEmpty() && route.size <= 33, "目录层级无效")
        need(route.first().name == "Library" || route.first().name == "Media",
            "非允许的资源库路径")
        var current = "0"
        for (folder in route) {
            val entries = list(current, cookie, ua)
            need(entries.count {
                it.isDirectory && it.fid == folder.id && it.name == folder.name
            } == 1 && entries.count { it.isDirectory && it.name == folder.name } == 1,
                "云端目录层级或 ID 已变化，禁止继续")
            current = folder.id
        }
    }

    private fun inspect(draft: LibraryPublishDraft, cookie: String?, ua: String?,
                        after: Boolean): LibraryPublishResult {
        verifyChain(draft.from, cookie, ua)
        verifyChain(draft.to, cookie, ua)
        val origin = list(draft.from.last().id, cookie, ua)
        val destination = list(draft.to.last().id, cookie, ua)
        val id = draft.source.fid
        val name = draft.source.name
        val atOrigin = origin.count {
            it.fid == id && it.name == name && !it.isDirectory &&
                it.sizeBytes == draft.source.size
        } == 1
        val atTarget = destination.count {
            it.fid == id && it.name == name && !it.isDirectory &&
                it.sizeBytes == draft.source.size
        } == 1
        val conflict = origin.any { it.name == name && it.fid != id } ||
            destination.any { it.name == name && it.fid != id }
        return if (!after) {
            need(atOrigin && !atTarget && !conflict,
                "来源文件属性已变化、目标存在同名资源或 ID 冲突")
            LibraryPublishResult(false, "提交前已核实")
        } else if (!atOrigin && atTarget && !conflict) {
            LibraryPublishResult(true, "文件已上架核实：Library 来源消失，Media 目标存在同一 ID")
        } else {
            LibraryPublishResult(false,
                "移动状态未核实或存在重复项；保留防重锁，不能再次上架")
        }
    }

    private fun submitMove(fid: String, destination: String,
                           cookie: String?, ua: String?): String? {
        need(QuarkDriveBrowser.validFolderId(fid) &&
            QuarkDriveBrowser.validFolderId(destination) && destination != "0",
            "无效的文件 ID 或目标 ID")
        need(!cookie.isNullOrBlank() && cookie.length <= 16_384 &&
            cookie.none { it == '\r' || it == '\n' } &&
            !ua.isNullOrBlank() && ua.contains("X11; Linux x86_64"),
            "网盘登录会话无效")
        val url = URL(POST_URL)
        need(url.protocol == "https" && url.host == API_HOST && url.port == -1,
            "非法文件接口主机")
        val payload = JSONObject()
            .put("action_type", 1)
            .put("to_pdir_fid", destination)
            .put("filelist", JSONArray().put(fid))
            .put("exclude_fids", JSONArray())
            .toString().toByteArray(Charsets.UTF_8)
        var conn: HttpsURLConnection? = null
        try {
            conn = (url.openConnection() as HttpsURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "POST"
                connectTimeout = 12_000
                readTimeout = 12_000
                useCaches = false
                doOutput = true
                setRequestProperty("Cookie", cookie)
                setRequestProperty("User-Agent", ua)
                setRequestProperty("Origin", "https://pan.quark.cn")
                setRequestProperty("Referer", "https://pan.quark.cn/")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            conn.outputStream.use { it.write(payload) }
            need(conn.responseCode == 200, "Move HTTP 状态不确定，禁止重试")
            val body = conn.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    need(output.size() + n <= MAX_RESPONSE, "Move 返回数据超限")
                    output.write(buffer, 0, n)
                }
                output.toString("UTF-8")
            }
            val json = try { JSONObject(body) }
                catch (_: Exception) { throw LibraryPublishBlocked("Move 响应格式未知") }
            need(json.opt("code")?.toString() == "0",
                "网盘未确认 Move 成功，需要核实状态")
            val id = json.optJSONObject("data")?.optString("task_id").orEmpty()
            return id.takeIf { QuarkDriveBrowser.validFolderId(it) }
        } finally {
            conn?.disconnect()
        }
    }

    private fun serialize(draft: LibraryPublishDraft): String = JSONObject()
        .put("source", draft.source.fid)
        .put("name", draft.source.name)
        .put("size", draft.source.size)
        .put("path", draft.source.path)
        .put("destination", draft.target.path)
        .put("category", draft.type.name)
        .put("suggestion", draft.namingPreview)
        .put("from", JSONArray().apply { draft.from.forEach {
            put(JSONObject().put("id", it.id).put("name", it.name))
        } })
        .put("to", JSONArray().apply { draft.to.forEach {
            put(JSONObject().put("id", it.id).put("name", it.name))
        } })
        .put("createdAt", System.currentTimeMillis())
        .toString()

    private fun fromJson(raw: String): LibraryPublishDraft {
        val j = JSONObject(raw)
        fun route(key: String): List<PublishFolder> {
            val arr = j.getJSONArray(key)
            need(arr.length() in 1..33, "操作记录目录深度异常")
            return (0 until arr.length()).map {
                val node = arr.getJSONObject(it)
                val id = node.getString("id")
                val name = node.getString("name")
                need(QuarkDriveBrowser.validFolderId(id) && name.isNotBlank(),
                    "操作记录目录 ID 无效")
                PublishFolder(id, name)
            }
        }
        val from = route("from")
        val to = route("to")
        val name = j.getString("name")
        val fid = j.getString("source")
        need(from.first().name == "Library" && to.first().name == "Media" &&
            QuarkDriveBrowser.validFolderId(fid), "操作记录不是合法的出库方向")
        val type = PublishMediaType.valueOf(j.getString("category"))
        val mediaPath = pathOf(to)
        need(targetMatches(type, mediaPath), "待核实目标已脱离标准媒体分类")
        val sourcePath = pathOf(from) + "/" + name
        need(sourcePath == j.getString("path") && mediaPath == j.getString("destination"),
            "记录路径发生冲突")
        val size = if (j.isNull("size")) null else j.getLong("size")
        return LibraryPublishDraft(
            ScannedCloudItem("Library", fid, from.last().id, sourcePath, name, false, size),
            ScannedCloudItem("Media", to.last().id, "", mediaPath, to.last().name, true, null),
            type, from, to, j.getString("suggestion")
        )
    }

    private fun publishRecord(ctx: Context, draft: LibraryPublishDraft): Boolean {
        // The same confirmed TMDB ID accompanies the FID from Library to Media.
        // This method is invoked only after an independent successful cloud GET.
        if (draft.type == PublishMediaType.MOVIE) {
            val match = LibraryMovieBindingStore(ctx).read(draft.source) ?: return false
            val moved = ScannedCloudItem("Media", draft.source.fid, draft.target.fid,
                draft.target.path + "/" + draft.source.name,
                draft.source.name, false, draft.source.size)
            if (!MediaMovieBindingStore(ctx).importVerifiedPublication(
                draft.source, moved, match)) return false
        }
        val summary = JSONObject()
            .put("fileId", draft.source.fid)
            .put("fileName", draft.source.name)
            .put("location", draft.target.path)
            .put("originalLibraryPath", draft.source.path.substringBeforeLast('/'))
            .put("originalLibraryFolderId", draft.from.last().id)
            .put("sizeBytes", draft.source.size)
            .put("type", draft.type.name)
            .put("state", "MEDIA_PUBLISHED_VERIFIED")
            .put("verifiedAt", System.currentTimeMillis())
        return prefs(ctx).edit()
            .putString("published:" + draft.source.fid, summary.toString())
            .remove(PENDING).commit()
    }

    /** Must be called from worker thread, after the user's explicit final confirmation. */
    fun execute(ctx: Context, draft: LibraryPublishDraft,
                approvedByUser: Boolean, cookie: String?, ua: String?): LibraryPublishResult {
        if (!approvedByUser) return LibraryPublishResult(false, "缺少上架前人工审核授权")
        if (hasPending(ctx) || QuarkMoveProbe.hasPending(ctx) ||
            QuarkMediaReturner.hasPending(ctx) || QuarkOrganizeProbe.hasPending(ctx) || QuarkMovieOrganizer.hasPending(ctx) ||
            QuarkMediaMaintainer.hasPending(ctx) ||
            QuarkMediaEmptyFolderCleaner.hasPending(ctx) ||
            QuarkSidecarReplacement.hasPending(ctx))
            return LibraryPublishResult(false, "仍有未核实的 Move 操作；请先处理后再上架")
        try {
            LibraryResourcePolicy.requirePublishable(ctx, draft.source)
            need(QuarkMovieOrganizer.readyForPublication(ctx, draft),
                "电影尚未完成 TMDB 绑定、规范命名和作品目录检查")
            inspect(draft, cookie, ua, after = false)
        } catch (e: Exception) {
            return LibraryPublishResult(false, "未提交：状态／来源预检查未通过；" +
                ((e as? LibraryPublishBlocked)?.description
                    ?: (e as? LibraryCareBlocked)?.detail ?: "未知错误"))
        }
        synchronized(QuarkMoveGate.monitor) {
            if (moving || QuarkMoveGate.active ||
                hasPending(ctx) || QuarkMoveProbe.hasPending(ctx) ||
                QuarkMediaReturner.hasPending(ctx) || QuarkOrganizeProbe.hasPending(ctx) || QuarkMovieOrganizer.hasPending(ctx) ||
            QuarkMediaMaintainer.hasPending(ctx) ||
            QuarkMediaEmptyFolderCleaner.hasPending(ctx) ||
            QuarkSidecarReplacement.hasPending(ctx))
                return LibraryPublishResult(false, "已有 Move 操作在进行或等待核实")
            if (prefs(ctx).contains("published:" + draft.source.fid))
                return LibraryPublishResult(false, "此文件已有发布记录，禁止重复发布")
            try {
                LibraryResourcePolicy.requirePublishable(ctx, draft.source)
                need(QuarkMovieOrganizer.readyForPublication(ctx, draft),
                    "电影整理条件已变化")
            } catch (_: Exception) {
                return LibraryPublishResult(false, "文件目前不处于普通状态，Move 已被业务层拒绝")
            }
            moving = true
            QuarkMoveGate.active = true
            if (!prefs(ctx).edit().putString(PENDING, serialize(draft)).commit()) {
                moving = false
                QuarkMoveGate.active = false
                return LibraryPublishResult(false, "无法持久化防重复记录；未提交")
            }
        }
        var issue = ""
        try {
            try {
                val task = submitMove(draft.source.fid, draft.target.fid, cookie, ua)
                if (task != null) {
                    for (i in 0 until 10) {
                        val state = try { QuarkShareTransfer.task(task, cookie, ua).state }
                            catch (_: Exception) { QuarkTransferState.UNKNOWN }
                        if (state != QuarkTransferState.PENDING &&
                            state != QuarkTransferState.RUNNING) break
                        try { Thread.sleep(700) } catch (_: InterruptedException) {
                            Thread.currentThread().interrupt()
                            break
                        }
                    }
                }
            } catch (e: Exception) {
                issue = (e as? LibraryPublishBlocked)?.description
                    ?: "请求状态未知"
            }
            val outcome = try { inspect(draft, cookie, ua, after = true) }
                catch (_: Exception) {
                    LibraryPublishResult(false, "未能完整回读两个目录")
                }
            if (outcome.published) {
                return if (publishRecord(ctx, draft)) outcome else
                    LibraryPublishResult(false, "移动成功但本机发布记录未能保存，保留防重锁")
            }
            return LibraryPublishResult(false, outcome.message +
                (if (issue.isNotBlank()) "；" + issue else "") +
                "；请使用只读核实功能，禁止重复提交")
        } finally {
            synchronized(QuarkMoveGate.monitor) {
                moving = false
                QuarkMoveGate.active = false
            }
        }
    }

    /** Read-only recovery of the one persisted pending move; never repeats POST. */
    fun reconcile(ctx: Context, cookie: String?, ua: String?): LibraryPublishResult {
        val raw = prefs(ctx).getString(PENDING, null)
            ?: return LibraryPublishResult(false, "没有等待核实的上架任务")
        val draft = try { fromJson(raw) } catch (_: Exception) {
            return LibraryPublishResult(false, "本地防重记录不可解析，保持锁定")
        }
        val result = try { inspect(draft, cookie, ua, after = true) }
            catch (_: Exception) {
                LibraryPublishResult(false, "网络或目录变化，无法重新确认移动")
            }
        return if (result.published && publishRecord(ctx, draft)) result
            else result.copy(published = false,
                message = if (result.published) "核实位置通过，但发布记录写入失败；保持锁定"
                else result.message + "；保留锁定，不自动再次移动")
    }
}
