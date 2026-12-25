package com.rexmee.app.core

import org.json.JSONObject
import java.net.URI
import java.net.URL
import java.net.URLEncoder

/** Verified drive-package search and metadata-only ancestor lookup. The host
 * interprets these templates; the independent endpoint/query allowlist limits
 * credentials to the reviewed metadata surface. */
data class DriveSearchProtocol private constructor(
    val endpoint: String, val infoEndpoint: String,
    val query: Map<String, String>, val infoQuery: Map<String, String>,
    val maxQuery: Int, val maxPage: Int, val maxPathDepth: Int
) {
    companion object {
        private val scalar = Regex("[A-Za-z0-9_:.-]{1,64}")
        private fun validateEndpoint(value: String, path: String) {
            val uri = URI(value)
            require(uri.scheme == "https" && uri.host == "drive-pc.quark.cn" &&
                uri.port == -1 && uri.userInfo == null && uri.rawPath == path &&
                uri.rawQuery == null && uri.rawFragment == null)
        }
        private fun template(obj: JSONObject, allowed: Set<String>, placeholders: Set<String>): Map<String,String> {
            val values = obj.keys().asSequence().associateWith { key ->
                require(key in allowed && obj.get(key) is String)
                obj.getString(key)
            }
            require(values.values.filter { it in placeholders }.toSet() == placeholders &&
                values.values.count { it in placeholders } == placeholders.size &&
                values.values.all { it in placeholders || scalar.matches(it) })
            return values
        }
        fun parse(j: JSONObject): DriveSearchProtocol {
            require(j.keys().asSequence().toSet() == setOf("version", "endpoint", "infoEndpoint",
                "query", "infoQuery", "maxQuery", "maxPage", "maxPathDepth") && j.getInt("version") == 1) {
                "网盘搜索协议不兼容"
            }
            val endpoint = j.getString("endpoint")
            val infoEndpoint = j.getString("infoEndpoint")
            validateEndpoint(endpoint, "/1/clouddrive/file/search")
            validateEndpoint(infoEndpoint, "/1/clouddrive/file")
            val query = template(j.getJSONObject("query"),
                setOf("pr", "fr", "q", "_page", "_size", "_fetch_total", "_sort", "_is_hl"),
                setOf("{query}", "{page}", "{size}"))
            val info = template(j.getJSONObject("infoQuery"), setOf("pr","fr","fids"), setOf("{folder}"))
            val maxQuery = j.getInt("maxQuery")
            val maxPage = j.getInt("maxPage")
            val maxDepth = j.getInt("maxPathDepth")
            require(maxQuery in 1..120 && maxPage in 1..1000 && maxDepth in 1..32)
            return DriveSearchProtocol(endpoint, infoEndpoint, query, info, maxQuery, maxPage, maxDepth)
        }
    }

    private fun url(endpoint: String, template: Map<String,String>, substitutions: Map<String,String>): URL =
        URL(endpoint + "?" + template.entries.joinToString("&") { (key, value) ->
            key + "=" + URLEncoder.encode(substitutions[value] ?: value, "UTF-8")
        })

    fun searchUrl(queryText: String, page: Int, pageSize: Int): URL {
        val q = queryText.trim()
        require(q.isNotBlank() && q.length <= maxQuery && q.none { it.code < 32 } &&
            page in 1..maxPage && pageSize in 1..50)
        return url(endpoint, query, mapOf("{query}" to q, "{page}" to page.toString(), "{size}" to pageSize.toString()))
    }

    fun infoUrl(folderId: String): URL {
        require(QuarkDriveBrowser.validFolderId(folderId))
        return url(infoEndpoint, infoQuery, mapOf("{folder}" to folderId))
    }

    /** Shared verified directory metadata mapping; no separate hard-coded field aliases. */
    fun parseInfo(body: String, folderId: String, metadata: DriveFolderProtocol): QuarkDriveEntry? {
        val page = metadata.parsePage(body, 1, 1)
        if (page.status != QuarkWebReadStatus.VERIFIED_READ) return null
        val row = page.entries.singleOrNull { it.fid == folderId } ?: return null
        val parent = row.parentFid ?: return null
        if (!row.isDirectory || parent == folderId) return null
        return row
    }
}
