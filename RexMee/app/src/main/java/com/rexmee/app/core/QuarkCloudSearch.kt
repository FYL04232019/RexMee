package com.rexmee.app.core

import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Server-side search and real FID location via the currently verified plugin.
 * The host owns authorization, bounded GET, traversal safety and stale checks. */
internal object QuarkCloudSearch {
    const val PLUGIN_REQUIRED = "请从官方目录安装、更新并启用夸克网盘 1.14.0 或更新版本"

    private fun currentSearchSpec(): DrivePluginSpec? =
        QuarkDriveBrowser.currentSpec()?.takeIf {
            DrivePluginCapability.CLOUD_SEARCH in it.capabilities && it.cloudSearch != null
        }

    fun search(query: String, page: Int, cookie: String?, agent: String?, pageSize: Int): QuarkDrivePage {
        val spec = currentSearchSpec() ?: return QuarkDrivePage(QuarkWebReadStatus.PLUGIN_UNAVAILABLE)
        return executeSearch(spec, query, page, cookie, agent, pageSize)
    }

    internal fun executeSearch(
        spec: DrivePluginSpec, query: String, page: Int, cookie: String?, agent: String?, pageSize: Int,
        current: () -> DrivePluginSpec? = ::currentSearchSpec,
        open: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection }
    ): QuarkDrivePage {
        val search = spec.cloudSearch ?: return QuarkDrivePage(QuarkWebReadStatus.PLUGIN_UNAVAILABLE)
        val metadata = spec.folderListing ?: return QuarkDrivePage(QuarkWebReadStatus.PLUGIN_UNAVAILABLE)
        if (current() != spec) return QuarkDrivePage(QuarkWebReadStatus.PLUGIN_UNAVAILABLE)
        if (pageSize != spec.searchPageSize) return QuarkDrivePage(QuarkWebReadStatus.UNEXPECTED_RESPONSE)
        val url = try { search.searchUrl(query, page, pageSize) }
            catch (_: IllegalArgumentException) { return QuarkDrivePage(QuarkWebReadStatus.UNEXPECTED_RESPONSE) }
        val reply = QuarkDriveBrowser.read(spec, url, cookie, agent, current = current, open = open)
        val result = if (reply.status == QuarkWebReadStatus.VERIFIED_READ)
            metadata.parsePage(requireNotNull(reply.body), page, pageSize).let {
                it.copy(httpStatus = reply.http, hasMore = it.hasMore && page < search.maxPage,
                    reliableForCleanup = false)
            }
        else QuarkDrivePage(reply.status, httpStatus = reply.http)
        return if (current() == spec) result else QuarkDrivePage(QuarkWebReadStatus.PLUGIN_UNAVAILABLE)
    }

    /** First request the declared full_path; if unavailable, resolve real
     * ancestors using the plugin's declared file-info metadata request. */
    fun folderPath(folderId: String, cookie: String?, agent: String?): List<QuarkDriveEntry>? {
        val spec = currentSearchSpec() ?: return null
        return executePath(spec, folderId, cookie, agent)
    }

    internal fun executePath(
        spec: DrivePluginSpec, folderId: String, cookie: String?, agent: String?,
        current: () -> DrivePluginSpec? = ::currentSearchSpec,
        open: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection }
    ): List<QuarkDriveEntry>? {
        val search = spec.cloudSearch ?: return null
        val metadata = spec.folderListing ?: return null
        if (!QuarkDriveBrowser.validFolderId(folderId) || current() != spec) return null
        if (folderId == "0") return emptyList()
        QuarkDriveBrowser.folderPath(spec, folderId, cookie, agent, current, open)?.let { return it }
        if (current() != spec) return null
        val seen = HashSet<String>()
        val reverse = ArrayList<QuarkDriveEntry>()
        var id = folderId
        while (id != "0" && reverse.size < search.maxPathDepth && seen.add(id)) {
            if (current() != spec) return null
            val reply = QuarkDriveBrowser.read(spec, search.infoUrl(id), cookie, agent, current = current, open = open)
            if (reply.status != QuarkWebReadStatus.VERIFIED_READ) return null
            val row = search.parseInfo(requireNotNull(reply.body), id, metadata) ?: return null
            reverse.add(QuarkDriveEntry(row.fid, row.name, true, null, null))
            id = row.parentFid ?: return null
        }
        if (id != "0") return null
        if (current() != spec) return null
        return reverse.asReversed()
    }
}
