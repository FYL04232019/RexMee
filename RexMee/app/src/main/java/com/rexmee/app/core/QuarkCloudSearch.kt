package com.rexmee.app.core

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Read-only Quark PC cloud search. No complete-library scan and no write permissions.
 * Search is server-side across the drive, not a filter of the currently loaded folder.
 */
internal object QuarkCloudSearch {
    private const val HOST = "drive-pc.quark.cn"
    private const val MAX_PAGE_SIZE = 50
    private const val MAX_PAGE = 1000
    private const val MAX_QUERY = 120
    private const val MAX_RESPONSE = 512 * 1024
    private const val MAX_PATH_DEPTH = 32

    private data class Reply(val status: QuarkWebReadStatus,
                             val json: JSONObject? = null, val http: Int? = null)

    fun searchUrl(query: String, page: Int, pageSize: Int): URL {
        val q = query.trim()
        require(q.isNotBlank() && q.length <= MAX_QUERY &&
            q.none { it == '\r' || it == '\n' || it.code < 32 })
        require(page in 1..MAX_PAGE && pageSize in 1..MAX_PAGE_SIZE)
        return URL("https://$HOST/1/clouddrive/file/search?" +
            "pr=ucpro&fr=pc&q=" + URLEncoder.encode(q, "UTF-8") +
            "&_page=$page&_size=$pageSize&_fetch_total=1&_sort=file_name%3Aasc&_is_hl=1")
    }

    private fun pathUrl(folderId: String): URL {
        require(QuarkDriveBrowser.validFolderId(folderId))
        val fid = URLEncoder.encode(folderId, "UTF-8")
        return URL("https://$HOST/1/clouddrive/file/sort?" +
            "pr=ucpro&fr=pc&pdir_fid=$fid&_page=1&_size=1&_fetch_total=1" +
            "&_fetch_sub_dirs=0&_fetch_full_path=1&_sort=file_name%3Aasc")
    }

    private fun infoUrl(fid: String): URL {
        require(QuarkDriveBrowser.validFolderId(fid))
        return URL("https://$HOST/1/clouddrive/file?pr=ucpro&fr=pc&fids=" +
            URLEncoder.encode(fid, "UTF-8"))
    }

