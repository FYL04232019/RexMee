package com.rexmee.app.core

import android.content.Context
import com.rexmee.app.storage.MediaMovieBindingStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.util.Locale

/** One real Media write per explicit user confirmation, never a batch. */
data class MediaMaintainStep(
    val operation: String?,
    val from: String,
    val to: String,
    val title: String,
    val year: Int,
    val movieFolder: String,
    val filename: String,
    val rootId: String?,
    val movieFolderId: String?,
    val summary: String,
    val approvedNaming: ScrapeReadyMovieName? = null
)
data class MediaMaintainResult(val verified: Boolean, val message: String)
internal class MediaMaintainBlocked(val reason: String) : Exception()

/**
 * M6-25: real single-file reorganization to fixed Plex/Jellyfin-compatible
 * /Media/Movies/Movie Name (Year)/Movie Name (Year)[.source-tags].ext.
 *
 * Existing layout is source-only. Root and film-folder creation, file Move,
 * and file Rename each require independent consent and fresh GET verification.
 * Never delete/copy/overwrite/rename a folder or automatically continue a POST.
 */
object QuarkMediaMaintainer {
    private const val PREF = "rexmee.media.maintenance.v1"
    private const val PENDING = "pending"
    private const val PUBLISHED_PREF = "rexmee_quark_publication_v1"
    private const val API = "drive-pc.quark.cn"
    private const val CREATE = "https://drive-pc.quark.cn/1/clouddrive/file?pr=ucpro&fr=pc"
    private const val MOVE = "https://drive-pc.quark.cn/1/clouddrive/file/move?pr=ucpro&fr=pc"
    private const val RENAME = "https://drive-pc.quark.cn/1/clouddrive/file/rename?pr=ucpro&fr=pc"
    private const val MAX_BODY = 65_536
    private val yearToken = Regex("(?:\\((?:19|20)\\d{2}\\)|(?:19|20)\\d{2})(?=[ ._\\-]|$)")
    private val unsafe = Regex("[\\x00-\\x1f<>:\"/\\\\|?*]")
    @Volatile private var writing = false

    private fun need(pass: Boolean, reason: String) {
        if (!pass) throw MediaMaintainBlocked(reason)
    }
    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    private fun pubPrefs(ctx: Context) =
        ctx.getSharedPreferences(PUBLISHED_PREF, Context.MODE_PRIVATE)
    fun hasPending(ctx: Context): Boolean = !prefs(ctx).getString(PENDING, null).isNullOrBlank()

    /** Safe local-only explanation of the persisted pending operation. Never retries writes. */
    fun pendingSummary(ctx: Context): String? {
        val raw = prefs(ctx).getString(PENDING, null) ?: return null
        return try {
            val pending = JSONObject(raw)
            val operation = when (pending.optString("operation")) {
                "mkdir_root" -> "创建电影／剧集分类目录"
                "mkdir_work" -> "创建电影作品文件夹"
                "move" -> "移动同一个视频文件"
                "rename" -> "重命名视频文件"
                else -> "未知云端操作"
            }
            val target = pending.optString("to").take(280)
            operation + (if (target.isNotBlank()) "\n目标：" + target else "")
        } catch (_: Exception) {
            "云端操作记录无法解析，必须人工核实，禁止重新提交"
        }
    }
    private fun otherPending(ctx: Context): Boolean =
        QuarkLibraryPublisher.hasPending(ctx) || QuarkMediaReturner.hasPending(ctx) ||
            QuarkMoveProbe.hasPending(ctx) || QuarkOrganizeProbe.hasPending(ctx) ||
            QuarkMovieOrganizer.hasPending(ctx) ||
            QuarkMediaEmptyFolderCleaner.hasPending(ctx) ||
            QuarkScrapeAssetUploader.hasPending(ctx) ||
        QuarkSidecarReplacement.hasPending(ctx)

