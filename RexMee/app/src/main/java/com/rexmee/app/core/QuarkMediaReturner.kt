package com.rexmee.app.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Only resources locally confirmed as published by RexMee may be returned. */
data class PublishedResource(
    val fileId: String,
    val name: String,
    val mediaFolderPath: String,
    val mediaType: PublishMediaType,
    val sizeBytes: Long?,
    val originalLibraryPath: String?
)
data class ReturnPlan(
    val record: PublishedResource,
    val source: ScannedCloudItem,
    val target: ScannedCloudItem,
    val mediaChain: List<PublishFolder>,
    val libraryChain: List<PublishFolder>,
    val reason: String
)
data class ReturnOutcome(val verified: Boolean, val message: String)
internal class ReturnBlocked(val explanation: String) : Exception()

/**
 * M6-18: only local published records, one real cloud file per operation.
 *
 * Persist local REVOKED_PENDING_RETURN in one transaction before POST.
 * Never delete, copy, rename, create directories, retry POST or claim that
 * external player direct-link caches were revoked.
 */
object QuarkMediaReturner {
    private const val PREF = "rexmee_quark_publication_v1"
    private const val PENDING = "pending_return"
    private const val MOVE_URL = "https://drive-pc.quark.cn/1/clouddrive/file/move?pr=ucpro&fr=pc"
    private const val HOST = "drive-pc.quark.cn"
    private const val MAX_PAGES = 100
    private const val MAX_BODY = 64 * 1024
    @Volatile private var running = false

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    fun hasPending(ctx: Context): Boolean =
        !prefs(ctx).getString(PENDING, null).isNullOrBlank()

    private fun requireSafe(ok: Boolean, error: String) {
        if (!ok) throw ReturnBlocked(error)
    }

    /** No cloud login needed to show locally recorded published resources. */
    fun publishedItems(ctx: Context): List<PublishedResource> =
        prefs(ctx).all.filterKeys { it.startsWith("published:") }
            .mapNotNull { (_, data) ->
                val j = try { JSONObject(data as? String ?: return@mapNotNull null) }
                    catch (_: Exception) { return@mapNotNull null }
                if (j.optString("state") != "MEDIA_PUBLISHED_VERIFIED") return@mapNotNull null
                val fid = j.optString("fileId")
                val name = j.optString("fileName")
                val path = j.optString("location")
                val type = try { PublishMediaType.valueOf(j.optString("type")) }
                    catch (_: Exception) { return@mapNotNull null }
                if (!QuarkDriveBrowser.validFolderId(fid) || name.isBlank() ||
                    !path.startsWith("/Media/") ||
                    !QuarkLibraryPublisher.targetMatches(type, path) ||
                    name.startsWith(QuarkMoveProbe.FILE_PREFIX)) return@mapNotNull null
                val size = if (j.has("sizeBytes") && !j.isNull("sizeBytes"))
                    j.optLong("sizeBytes") else null
                PublishedResource(fid, name, path, type, size,
                    j.optString("originalLibraryPath").takeIf { it.startsWith("/Library") })
            }.sortedWith(compareBy({ it.name.lowercase(java.util.Locale.ROOT) }, { it.fileId }))

    private fun route(area: ScannedArea, fid: String): List<PublishFolder> {
        requireSafe(area.complete && area.rootFid != null,
            "目录扫描不完整，无法进行下架")
        val root = area.rootFid ?: throw ReturnBlocked("无法定位网盘根目录")
        val byId = area.entries.associateBy { it.fid }
        val parts = ArrayList<PublishFolder>()
        val seen = HashSet<String>()
        var current = fid
        while (current != root) {
            requireSafe(seen.add(current) && seen.size <= 32, "文件夹父级链循环或过深")
            val row = byId[current]
            requireSafe(row != null && row.folder && row.area == area.name,
                "目录不属于已扫描的资源库")
            val folder = row ?: throw ReturnBlocked("文件夹不可核实")
            requireSafe(folder.name.isNotBlank() && !folder.name.contains('/'),
                "云端目录名不符合安全规则")
            parts.add(PublishFolder(folder.fid, folder.name))
            current = folder.parentFid
        }
        parts.reverse()
        return listOf(PublishFolder(root, area.name)) + parts
    }

