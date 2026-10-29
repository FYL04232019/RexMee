package com.rexmee.app.core

import java.net.URI

/** A saved website entry is not equivalent to an authenticated file provider. */
data class DriveBookmark(val id: String, val name: String, val url: String)

data class DriveHomeItem(
    val recordId: String?, val pluginId: String?,
    val name: String, val website: String, val domain: String
)

/** Merge legacy bookmarks and manually added plugins without showing the full registry. */
object DriveHomeIndex {
    private fun host(url: String): String = try {
        val uri = URI(url)
        if (uri.scheme.equals("https", ignoreCase = true)) uri.host.orEmpty().lowercase() else ""
    } catch (_: Exception) { "" }

    fun build(plugins: List<DrivePluginSpec>, addedIds: Set<String>, bookmarks: List<DriveBookmark>): List<DriveHomeItem> {
        val byHost = plugins.groupBy { host(it.baseUrl) }
        val linked = mutableSetOf<String>()
        val cards = bookmarks.map { bookmark ->
            val domain = host(bookmark.url)
            val plugin = byHost[domain]?.singleOrNull()
            if (plugin != null) linked += plugin.id
            DriveHomeItem(bookmark.id, plugin?.id,
                plugin?.name ?: bookmark.name, bookmark.url, domain.ifBlank { bookmark.url })
        }.toMutableList()
        plugins.filter { it.id in addedIds && it.id !in linked }.forEach { plugin ->
            cards += DriveHomeItem(null, plugin.id, plugin.name, plugin.baseUrl, host(plugin.baseUrl))
        }
        return cards
    }
}