    /** Only source parents and the exact canonical destination chain are read. */
    internal fun movieArea(source: ScannedCloudItem,
                           cookie: String?, ua: String?, cancelled: () -> Boolean = { false },
                           companion: ScannedCloudItem? = null,
                           approvedNaming: ScrapeReadyMovieName): ScannedArea {
        MediaScrapeNaming.requireCurrent(approvedNaming)
        val bindingFolder = approvedNaming.folder
        return QuarkDualLibraryScanner.scanPaths("Media",
            setOf(MediaDirectoryRules.parentPath(source.path)) +
                listOfNotNull(companion?.let { MediaDirectoryRules.parentPath(it.path) }),
            setOf(MediaDirectoryRules.MOVIES + "/" + bindingFolder),
            cookie, ua, cancelled)
    }

    private fun mediaArea(required: Set<String>, optional: Set<String>,
                          cookie: String?, ua: String?): ScannedArea {
        val scanned = QuarkDualLibraryScanner.scanPaths("Media", required, optional, cookie, ua)
        need(scanned.complete && scanned.rootFid != null,
            "Media 局部读取失败：" + scanned.message)
        return scanned
    }

    private fun common(area: ScannedArea) {
        need(area.name == "Media" && area.complete &&
            area.rootFid != null && QuarkDriveBrowser.validFolderId(area.rootFid),
            "必须使用完整 Media 扫描")
        need(area.entries.map { it.fid }.distinct().size == area.entries.size,
            "Media 出现重复 FID，无法确定资源身份")
    }

    /** Canonical category root creation, independent of source files. */
    fun rootStep(area: ScannedArea, type: MediaCollectionType): MediaMaintainStep? {
        common(area)
        val target = MediaDirectoryRules.canonicalRoot(type)
        val name = target.substringAfterLast('/')
        val same = area.entries.filter {
            it.parentFid == area.rootFid && it.name.equals(name, ignoreCase = true)
        }
        need(same.size <= 1, "Media 根目录存在同名项目，拒绝覆盖")
        if (same.isNotEmpty()) {
            need(same.single().folder && same.single().path == target,
                "目标分类根与现有非目录文件冲突")
            return null
        }
        return MediaMaintainStep("mkdir_root", "/Media", target, "", 0, "",
            name, area.rootFid, null, "创建标准分类目录：" + target)
    }

