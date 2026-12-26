package com.rexmee.app.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

import com.rexmee.app.core.extensions.CleanupDrive

/** Quark adapter scoped to one authorized cleanup session. No public arbitrary-file delete. */
internal class QuarkCleanupDrive(
    private val cookie: String?,
    private val agent: String?,
    private val reader: (String, Int, String?, String?) -> QuarkDrivePage,
    private val current: () -> Boolean,
    private val cancelled: () -> Boolean,
    private val submit: ((String) -> Unit)? = null
) : CleanupDrive {
    private val HOST = "drive-pc.quark.cn"
    private val DELETE_URL =
        "https://drive-pc.quark.cn/1/clouddrive/file/delete?pr=ucpro&fr=pc&uc_param_str="
    private class Blocked(val reason: String) : Exception(reason)
    private fun need(ok: Boolean, message: String) {
        if (!ok) throw Blocked(message)
    }

    private fun session(cookie: String?, agent: String?) {
        need(!cookie.isNullOrBlank() && cookie.length <= 16_384 &&
            cookie.none { it == '\r' || it == '\n' } &&
            !agent.isNullOrBlank() && agent.contains("X11; Linux x86_64"),
            "夸克电脑版登录会话无效")
    }


    override fun list(id: String) = QuarkDualLibraryScanner.cleanupListing(id, cookie, agent,
        { cancelled() || !current() }, reader)

    override fun trash(folder: QuarkDriveEntry) {
        check(synchronized(QuarkMoveGate.monitor) { QuarkMoveGate.active })
        require(folder.isDirectory && folder.parentFid != "0" && folder.fid != "0" &&
            QuarkDriveBrowser.validFolderId(folder.fid) && !cancelled() && current())
        submit?.let { it(folder.fid); return }
        QuarkShareTransfer.requireTaskProtocol()
        session(cookie, agent)
        val taskId = sendOnce(folder.fid, cookie, agent)
        if (taskId != null) awaitDeleteTask(taskId, cookie, agent) { cancelled() || !current() }
    }

    override fun absent(folder: QuarkDriveEntry): Boolean {
        val parent = requireNotNull(folder.parentFid)
        for (attempt in 0..5) {
            if (list(parent).none { it.fid == folder.fid || it.name == folder.name }) return true
            if (submit != null || cancelled() || !current()) break
            if (attempt < 5) Thread.sleep(1000)
        }
        return false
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
            need(!cancelled() && current(), "清理授权已失效")
            conn.setFixedLengthStreamingMode(body.size)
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

}
