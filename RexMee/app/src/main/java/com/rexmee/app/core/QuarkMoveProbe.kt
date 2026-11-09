package com.rexmee.app.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Test files live ONLY in explicitly user-created folders, one under each root. */
data class QuarkMoveTestEnvironment(
    val libraryFolder: QuarkDriveEntry,
    val mediaFolder: QuarkDriveEntry,
    val libraryItems: List<QuarkDriveEntry>,
    val mediaItems: List<QuarkDriveEntry>
) {
    fun source(fromLibrary: Boolean): List<QuarkDriveEntry> =
        if (fromLibrary) libraryItems else mediaItems
    fun destination(fromLibrary: Boolean): List<QuarkDriveEntry> =
        if (fromLibrary) mediaItems else libraryItems
    fun sourceId(fromLibrary: Boolean): String =
        if (fromLibrary) libraryFolder.fid else mediaFolder.fid
    fun destinationId(fromLibrary: Boolean): String =
        if (fromLibrary) mediaFolder.fid else libraryFolder.fid
}
data class QuarkMoveTestResult(val confirmed: Boolean, val message: String)

/**
 * Unofficial Quark PC file/move probe, with a strict TEST FILE allowlist.
 * No arbitrary destination, no directory move, copy, rename, deletion or retry.
 * A persisted pending record is written BEFORE the only POST; unknown outcomes
 * stay locked across activity restarts until a readback actually confirms move.
 */
internal class QuarkMoveProbeError(val detail: String) : Exception()
object QuarkMoveProbe {
    private const val API_HOST = "drive-pc.quark.cn"
    private const val MOVE_URL =
        "https://drive-pc.quark.cn/1/clouddrive/file/move?pr=ucpro&fr=pc"
    const val FOLDER = "RexMee-Move-Test"
    const val FILE_PREFIX = "RexMee-move-test-"
    private const val PREF = "rexmee_quark_move_probe"
    private const val PENDING = "pending_move"
    private const val MAX_PAGE = 20
    private const val MAX_FILE_BYTES = 1_048_576L
    private const val MAX_RESPONSE = 64 * 1024
    @Volatile private var posting = false

    fun eligible(item: QuarkDriveEntry): Boolean = !item.isDirectory &&
        item.name.startsWith(FILE_PREFIX) && item.name.endsWith(".txt") &&
        item.name.length in 22..160 && item.sizeBytes != null &&
        item.sizeBytes in 0..MAX_FILE_BYTES &&
        QuarkDriveBrowser.validFolderId(item.fid)

    private fun all(fid: String, cookie: String?, ua: String?): List<QuarkDriveEntry> {
        require(QuarkDriveBrowser.validFolderId(fid))
        val entries = ArrayList<QuarkDriveEntry>()
        val ids = HashSet<String>()
        for (page in 1..MAX_PAGE) {
            val result = QuarkDriveBrowser.listFolder(fid, page, cookie, ua)
            if (result.status != QuarkWebReadStatus.VERIFIED_READ)
                throw QuarkMoveProbeError("读取目录失败：" + result.status.name)
            for (entry in result.entries) {
                if (!ids.add(entry.fid)) throw QuarkMoveProbeError("分页 ID 重复，取消测试")
                entries.add(entry)
            }
            if (!result.hasMore) {
                if (result.total != null && entries.size < result.total)
                    throw QuarkMoveProbeError("目录读取不完整，取消测试")
                return entries
            }
        }
        throw QuarkMoveProbeError("分页超过测试上限，禁止提交移动")
    }

    private fun exactlyOne(rows: List<QuarkDriveEntry>, name: String): QuarkDriveEntry {
        val matches = rows.filter { it.isDirectory && it.name == name }
        if (matches.size != 1) throw QuarkMoveProbeError(
            "要求唯一的文件夹 " + name + "；未找到或存在重名，禁止测试")
        return matches.single()
    }

    /** No directory auto-creation; use established GET-only listing. */
    fun inspect(cookie: String?, ua: String?): QuarkMoveTestEnvironment {
        val roots = all("0", cookie, ua)
        val library = exactlyOne(roots, "Library")
        val media = exactlyOne(roots, "Media")
        val libTest = exactlyOne(all(library.fid, cookie, ua), FOLDER)
        val medTest = exactlyOne(all(media.fid, cookie, ua), FOLDER)
        if (libTest.fid == medTest.fid) throw QuarkMoveProbeError("测试目录 ID 冲突")
        return QuarkMoveTestEnvironment(
            libTest, medTest,
            all(libTest.fid, cookie, ua), all(medTest.fid, cookie, ua)
        )
    }