    /** Title/year must be explicitly reviewed by the user; never auto-approve a match. */
    fun prepare(ctx: Context, area: ScannedArea, file: ScannedCloudItem,
                englishTitle: String, releaseYear: Int,
                approvedNaming: ScrapeReadyMovieName? = null): MediaMaintainStep {
        common(area)
        need(area.entries.count { it.fid == file.fid && it == file } == 1 &&
            file.area == "Media" && !file.folder &&
            QuarkDriveBrowser.validFolderId(file.fid) &&
            QuarkDriveBrowser.validFolderId(file.parentFid) &&
            file.size != null && file.size >= 0 &&
            file.path.startsWith("/Media/") && file.path.endsWith("/" + file.name) &&
            MediaDirectoryRules.video(file.name), "来源必须是唯一已扫描的 Media 视频文件")
        need(file.path.split('/').none { it.startsWith("RexMee-") },
            "隔离测试区中的文件不得参与正式整理")
        // The cloud-write path may NOT trust a typed title/year as identity.
        // A previously confirmed TMDB result is pinned to this exact Media FID.
        val confirmed = MediaMovieBindingStore(ctx).read(file)
            ?: throw MediaMaintainBlocked("请先搜索 TMDB 并人工确认此 Media 文件的作品 ID")
        val title = try {
            MediaScrapeNaming.safeTitle(confirmed.namingTitle)
        } catch (e: IllegalArgumentException) {
            throw MediaMaintainBlocked(e.message ?: "TMDB 作品标题不能用于标准目录")
        }
        need(title == englishTitle.trim() && releaseYear == confirmed.year,
            "待操作身份与本机 TMDB 绑定不一致，禁止仅凭手填片名／年份整理")
        val naming = try {
            (approvedNaming ?: MediaScrapeNaming.propose(file.name, title,
                confirmed.year, confirmed.tmdbId)).also {
                MediaScrapeNaming.requireCurrent(it)
                require(it.metadataId == confirmed.tmdbId &&
                    (file.name == it.originalFilename || file.name == it.filename)) {
                    "正片身份或已审核目标变化，请重新审核"
                }
            }
        } catch (e: IllegalArgumentException) {
            throw MediaMaintainBlocked(e.message ?: "文件名或版本信息不能安全标准化")
        }
        val folder = naming.folder
        val targetName = naming.filename
        val workPath = MediaDirectoryRules.MOVIES + "/" + folder
        // Move target must be a canonical work folder even if original is
        // /Media/Videos/Movies, a flat category directory or another folder.
        val movieRoot = area.entries.filter {
            it.path == MediaDirectoryRules.MOVIES && it.parentFid == area.rootFid
        }
        need(movieRoot.size <= 1, "Media/Movies 存在同名冲突")
        if (movieRoot.isEmpty()) {
            need(area.entries.none {
                it.parentFid == area.rootFid && it.name.equals("Movies", ignoreCase = true)
            }, "Movies 分类名称已存在大小写冲突，禁止新建同名目录")
            return MediaMaintainStep("mkdir_root", file.path,
                MediaDirectoryRules.MOVIES, title, releaseYear, folder,
                targetName, area.rootFid, null, "先创建标准 /Media/Movies 分类根目录", naming)
        }
        val movies = movieRoot.single()
        need(movies.folder && movies.name == "Movies", "Movies 类别不是唯一文件夹")
        val matchingFolders = area.entries.filter {
            it.parentFid == movies.fid && it.name == folder
        }
        need(matchingFolders.size <= 1, "目标电影作品目录同名冲突")
        if (matchingFolders.isEmpty()) {
            return MediaMaintainStep("mkdir_work", file.path, workPath,
                title, releaseYear, folder, targetName,
                movies.fid, null, "先创建标准电影作品文件夹 " + workPath, naming)
        }
        val work = matchingFolders.single()
        need(work.folder && work.path == workPath,
            "同名目标不是标准作品文件夹")
        val conflictAtWork = area.entries.any {
            it.parentFid == work.fid && it.name == file.name && it.fid != file.fid
        }
        val newNameConflict = area.entries.any {
            it.parentFid == work.fid && it.name == targetName && it.fid != file.fid
        }
        need(!conflictAtWork && !newNameConflict,
            "作品文件夹存在同名文件，禁止覆盖或创建第二份")
        if (file.parentFid != work.fid) {
            return MediaMaintainStep(
            "move", file.path, workPath + "/" + file.name,
            title, releaseYear, folder, targetName,
            work.fid, work.fid, "将同一 FID 的文件移入标准作品目录（不会复制或删除）", naming
            )
        }
        if (file.name != targetName) return MediaMaintainStep(
            "rename", file.path, workPath + "/" + targetName,
            title, releaseYear, folder, targetName,
            work.fid, work.fid, "在已规范的作品目录内更名（保留可识别的发布标签）", naming
        )
        return MediaMaintainStep(null, file.path, file.path, title, releaseYear,
            folder, targetName, work.fid, work.fid, "该文件已经位于标准目录并符合名称规范", naming)
    }