    private fun render(route: List<PublishFolder>): String =
        route.joinToString(separator = "/", prefix = "/") { it.name }

    /** Snapshot-only checks; exact live re-read happens immediately before POST. */
    fun plan(snapshot: DualScanResult, record: PublishedResource,
             source: ScannedCloudItem, target: ScannedCloudItem, reason: String): ReturnPlan {
        requireSafe(snapshot.jointlyScanned && snapshot.library.complete && snapshot.media.complete,
            "需要同一次完整扫描 Library 和 Media，禁止用分次缓存下架")
        requireSafe(source.area == "Media" && !source.folder &&
            snapshot.media.entries.count { it == source && it.fid == record.fileId } == 1 &&
            source.name == record.name &&
            (record.sizeBytes == null || source.size == record.sizeBytes),
            "来源未与上架记录和 Media 扫描匹配")
        val rootTarget = snapshot.library.rootFid == target.fid &&
            target.path == "/Library" && target.folder && target.area == "Library"
        requireSafe(rootTarget ||
            (target.area == "Library" && target.folder &&
                snapshot.library.entries.count { it == target } == 1),
            "回库目标必须是实际存在的 Library 文件夹")
        requireSafe(QuarkDriveBrowser.validFolderId(source.fid) &&
            QuarkDriveBrowser.validFolderId(target.fid) &&
            source.fid != target.fid && target.fid != "0",
            "来源或目标 ID 无效")
        val mediaChain = route(snapshot.media, source.parentFid)
        val libraryChain = route(snapshot.library, target.fid)
        requireSafe(render(mediaChain) == record.mediaFolderPath &&
            render(mediaChain) + "/" + source.name == source.path,
            "来源实际路径与发布记录不符")
        requireSafe(render(libraryChain) == target.path &&
            !libraryChain.any { it.name == QuarkMoveProbe.FOLDER } &&
            !mediaChain.any { it.name == QuarkMoveProbe.FOLDER } &&
            !source.name.startsWith(QuarkMoveProbe.FILE_PREFIX),
            "测试目录或回库路径异常")
        requireSafe(QuarkLibraryPublisher.targetMatches(record.mediaType, source.path),
            "Media 所在分类与发布记录不符")
        val cleanReason = reason.trim()
        requireSafe(cleanReason.isNotBlank() && cleanReason.length <= 200 &&
            cleanReason.none { it.isISOControl() }, "请输入下架原因（不超过 200 字）")
        return ReturnPlan(record, source, target, mediaChain, libraryChain, cleanReason)
    }

    private fun all(fid: String, cookie: String?, ua: String?): List<QuarkDriveEntry> {
        requireSafe(QuarkDriveBrowser.validFolderId(fid), "目录 ID 无效")
        val all = ArrayList<QuarkDriveEntry>()
        val seen = HashSet<String>()
        for (page in 1..MAX_PAGES) {
            val batch = QuarkDriveBrowser.listFolder(fid, page, cookie, ua)
            requireSafe(batch.status == QuarkWebReadStatus.VERIFIED_READ, "目录 GET 失败：" + batch.status)
            for (item in batch.entries) {
                requireSafe(seen.add(item.fid), "分页出现重复 ID，结果不可靠")
                all.add(item)
            }
            if (!batch.hasMore) {
                requireSafe(batch.total == null || all.size == batch.total,
                    "分页不完整，禁止执行或报告成功")
                return all
            }
        }
        throw ReturnBlocked("文件列表分页达到上限，不执行下架")
    }

    private fun verifyRoute(chain: List<PublishFolder>, cookie: String?, ua: String?) {
        requireSafe(chain.isNotEmpty() && chain.size <= 33, "目录层级异常")
        var parent = "0"
        for (part in chain) {
            val folderList = all(parent, cookie, ua)
            requireSafe(folderList.count {
                it.isDirectory && it.fid == part.id && it.name == part.name
            } == 1 && folderList.count {
                it.isDirectory && it.name == part.name
            } == 1, "目录不存在、ID 改变或同名冲突")
            parent = part.id
        }
    }

