package com.rexmee.app.core

import android.content.Context
import com.rexmee.app.storage.LibraryMovieBindingStore
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

data class MovieOrganizeOutcome(val verified: Boolean, val message: String)
data class MovieOrganizePreparation(
    val plan: MovieOrganizePlan,
    val operation: String?,
    val reason: String
)

/**
 * M6-23: ONE user-confirmed production movie write per invocation.
 * A completed Create Folder / Rename never triggers Move automatically.
 * Every POST gets a durable pending ticket first. Recovery performs only GET.
 */
object QuarkMovieOrganizer {
    private const val PREF = "rexmee.quark.movie-organize.v1"
    private const val PENDING = "pending"
    private const val HOST = "drive-pc.quark.cn"
    private const val MKDIR = "https://drive-pc.quark.cn/1/clouddrive/file?pr=ucpro&fr=pc"
    private const val RENAME = "https://drive-pc.quark.cn/1/clouddrive/file/rename?pr=ucpro&fr=pc"
    private const val MAX_BODY = 64 * 1024
    @Volatile private var writing = false
    private class Block(val why: String) : Exception(why)
    private fun check(value: Boolean, explanation: String) {
        if (!value) throw Block(explanation)
    }
    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    fun hasPending(ctx: Context): Boolean = !prefs(ctx).getString(PENDING, null).isNullOrBlank()
    private fun otherPending(ctx: Context): Boolean =
        QuarkLibraryPublisher.hasPending(ctx) || QuarkMediaReturner.hasPending(ctx) ||
            QuarkMoveProbe.hasPending(ctx) || QuarkOrganizeProbe.hasPending(ctx) ||
            QuarkMediaMaintainer.hasPending(ctx) ||
            QuarkMediaEmptyFolderCleaner.hasPending(ctx) ||
        QuarkSidecarReplacement.hasPending(ctx)

    /** Only the canonical /Media/Movies category root is a write destination. */
    fun categoryParent(parent: ScannedCloudItem): Boolean =
        parent.area == "Media" && parent.folder &&
            MediaDirectoryRules.collectionRoot(parent.path, MediaCollectionType.MOVIE)

    fun prepare(ctx: Context, snapshot: DualScanResult, source: ScannedCloudItem,
                mediaParent: ScannedCloudItem,
                approvedNaming: ScrapeReadyMovieName? = null): MovieOrganizePreparation {
        check(snapshot.coversOperation(source, mediaParent),
            "需要本次来源与目标目录的真实读取结果")
        return prepareVerified(ctx, snapshot, source, mediaParent, approvedNaming)
    }

    private fun prepareVerified(ctx: Context, snapshot: DualScanResult, source: ScannedCloudItem,
                                mediaParent: ScannedCloudItem,
                                approvedNaming: ScrapeReadyMovieName?): MovieOrganizePreparation {
        check(snapshot.library.complete && snapshot.media.complete,
            "涉及目录读取不完整")
        check(snapshot.library.entries.count { it == source } == 1 &&
            snapshot.media.entries.count { it == mediaParent } == 1 &&
            source.area == "Library" && !source.folder && categoryParent(mediaParent) &&
            source.size != null && source.size >= 0L, "文件或电影分类目录无效")
        check(source.path.startsWith("/Library/") &&
            source.path.endsWith("/" + source.name) &&
            source.path.split('/').none { it.startsWith("RexMee-") } &&
            QuarkDriveBrowser.validFolderId(source.fid) &&
            QuarkDriveBrowser.validFolderId(source.parentFid) &&
            QuarkDriveBrowser.validFolderId(mediaParent.fid),
            "测试文件、非法目录或文件身份异常")
        LibraryResourcePolicy.requireRenameSafe(ctx, source)
        val binding = LibraryMovieBindingStore(ctx).read(source)
            ?: throw Block("必须先完成此 Library 文件的 TMDB 人工身份绑定")
        val english = MediaOrganizePlan.englishTitle(binding, source)
            ?: throw Block("无法确定规范英文标题")
        val plan = MediaOrganizePlan.preview(
            source, english, binding.year.toInt(), snapshot.media, mediaParent, binding.id, approvedNaming
        ) ?: throw Block("作品名、年份或文件后缀无法可靠生成标准命名")
        check(!plan.conflict, "目标电影目录或文件发生同名冲突")
        if (plan.namingRequired) check(snapshot.library.entries.none {
            it.parentFid == source.parentFid && it.name == plan.suggestedName &&
                it.fid != source.fid
        }, "Library 源目录已有同名文件，禁止 Rename 覆盖")
        check(plan.suggestedFolder == mediaParent.path + "/" +
            plan.approvedNaming.folder,
            "目标目录命名校验失败")
        val operation = when {
            plan.needsNewFolder -> "mkdir"
            plan.namingRequired -> "rename"
            else -> null
        }
        return MovieOrganizePreparation(plan, operation,
            when (operation) {
                "mkdir" -> "先创建唯一作品目录；完成后重新扫描全部，再继续 Rename"
                "rename" -> "将 Library 中的原始文件重命名；完成后重新扫描全部"
                else -> "文件和作品文件夹已就绪；重新扫描全部，选择作品文件夹人工上架"
            })
    }