    /**
     * Existing movie's reviewed sidecar. The movie identity and selected sidecar
     * are both revalidated against a complete Media snapshot on each write.
     * This is the same single-write/recovery engine as the video.
     */
    fun prepareCompanion(ctx: Context, area: ScannedArea,
                         owner: ScannedCloudItem, source: ScannedCloudItem,
                         targetName: String, title: String, year: Int,
                         approvedNaming: ScrapeReadyMovieName): MediaMaintainStep {
        common(area)
        need(area.entries.count { it == owner } == 1 &&
            area.entries.count { it == source } == 1 && owner.fid != source.fid &&
            !owner.folder && !source.folder && source.area == "Media" &&
            QuarkDriveBrowser.validFolderId(source.fid) &&
            QuarkDriveBrowser.validFolderId(source.parentFid) &&
            source.size != null && source.size >= 0 &&
            source.path.endsWith("/" + source.name), "配套文件身份无法从完整扫描核实")
        val bound = MediaMovieBindingStore(ctx).read(owner)
            ?: throw MediaMaintainBlocked("请先确认正片 TMDB 身份")
        val canonical = approvedNaming
        MediaScrapeNaming.requireCurrent(canonical)
        need(canonical.metadataId == bound.tmdbId, "配套文件的已审核目标已变化")
        need(title == bound.namingTitle && year == bound.year,
            "配套文件与已确认的作品身份不同")
        val workPath = MediaDirectoryRules.MOVIES + "/" + canonical.folder
        need(owner.path == workPath + "/" + canonical.filename,
            "请先完成同组正片的规范整理")
        val work = area.entries.singleOrNull { it.folder && it.path == workPath }
            ?: throw MediaMaintainBlocked("未找到已确认的电影作品目录")
        need(work.fid == owner.parentFid, "电影目录已变化")
        need(targetName.length in 1..240 && targetName != "." && targetName != ".." &&
            targetName.none { it.code < 32 || it in "<>:\"/\\|?*" },
            "配套文件规范名称无效")
        need(source.path.split('/').none { it.startsWith("RexMee-") },
            "隔离测试区不能执行真实文件操作")
        val conflict = area.entries.any { row ->
            row.parentFid == work.fid && row.fid != source.fid &&
                (row.name == targetName || row.name == source.name)
        }
        need(!conflict, "同名文件已存在，禁止覆盖；请在审核中调整关联与名称")
        if (source.parentFid != work.fid) {
            return MediaMaintainStep("move", source.path, workPath + "/" + source.name,
                title, year, canonical.folder, targetName, work.fid, work.fid,
                "将已审核配套文件移入作品目录", canonical)
        }
        if (source.name != targetName) {
            return MediaMaintainStep("rename", source.path, workPath + "/" + targetName,
                title, year, canonical.folder, targetName, work.fid, work.fid,
                "使用媒体库兼容名称整理配套文件", canonical)
        }
        return MediaMaintainStep(null, source.path, source.path, title, year,
            canonical.folder, targetName, work.fid, work.fid, "配套文件已符合规范", canonical)
    }

    fun executeCompanion(ctx: Context, area: ScannedArea, owner: ScannedCloudItem,
                         source: ScannedCloudItem, targetName: String,
                         title: String, year: Int, confirmed: Boolean,
                         cookie: String?, agent: String?,
                         approvedNaming: ScrapeReadyMovieName): MediaMaintainResult {
        val step = try {
            prepareCompanion(ctx, area, owner, source, targetName, title, year, approvedNaming)
        } catch (e: Exception) {
            return MediaMaintainResult(false, "配套文件计划未成立：" +
                ((e as? MediaMaintainBlocked)?.reason ?: e.message ?: "重新扫描后核对"))
        }
        if (step.operation == null) return MediaMaintainResult(true, "配套文件已符合规范")
        return executeStep(ctx, area, source, step, confirmed, cookie, agent, owner)
    }

    private fun validatePublished(ctx: Context, file: ScannedCloudItem): Boolean {
        val raw = pubPrefs(ctx).getString("published:" + file.fid, null)
            ?: return false
        val json = try { JSONObject(raw) } catch (_: Exception) {
            throw MediaMaintainBlocked("发布记录损坏，禁止改动云端文件")
        }
        need(json.optString("fileId") == file.fid &&
            json.optString("state") == "MEDIA_PUBLISHED_VERIFIED" &&
            json.optString("fileName") == file.name &&
            json.optString("location") == MediaDirectoryRules.parentPath(file.path) &&
            (!json.has("sizeBytes") || json.isNull("sizeBytes") ||
                json.optLong("sizeBytes") == file.size),
            "本机 Media 发布记录与真实文件不一致，不允许迁移")
        return true
    }