    private fun clearDuplicates(env: QuarkMoveTestEnvironment, fromLibrary: Boolean,
                                id: String, name: String): Boolean {
        val source = env.source(fromLibrary)
        val target = env.destination(fromLibrary)
        return source.count { it.fid == id && it.name == name && eligible(it) } == 1 &&
            target.none { it.fid == id || it.name == name }
    }

    private fun readback(env: QuarkMoveTestEnvironment, fromLibrary: Boolean,
                         id: String, name: String): QuarkMoveTestResult {
        val source = env.source(fromLibrary)
        val target = env.destination(fromLibrary)
        val gone = source.none { it.fid == id || it.name == name }
        val arrived = target.count { it.fid == id && it.name == name } == 1
        val duplicate = target.any { it.name == name && it.fid != id }
        return when {
            gone && arrived && !duplicate ->
                QuarkMoveTestResult(true, "移动已核实：来源无该文件，目标存在同一文件 ID，未发现同名副本")
            !gone && !arrived ->
                QuarkMoveTestResult(false, "来源仍有文件，目标未见同一 ID：移动可能尚未完成，锁定待复核")
            else ->
                QuarkMoveTestResult(false, "文件位置或 ID 不一致，不能确认移动；禁止重试或清理文件")
        }
    }

    private fun record(ctx: Context) =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun hasPending(ctx: Context): Boolean =
        !record(ctx).getString(PENDING, null).isNullOrEmpty()

    private fun pendingJson(fromLibrary: Boolean, sourceId: String, targetId: String,
                            file: QuarkDriveEntry): JSONObject = JSONObject()
        .put("fromLibrary", fromLibrary)
        .put("sourceId", sourceId)
        .put("targetId", targetId)
        .put("fileId", file.fid)
        .put("fileName", file.name)
        .put("createdAt", System.currentTimeMillis())

