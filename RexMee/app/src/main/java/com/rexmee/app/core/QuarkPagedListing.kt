package com.rexmee.app.core

/**
 * Shared native Quark browse pagination, extracted from QuarkNativeBrowserPanel.
 * One request per explicit load; no recursion and no automatic page draining.
 * This is UI browsing evidence, never a complete operation inventory by itself.
 * Callers accept responses on their UI owner thread after generation checks.
 */
internal class QuarkPagedListing {
    private val rows = linkedMapOf<String, QuarkDriveEntry>()
    val entries: List<QuarkDriveEntry> get() = rows.values.toList()
    var nextPage = 1
        private set
    var hasMore = false
        private set
    var total: Int? = null
        private set
    var loaded = false
        private set
    val canLoad: Boolean get() = nextPage in 1..1000 && (!loaded || hasMore)
    val complete: Boolean get() = loaded && !hasMore &&
        (total == null || rows.size == total)

    fun reset() {
        rows.clear()
        nextPage = 1
        hasMore = false
        total = null
        loaded = false
    }

    /** Preserve the native browser's FID deduplication and failure retry semantics. */
    fun accept(page: Int, response: QuarkDrivePage): Boolean {
        if (!canLoad || page != nextPage || response.status != QuarkWebReadStatus.VERIFIED_READ)
            return false
        for (entry in response.entries) rows.putIfAbsent(entry.fid, entry)
        total = response.total ?: total
        nextPage = page + 1
        hasMore = response.hasMore
        loaded = true
        return true
    }

    companion object {
        fun read(fid: String, page: Int, cookie: String?, ua: String?, query: String? = null,
                 reader: (String, Int, String?, String?) -> QuarkDrivePage = QuarkDriveBrowser::listFolder
        ): QuarkDrivePage = if (query == null) reader(fid, page, cookie, ua)
            else QuarkCloudSearch.search(query, page, cookie, ua)
    }
}
