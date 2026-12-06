package com.rexmee.app.core

import org.json.JSONObject
import java.net.URL

/**
 * Host-only, explicit user selected Quark media inspection.
 *
 * Retrieves an expiring signed stream URL for one known file ID. The URL and
 * cookies NEVER enter plugin input, logs, persistence or UI. No transfer/save,
 * rename, cloud-write or background scan is performed.
 */
object QuarkMediaStreamLink {
    private val fidPattern = Regex("[A-Za-z0-9_-]{1,128}")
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

    /** Retired host route; never acquires a media URL. */
    @Suppress("UNUSED_PARAMETER")
    fun resolve(fileId: String, domainCookie: String?, userAgent: String?): URL =
        throw IllegalArgumentException("Media stream inspection permanently retired")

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

    /** Retired host route; never reads media bytes. */
    @Suppress("UNUSED_PARAMETER")
    fun verifyRange(url: URL, userAgent: String) {
        throw IllegalArgumentException("Media stream inspection permanently retired")
    }
}
