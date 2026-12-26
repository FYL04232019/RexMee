package com.rexmee.app.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal class QuarkFileMoveRejected(message: String) : Exception(message)

/** Quark transport for a single confirmed file move. */
internal object QuarkFileMove {
    private const val POST_URL = "https://drive-pc.quark.cn/1/clouddrive/file/move?pr=ucpro&fr=pc"
    private const val API_HOST = "drive-pc.quark.cn"
    private const val MAX_RESPONSE = 64 * 1024

    private fun need(condition: Boolean, message: String) {
        if (!condition) throw QuarkFileMoveRejected(message)
    }

    fun moveAndWait(fid: String, destination: String, cookie: String?, ua: String?): String {
        return try {
            QuarkShareTransfer.requireTaskProtocol()
            val task = submit(fid, destination, cookie, ua)
            if (task != null) {
                repeat(10) {
                    val state = try { QuarkShareTransfer.task(task, cookie, ua).state }
                        catch (_: Exception) { QuarkTransferState.UNKNOWN }
                    if (state != QuarkTransferState.PENDING && state != QuarkTransferState.RUNNING) return ""
                    try {
                        Thread.sleep(700)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        return ""
                    }
                }
            }
            ""
        } catch (error: Exception) {
            (error as? QuarkFileMoveRejected)?.message ?: (error as? IllegalStateException)?.message ?: "请求状态未知"
        }
    }

    private fun submit(fid: String, destination: String,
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
                catch (_: Exception) { throw QuarkFileMoveRejected("Move 响应格式未知") }
            need(json.opt("code")?.toString() == "0",
                "网盘未确认 Move 成功，需要核实状态")
            val id = json.optJSONObject("data")?.optString("task_id").orEmpty()
            return id.takeIf { QuarkDriveBrowser.validFolderId(it) }
        } finally {
            conn?.disconnect()
        }
    }
}
