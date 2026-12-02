package com.rexmee.app.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** A single read-only Media scan is authoritative for this review, not cached folder counts. */
internal data class EmptyFolderReview(
    val media: ScannedArea,
    val candidates: List<ScannedCloudItem>
)
internal data class EmptyFolderCleanResult(
    val cleared: Int,
    val skipped: Int,
    val stopped: Boolean,
    val message: String
)

internal object QuarkMediaEmptyFolderCleaner {
    // Only these three paths are permanently protected. No legacy-name exceptions.
    private val protectedPaths = setOf(
        "/Media", MediaDirectoryRules.MOVIES, MediaDirectoryRules.SHOWS
    )
    private const val HOST = "drive-pc.quark.cn"
    private const val DELETE_URL =
        "https://drive-pc.quark.cn/1/clouddrive/file/delete?pr=ucpro&fr=pc&uc_param_str="
    private const val PREF = "rexmee.media.empty.cleanup.v1"
    private const val PENDING = "pending_delete"
    private class Blocked(val reason: String) : Exception(reason)
    @Volatile private var running = false

    private fun need(ok: Boolean, message: String) {
        if (!ok) throw Blocked(message)
    }
    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    fun hasPending(ctx: Context) = !prefs(ctx).getString(PENDING, null).isNullOrBlank()
    fun pendingSummary(ctx: Context): String? {
        val raw = prefs(ctx).getString(PENDING, null) ?: return null
        return try { "待核实的空目录清理：" + JSONObject(raw).getString("path") }
        catch (_: Exception) { "空目录清理记录异常，禁止重复发送删除请求" }
    }

    /**
     * A folder is empty iff it contains no file at any depth. Ancestors which
     * contain only other empty folders are also candidates. All file types count.
     */
    fun review(area: ScannedArea): EmptyFolderReview {
        need(area.name == "Media" && area.complete && area.recursive &&
            area.rootFid != null && QuarkDriveBrowser.validFolderId(area.rootFid),
            "Media 未完成完整扫描，不能判断空目录")
        val root = area.rootFid
        val byId = HashMap<String, ScannedCloudItem>()
        val paths = HashSet<String>()
        for (item in area.entries) {
            need(item.area == "Media" && QuarkDriveBrowser.validFolderId(item.fid) &&
                QuarkDriveBrowser.validFolderId(item.parentFid) &&
                item.path.startsWith("/Media/") && item.path.endsWith("/" + item.name) &&
                item.name.isNotBlank() && !item.name.contains('/') &&
                item.name != "." && item.name != ".." &&
                byId.put(item.fid, item) == null && paths.add(item.path),
                "扫描列表中有重复或无效的目录身份")
        }
        // Ensure every item is rooted in this Media tree, with exact parent paths.
        for (item in area.entries) {
            var current = item
            var steps = 0
            while (current.parentFid != root) {
                val parent = byId[current.parentFid]
                    ?: throw Blocked("目录父级缺失")
                need(parent.folder &&
                    current.path.startsWith(parent.path + "/") &&
                    MediaDirectoryRules.parentPath(current.path) == parent.path,
                    "目录的父级关系不完整")
                current = parent
                steps++
                need(steps <= 32, "目录层级异常")
            }
            need(MediaDirectoryRules.parentPath(current.path) == "/Media",
                "项目不在 Media 根目录内")
        }
        val nonEmpty = HashSet<String>()
        for (file in area.entries.filter { !it.folder }) {
            var parent = file.parentFid
            var depth = 0
            while (parent != root) {
                nonEmpty.add(parent)
                parent = byId[parent]?.parentFid
                    ?: throw Blocked("文件的祖先目录不完整")
                depth++
                need(depth <= 32, "文件祖先层级异常")
            }
        }
        val folders = area.entries.filter {
            it.folder && it.path !in protectedPaths && it.fid !in nonEmpty
        }.sortedWith(compareByDescending<ScannedCloudItem> {
            MediaDirectoryRules.segments(it.path).size
        }.thenBy { it.path })
        return EmptyFolderReview(area, folders)
    }

    private fun session(cookie: String?, agent: String?) {
        need(!cookie.isNullOrBlank() && cookie.length <= 16_384 &&
            cookie.none { it == '\r' || it == '\n' } &&
            !agent.isNullOrBlank() && agent.contains("X11; Linux x86_64"),
            "夸克电脑版登录会话无效")
    }