    private fun read(url: URL, cookie: String?, agent: String?): Reply {
        if (url.protocol != "https" || url.host != HOST || url.port != -1)
            return Reply(QuarkWebReadStatus.UNEXPECTED_RESPONSE)
        if (agent.isNullOrBlank() || !agent.contains("X11; Linux x86_64"))
            return Reply(QuarkWebReadStatus.DESKTOP_UA_UNAVAILABLE)
        if (cookie.isNullOrBlank() || cookie.length > 16_384 ||
            cookie.any { it == '\r' || it == '\n' })
            return Reply(QuarkWebReadStatus.NO_DOMAIN_COOKIE)
        var conn: HttpsURLConnection? = null
        return try {
            conn = (url.openConnection() as HttpsURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 12_000
                useCaches = false
                setRequestProperty("Cookie", cookie)
                setRequestProperty("User-Agent", agent)
                setRequestProperty("Origin", "https://pan.quark.cn")
                setRequestProperty("Referer", "https://pan.quark.cn/")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Cache-Control", "no-store")
            }
            val http = conn.responseCode
            if (http == 401 || http == 403 || http in 300..399)
                return Reply(QuarkWebReadStatus.LOGIN_REQUIRED, http = http)
            if (http != 200) return Reply(QuarkWebReadStatus.HTTP_FAILURE, http = http)
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(4096)
                while (true) {
                    val count = input.read(buf)
                    if (count < 0) break
                    if (out.size() + count > MAX_RESPONSE)
                        return Reply(QuarkWebReadStatus.UNEXPECTED_RESPONSE, http = http)
                    out.write(buf, 0, count)
                }
            }
            val obj = try { JSONObject(out.toString("UTF-8")) }
                catch (_: Exception) {
                    return Reply(QuarkWebReadStatus.UNEXPECTED_RESPONSE, http = http)
                }
            val code = obj.opt("code")?.toString()
            if (code != "0")
                return Reply(if (code == "401" || code == "403")
                    QuarkWebReadStatus.LOGIN_REQUIRED else QuarkWebReadStatus.REJECTED, http = http)
            Reply(QuarkWebReadStatus.VERIFIED_READ, obj, http)
        } catch (_: Exception) {
            Reply(QuarkWebReadStatus.NETWORK_FAILURE)
        } finally {
            conn?.disconnect()
        }
    }

    fun search(query: String, page: Int, cookie: String?, agent: String?,
               pageSize: Int): QuarkDrivePage {
        if (query.isBlank() || query.trim().length > MAX_QUERY ||
            page !in 1..MAX_PAGE)
            return QuarkDrivePage(QuarkWebReadStatus.UNEXPECTED_RESPONSE)
        val url = try { searchUrl(query, page, pageSize) }
            catch (_: IllegalArgumentException) {
                return QuarkDrivePage(QuarkWebReadStatus.UNEXPECTED_RESPONSE)
            }
        val result = read(url, cookie, agent)
        if (result.status != QuarkWebReadStatus.VERIFIED_READ)
            return QuarkDrivePage(result.status, httpStatus = result.http)
        return QuarkDriveBrowser.parsePage(result.json.toString(), page, pageSize)
            .copy(httpStatus = result.http)
    }

    /**
     * Resolves real FID breadcrumbs using the provider's full_path response.
     * If that field is unavailable, walk verified file-info parent IDs; never
     * invent folder names or assume a search hit belongs to the current folder.
     */
    fun folderPath(folderId: String, cookie: String?, agent: String?): List<QuarkDriveEntry>? {
        if (!QuarkDriveBrowser.validFolderId(folderId)) return null
        if (folderId == "0") return emptyList()
        val direct = read(pathUrl(folderId), cookie, agent)
        if (direct.status == QuarkWebReadStatus.VERIFIED_READ) {
            val arr = direct.json?.optJSONObject("data")?.optJSONArray("full_path")
            if (arr != null) {
                val chain = ArrayList<QuarkDriveEntry>()
                for (i in 0 until arr.length()) {
                    val row = arr.optJSONObject(i) ?: return null
                    val id = row.optString("fid")
                    if (id == "0") continue
                    val name = row.optString("file_name")
                    if (!QuarkDriveBrowser.validFolderId(id) || name.isBlank() ||
                        chain.any { it.fid == id }) return null
                    chain.add(QuarkDriveEntry(id, name, true, null, null))
                    if (chain.size > MAX_PATH_DEPTH) return null
                }
                if (chain.lastOrNull()?.fid == folderId) return chain
            }
        }
        val seen = HashSet<String>()
        val reverse = ArrayList<QuarkDriveEntry>()
        var id = folderId
        while (id != "0" && reverse.size < MAX_PATH_DEPTH && seen.add(id)) {
            val response = read(infoUrl(id), cookie, agent)
            if (response.status != QuarkWebReadStatus.VERIFIED_READ) return null
            val arr = response.json?.optJSONObject("data")?.optJSONArray("list")
                ?: return null
            val row = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                .singleOrNull { it.optString("fid") == id } ?: return null
            val parent = row.optString("pdir_fid")
            val name = row.optString("file_name")
            if (!QuarkDriveBrowser.validFolderId(parent) || parent == id || name.isBlank() ||
                (when (val dir = row.opt("dir")) {
                    is Boolean -> dir
                    is Number -> dir.toInt() == 1
                    is String -> dir == "1" || dir.equals("true", true)
                    else -> false
                }).not()) return null
            reverse.add(QuarkDriveEntry(id, name, true, null, null))
            id = parent
        }
        if (id != "0") return null
        return reverse.asReversed()
    }
}