    /** Idempotent across process death after a verified cloud write. */
    private fun migratePublication(ctx: Context, j: JSONObject,
                                   newPath: String, newName: String): Boolean {
        if (!j.optBoolean("tracked")) return true
        val fid = j.getString("fileId")
        val raw = pubPrefs(ctx).getString("published:" + fid, null) ?: return false
        return try {
            val record = JSONObject(raw)
            if (record.optString("fileId") != fid ||
                record.optString("state") != "MEDIA_PUBLISHED_VERIFIED" ||
                (record.has("sizeBytes") && !record.isNull("sizeBytes") &&
                    record.optLong("sizeBytes") != j.getLong("size"))) return false
            val oldPath = MediaDirectoryRules.parentPath(j.getString("oldPath"))
            val oldName = j.getString("oldName")
            val latest = record.optString("location") == newPath &&
                record.optString("fileName") == newName
            if (latest) return true
            if (record.optString("location") != oldPath ||
                record.optString("fileName") != oldName) return false
            record.put("location", newPath).put("fileName", newName)
                .put("mediaMaintainedAt", System.currentTimeMillis())
            pubPrefs(ctx).edit().putString("published:" + fid,
                record.toString()).commit()
        } catch (_: Exception) { false }
    }

    private fun session(cookie: String?, agent: String?) {
        need(!cookie.isNullOrBlank() && cookie.length <= 16_384 &&
            cookie.none { it == '\r' || it == '\n' } &&
            !agent.isNullOrBlank() && agent.contains("X11; Linux x86_64"),
            "夸克网盘电脑版登录会话无效")
    }

    private fun postOnce(endpoint: String, payload: JSONObject,
                         cookie: String?, agent: String?): String? {
        session(cookie, agent)
        val uri = URL(endpoint)
        need(uri.protocol == "https" && uri.host == API && uri.port == -1,
            "写入主机验证失败")
        val body = payload.toString().toByteArray(Charsets.UTF_8)
        need(body.size in 2..4096, "写入参数不符合限制")
        var connection: HttpsURLConnection? = null
        try {
            connection = (uri.openConnection() as HttpsURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "POST"
                doOutput = true
                useCaches = false
                connectTimeout = 12_000
                readTimeout = 12_000
                setRequestProperty("User-Agent", agent)
                setRequestProperty("Cookie", cookie)
                setRequestProperty("Origin", "https://pan.quark.cn")
                setRequestProperty("Referer", "https://pan.quark.cn/")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            connection.outputStream.use { it.write(body) }
            need(connection.responseCode == 200, "POST 状态未知，必须只读核实")
            val obj = connection.inputStream.use { ins ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val count = ins.read(buffer)
                    if (count < 0) break
                    need(out.size() + count <= MAX_BODY, "写入响应超过上限")
                    out.write(buffer, 0, count)
                }
                try { JSONObject(out.toString("UTF-8")) }
                catch (_: Exception) { throw MediaMaintainBlocked("写入响应无法解析") }
            }
            need(obj.opt("code")?.toString() == "0", "网盘未确认操作成功")
            return obj.optJSONObject("data")?.optString("task_id")
                ?.takeIf { QuarkDriveBrowser.validFolderId(it) }
        } finally { connection?.disconnect() }
    }

