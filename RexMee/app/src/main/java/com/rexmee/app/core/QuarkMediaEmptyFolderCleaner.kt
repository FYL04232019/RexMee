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
    private class Blocked(val reason: String) : Exception(reason)
    @Volatile private var running = false

    private fun need(ok: Boolean, message: String) {
        if (!ok) throw Blocked(message)
    }

    /**
     * A folder is empty iff it contains no file at any depth. Ancestors which
     * contain only other empty folders are also candidates. All file types count.
     */
    fun review(ctx: Context, area: ScannedArea): EmptyFolderReview {
        val rules = LibraryResourcePolicy.rules(ctx)
        val review = review(area)
        return review.copy(candidates = review.candidates.filter {
            rules.effective(it.path).state == LibraryCareState.NORMAL
        })
    }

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


    /**
     * Exactly one batch authorization, but each POST deletes only one folder,
     * after checking the parent and with verified absence after POST.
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
            if (running || QuarkMoveGate.active)
                return EmptyFolderCleanResult(0, 0, true,
                    "已有网盘操作正在执行")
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
                if (LibraryResourcePolicy.publicationBlockReason(ctx, folder) != null) { skipped++; continue }
                // Never skip the live read: a now-nonempty folder must be left alone.
                checkAncestry(fresh, folder, cookie, agent)
                if (readAll(folder.fid, cookie, agent).isNotEmpty()) {
                    skipped++
                    continue
                }
                var postError = ""
                try {
                    val taskId = sendOnce(folder.fid, cookie, agent)
                    if (taskId != null) {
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
             else "审核范围清理结束"))
    }
}
