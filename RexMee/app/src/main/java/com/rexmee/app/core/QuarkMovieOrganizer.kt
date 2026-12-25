package com.rexmee.app.core

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Quark folder/file write primitives dispatched by the host. No planning or fallback. */
object QuarkMovieOrganizer {
    private const val HOST = "drive-pc.quark.cn"
    private const val MKDIR = "https://drive-pc.quark.cn/1/clouddrive/file?pr=ucpro&fr=pc"
    private const val RENAME = "https://drive-pc.quark.cn/1/clouddrive/file/rename?pr=ucpro&fr=pc"
    private const val MAX_BODY = 64 * 1024
    private class Block(val why: String) : Exception(why)
    private fun check(value: Boolean, explanation: String) {
        if (!value) throw Block(explanation)
    }

    internal fun createOne(parent: String, name: String, cookie: String?, agent: String?) =
        post(MKDIR, JSONObject().put("pdir_fid",parent).put("file_name",name)
            .put("dir_path","").put("dir_init_lock",false), cookie,agent)

    internal fun renameOne(fid: String, name: String, cookie: String?, agent: String?) =
        post(RENAME, JSONObject().put("fid", fid).put("file_name", name), cookie, agent)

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

}