    private fun awaitMove(id: String?, cookie: String?, agent: String?) {
        if (id == null) return
        for (iteration in 0 until 10) {
            val state = try { QuarkShareTransfer.task(id, cookie, agent).state }
                catch (_: Exception) { QuarkTransferState.UNKNOWN }
            if (state != QuarkTransferState.PENDING &&
                state != QuarkTransferState.RUNNING) return
            try { Thread.sleep(700) } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            }
        }
    }

    private fun record(source: ScannedCloudItem?, area: ScannedArea,
                       step: MediaMaintainStep, tracked: Boolean, tmdbId: Int): JSONObject =
        JSONObject().put("operation", step.operation)
            .put("fileId", source?.fid ?: "")
            .put("oldPath", source?.path ?: "")
            .put("oldName", source?.name ?: "")
            .put("parentId", source?.parentFid ?: "")
            .put("size", source?.size ?: -1L)
            .put("mediaRoot", area.rootFid)
            .put("to", step.to)
            .put("destId", step.rootId)
            .put("workId", step.movieFolderId ?: "")
            .put("movieFolder", step.movieFolder)
            .put("newName", step.filename)
            .put("title", step.title).put("year", step.year)
            .put("tmdbId", tmdbId).put("tracked", tracked)
            .put("startedAt", System.currentTimeMillis())

    private fun verify(ctx: Context, record: JSONObject,
                       cookie: String?, agent: String?): MediaMaintainResult {
        return try {
            val action = record.getString("operation")
            need(action in setOf("mkdir_root", "mkdir_work", "move", "rename"),
                "防重记录中存在未知操作")
            val oldPath = record.optString("oldPath")
            val required = setOf("/Media") +
                listOfNotNull(oldPath.takeIf { it.isNotBlank() }
                    ?.let { MediaDirectoryRules.parentPath(it) })
            val target = record.getString("to")
            val destination = MediaDirectoryRules.parentPath(target)
            val area = mediaArea(required + destination, emptySet(), cookie, agent)
            common(area)
            need(area.rootFid == record.getString("mediaRoot"),
                "Media 根目录 FID 已变化")
            val to = record.getString("to")
            val destId = record.getString("destId")
            val name = record.getString("newName")
            val fid = record.optString("fileId")
            val old = record.optString("oldPath")
            val size = record.optLong("size", -1L)
            val workName = record.optString("movieFolder")
            val source = area.entries.filter { it.fid == fid }
            if (action == "mkdir_root") {
                if (fid.isNotBlank()) {
                    need(source.size == 1 && source.single().path == old &&
                        source.single().size == size,
                        "标准分类目录创建后原始电影文件发生变化")
                }
                need(to in setOf(MediaDirectoryRules.MOVIES, MediaDirectoryRules.SHOWS) &&
                    destId == area.rootFid, "分类目录记录不合法")
                val found = area.entries.filter {
                    it.parentFid == area.rootFid && it.path == to && it.folder
                }
                need(found.size == 1 && found.single().name == to.substringAfterLast('/') &&
                    area.entries.count {
                        it.parentFid == area.rootFid &&
                            it.name.equals(to.substringAfterLast('/'), ignoreCase = true)
                    } == 1, "标准分类目录尚未唯一确认")
            } else if (action == "mkdir_work") {
                need(to == MediaDirectoryRules.MOVIES + "/" + workName &&
                    area.entries.count {
                        it.path == MediaDirectoryRules.MOVIES &&
                            it.fid == destId && it.folder
                    } == 1, "电影分类目录 ID 与记录不一致")
                need(area.entries.count {
                    it.parentFid == destId && it.path == to && it.folder &&
                        it.name == workName
                } == 1, "标准作品文件夹尚未唯一确认")
                need(source.size == 1 && source.single().path == old &&
                    source.single().size == size, "源视频状态已变化，需人工核对")
            } else {
                need(QuarkDriveBrowser.validFolderId(fid) && size >= 0 &&
                    source.size == 1 && !source.single().folder &&
                    source.single().size == size &&
                    record.getString("movieFolder").isNotBlank(),
                    "未找到唯一同 FID、同大小的真实文件")
                val result = source.single()
                if (action == "move") {
                    need(to == result.path && result.name == record.getString("oldName") &&
                        result.parentFid == destId && result.path != old &&
                        area.entries.none { it.path == old },
                        "文件未可靠地迁移到作品目录")
                    need(area.entries.count {
                        it.fid == destId && it.path ==
                            MediaDirectoryRules.MOVIES + "/" + workName && it.folder
                    } == 1, "目标作品目录 ID 已变化")
                } else {
                    need(to == result.path && result.name == name &&
                        result.parentFid == record.getString("parentId") &&
                        result.path != old &&
                        area.entries.none {
                            it.parentFid == result.parentFid &&
                                it.name == record.getString("oldName")
                        }, "文件 Rename 的新名称、旧名称或父目录不能确定")
                }
                val before = ScannedCloudItem("Media", fid,
                    record.getString("parentId"), old,
                    record.getString("oldName"), false, size)
                if (!record.optBoolean("companion")) {
                    need(MediaMovieBindingStore(ctx).migrateVerified(
                        before, result, record.getInt("tmdbId")),
                        "云端已完成操作，但 TMDB 文件身份无法同步，继续锁定")
                }
                need(migratePublication(ctx, record,
                    MediaDirectoryRules.parentPath(result.path), result.name),
                    "云端已完成操作，但本机发布记录无法同步，继续锁定")
            }
            need(prefs(ctx).edit().remove(PENDING).commit(),
                "操作已核实但本地防重锁无法解除")
            MediaMaintainResult(true, "已通过云端 GET 核实：" + when (action) {
                "mkdir_root" -> "标准分类目录创建成功"
                "mkdir_work" -> "电影作品目录创建成功"
                "move" -> "同一 FID 真实 Move 到标准作品目录，发布记录已同步"
                else -> "同一 FID 真实 Rename，发布记录已同步"
            } + "；请重新扫描后继续下一步")
        } catch (e: Exception) {
            MediaMaintainResult(false,
                ((e as? MediaMaintainBlocked)?.reason ?: "读取、文件身份或记录异常") +
                "；保留未决防重锁，仅允许 GET 核实，禁止重复写入")
        }
    }

    private fun executeStep(ctx: Context, area: ScannedArea, source: ScannedCloudItem?,
                            step: MediaMaintainStep, confirmed: Boolean,
                            cookie: String?, agent: String?,
                            companionOwner: ScannedCloudItem? = null): MediaMaintainResult {
        if (!confirmed) return MediaMaintainResult(false, "缺少真实文件操作授权")
        if (hasPending(ctx) || otherPending(ctx))
            return MediaMaintainResult(false, "已有未核实云端操作，禁止再提交")
        val r: JSONObject
        val url: String
        val data: JSONObject
        try {
            session(cookie, agent)
            val sourceParents = listOfNotNull(source, companionOwner)
                .map { MediaDirectoryRules.parentPath(it.path) }.toSet()
            val targetPath = if (source == null) step.to
                else MediaDirectoryRules.MOVIES + "/" + step.movieFolder
            val freshArea = mediaArea(sourceParents + "/Media", setOf(targetPath), cookie, agent)
            need(area.rootFid == freshArea.rootFid && area.complete,
                "Media 根目录已变化，请重新核对")
            // A change in an unrelated directory does not invalidate this operation.
            // The existing prepare/rootStep/prepareCompanion rules revalidate the
            // exact selected object, destination IDs, collisions and confirmed step.
            val operation = step.operation ?: throw MediaMaintainBlocked("整理已完成，无需云端写入")
            val checkStep = if (source == null) {
                val type = if (step.to == MediaDirectoryRules.MOVIES)
                    MediaCollectionType.MOVIE else MediaCollectionType.SERIES
                rootStep(freshArea, type)
                    ?: throw MediaMaintainBlocked("标准分类目录已经存在")
            } else if (companionOwner != null) {
                prepareCompanion(ctx, freshArea, companionOwner, source,
                    step.filename, step.title, step.year, requireNotNull(step.approvedNaming))
            } else prepare(ctx, freshArea, source, step.title, step.year,
                requireNotNull(step.approvedNaming))
            need(checkStep == step && checkStep.operation == operation,
                "重新核实的动作已与确认页面不同，不允许执行")
            val matchId = if (source == null) 0 else
                MediaMovieBindingStore(ctx).read(companionOwner ?: source)?.tmdbId
                    ?: throw MediaMaintainBlocked("TMDB 绑定已变化，停止云端写入")
            val tracked = if (source == null || companionOwner != null)
                false else validatePublished(ctx, source)
            r = record(source, freshArea, step, tracked, matchId)
                .put("companion", companionOwner != null)
            if (operation == "mkdir_root" || operation == "mkdir_work") {
                val newFolderName = step.to.substringAfterLast('/')
                data = JSONObject().put("pdir_fid", step.rootId)
                    .put("file_name", newFolderName)
                    .put("dir_path", "").put("dir_init_lock", false)
                url = CREATE
            } else if (operation == "move") {
                val fileForMove = source ?: throw MediaMaintainBlocked("Move 缺少来源文件")
                val targetId = step.movieFolderId
                    ?: throw MediaMaintainBlocked("Move 目标目录不存在")
                data = JSONObject().put("action_type", 1)
                    .put("to_pdir_fid", targetId)
                    .put("filelist", JSONArray().put(fileForMove.fid))
                    .put("exclude_fids", JSONArray())
                url = MOVE
            } else {
                need(operation == "rename", "不允许的文件操作")
                val fileForRename = source ?: throw MediaMaintainBlocked("Rename 缺少来源文件")
                data = JSONObject().put("fid", fileForRename.fid)
                    .put("file_name", step.filename)
                url = RENAME
            }
        } catch (e: Exception) {
            return MediaMaintainResult(false, "未提交：" +
                ((e as? MediaMaintainBlocked)?.reason ?: "选中资源、目录或会话已变化"))
        }
        synchronized(QuarkMoveGate.monitor) {
            if (writing || QuarkMoveGate.active || hasPending(ctx) || otherPending(ctx))
                return MediaMaintainResult(false, "已有云端文件写入正在执行")
            try {
                step.approvedNaming?.let(MediaScrapeNaming::requireCurrent)
            } catch (e: IllegalArgumentException) {
                return MediaMaintainResult(false, e.message ?: "命名插件状态已变更")
            }
            writing = true
            QuarkMoveGate.active = true
            if (!prefs(ctx).edit().putString(PENDING, r.toString()).commit()) {
                writing = false
                QuarkMoveGate.active = false
                return MediaMaintainResult(false, "防重记录持久化失败，未发写入请求")
            }
        }
        var issue = ""
        try {
            try {
                val task = postOnce(url, data, cookie, agent)
                if (step.operation == "move") awaitMove(task, cookie, agent)
            } catch (e: Exception) {
                issue = (e as? MediaMaintainBlocked)?.reason ?: "网络返回不确定"
            }
            // Quark may acknowledge folder creation before directory-list GET
            // reflects it. Retry ONLY the read-only verification, never POST.
            var outcome = verify(ctx, r, cookie, agent)
            if (!outcome.verified && step.operation in setOf("mkdir_root", "mkdir_work")) {
                for (attempt in 1..2) {
                    if (!hasPending(ctx)) break
                    try { Thread.sleep(750) } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    }
                    outcome = verify(ctx, r, cookie, agent)
                    if (outcome.verified) break
                }
            }
            return if (outcome.verified || issue.isBlank()) outcome
                else outcome.copy(message = issue + "；" + outcome.message)
        } finally {
            synchronized(QuarkMoveGate.monitor) {
                writing = false
                QuarkMoveGate.active = false
            }
        }
    }

    fun executeMovie(ctx: Context, area: ScannedArea, source: ScannedCloudItem,
                     englishTitle: String, releaseYear: Int, confirmed: Boolean,
                     cookie: String?, agent: String?,
                     approvedNaming: ScrapeReadyMovieName,
                     approvedStep: MediaMaintainStep? = null): MediaMaintainResult {
        val step = try { prepare(ctx, area, source, englishTitle, releaseYear, approvedNaming) }
            catch (e: Exception) {
                return MediaMaintainResult(false,
                    "整理计划不合法：" + ((e as? MediaMaintainBlocked)?.reason ?: "请重扫 Media"))
            }
        if (approvedStep != null && approvedStep != step)
            return MediaMaintainResult(false, "已审核的整理步骤变化，请重新审核")
        return executeStep(ctx, area, source, step, confirmed, cookie, agent)
    }

    fun executeRoot(ctx: Context, area: ScannedArea, type: MediaCollectionType,
                    confirmed: Boolean, cookie: String?, agent: String?): MediaMaintainResult {
        val step = try { rootStep(area, type) } catch (e: Exception) {
            return MediaMaintainResult(false, (e as? MediaMaintainBlocked)?.reason
                ?: "分类根目录状态异常")
        } ?: return MediaMaintainResult(false, "标准分类根目录已经存在，无需创建")
        return executeStep(ctx, area, null, step, confirmed, cookie, agent)
    }

    /** Recovery after process death: GET only, never another POST. */
    fun reconcile(ctx: Context, cookie: String?, agent: String?): MediaMaintainResult {
        val raw = prefs(ctx).getString(PENDING, null)
            ?: return MediaMaintainResult(false, "没有等待核验的 Media 整理记录")
        val json = try { JSONObject(raw) } catch (_: Exception) {
            return MediaMaintainResult(false, "防重记录损坏；继续锁定，不允许重试")
        }
        return verify(ctx, json, cookie, agent)
    }
}