    /** All pages must be read successfully before "empty" is ever asserted. */
    private fun readAll(fid: String, cookie: String?, agent: String?): List<QuarkDriveEntry> {
        need(QuarkDriveBrowser.validFolderId(fid), "目录 ID 不合法")
        val rows = ArrayList<QuarkDriveEntry>()
        val seen = HashSet<String>()
        for (page in 1..1000) {
            val response = QuarkDriveBrowser.listFolder(fid, page, cookie, agent)
            need(response.status == QuarkWebReadStatus.VERIFIED_READ,
                "云端目录读取失败或分页不完整")
            for (entry in response.entries) {
                need(seen.add(entry.fid), "云端目录分页重复")
                rows.add(entry)
                need(rows.size <= 20_000, "云端目录条目数量超过上限")
            }
            if (!response.hasMore) {
                need(response.total == null || rows.size == response.total,
                    "云端目录分页总数不一致")
                return rows
            }
        }
        throw Blocked("云端目录分页超过上限")
    }

    /** Follow exact saved FIDs from root to target; name alone never authorizes deletion. */
    private fun checkAncestry(
        area: ScannedArea, target: ScannedCloudItem, cookie: String?, agent: String?
    ) {
        val root = area.rootFid ?: throw Blocked("Media 根目录缺失")
        need(readAll("0", cookie, agent).count {
            it.fid == root && it.name == "Media" && it.isDirectory
        } == 1, "Media 根目录身份变化")
        val byId = area.entries.associateBy { it.fid }
        val chain = ArrayList<ScannedCloudItem>()
        var item = target
        while (true) {
            chain.add(item)
            if (item.parentFid == root) break
            item = byId[item.parentFid] ?: throw Blocked("目标父级已变化")
            need(item.folder && chain.size <= 32, "目标祖先目录不可信")
        }
        var parentId = root
        for (node in chain.asReversed()) {
            val siblings = readAll(parentId, cookie, agent)
            need(siblings.count {
                it.fid == node.fid && it.name == node.name && it.isDirectory
            } == 1 && node.parentFid == parentId, "目标目录不再位于原 Media 路径")
            parentId = node.fid
        }
    }

    private fun sendOnce(fid: String, cookie: String?, agent: String?): String? {
        val url = URL(DELETE_URL)
        need(url.protocol == "https" && url.host == HOST && url.port == -1,
            "删除接口主机验证失败")
        val body = JSONObject().put("action_type", 2)
            .put("filelist", JSONArray().put(fid))
            .put("exclude_fids", JSONArray()).toString().toByteArray(Charsets.UTF_8)
        var conn: HttpsURLConnection? = null
        try {
            conn = (url.openConnection() as HttpsURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "POST"
                doOutput = true
                useCaches = false
                connectTimeout = 12_000
                readTimeout = 12_000
                setRequestProperty("Cookie", cookie)
                setRequestProperty("User-Agent", agent)
                setRequestProperty("Origin", "https://pan.quark.cn")
                setRequestProperty("Referer", "https://pan.quark.cn/")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            conn.outputStream.use { it.write(body) }
            need(conn.responseCode == 200, "删除接口响应不确定")
            val result = conn.inputStream.use { input ->
                val bytes = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    need(bytes.size() + n <= 65_536, "删除响应超过上限")
                    bytes.write(buffer, 0, n)
                }
                JSONObject(bytes.toString("UTF-8"))
            }
            need(result.opt("code")?.toString() == "0",
                "网盘未确认删除请求")
            // Quark confirms task acceptance, not synchronous deletion.
            return result.optJSONObject("data")?.optString("task_id")
                ?.takeIf { QuarkDriveBrowser.validFolderId(it) }
        } finally { conn?.disconnect() }
    }