    /** Return success only after GET both complete sides and same FID. */
    private fun verify(plan: ReturnPlan, cookie: String?, ua: String?,
                       after: Boolean): ReturnOutcome {
        verifyRoute(plan.mediaChain, cookie, ua)
        verifyRoute(plan.libraryChain, cookie, ua)
        val sourceRows = all(plan.mediaChain.last().id, cookie, ua)
        val targetRows = all(plan.libraryChain.last().id, cookie, ua)
        val id = plan.source.fid
        val name = plan.source.name
        val before = sourceRows.count {
            !it.isDirectory && it.fid == id && it.name == name &&
                (plan.source.size == null || it.sizeBytes == plan.source.size)
        } == 1
        val afterwards = targetRows.count {
            !it.isDirectory && it.fid == id && it.name == name &&
                (plan.source.size == null || it.sizeBytes == plan.source.size)
        } == 1
        val conflicts = targetRows.any {
            (it.fid == id && it.name != name) ||
            (it.fid != id && it.name == name)
        }
        return if (!after) {
            requireSafe(before && !afterwards && !conflicts,
                "Media 来源文件变化，或 Library 目标已有同名／ID 冲突")
            ReturnOutcome(false, "下架预检查通过")
        } else if (!before && afterwards && !conflicts &&
            sourceRows.none { it.fid == id || it.name == name }) {
            ReturnOutcome(true, "回库已核实：Media 来源消失，Library 目标存在同一文件 ID")
        } else ReturnOutcome(false, "两侧文件位置、文件 ID 或同名冲突未能核实，保留锁定")
    }

