package com.rexmee.app.core

import java.net.URI

/** Websites and installed source plugins represent one source when there is exactly one host match. */
data class SourceBookmark(val id: String, val name: String, val url: String)
data class SourceHomeItem(
    val recordId: String?, val pluginId: String?,
    val name: String, val website: String, val domain: String
)

object SourceHomeIndex {
    private fun host(value: String): String = try {
        val u = URI(value)
        if (u.scheme.equals("https", ignoreCase = true)) u.host.orEmpty().lowercase() else ""
    } catch (_: Exception) { "" }

    /** Every installed plugin is an existing source, unlike a catalog of uninstalled providers. */
    fun build(plugins: List<SitePluginSpec>, bookmarks: List<SourceBookmark>): List<SourceHomeItem> {
        val byHost = plugins.groupBy { host(it.baseUrl) }
        val linked = mutableSetOf<String>()
        val cards = bookmarks.map { bookmark ->
            val domain = host(bookmark.url)
            // Never automatically associate a bookmark when two plugins claim the same host.
            val plugin = byHost[domain]?.singleOrNull()
            if (plugin != null) linked += plugin.id
            SourceHomeItem(bookmark.id, plugin?.id, plugin?.name ?: bookmark.name,
                bookmark.url, domain.ifBlank { bookmark.url })
        }.toMutableList()
        plugins.filter { it.id !in linked }.forEach { plugin ->
            cards += SourceHomeItem(null, plugin.id, plugin.name, plugin.baseUrl, host(plugin.baseUrl))
        }
        return cards
    }
}