    /** Read-only polling of the accepted deletion task. Never a second POST. */
    private fun awaitDeleteTask(taskId: String, cookie: String?, agent: String?,
                                cancelled: () -> Boolean): QuarkTransferState {
        var state = QuarkTransferState.UNKNOWN
        for (attempt in 0 until 18) {
            if (cancelled()) return state
            state = try { QuarkShareTransfer.task(taskId, cookie, agent).state }
                catch (_: Exception) { QuarkTransferState.UNKNOWN }
            if (state == QuarkTransferState.DONE ||
                state == QuarkTransferState.FAILED) return state
            if (attempt < 17) try { Thread.sleep(1000) }
            catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return state
            }
        }
        return state
    }

    private fun absence(fid: String, parent: String,
                        cookie: String?, agent: String?): Boolean {
        for (attempt in 0..5) {
            val siblings = readAll(parent, cookie, agent)
            if (siblings.none { it.fid == fid }) return true
            if (attempt < 5) {
                try { Thread.sleep(1000) }
                catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return false
                }
            }
        }
        return false
    }

    private fun otherPending(ctx: Context) =
        QuarkLibraryPublisher.hasPending(ctx) ||
        QuarkMediaReturner.hasPending(ctx) ||
        QuarkMediaMaintainer.hasPending(ctx) ||
        QuarkMovieOrganizer.hasPending(ctx) ||
        QuarkMoveProbe.hasPending(ctx) ||
        QuarkOrganizeProbe.hasPending(ctx) ||
        QuarkSidecarReplacement.hasPending(ctx)

    /**
     * Exactly one batch authorization, but each POST deletes only one folder,
     * with a durable pending record before POST and verified absence after it.
     */
    fun clean(ctx: Context, review: EmptyFolderReview,
              selectedIds: Set<String>, confirmed: Boolean,
              cookie: String?, agent: String?,
              cancelled: () -> Boolean, progress: (Int, Int, String) -> Unit): EmptyFolderCleanResult {
        if (!confirmed || selectedIds.isEmpty()) return EmptyFolderCleanResult(
            0, 0, true, "未确认清理范围，未修改网盘")
        try { session(cookie, agent) } catch (e: Exception) {
            return EmptyFolderCleanResult(0, 0, true,
                (e as? Blocked)?.reason ?: "登录状态无效")
        }
        synchronized(QuarkMoveGate.monitor) {
            if (running || QuarkMoveGate.active || hasPending(ctx) || otherPending(ctx))
                return EmptyFolderCleanResult(0, 0, true,
                    "存在未完成的网盘写入或待核实操作，请先核实")
            running = true
            QuarkMoveGate.active = true
        }
        var done = 0
        var skipped = 0
        var stopped = false
        var issue = ""
        try {
            need(selectedIds.size <= review.candidates.size &&
                selectedIds.all { id -> review.candidates.any { it.fid == id } },
                "审核清单已变化")
            val fresh = QuarkDualLibraryScanner.scanSelected(
                ScanScope.MEDIA, cookie, agent, cancelled, {}).media
            need(fresh.complete && fresh.rootFid == review.media.rootFid &&
                fresh.entries == review.media.entries,
                "Media 已变化或扫描不完整，请重新审核")
            val candidates = this.review(fresh).candidates.filter { it.fid in selectedIds }
            need(candidates.size == selectedIds.size, "空目录候选状态已变化")
            for ((index, folder) in candidates.withIndex()) {
                if (cancelled()) { stopped = true; break }
                progress(index + 1, candidates.size, folder.path)
                // Never skip the live read: a now-nonempty folder must be left alone.
                checkAncestry(fresh, folder, cookie, agent)
                if (readAll(folder.fid, cookie, agent).isNotEmpty()) {
                    skipped++
                    continue
                }
                val record = JSONObject().put("fid", folder.fid)
                    .put("parent", folder.parentFid)
                    .put("root", fresh.rootFid)
                    .put("path", folder.path)
                    .put("name", folder.name)
                    .put("startedAt", System.currentTimeMillis()).toString()
                need(prefs(ctx).edit().putString(PENDING, record).commit(),
                    "清理防重复记录无法保存，未发送删除请求")
                var postError = ""
                try {
                    val taskId = sendOnce(folder.fid, cookie, agent)
                    if (taskId != null) {
                        // Save this accepted task for read-only recovery after restart.
                        val update = JSONObject(record).put("task_id", taskId).toString()
                        if (!prefs(ctx).edit().putString(PENDING, update).commit())
                            postError = "删除任务已受理，但任务 ID 保存失败"
                        val state = awaitDeleteTask(taskId, cookie, agent, cancelled)
                        when (state) {
                            QuarkTransferState.FAILED ->
                                postError = "夸克删除任务报告失败"
                            QuarkTransferState.PENDING, QuarkTransferState.RUNNING ->
                                postError = "夸克删除任务尚未完成"
                            QuarkTransferState.UNKNOWN ->
                                postError = "无法确认夸克删除任务状态"
                            QuarkTransferState.DONE -> {}
                        }
                    }
                } catch (e: Exception) {
                    postError = (e as? Blocked)?.reason ?: "删除请求状态不明确"
                }
                // Task state alone is never deletion proof; verify parent by GET.
                val removed = try { absence(folder.fid, folder.parentFid, cookie, agent) }
                              catch (_: Exception) { false }
                if (!removed) throw Blocked(
                    (if (postError.isBlank()) "" else postError + "；") +
                    "目录是否删除无法确认，已停止；请执行只读核实，禁止再次 POST")
                need(prefs(ctx).edit().remove(PENDING).commit(),
                    "删除已核实，但清理防重复记录解除失败；请只读核实")
                done++
            }
        } catch (e: Exception) {
            stopped = true
            issue = (e as? Blocked)?.reason ?: "网络或目录核验异常"
        } finally {
            synchronized(QuarkMoveGate.monitor) {
                running = false
                QuarkMoveGate.active = false
            }
        }
        return EmptyFolderCleanResult(done, skipped, stopped,
            (if (issue.isNotBlank()) issue else if (stopped) "已按要求停止"
             else "审核范围清理结束") +
            (if (hasPending(ctx)) "；有待核实的删除记录，不能重复提交" else ""))
    }

    /** Resume only GET verification after an uncertain POST or app restart. */
    fun recover(ctx: Context, cookie: String?, agent: String?): EmptyFolderCleanResult {
        val raw = prefs(ctx).getString(PENDING, null)
            ?: return EmptyFolderCleanResult(0, 0, false, "没有未决空目录清理")
        synchronized(QuarkMoveGate.monitor) {
            if (running || QuarkMoveGate.active)
                return EmptyFolderCleanResult(0, 0, true, "其他网盘操作执行中")
            running = true
            QuarkMoveGate.active = true
        }
        return try {
            session(cookie, agent)
            val record = JSONObject(raw)
            val fid = record.getString("fid")
            val parent = record.getString("parent")
            val root = record.getString("root")
            val path = record.getString("path")
            need(QuarkDriveBrowser.validFolderId(fid) &&
                QuarkDriveBrowser.validFolderId(parent) &&
                QuarkDriveBrowser.validFolderId(root) &&
                path.startsWith("/Media/") && path !in protectedPaths,
                "未决记录不合法")
            val current = QuarkDualLibraryScanner.scanSelected(
                ScanScope.MEDIA, cookie, agent, { false }, {}).media
            need(current.complete && current.rootFid == root,
                "Media 云端扫描不完整或根目录发生变化")
            val parentPath = MediaDirectoryRules.parentPath(path)
            val actualParent = if (parent == root && parentPath == "/Media") true
                else current.entries.any {
                    it.fid == parent && it.path == parentPath && it.folder
                }
            need(actualParent, "原父目录无法核实，保留待核实记录")
            // Old M6-81 records have no task ID: still recoverable by proof
            // of absence, but never by replaying the original delete.
            val taskId = record.optString("task_id").takeIf {
                QuarkDriveBrowser.validFolderId(it)
            }
            val taskState = taskId?.let {
                awaitDeleteTask(it, cookie, agent, { false })
            }
            val absent = current.entries.none { it.fid == fid } &&
                readAll(parent, cookie, agent).none { it.fid == fid }
            need(absent, when (taskState) {
                QuarkTransferState.PENDING, QuarkTransferState.RUNNING ->
                    "原删除任务仍在进行；保留记录，不得重复提交"
                QuarkTransferState.FAILED ->
                    "原删除任务报告失败，目录仍存在；保留记录，不能自动重试"
                QuarkTransferState.DONE ->
                    "原任务已完成，但目录仍存在；保留记录，需人工排查"
                else ->
                    "原目录仍存在或删除状态不明；保留记录，不能重复提交"
            })
            need(prefs(ctx).edit().remove(PENDING).commit(),
                "只读核实成功，但清除防重锁失败")
            EmptyFolderCleanResult(1, 0, false, "已通过完整 Media 扫描核实原目录不存在")
        } catch (e: Exception) {
            EmptyFolderCleanResult(0, 0, true,
                (e as? Blocked)?.reason ?: "云端状态不确定；保留防重记录")
        } finally {
            synchronized(QuarkMoveGate.monitor) {
                running = false
                QuarkMoveGate.active = false
            }
        }
    }
}