    private fun move(id: String, destination: String, cookie: String?, ua: String?) {
        requireSafe(QuarkDriveBrowser.validFolderId(id) &&
            QuarkDriveBrowser.validFolderId(destination) && destination != "0" &&
            !cookie.isNullOrBlank() && cookie.length <= 16_384 &&
            cookie.none { it == '\r' || it == '\n' } &&
            !ua.isNullOrBlank() && ua.contains("X11; Linux x86_64"),
            "Move 参数或会话不安全")
        val uri = URL(MOVE_URL)
        requireSafe(uri.protocol == "https" && uri.host == HOST && uri.port == -1,
            "网盘 Move 主机异常")
        val payload = JSONObject().put("action_type", 1)
            .put("to_pdir_fid", destination)
            .put("filelist", JSONArray().put(id))
            .put("exclude_fids", JSONArray())
            .toString().toByteArray(Charsets.UTF_8)
        var connection: HttpsURLConnection? = null
        try {
            connection = (uri.openConnection() as HttpsURLConnection).apply {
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
            connection.outputStream.use { it.write(payload) }
            requireSafe(connection.responseCode == 200, "Move HTTP 状态未知")
            val raw = connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    requireSafe(output.size() + count <= MAX_BODY, "Move 响应超过允许大小")
                    output.write(buffer, 0, count)
                }
                output.toString("UTF-8")
            }
            val obj = try { JSONObject(raw) } catch (_: Exception) {
                throw ReturnBlocked("Move 响应无法解析")
            }
            requireSafe(obj.opt("code")?.toString() == "0",
                "云盘未确认 Move 成功；保持待核实状态")
            val taskId = obj.optJSONObject("data")?.optString("task_id").orEmpty()
            if (QuarkDriveBrowser.validFolderId(taskId)) {
                for (attempt in 0 until 10) {
                    val state = try { QuarkShareTransfer.task(taskId, cookie, ua).state }
                        catch (_: Exception) { QuarkTransferState.UNKNOWN }
                    if (state != QuarkTransferState.PENDING &&
                        state != QuarkTransferState.RUNNING) break
                    try { Thread.sleep(700) } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    }
                }
            }
        } finally { connection?.disconnect() }
    }

    private fun makePending(plan: ReturnPlan): String = JSONObject()
        .put("id", plan.record.fileId).put("name", plan.record.name)
        .put("size", plan.source.size)
        .put("mediaPath", plan.record.mediaFolderPath)
        .put("type", plan.record.mediaType.name)
        .put("reason", plan.reason)
        .put("target", plan.target.path)
        .put("sourceChain", JSONArray().apply { plan.mediaChain.forEach {
            put(JSONObject().put("id", it.id).put("name", it.name))
        } })
        .put("targetChain", JSONArray().apply { plan.libraryChain.forEach {
            put(JSONObject().put("id", it.id).put("name", it.name))
        } })
        .put("createdAt", System.currentTimeMillis())
        .toString()

    private fun readPending(raw: String): ReturnPlan {
        val obj = JSONObject(raw)
        fun chain(key: String): List<PublishFolder> {
            val arr = obj.getJSONArray(key)
            requireSafe(arr.length() in 1..33, "待核实目录深度异常")
            return (0 until arr.length()).map { i ->
                val part = arr.getJSONObject(i)
                val id = part.getString("id")
                val name = part.getString("name")
                requireSafe(QuarkDriveBrowser.validFolderId(id) && name.isNotBlank() &&
                    !name.contains('/'), "操作记录中目录不合法")
                PublishFolder(id, name)
            }
        }
        val media = chain("sourceChain")
        val library = chain("targetChain")
        requireSafe(media.first().name == "Media" && library.first().name == "Library" &&
            render(media) == obj.getString("mediaPath") &&
            render(library) == obj.getString("target"), "下架操作记录方向异常")
        val fid = obj.getString("id")
        val name = obj.getString("name")
        requireSafe(QuarkDriveBrowser.validFolderId(fid) && name.isNotBlank() &&
            !name.contains('/'), "下架文件标识无效")
        val type = PublishMediaType.valueOf(obj.getString("type"))
        requireSafe(QuarkLibraryPublisher.targetMatches(type, render(media)),
            "待核实 Media 分类异常")
        val size = if (obj.isNull("size")) null else obj.getLong("size")
        val record = PublishedResource(fid, name, render(media), type, size, null)
        val source = ScannedCloudItem("Media", fid, media.last().id,
            render(media) + "/" + name, name, false, size)
        val target = ScannedCloudItem("Library", library.last().id,
            if (library.size == 1) "0" else library[library.lastIndex - 1].id,
            render(library), library.last().name, true, null)
        return ReturnPlan(record, source, target, media, library, obj.getString("reason"))
    }

    private fun recordReturned(ctx: Context, plan: ReturnPlan): Boolean {
        val record = JSONObject().put("fileId", plan.record.fileId)
            .put("fileName", plan.record.name)
            .put("mediaPath", plan.record.mediaFolderPath)
            .put("libraryPath", plan.target.path)
            .put("reason", plan.reason)
            .put("state", "LIBRARY_RETURNED_VERIFIED")
            .put("verifiedAt", System.currentTimeMillis())
        return prefs(ctx).edit()
            .putString("returned:" + plan.record.fileId, record.toString())
            .remove("published:" + plan.record.fileId)
            .remove(PENDING).commit()
    }

    /** Explicit user-confirmed single POST, never an automatic move/retry. */
    fun execute(ctx: Context, plan: ReturnPlan, userConfirmed: Boolean,
                cookie: String?, ua: String?): ReturnOutcome {
        if (!userConfirmed) return ReturnOutcome(false, "没有用户确认，拒绝下架")
        if (hasPending(ctx) || QuarkLibraryPublisher.hasPending(ctx) ||
            QuarkMoveProbe.hasPending(ctx) || QuarkOrganizeProbe.hasPending(ctx) || QuarkMovieOrganizer.hasPending(ctx) ||
            QuarkMediaMaintainer.hasPending(ctx) ||
            QuarkMediaEmptyFolderCleaner.hasPending(ctx) ||
            QuarkSidecarReplacement.hasPending(ctx))
            return ReturnOutcome(false, "存在未核实的 Move 任务，禁止继续")
        val current = publishedItems(ctx).singleOrNull {
            it.fileId == plan.record.fileId && it == plan.record
        } ?: return ReturnOutcome(false, "本机没有匹配的已发布记录，禁止移动")
        try { verify(plan, cookie, ua, after = false) }
        catch (e: Exception) {
            return ReturnOutcome(false, "下架预检查失败：" +
                (e as? ReturnBlocked)?.explanation.orEmpty())
        }
        synchronized(QuarkMoveGate.monitor) {
            if (running || QuarkMoveGate.active || hasPending(ctx) ||
                QuarkLibraryPublisher.hasPending(ctx) || QuarkMoveProbe.hasPending(ctx) ||
                QuarkOrganizeProbe.hasPending(ctx) || QuarkMovieOrganizer.hasPending(ctx) ||
            QuarkMediaMaintainer.hasPending(ctx) ||
            QuarkMediaEmptyFolderCleaner.hasPending(ctx) ||
            QuarkSidecarReplacement.hasPending(ctx))
                return ReturnOutcome(false, "当前还有 Move 操作，禁止并发")
            running = true
            QuarkMoveGate.active = true
            val existing = prefs(ctx).getString("published:" + current.fileId, null)
            val stored = try { JSONObject(existing.orEmpty()) } catch (_: Exception) { null }
            if (stored == null || stored.optString("state") != "MEDIA_PUBLISHED_VERIFIED") {
                running = false
                QuarkMoveGate.active = false
                return ReturnOutcome(false, "发布状态已改变，拒绝下架")
            }
            stored.put("state", "MEDIA_REVOKED_PENDING_RETURN")
                .put("revokedAt", System.currentTimeMillis())
            // Atomic pending + revocation; fail closed if disk cannot commit.
            val committed = prefs(ctx).edit()
                .putString("published:" + current.fileId, stored.toString())
                .putString(PENDING, makePending(plan)).commit()
            if (!committed) {
                running = false
                QuarkMoveGate.active = false
                return ReturnOutcome(false, "无法保存撤销发布状态，未发出 Move")
            }
        }
        var issue = ""
        try {
            try { move(plan.source.fid, plan.target.fid, cookie, ua) }
            catch (e: Exception) {
                issue = (e as? ReturnBlocked)?.explanation ?: "网络或网盘响应不确定"
            }
            val outcome = try { verify(plan, cookie, ua, after = true) }
                catch (_: Exception) { ReturnOutcome(false, "两侧目录无法完整回读") }
            if (outcome.verified) {
                return if (recordReturned(ctx, plan)) outcome
                    else ReturnOutcome(false, "回库已核实，但本机记录写入失败；保留待核实状态")
            }
            return outcome.copy(message = outcome.message +
                (if (issue.isNotBlank()) "；" + issue else "") +
                "；已撤销本机发布资格，禁止自动重试")
        } finally {
            synchronized(QuarkMoveGate.monitor) {
                running = false
                QuarkMoveGate.active = false
            }
        }
    }

    /** GET-only recovery. Never sends another POST or clears an uncertain lock. */
    fun reconcile(ctx: Context, cookie: String?, ua: String?): ReturnOutcome {
        val pending = prefs(ctx).getString(PENDING, null)
            ?: return ReturnOutcome(false, "没有待核实的下架操作")
        val plan = try { readPending(pending) } catch (_: Exception) {
            return ReturnOutcome(false, "无法解析待核实操作记录；保持撤销和锁定")
        }
        val status = try {
            JSONObject(prefs(ctx).getString("published:" + plan.record.fileId, "") ?: "")
                .optString("state")
        } catch (_: Exception) { "" }
        if (status != "MEDIA_REVOKED_PENDING_RETURN")
            return ReturnOutcome(false, "本地发布状态不一致；保持锁定以便人工检查")
        val outcome = try { verify(plan, cookie, ua, after = true) }
            catch (_: Exception) { ReturnOutcome(false, "无法完整重读来源与目标目录") }
        return if (outcome.verified && recordReturned(ctx, plan)) outcome
        else ReturnOutcome(false,
            if (outcome.verified) "云端回库已核实，但本地写入失败，保持锁定"
            else outcome.message + "；操作依然未决，不重试")
    }
}