    private fun moveOne(fid: String, targetId: String, cookie: String?, ua: String?): String? {
        if (!QuarkDriveBrowser.validFolderId(fid) ||
            !QuarkDriveBrowser.validFolderId(targetId) || targetId == "0" ||
            cookie.isNullOrBlank() || cookie.length > 16_384 ||
            cookie.any { it == '\n' || it == '\r' } ||
            ua.isNullOrBlank() || !ua.contains("X11; Linux x86_64"))
            throw QuarkMoveProbeError("移动参数或登录会话无效")
        val url = URL(MOVE_URL)
        if (url.protocol != "https" || url.host != API_HOST || url.port != -1)
            throw QuarkMoveProbeError("接口主机异常")
        val payload = JSONObject()
            .put("action_type", 1)
            .put("to_pdir_fid", targetId)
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
            if (conn.responseCode != 200)
                throw QuarkMoveProbeError("移动接口 HTTP 非成功；请求可能已被接收")
            val raw = conn.inputStream.use { stream ->
                val bytes = ByteArrayOutputStream()
                val part = ByteArray(4096)
                while (true) {
                    val n = stream.read(part)
                    if (n < 0) break
                    if (bytes.size() + n > MAX_RESPONSE)
                        throw QuarkMoveProbeError("响应超出上限，状态待确认")
                    bytes.write(part, 0, n)
                }
                bytes.toString("UTF-8")
            }
            val response = try { JSONObject(raw) }
                catch (_: Exception) { throw QuarkMoveProbeError("移动响应解析失败") }
            if (response.opt("code")?.toString() != "0")
                throw QuarkMoveProbeError("网盘未报告移动成功，仍需核实两侧目录")
            val task = response.optJSONObject("data")?.optString("task_id").orEmpty()
            return task.takeIf { QuarkDriveBrowser.validFolderId(it) }
        } finally { conn?.disconnect() }
    }

    /**
     * One explicit user-confirmed POST. In doubt, keep the pending lock persisted.
     * The app DOES NOT auto-repeat a POST for timeouts, rejects or crashes.
     */
    fun execute(ctx: Context, fromLibrary: Boolean, fileId: String, name: String,
                cookie: String?, ua: String?): QuarkMoveTestResult {
        if (hasPending(ctx) || QuarkLibraryPublisher.hasPending(ctx) ||
            QuarkMediaReturner.hasPending(ctx) || QuarkOrganizeProbe.hasPending(ctx) || QuarkMovieOrganizer.hasPending(ctx) ||
            QuarkMediaMaintainer.hasPending(ctx) ||
            QuarkMediaEmptyFolderCleaner.hasPending(ctx) ||
            QuarkSidecarReplacement.hasPending(ctx))
            return QuarkMoveTestResult(false,
                "仍有未核实的移动操作，请先完成核实；禁止再次提交")
        val env = try { inspect(cookie, ua) } catch (e: Exception) {
            return QuarkMoveTestResult(false, "提交前检查失败：" +
                (e as? QuarkMoveProbeError)?.detail.orEmpty())
        }
        val file = env.source(fromLibrary).singleOrNull { it.fid == fileId && it.name == name }
        if (file == null || !eligible(file) ||
            !clearDuplicates(env, fromLibrary, fileId, name))
            return QuarkMoveTestResult(false, "文件不符合测试白名单，或来源／目标存在冲突；未提交")
        val sourceId = env.sourceId(fromLibrary)
        val targetId = env.destinationId(fromLibrary)
        synchronized(QuarkMoveGate.monitor) {
            if (posting || hasPending(ctx) || QuarkMoveGate.active ||
                QuarkLibraryPublisher.hasPending(ctx) ||
                QuarkMediaReturner.hasPending(ctx) ||
                QuarkOrganizeProbe.hasPending(ctx) || QuarkMovieOrganizer.hasPending(ctx) ||
            QuarkMediaMaintainer.hasPending(ctx) ||
            QuarkMediaEmptyFolderCleaner.hasPending(ctx) ||
            QuarkSidecarReplacement.hasPending(ctx)) return QuarkMoveTestResult(false,
                "已有尚未核实的测试操作，不能重复提交")
            posting = true
            QuarkMoveGate.active = true
            if (!record(ctx).edit().putString(PENDING,
                    pendingJson(fromLibrary, sourceId, targetId, file).toString()).commit()) {
                posting = false
                QuarkMoveGate.active = false
                return QuarkMoveTestResult(false, "无法保存防重状态；未发起移动")
            }
        }
        var responseNote = ""
        try {
            try {
                val task = moveOne(fileId, targetId, cookie, ua)
                if (task != null) {
                    // A task completion is never treated as file-position proof.
                    for (i in 0 until 8) {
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
                responseNote = (e as? QuarkMoveProbeError)?.detail
                    ?: "请求返回异常；提交状态不明"
            }
            // Re-read both test folders even if the POST response is missing or rejected.
            val checked = try {
                val fresh = inspect(cookie, ua)
                if (fresh.sourceId(fromLibrary) != sourceId ||
                    fresh.destinationId(fromLibrary) != targetId)
                    QuarkMoveTestResult(false, "测试目录 ID 已改变，拒绝确认移动")
                else readback(fresh, fromLibrary, fileId, name)
            } catch (_: Exception) {
                QuarkMoveTestResult(false, "两侧目录未能完整回读，不能核实移动")
            }
            if (checked.confirmed) record(ctx).edit().remove(PENDING).commit()
            return if (responseNote.isBlank() || checked.confirmed) checked else
                checked.copy(message = responseNote + "；" + checked.message)
        } finally {
            synchronized(QuarkMoveGate.monitor) {
                posting = false
                QuarkMoveGate.active = false
            }
        }
    }

    /** No write request: resume a pending operation by exact FID and location. */
    fun reconcile(ctx: Context, cookie: String?, ua: String?): QuarkMoveTestResult {
        val raw = record(ctx).getString(PENDING, null)
            ?: return QuarkMoveTestResult(false, "当前没有未核实的移动操作")
        val operation = try { JSONObject(raw) } catch (_: Exception) {
            return QuarkMoveTestResult(false, "防重复操作记录异常，已锁定；不执行重试")
        }
        val fromLib = operation.optBoolean("fromLibrary")
        val originalSource = operation.optString("sourceId")
        val originalTarget = operation.optString("targetId")
        val fileId = operation.optString("fileId")
        val fileName = operation.optString("fileName")
        val env = try { inspect(cookie, ua) } catch (_: Exception) {
            return QuarkMoveTestResult(false, "目录暂不可读取；保留防重复提交锁")
        }
        if (env.sourceId(fromLib) != originalSource ||
            env.destinationId(fromLib) != originalTarget ||
            !QuarkDriveBrowser.validFolderId(fileId) ||
            !fileName.startsWith(FILE_PREFIX))
            return QuarkMoveTestResult(false, "记录与现有测试目录不匹配，保留锁定")
        val outcome = readback(env, fromLib, fileId, fileName)
        if (outcome.confirmed) record(ctx).edit().remove(PENDING).commit()
        return outcome
    }
}
