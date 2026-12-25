package com.rexmee.app.core

/** A folder-scoped adapter over the shared native page cursor. No write or inventory API. */
internal class QuarkOrganizePager(private val area: String) {
    init { require(area == "Library" || area == "Media") }
    private val rootPath = "/$area"
    private val rootListing = QuarkPagedListing()
    private data class Folder(val id: String, val pages: QuarkPagedListing = QuarkPagedListing())
    private val folders = linkedMapOf<String, Folder>()
    private var rootId: String? = null
    private class ReadFailure(message: String) : Exception(message)

    fun clear() {
        folders.clear()
        rootListing.reset()
        rootId = null
    }

    fun cached(path: String): Boolean = folders[path]?.pages?.loaded == true
    fun more(path: String): Boolean = folders[path]?.pages?.let { it.loaded && it.canLoad } == true

    private fun read(
        id: String, path: String, cursor: QuarkPagedListing,
        cookie: String?, ua: String?, cancelled: () -> Boolean,
        reader: (String, Int, String?, String?) -> QuarkDrivePage
    ) {
        if (cancelled()) throw ReadFailure("读取已取消")
        if (!cursor.canLoad) throw ReadFailure("目录分页未完整：" + path)
        val page = cursor.nextPage
        val response = QuarkPagedListing.read(id, page, cookie, ua, reader = reader)
        if (cancelled()) throw ReadFailure("读取已取消")
        if (!cursor.accept(page, response))
            throw ReadFailure(path + " · 第 " + page + " 页 · " + when (response.status) {
                QuarkWebReadStatus.PLUGIN_UNAVAILABLE -> QuarkDriveBrowser.PLUGIN_REQUIRED
                QuarkWebReadStatus.NETWORK_FAILURE -> "网络读取失败"
                QuarkWebReadStatus.NO_DOMAIN_COOKIE, QuarkWebReadStatus.LOGIN_REQUIRED -> "登录会话失效"
                else -> "目录读取失败：" + response.status
            })
    }

    /** Locate a path only until the needed child is found. No sibling descent. */
    private fun locate(
        path: String, cookie: String?, ua: String?, cancelled: () -> Boolean,
        reader: (String, Int, String?, String?) -> QuarkDrivePage
    ): Folder {
        if (path != rootPath && !path.startsWith(rootPath + "/"))
            throw ReadFailure("目录不属于 " + area)
        if (rootId == null) {
            while (true) {
                val found = rootListing.entries.filter { it.name == area }
                if (found.isNotEmpty()) {
                    val root = found.singleOrNull()?.takeIf { it.isDirectory }
                        ?: throw ReadFailure("根目录身份不唯一：" + rootPath)
                    rootId = root.fid
                    folders[rootPath] = Folder(root.fid)
                    break
                }
                if (!rootListing.canLoad) throw ReadFailure("未找到 " + area)
                read("0", "/", rootListing, cookie, ua, cancelled, reader)
            }
        }
        var current = rootPath
        var folder = folders.getValue(current)
        val parts = path.removePrefix(rootPath).trimStart('/').split('/').filter { it.isNotEmpty() }
        for (part in parts) {
            val childPath = current + "/" + part
            val cached = folders[childPath]
            if (cached != null) {
                folder = cached
                current = childPath
                continue
            }
            while (true) {
                val found = folder.pages.entries.filter { it.name == part }
                if (found.isNotEmpty()) {
                    val child = found.singleOrNull()?.takeIf { it.isDirectory }
                        ?: throw ReadFailure("目录身份不唯一：" + childPath)
                    folder = Folder(child.fid)
                    folders[childPath] = folder
                    break
                }
                if (!folder.pages.canLoad) throw ReadFailure("未找到目录：" + childPath)
                read(folder.id, current, folder.pages, cookie, ua, cancelled, reader)
            }
            current = childPath
        }
        return folder
    }

    /** Ordinary open loads one page; more loads one page; explicit select-all may drain. */
    fun load(
        path: String, cookie: String?, ua: String?, cancelled: () -> Boolean,
        refresh: Boolean = false, all: Boolean = false,
        reader: (String, Int, String?, String?) -> QuarkDrivePage = QuarkDriveBrowser::listFolder
    ): ScannedArea {
        var issue = ""
        try {
            // Refresh root identity as well; child refresh keeps the known FID.
            if (refresh && path == rootPath) clear()
            val folder = locate(path, cookie, ua, cancelled, reader)
            if (refresh) {
                folder.pages.reset()
                folders.keys.filter { it.startsWith(path + "/") }.forEach { folders.remove(it) }
            }
            if (folder.pages.canLoad) read(folder.id, path, folder.pages, cookie, ua, cancelled, reader)
            if (all) while (folder.pages.canLoad)
                read(folder.id, path, folder.pages, cookie, ua, cancelled, reader)
            if (!folder.pages.complete && !folder.pages.canLoad)
                issue = "目录分页未完整：" + path
        } catch (e: ReadFailure) {
            issue = e.message ?: "目录读取失败"
        } catch (e: com.rexmee.app.core.plugins.HostDispatchException) {
            clear()
            issue = e.message ?: "网盘目录读取不可用"
        }
        return snapshot(path, issue)
    }

    fun snapshot(path: String, issue: String = ""): ScannedArea {
        val items = folders.flatMap { (parent, folder) ->
            folder.pages.entries.filter { row ->
                row.name.isNotBlank() && '/' !in row.name &&
                    row.fid != folder.id && row.fid != rootId
            }.map { row ->
                ScannedCloudItem(area, row.fid, folder.id, parent + "/" + row.name,
                    row.name, row.isDirectory, row.sizeBytes)
            }
        }
        val loaded = folders.filterValues { it.pages.loaded }.keys.toSet()
        val completed = folders.filterValues { it.pages.complete }.keys.toSet()
        return ScannedArea(area, rootId, items, issue.isEmpty() && path in completed,
            issue, recursive = false, listedPaths = completed, browsedPaths = loaded)
    }
}
