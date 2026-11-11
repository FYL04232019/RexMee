package com.rexmee.app.core

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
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
     * Only safe response classification is returned to the UI. Never expose the
     * provider's raw error body, cookies, signed URLs, or redirect Location.
     * HTTP errors do not establish that the *file* itself is restricted.
     */
    fun httpFailureMessage(status: Int, body: String? = null): String {
        val business = providerErrorCode(body)?.let { "；业务码 $it" }.orEmpty()
        val reason = when (status) {
            401 -> "登录会话可能已失效"
            403 -> "媒体地址接口拒绝此次请求；不代表文件被禁止上架或不能播放"
            404 -> "媒体地址接口或文件标识未被识别"
            408, 504 -> "媒体地址接口响应超时"
            429 -> "媒体地址接口请求频率受限"
            in 300..399 -> "媒体地址接口发生重定向，需检查登录状态"
            in 500..599 -> "媒体地址接口服务异常"
            else -> "媒体地址接口请求失败"
        }
        return "$reason（HTTP $status$business）"
    }

    private fun providerErrorCode(body: String?): String? {
        if (body.isNullOrBlank() || body.length > 16_384) return null
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        return json.opt("code")?.toString()?.takeIf { it.matches(Regex("[0-9]{1,9}")) }
    }

    /** Read a small error payload for numeric error-code classification only. */
    private fun readErrorCodeBody(stream: InputStream?): String? {
        if (stream == null) return null
        return runCatching {
            stream.use { input ->
                val bytes = ByteArrayOutputStream()
                val chunk = ByteArray(2048)
                while (bytes.size() <= 16_384) {
                    val count = input.read(chunk)
                    if (count < 0) break
                    if (bytes.size() + count > 16_384) return@use null
                    bytes.write(chunk, 0, count)
                }
                bytes.toString("UTF-8")
            }
        }.getOrNull()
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
            val status = conn.responseCode
            if (status != 200) {
                val errorBody = readErrorCodeBody(conn.errorStream)
                throw IllegalStateException(httpFailureMessage(status, errorBody))
            }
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
        val serviceCode = json.opt("code")?.toString()
        require(serviceCode == "0") {
            "媒体地址接口未提供文件流" + (serviceCode
                ?.takeIf { it.matches(Regex("[0-9]{1,9}")) }
                ?.let { "（业务码 $it）" } ?: "（业务码未知）")
        }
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
            val status = conn.responseCode
            if (status != 206) {
                throw IllegalStateException("媒体流范围读取失败（HTTP $status）；" +
                    "该请求未取得预期的局部字节响应")
            }
            require(conn.getHeaderField("Content-Range")?.startsWith("bytes 0-0/") == true) {
                "网盘返回了非预期的媒体字节范围信息"
            }
            conn.inputStream.use { it.read() }
        } finally {
            conn.disconnect()
        }
    }
}
