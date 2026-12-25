package com.rexmee.app.core

import org.json.JSONObject
import java.net.URI
import java.net.URL
import java.net.URLEncoder

/**
 * Declarative directory-listing protocol carried by the verified drive package.
 * The host interprets a bounded request and typed metadata projection. No file
 * contents, arbitrary URLs, scripts, request bodies or write methods are allowed.
 */
data class DriveFolderProtocol private constructor(
    val endpoint: String, val origin: String, val referer: String,
    val query: Map<String, String>, val fullPathQuery: Map<String, String>,
    val maxPage: Int, val probePageSize: Int, val fields: Map<String, String>,
    val successCode: String, val loginCodes: Set<String>,
    val directoryTrue: Set<String>, val directoryFalse: Set<String>,
    val timestampSecondsBelow: Long
) {
    companion object {
        private val roles = setOf("code", "data", "rows", "metadata", "total", "id", "name",
            "directory", "size", "updated", "parent", "path", "fullPath")
        private val token = Regex("[A-Za-z_][A-Za-z0-9_]{0,63}")
        private val scalar = Regex("[A-Za-z0-9_:.-]{1,64}")
        private val substitutions = setOf("{folder}", "{page}", "{size}")
        private fun strings(obj: JSONObject): Map<String, String> =
            obj.keys().asSequence().associateWith { key ->
                require(token.matches(key) && obj.get(key) is String)
                obj.getString(key)
            }
        private fun stringSet(obj: JSONObject, key: String): Set<String> {
            val array = obj.getJSONArray(key)
            require(array.length() in 1..8)
            val values = (0 until array.length()).map {
                require(array.get(it) is String)
                array.getString(it).also { value -> require(scalar.matches(value)) }
            }
            require(values.distinct().size == values.size)
            return values.toSet()
        }

        fun parse(j: JSONObject): DriveFolderProtocol {
            require(j.keys().asSequence().toSet() == setOf("version", "endpoint", "origin", "referer",
                "query", "fullPathQuery", "maxPage", "probePageSize", "fields", "successCode",
                "loginCodes", "directoryTrue", "directoryFalse", "timestampSecondsBelow") &&
                j.getInt("version") == 1) { "网盘目录协议不兼容" }
            val endpoint = j.getString("endpoint")
            // Independent credential/metadata-only security boundary, NOT the
            // source of the service request/response protocol.
            val uri = URI(endpoint)
            require(uri.scheme == "https" && uri.host == "drive-pc.quark.cn" &&
                uri.port == -1 && uri.userInfo == null &&
                uri.rawPath == "/1/clouddrive/file/sort" &&
                uri.rawQuery == null && uri.rawFragment == null)
            val origin = j.getString("origin")
            val referer = j.getString("referer")
            require(origin == "https://pan.quark.cn" && referer == "$origin/")
            val query = strings(j.getJSONObject("query"))
            val fullPath = strings(j.getJSONObject("fullPathQuery"))
            require(query.size in 3..12 && fullPath.size in 1..2 &&
                fullPath.keys.none(query::containsKey) &&
                query.values.filter { it in substitutions }.toSet() == substitutions &&
                query.values.count { it in substitutions } == substitutions.size &&
                query.values.all { it in substitutions || scalar.matches(it) } &&
                fullPath.values.all(scalar::matches))
            // A folder-list operation must never request file content; only the
            // previously reviewed metadata query surface is admitted.
            require((query.keys + fullPath.keys).all { it in setOf("pr", "fr", "pdir_fid",
                "_page", "_size", "_fetch_total", "_fetch_sub_dirs", "_sort", "_fetch_full_path") })
            val fields = strings(j.getJSONObject("fields"))
            require(fields.keys == roles && fields.values.all(token::matches))
            val success = j.getString("successCode")
            val login = stringSet(j, "loginCodes")
            val yes = stringSet(j, "directoryTrue")
            val no = stringSet(j, "directoryFalse")
            val maxPage = j.getInt("maxPage")
            val probeSize = j.getInt("probePageSize")
            val threshold = j.getLong("timestampSecondsBelow")
            require(scalar.matches(success) && success !in login && yes.intersect(no).isEmpty() &&
                maxPage in 1..1000 && probeSize in 1..50 && threshold in 1L..100_000_000_000L)
            return DriveFolderProtocol(endpoint, origin, referer, query, fullPath, maxPage, probeSize,
                fields, success, login, yes, no, threshold)
        }
    }

    fun requestUrl(folderId: String, page: Int, pageSize: Int, fullPath: Boolean = false): URL {
        require(QuarkDriveBrowser.validFolderId(folderId) && page in 1..maxPage && pageSize in 1..50)
        val parameters = if (fullPath) query + fullPathQuery else query
        return URL(endpoint + "?" + parameters.entries.joinToString("&") { (key, value) ->
            val actual = when (value) {
                "{folder}" -> folderId
                "{page}" -> page.toString()
                "{size}" -> pageSize.toString()
                else -> value
            }
            key + "=" + URLEncoder.encode(actual, "UTF-8")
        })
    }

    private fun numberOrNull(value: Any?): Long? = when (value) {
        is Number -> value.toLong()
        is String -> value.toLongOrNull()
        else -> null
    }
    private fun field(role: String) = fields.getValue(role)
    private fun status(json: JSONObject): QuarkWebReadStatus {
        val code = json.opt(field("code"))?.toString()
        return if (code == successCode) QuarkWebReadStatus.VERIFIED_READ
        else if (code in loginCodes) QuarkWebReadStatus.LOGIN_REQUIRED
        else QuarkWebReadStatus.REJECTED
    }
    fun parsePage(body: String, page: Int, pageSize: Int): QuarkDrivePage {
        require(page in 1..maxPage && pageSize in 1..50)
        val json = try { JSONObject(body) } catch (_: Exception) {
            return QuarkDrivePage(QuarkWebReadStatus.UNEXPECTED_RESPONSE)
        }
        val readStatus = status(json)
        if (readStatus != QuarkWebReadStatus.VERIFIED_READ) return QuarkDrivePage(readStatus)
        val data = json.optJSONObject(field("data"))
        val rows = data?.optJSONArray(field("rows"))
            ?: return QuarkDrivePage(QuarkWebReadStatus.UNEXPECTED_RESPONSE)
        var reliable = true
        val parsed = ArrayList<QuarkDriveEntry>()
        val ids = HashSet<String>()
        for (i in 0 until rows.length()) {
            val item = rows.optJSONObject(i)
                ?: return QuarkDrivePage(QuarkWebReadStatus.UNEXPECTED_RESPONSE)
            val fid = item.optString(field("id"))
            val name = item.optString(field("name"))
            if (!QuarkDriveBrowser.validFolderId(fid) || name.isBlank() || !ids.add(fid))
                return QuarkDrivePage(QuarkWebReadStatus.UNEXPECTED_RESPONSE)
            val dir = item.opt(field("directory"))
            val dirText = dir?.toString()?.lowercase()
            if (item.opt(field("id")) !is String || item.opt(field("name")) !is String ||
                (dirText !in directoryTrue && dirText !in directoryFalse) ||
                item.opt(field("parent")) == JSONObject.NULL || item.opt(field("parent")) == null)
                reliable = false
            val directory = when (dir) {
                is Number -> dir.toInt().toString() in directoryTrue
                is Boolean, is String -> dirText in directoryTrue
                else -> false
            }
            val size = numberOrNull(item.opt(field("size")))?.takeIf { it >= 0 }
            val date = numberOrNull(item.opt(field("updated")))?.takeIf { it > 0 }?.let {
                if (it < timestampSecondsBelow) it * 1000L else it
            }
            val parent = item.optString(field("parent")).takeIf(QuarkDriveBrowser::validFolderId)
            val path = item.optString(field("path")).takeIf {
                it.startsWith("/") && it.length <= 2048 && it.none { char -> char.code < 32 }
            }
            parsed.add(QuarkDriveEntry(fid, name, directory, size, date, parent, path))
        }
        val metadata = json.optJSONObject(field("metadata")) ?: data?.optJSONObject(field("metadata"))
        val total = numberOrNull(metadata?.opt(field("total")))
            ?.takeIf { it >= 0 && it <= Int.MAX_VALUE }?.toInt()
        val hasMore = if (rows.length() == 0 || page >= maxPage) false
            else if (total != null) page.toLong() * pageSize < total
            else rows.length() == pageSize
        return QuarkDrivePage(QuarkWebReadStatus.VERIFIED_READ, parsed, total, hasMore,
            reliableForCleanup = reliable && metadata?.opt(field("total"))?.toString() == total?.toString())
    }

    fun parsePath(body: String, folderId: String): List<QuarkDriveEntry>? {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        if (status(json) != QuarkWebReadStatus.VERIFIED_READ) return null
        val entries = json.optJSONObject(field("data"))?.optJSONArray(field("fullPath")) ?: return null
        val chain = ArrayList<QuarkDriveEntry>()
        for (i in 0 until entries.length()) {
            val row = entries.optJSONObject(i) ?: return null
            val id = row.optString(field("id"))
            if (id == "0") continue
            val name = row.optString(field("name"))
            if (!QuarkDriveBrowser.validFolderId(id) || name.isBlank() ||
                chain.any { it.fid == id }) return null
            chain.add(QuarkDriveEntry(id, name, true, null, null))
            if (chain.size > 32) return null
        }
        return chain.takeIf { it.lastOrNull()?.fid == folderId }
    }
}
