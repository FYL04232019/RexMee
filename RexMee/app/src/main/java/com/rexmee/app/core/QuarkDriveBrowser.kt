package com.rexmee.app.core

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URLEncoder
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Quark PC website compatibility reader. Never confers OAuth or write authorization. */
data class QuarkDriveEntry(
    val fid: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long?,
    val updatedAtMillis: Long?,
    val parentFid: String? = null,
    val filePath: String? = null
)
data class QuarkDrivePage(
    val status: QuarkWebReadStatus,
    val entries: List<QuarkDriveEntry> = emptyList(),
    val total: Int? = null,
    val hasMore: Boolean = false,
    val httpStatus: Int? = null,
    val reliableForCleanup: Boolean = true
)

object QuarkDriveBrowser {
    private const val HOST = "drive-pc.quark.cn"
    private const val PAGE_SIZE = 50
    private const val MAX_PAGE = 1000
    private const val MAX_RESPONSE_BYTES = 512 * 1024
    private val FID = Regex("[A-Za-z0-9_-]{1,128}")

    fun validFolderId(fid: String) = FID.matches(fid)

    /** Host, method and query keys are not caller-configurable. */
    fun requestUrl(folderId: String, page: Int, pageSize: Int = PAGE_SIZE): URL {
        require(validFolderId(folderId)) { "Invalid folder ID" }
        require(page in 1..MAX_PAGE && pageSize in 1..PAGE_SIZE) { "Invalid page" }
        val fid = URLEncoder.encode(folderId, "UTF-8")
        return URL("https://drive-pc.quark.cn/1/clouddrive/file/sort?" +
            "pr=ucpro&fr=pc&pdir_fid=$fid&_page=$page&_size=$pageSize&" +
            "_fetch_total=1&_fetch_sub_dirs=0&_sort=file_name%3Aasc")
    }

    private fun capped(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(4096)
        while (true) {
            val n = input.read(chunk)
            if (n < 0) break
            if (out.size() + n > MAX_RESPONSE_BYTES) return null
            out.write(chunk, 0, n)
        }
        return out.toString("UTF-8")
    }

    private fun numberOrNull(value: Any?): Long? = when (value) {
        is Number -> value.toLong()
        is String -> value.toLongOrNull()
        else -> null
    }

    fun parsePage(body: String, page: Int, pageSize: Int = PAGE_SIZE): QuarkDrivePage {
        require(page in 1..MAX_PAGE && pageSize in 1..PAGE_SIZE)
        val json = try { JSONObject(body) } catch (_: Exception) {
            return QuarkDrivePage(QuarkWebReadStatus.UNEXPECTED_RESPONSE)
        }
        val code = json.opt("code")?.toString()
        if (code != "0") return QuarkDrivePage(
            if (code == "401" || code == "403") QuarkWebReadStatus.LOGIN_REQUIRED
            else QuarkWebReadStatus.REJECTED
        )
        val data = json.optJSONObject("data")
        val rows = data?.optJSONArray("list")
            ?: return QuarkDrivePage(QuarkWebReadStatus.UNEXPECTED_RESPONSE)
        var reliable = true
        val parsed = ArrayList<QuarkDriveEntry>()
        val ids = HashSet<String>()
        for (i in 0 until rows.length()) {
            val item = rows.optJSONObject(i)
                ?: return QuarkDrivePage(QuarkWebReadStatus.UNEXPECTED_RESPONSE)
            val fid = item.optString("fid")
            val name = item.optString("file_name")
            if (!validFolderId(fid) || name.isBlank() || !ids.add(fid))
                return QuarkDrivePage(QuarkWebReadStatus.UNEXPECTED_RESPONSE)
            if (item.opt("fid") !is String || item.opt("file_name") !is String ||
                item.opt("dir")?.toString()?.lowercase() !in setOf("true", "false", "0", "1") ||
                item.opt("pdir_fid") == JSONObject.NULL || item.opt("pdir_fid") == null)
                reliable = false
            val directory = when (val d = item.opt("dir")) {
                is Boolean -> d
                is Number -> d.toInt() == 1
                is String -> d == "1" || d.equals("true", true)
                else -> false
            }
            val size = numberOrNull(item.opt("size"))?.takeIf { it >= 0 }
            val date = numberOrNull(item.opt("updated_at"))?.takeIf { it > 0 }?.let {
                if (it < 100_000_000_000L) it * 1000L else it
            }
            val parent = item.optString("pdir_fid").takeIf(::validFolderId)
            val path = item.optString("file_path").takeIf {
                it.startsWith("/") && it.length <= 2048 &&
                    it.none { char -> char.code < 32 }
            }
            parsed.add(QuarkDriveEntry(fid, name, directory, size, date, parent, path))
        }
        val metadata = json.optJSONObject("metadata") ?: data?.optJSONObject("metadata")
        val total = numberOrNull(metadata?.opt("_total"))
            ?.takeIf { it >= 0 && it <= Int.MAX_VALUE }?.toInt()
        val hasMore = if (rows.length() == 0 || page >= MAX_PAGE) false
            else if (total != null) page.toLong() * pageSize < total
            else rows.length() == pageSize
        return QuarkDrivePage(QuarkWebReadStatus.VERIFIED_READ, parsed, total, hasMore,
            reliableForCleanup = reliable && metadata?.opt("_total")?.toString() == total?.toString())
    }

    /** On a worker thread; cookie is read by the caller from the API host's CookieManager scope. */
    fun listFolder(folderId: String, page: Int,
                   domainCookie: String?, desktopUserAgent: String?): QuarkDrivePage =
        listFolder(folderId, page, domainCookie, desktopUserAgent, PAGE_SIZE)

    internal fun listFolder(folderId: String, page: Int, domainCookie: String?,
                            desktopUserAgent: String?, pageSize: Int): QuarkDrivePage {
        if (!validFolderId(folderId) || page !in 1..MAX_PAGE || pageSize !in 1..PAGE_SIZE)
            return QuarkDrivePage(QuarkWebReadStatus.UNEXPECTED_RESPONSE)
        if (desktopUserAgent.isNullOrBlank() || !desktopUserAgent.contains("X11; Linux x86_64"))
            return QuarkDrivePage(QuarkWebReadStatus.DESKTOP_UA_UNAVAILABLE)
        if (domainCookie.isNullOrBlank() || domainCookie.length > 16_384 ||
            domainCookie.any { it == '\r' || it == '\n' })
            return QuarkDrivePage(QuarkWebReadStatus.NO_DOMAIN_COOKIE)

        var connection: HttpsURLConnection? = null
        return try {
            val url = requestUrl(folderId, page, pageSize)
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
            val http = connection.responseCode
            when (http) {
                401, 403 -> QuarkDrivePage(QuarkWebReadStatus.LOGIN_REQUIRED, httpStatus = http)
                in 300..399 -> QuarkDrivePage(QuarkWebReadStatus.LOGIN_REQUIRED, httpStatus = http)
                200 -> {
                    val body = connection.inputStream.use { capped(it) }
                    if (body == null) QuarkDrivePage(QuarkWebReadStatus.UNEXPECTED_RESPONSE)
                    else parsePage(body, page, pageSize).copy(httpStatus = http)
                }
                else -> QuarkDrivePage(QuarkWebReadStatus.HTTP_FAILURE, httpStatus = http)
            }
        } catch (_: Exception) {
            QuarkDrivePage(QuarkWebReadStatus.NETWORK_FAILURE)
        } finally {
            connection?.disconnect()
        }
    }
}