    private fun fresh(source: ScannedCloudItem, mediaParentPath: String, workPath: String,
                      cookie: String?, ua: String?): DualScanResult {
        val library = QuarkDualLibraryScanner.scanPaths("Library",
            setOf(MediaDirectoryRules.parentPath(source.path)), emptySet(), cookie, ua)
        check(library.complete, library.message)
        val media = QuarkDualLibraryScanner.scanPaths("Media", setOf(mediaParentPath),
            setOf(workPath), cookie, ua)
        check(media.complete, media.message)
        return DualScanResult(library, media, false)
    }

    private fun matchingSource(snapshot: DualScanResult, source: ScannedCloudItem): Boolean =
        snapshot.library.entries.count { it == source } == 1

    private fun pending(ctx: Context): JSONObject? =
        prefs(ctx).getString(PENDING, null)?.let { JSONObject(it) }

    private fun sourceOf(j: JSONObject): ScannedCloudItem {
        val name = j.getString("oldName")
        val path = j.getString("oldPath")
        val id = j.getString("fileId")
        val parent = j.getString("libraryParent")
        val size = j.getLong("size")
        check(name.isNotBlank() && path.endsWith("/" + name) &&
            path.startsWith("/Library/") && QuarkDriveBrowser.validFolderId(id) &&
            QuarkDriveBrowser.validFolderId(parent) && size >= 0,
            "记录中的 Library 文件身份异常")
        return ScannedCloudItem("Library", id, parent, path, name, false, size)
    }

