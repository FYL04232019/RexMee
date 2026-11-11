package com.rexmee.app.core

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Host-only, explicit user selected Quark media inspection.
 *
 * Retrieves an expiring signed stream URL for one known file ID. The URL and
 * cookies NEVER enter plugin input, logs, persistence or UI. No transfer/save,
 * rename, cloud-write or background scan is performed.
 */
object QuarkMediaStreamLink {
    private val fidPattern = Regex("[A-Za-z0-9_-]{1,128}")
    private const val DOWNLOAD_API =
        "https://drive-pc.quark.cn/1/clouddrive/file/download?pr=ucpro&fr=pc&uc_param_str="
    private const val MAX_RESPONSE = 128 * 1024

    fun allowedMediaName(name: String): Boolean =
        name.length in 1..255 &&
            name.none { it == '/' || it == '\\' || it.isISOControl() } &&
            name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT) in
                setOf("mp4", "mkv", "m4v", "mov", "webm", "avi", "ts", "m2ts", "flv", "3gp")

    fun signedUrl(raw: String): URL {
        require(raw.length in 1..8192) { "网盘媒体读取地址无效" }
        val url = URL(raw)
        val host = url.host.lowercase(java.util.Locale.ROOT)
        require(url.protocol == "https" && url.userInfo == null &&
            url.port in setOf(-1, 443) &&
            (host == "quark.cn" || host.endsWith(".quark.cn"))) {
            "网盘返回了无法确认的媒体服务地址"
        }
        return url
    }

    private fun cappedUtf8(conn: HttpsURLConnection): String {
        val result = ByteArrayOutputStream()
        conn.inputStream.use { input ->
            val bytes = ByteArray(4096)
            while (true) {
                val n = input.read(bytes)
                if (n < 0) break
                require(result.size() + n <= MAX_RESPONSE) { "网盘响应超出限制" }
                result.write(bytes, 0, n)
            }
        }
        return result.toString("UTF-8")
    }

    /**
     * Requires explicit UI invocation on a background worker. Never reads a
     * stored credential; uses only current Quark website session for this call.
     */
    fun resolve(fileId: String, domainCookie: String?, userAgent: String?): URL {
        require(fidPattern.matches(fileId)) { "网盘文件标识无效" }
        require(!domainCookie.isNullOrBlank() && domainCookie.length <= 16384 &&
            domainCookie.none { it == '\r' || it == '\n' }) {
            "请先登录夸克网盘"
        }
        require(!userAgent.isNullOrBlank() && userAgent.length <= 2048 &&
            userAgent.contains("X11; Linux x86_64")) { "无法获取电脑版网盘浏览器标识" }

        val api = URL(DOWNLOAD_API)
        val conn = api.openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 12000
            conn.readTimeout = 12000
            conn.useCaches = false
            conn.setRequestProperty("Cookie", domainCookie)
            conn.setRequestProperty("User-Agent", userAgent)
            conn.setRequestProperty("Origin", "https://pan.quark.cn")
            conn.setRequestProperty("Referer", "https://pan.quark.cn/")
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("Cache-Control", "no-store")
            conn.outputStream.use { it.write(JSONObject().put("fids",
                org.json.JSONArray().put(fileId)).toString().toByteArray(Charsets.UTF_8)) }
            require(conn.responseCode == 200) { "网盘不允许读取此文件" }
            return parseDownloadResponse(cappedUtf8(conn), fileId)
        } finally {
            conn.disconnect()
        }
    }

    /** Testable, bounded response parser; signed URL is not an extension input. */
    fun parseDownloadResponse(body: String, fileId: String): URL {
        require(body.length in 1..MAX_RESPONSE && fidPattern.matches(fileId)) {
            "网盘读取地址响应无效"
        }
        val json = JSONObject(body)
        require(json.opt("code")?.toString() == "0") { "网盘未提供媒体读取地址" }
        val data = json.optJSONArray("data")
            ?: throw IllegalArgumentException("网盘读取地址响应无效")
        require(data.length() == 1) { "网盘文件响应数量无效" }
        val result = data.getJSONObject(0)
        val returnedFid = result.optString("fid")
        require(returnedFid.isBlank() || returnedFid == fileId) { "网盘返回的文件不匹配" }
        return signedUrl(result.getString("download_url"))
    }

    /**
     * A one-byte Range request confirms that the remote service is seekable.
     * Do not allow fallback to full-file HTTP 200 or open-ended streaming.
     * This does NOT guarantee the Android extractor's subsequent byte usage.
     */
    fun verifyRange(url: URL, userAgent: String) {
        val conn = url.openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.requestMethod = "GET"
            conn.connectTimeout = 12000
            conn.readTimeout = 12000
            conn.useCaches = false
            conn.setRequestProperty("User-Agent", userAgent)
            conn.setRequestProperty("Range", "bytes=0-0")
            conn.setRequestProperty("Accept-Encoding", "identity")
            require(conn.responseCode == 206 &&
                conn.getHeaderField("Content-Range")?.startsWith("bytes 0-0/") == true) {
                "该网盘文件未提供可按需读取的媒体流"
            }
            conn.inputStream.use { it.read() }
        } finally {
            conn.disconnect()
        }
    }
}
