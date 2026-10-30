package com.rexmee.app.core

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Opt-in, single-request, read-only compatibility probe for Quark's private PC web API.
 * This does NOT establish first-party OAuth authorization or permission to write files.
 */
enum class QuarkWebReadStatus {
    NO_DOMAIN_COOKIE, DESKTOP_UA_UNAVAILABLE, VERIFIED_READ, LOGIN_REQUIRED,
    HTTP_FAILURE, REJECTED, UNEXPECTED_RESPONSE, NETWORK_FAILURE
}
data class QuarkWebReadResult(
    val status: QuarkWebReadStatus,
    val pageCount: Int = 0,
    val totalCount: Int? = null,
    val sampleNames: List<String> = emptyList(),
    val httpStatus: Int? = null
)

object QuarkWebSessionReader {
    // Never accept caller-controlled hosts, redirects, folders, methods or request bodies.
    private const val HOST = "drive-pc.quark.cn"
    private const val ENDPOINT =
        "https://drive-pc.quark.cn/1/clouddrive/file/sort?pr=ucpro&fr=pc&" +
        "pdir_fid=0&_page=1&_size=20&_fetch_total=1&_fetch_sub_dirs=0&_sort=file_name%3Aasc"
    const val COOKIE_ORIGIN = "https://drive-pc.quark.cn/"
    private const val MAX_RESPONSE_BYTES = 256 * 1024

    private fun limitedUtf8(input: InputStream): String? {
        val buffer = ByteArray(4096)
        val output = ByteArrayOutputStream()
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (output.size() + n > MAX_RESPONSE_BYTES) return null
            output.write(buffer, 0, n)
        }
        return output.toString("UTF-8")
    }

    private fun parseResponse(text: String, status: Int): QuarkWebReadResult {
        val json = try { JSONObject(text) } catch (_: Exception) {
            return QuarkWebReadResult(QuarkWebReadStatus.UNEXPECTED_RESPONSE, httpStatus = status)
        }
        val code = json.opt("code")?.toString()
        if (code != "0") return QuarkWebReadResult(
            if (code == "401" || code == "403") QuarkWebReadStatus.LOGIN_REQUIRED
            else QuarkWebReadStatus.REJECTED, httpStatus = status
        )
        val data = json.optJSONObject("data")
        val entries = data?.optJSONArray("list")
            ?: return QuarkWebReadResult(QuarkWebReadStatus.UNEXPECTED_RESPONSE, httpStatus = status)
        val preview = ArrayList<String>()
        for (i in 0 until entries.length()) {
            val entry = entries.optJSONObject(i)
                ?: return QuarkWebReadResult(QuarkWebReadStatus.UNEXPECTED_RESPONSE, httpStatus = status)
            if (entry.optString("fid").isBlank() || entry.optString("file_name").isBlank())
                return QuarkWebReadResult(QuarkWebReadStatus.UNEXPECTED_RESPONSE, httpStatus = status)
            if (preview.size < 5) preview.add(
                entry.optString("file_name").replace('\n', ' ').replace('\r', ' ').take(60)
            )
        }
        val total = json.optJSONObject("metadata")?.optInt("_total", -1)
            ?.takeIf { it >= entries.length() }
        return QuarkWebReadResult(QuarkWebReadStatus.VERIFIED_READ,
            entries.length(), total, preview, status)
    }

    /** Call on a background thread. Cookie comes ONLY from CookieManager for COOKIE_ORIGIN.
     * Never log or persist cookie/header/body data; never read a foreign domain's cookies.
     */
    fun probe(domainCookie: String?, desktopUserAgent: String?): QuarkWebReadResult {
        if (desktopUserAgent.isNullOrBlank() || !desktopUserAgent.contains("X11; Linux x86_64"))
            return QuarkWebReadResult(QuarkWebReadStatus.DESKTOP_UA_UNAVAILABLE)
        if (domainCookie.isNullOrBlank() || domainCookie.length > 16_384 ||
            domainCookie.any { it == '\n' || it == '\r' })
            return QuarkWebReadResult(QuarkWebReadStatus.NO_DOMAIN_COOKIE)

        var connection: HttpsURLConnection? = null
        return try {
            val url = URL(ENDPOINT)
            require(url.protocol == "https" && url.host == HOST && url.port == -1)
            connection = (url.openConnection() as HttpsURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 12_000
                useCaches = false
                setRequestProperty("Cookie", domainCookie)
                setRequestProperty("User-Agent", desktopUserAgent)
                setRequestProperty("Origin", "https://pan.quark.cn")
                setRequestProperty("Referer", "https://pan.quark.cn/")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Cache-Control", "no-store")
            }
            val code = connection.responseCode
            when (code) {
                401, 403 -> QuarkWebReadResult(QuarkWebReadStatus.LOGIN_REQUIRED, httpStatus = code)
                in 300..399 -> QuarkWebReadResult(QuarkWebReadStatus.LOGIN_REQUIRED, httpStatus = code)
                200 -> {
                    val response = connection.inputStream.use { limitedUtf8(it) }
                    if (response == null) QuarkWebReadResult(
                        QuarkWebReadStatus.UNEXPECTED_RESPONSE, httpStatus = code)
                    else parseResponse(response, code)
                }
                else -> QuarkWebReadResult(QuarkWebReadStatus.HTTP_FAILURE, httpStatus = code)
            }
        } catch (_: Exception) {
            // Never render exception messages: network errors may include request headers.
            QuarkWebReadResult(QuarkWebReadStatus.NETWORK_FAILURE)
        } finally {
            connection?.disconnect()
        }
    }
}