    private fun post(urlText: String, payload: JSONObject, cookie: String?, ua: String?) {
        check(!cookie.isNullOrBlank() && cookie.length <= 16_384 &&
            cookie.none { it == '\r' || it == '\n' } &&
            !ua.isNullOrBlank() && ua.contains("X11; Linux x86_64"),
            "夸克电脑版登录会话无效")
        val url = URL(urlText)
        check(url.protocol == "https" && url.host == HOST && url.port == -1,
            "网盘写入接口主机不可信")
        val bytes = payload.toString().toByteArray(Charsets.UTF_8)
        check(bytes.size < 4096, "写入请求长度异常")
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
                setRequestProperty("Cache-Control", "no-store")
            }
            conn.outputStream.use { it.write(bytes) }
            check(conn.responseCode == 200, "真实写入 HTTP 返回未知")
            val result = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    check(out.size() + n <= MAX_BODY, "接口响应过大")
                    out.write(buffer, 0, n)
                }
                out.toString("UTF-8")
            }
            val response = try { JSONObject(result) }
                catch (_: Exception) { throw Block("真实写入结果无法解析") }
            check(response.opt("code")?.toString() == "0", "写入接口未明确确认成功")
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Verify the EXACT recorded parent and one FID, without sending another POST.
     * If rename verification succeeds, move the TMDB binding within the same FID
     * before clearing the durable pending ticket; can replay after a process death.
     */
    private fun verify(ctx: Context, j: JSONObject,
                       cookie: String?, ua: String?): MovieOrganizeOutcome {
        return try {
            val type = j.getString("type")
            check(type == "mkdir" || type == "rename", "未知操作记录类型")
            val source = sourceOf(j)
            val category = j.getString("mediaParentPath")
            val actual = fresh(source, category, category + "/" + j.getString("movieFolder"), cookie, ua)
            check(actual.library.rootFid == j.getString("libraryRoot") &&
                actual.media.rootFid == j.getString("mediaRoot"),
                "云端双库根目录已变化")
            val mediaParentId = j.getString("mediaParent")
            val mediaParentPath = j.getString("mediaParentPath")
            check(actual.media.entries.count {
                it.fid == mediaParentId && it.path == mediaParentPath &&
                    it.folder && categoryParent(it)
            } == 1, "Media 分类目录已改变")
            val workName = j.getString("movieFolder")
            check(workName.length in 1..200 &&
                workName.none { it.isISOControl() || it in "<>:\"/\\|?*" } &&
                !workName.endsWith('.') && !workName.endsWith(' '),
                "作品文件夹名称不合法")
            val children = actual.media.entries.filter {
                it.parentFid == mediaParentId && it.name == workName
            }
            check(children.size == 1 && children.single().folder,
                "目标作品目录未唯一确认，保留锁定")
            if (type == "mkdir") {
                check(children.single().fid != mediaParentId &&
                    matchingSource(actual, source), "文件状态或新目录发生变化")
            } else {
                check(children.single().fid == j.getString("existingFolderFid"),
                    "已有 Media 作品目录 ID 已变化")
                check(j.getString("newName") != source.name &&
                    j.getString("newName").isNotBlank(), "重命名记录异常")
                val newName = j.getString("newName")
                val matched = actual.library.entries.filter { it.fid == source.fid }
                check(matched.size == 1 && matched.single().name == newName &&
                    matched.single().parentFid == source.parentFid &&
                    matched.single().size == source.size && !matched.single().folder &&
                    matched.single().path == source.path.substringBeforeLast('/') + "/" + newName &&
                    actual.library.entries.none {
                        it.parentFid == source.parentFid && it.name == source.name
                    } && actual.library.entries.count {
                        it.parentFid == source.parentFid && it.name == newName
                    } == 1, "同一 FID／大小／父目录的 Rename 尚未可靠确认")
                check(LibraryMovieBindingStore(ctx).migrateVerifiedRename(
                    source, newName, j.getInt("tmdbId")),
                    "云端已重命名，但 TMDB 本机绑定未能迁移")
            }
            check(prefs(ctx).edit().remove(PENDING).commit(),
                "操作已核实，但防重状态持久化未完成")
            MovieOrganizeOutcome(true,
                if (type == "mkdir")
                    "真实电影作品目录已创建并核实；请扫描全部，继续下一步"
                else "Library 文件 Rename 已核实且 TMDB 绑定已迁移；请扫描全部")
        } catch (e: Exception) {
            MovieOrganizeOutcome(false,
                ((e as? Block)?.why ?: "读取／本地记录不一致") +
                "；保留未决防重锁，不会自动重试")
        }
    }

    fun readyForPublication(ctx: Context, draft: LibraryPublishDraft): Boolean {
        if (draft.type != PublishMediaType.MOVIE) return true
        if (draft.source.size == null || draft.source.size < 0L) return false
        return try {
            LibraryResourcePolicy.requirePublishable(ctx, draft.source)
            val match = LibraryMovieBindingStore(ctx).read(draft.source) ?: return false
            val title = MediaOrganizePlan.englishTitle(match, draft.source) ?: return false
            draft.reviewedName?.let { reviewed ->
                MediaScrapeNaming.requireCurrent(reviewed)
                return reviewed.metadataId == match.id && reviewed.filename == draft.source.name &&
                    draft.target.path == MediaDirectoryRules.MOVIES + "/" + reviewed.folder &&
                    draft.target.folder && draft.target.name == reviewed.folder &&
                    draft.to.lastOrNull()?.id == draft.target.fid
            }
            val naming = MediaOrganizePlan.preview(draft.source, title,
                match.year.toInt(), ScannedArea("Media", null, emptyList(), false, ""),
                null, match.id)
                ?: return false
            val folder = naming.approvedNaming.folder
            val parent = MediaDirectoryRules.parentPath(draft.target.path)
            MediaDirectoryRules.collectionRoot(parent, MediaCollectionType.MOVIE) &&
                draft.target.path == parent + "/" + folder &&
                draft.target.name == folder && draft.target.folder &&
                naming.suggestedName == draft.source.name &&
                draft.to.lastOrNull()?.id == draft.target.fid
        } catch (_: Exception) { false }
    }

    /** At most one POST; stage choice is derived fresh, never caller-picked. */
    fun execute(ctx: Context, selected: DualScanResult, source: ScannedCloudItem,
                mediaParent: ScannedCloudItem, userConfirmed: Boolean,
                cookie: String?, ua: String?, approved: MovieOrganizePreparation,
                current: () -> Boolean = { true }): MovieOrganizeOutcome {
        if (!userConfirmed) return MovieOrganizeOutcome(false, "缺少明确的人工确认")
        if (hasPending(ctx) || otherPending(ctx))
            return MovieOrganizeOutcome(false, "存在未决云端操作，禁止新提交")
        val operation: String
        val record: JSONObject
        val request: JSONObject
        val url: String
        try {
            val initial = prepare(ctx, selected, source, mediaParent, approved.plan.approvedNaming)
            check(initial == approved, "整理计划已变化，请重新审核")
            operation = initial.operation
                ?: return MovieOrganizeOutcome(false, "文件和目录已经整理就绪；请单独人工上架")
            val actual = fresh(source, mediaParent.path, initial.plan.suggestedFolder, cookie, ua)
            check(matchingSource(actual, source) &&
                actual.media.entries.count { it == mediaParent } == 1 &&
                actual.library.rootFid == selected.library.rootFid &&
                actual.media.rootFid == selected.media.rootFid,
                "实时双库与界面选中内容不一致")
            val checked = prepareVerified(ctx, actual, source, mediaParent, approved.plan.approvedNaming)
            check(checked.operation == operation &&
                checked.plan == initial.plan,
                "真实云端整理计划与界面快照发生变化，请重新扫描")
            val match = LibraryMovieBindingStore(ctx).read(source)
                ?: throw Block("本机 TMDB 身份记录已变更")
            val folderName = checked.plan.suggestedFolder.substringAfterLast('/')
            record = JSONObject().put("type", operation)
                .put("fileId", source.fid).put("oldName", source.name)
                .put("oldPath", source.path).put("size", source.size)
                .put("libraryParent", source.parentFid)
                .put("libraryRoot", actual.library.rootFid)
                .put("mediaRoot", actual.media.rootFid)
                .put("mediaParent", mediaParent.fid)
                .put("mediaParentPath", mediaParent.path)
                .put("movieFolder", folderName)
                .put("existingFolderFid", checked.plan.folderExistingFid ?: JSONObject.NULL)
                .put("tmdbId", match.id)
                .put("newName", checked.plan.suggestedName)
                .put("startedAt", System.currentTimeMillis())
            if (operation == "mkdir") {
                check(checked.plan.needsNewFolder && !checked.plan.conflict,
                    "目标目录存在或冲突")
                request = JSONObject().put("pdir_fid", mediaParent.fid)
                    .put("file_name", folderName)
                    .put("dir_path", "").put("dir_init_lock", false)
                url = MKDIR
            } else {
                check(checked.plan.namingRequired &&
                    checked.plan.folderExistingFid != null && !checked.plan.conflict,
                    "未核实最终作品目录，拒绝重命名")
                request = JSONObject().put("fid", source.fid)
                    .put("file_name", checked.plan.suggestedName)
                url = RENAME
            }
        } catch (e: Exception) {
            return MovieOrganizeOutcome(false,
                "未提交：" + ((e as? Block)?.why
                    ?: (e as? LibraryCareBlocked)?.detail ?: "数据或登录状态异常"))
        }
        synchronized(QuarkMoveGate.monitor) {
            if (!current() || writing || QuarkMoveGate.active || hasPending(ctx) || otherPending(ctx))
                return MovieOrganizeOutcome(false, "其他网盘写入尚未完成")
            try { LibraryResourcePolicy.requireRenameSafe(ctx, source) }
            catch (_: Exception) { return MovieOrganizeOutcome(false, "资源管理状态已经改变") }
            try {
                MediaScrapeNaming.requireCurrent(approved.plan.approvedNaming)
            } catch (e: IllegalArgumentException) {
                return MovieOrganizeOutcome(false, e.message ?: "命名插件状态已变化")
            }
            writing = true
            QuarkMoveGate.active = true
            if (!prefs(ctx).edit().putString(PENDING, record.toString()).commit()) {
                writing = false
                QuarkMoveGate.active = false
                return MovieOrganizeOutcome(false, "持久化防重记录失败，未发出 POST")
            }
        }
        var issue = ""
        try {
            try { post(url, request, cookie, ua) }
            catch (e: Exception) {
                issue = (e as? Block)?.why ?: "接口网络结果未知"
            }
            val outcome = verify(ctx, record, cookie, ua)
            return if (outcome.verified || issue.isBlank()) outcome else
                outcome.copy(message = issue + "；" + outcome.message)
        } finally {
            synchronized(QuarkMoveGate.monitor) {
                writing = false
                QuarkMoveGate.active = false
            }
        }
    }

    /** Strictly GET-only recovery. No repeat POST, rollback, overwrite or deletion. */
    fun reconcile(ctx: Context, cookie: String?, ua: String?): MovieOrganizeOutcome {
        val record = try { pending(ctx) } catch (_: Exception) {
            return MovieOrganizeOutcome(false, "防重复记录无法解析；保持锁定")
        } ?: return MovieOrganizeOutcome(false, "当前不存在待核实的正式整理操作")
        return verify(ctx, record, cookie, ua)
    }
}
