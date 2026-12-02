package com.rexmee.app.core

import java.util.ArrayDeque
import java.util.Locale

data class ScannedCloudItem(
    val area: String,
    val fid: String,
    val parentFid: String,
    val path: String,
    val name: String,
    val folder: Boolean,
    val size: Long?
)
data class ScannedArea(
    val name: String,
    val rootFid: String?,
    val entries: List<ScannedCloudItem>,
    val complete: Boolean,
    val message: String,
    val recursive: Boolean = true,
    val listedPaths: Set<String> = emptySet(),
    // A successful first page is readable without claiming all pages were read.
    val browsedPaths: Set<String> = emptySet()
) {
    fun readable(item: ScannedCloudItem): Boolean = item.area == name &&
        entries.count { it.fid == item.fid } == 1 && item in entries &&
        ((complete && recursive) || MediaDirectoryRules.parentPath(item.path) in listedPaths ||
            MediaDirectoryRules.parentPath(item.path) in browsedPaths)

    val folders: Int get() = entries.count { it.folder }
    val files: Int get() = entries.count { !it.folder }
}
/** A coherent pair is supplied by a single scan of BOTH areas, never assembled from cache. */
data class DualScanResult(
    val library: ScannedArea,
    val media: ScannedArea,
    val jointlyScanned: Boolean = false,
    // Fresh task-specific reads, never set on browsing caches or stitched snapshots.
    val operationScoped: Boolean = false
) {
    fun coversOperation(source: ScannedCloudItem, target: ScannedCloudItem): Boolean {
        if (jointlyScanned && library.complete && media.complete &&
            library.recursive && media.recursive) return true
        if (!operationScoped || !library.complete || !media.complete ||
            source.area == target.area) return false
        val from = if (source.area == "Library") library else media
        val to = if (target.area == "Library") library else media
        return MediaDirectoryRules.parentPath(source.path) in from.listedPaths &&
            target.path in to.listedPaths
    }
}
enum class ScanScope { LIBRARY, MEDIA, BOTH }
data class ScanSuggestion(
    val original: String, val suggested: String?,
    val label: String, val reason: String
)

/**
 * Explicit read-only directory scanner. Bounded and fail-closed, including pagination
 * and repeated file IDs; no write endpoint. Only transient failed GET pages retry.
 */
object QuarkDualLibraryScanner {
    private const val MAX_ITEMS = 20_000
    private const val MAX_FOLDERS = 1_500
    private const val MAX_REQUESTS = 1_200
    private const val MAX_DEPTH = 32
    private const val MAX_PATH = 2_048
    private class Halt(val reason: String) : Exception()
    private data class Folder(val id: String, val path: String, val depth: Int)
    private class Budget(var calls: Int = 0)

    private fun error(s: QuarkWebReadStatus): String = when(s) {
        QuarkWebReadStatus.NO_DOMAIN_COOKIE -> "缺少夸克电脑版会话，请先登录"
        QuarkWebReadStatus.DESKTOP_UA_UNAVAILABLE -> "缺少电脑版浏览器标识"
        QuarkWebReadStatus.LOGIN_REQUIRED -> "登录过期或访问受限"
        QuarkWebReadStatus.HTTP_FAILURE -> "网盘列表接口错误"
        QuarkWebReadStatus.REJECTED -> "接口拒绝访问"
        QuarkWebReadStatus.UNEXPECTED_RESPONSE -> "列表数据异常"
        QuarkWebReadStatus.NETWORK_FAILURE -> "网络读取失败"
        QuarkWebReadStatus.VERIFIED_READ -> "已完成"
    }

    private fun readFolder(fid: String, cookie: String?, ua: String?,
                           cancelled: () -> Boolean, budget: Budget,
                           limit: Int, path: String = fid,
                           reader: (String, Int, String?, String?) -> QuarkDrivePage = QuarkDriveBrowser::listFolder): List<QuarkDriveEntry> {
        val entries = ArrayList<QuarkDriveEntry>()
        val seen = HashSet<String>()
        var page = 1
        while (true) {
            if (cancelled()) throw Halt("扫描已取消")
            if (budget.calls >= MAX_REQUESTS) throw Halt("达到分页请求上限，结果不完整")
            var response = reader(fid, page, cookie, ua)
            budget.calls++
            // Retry only a failed GET for this page, not the directory or a write.
            for (attempt in 1..2) {
                if (response.status != QuarkWebReadStatus.NETWORK_FAILURE) break
                if (cancelled()) throw Halt("扫描已取消")
                if (budget.calls >= MAX_REQUESTS) throw Halt("达到分页请求上限，结果不完整")
                budget.calls++
                response = reader(fid, page, cookie, ua)
            }
            if (response.status != QuarkWebReadStatus.VERIFIED_READ)
                throw Halt(error(response.status) + " · " + path + " · 第 " + page + " 页")
            for (item in response.entries) {
                if (!seen.add(item.fid)) throw Halt("分页出现重复文件 ID，结果不可靠")
                if (entries.size >= limit) throw Halt("达到项目数量上限，结果不完整")
                entries.add(item)
            }
            if (!response.hasMore) {
                if (response.total != null && entries.size < response.total)
                    throw Halt("分页不完整，不能报告扫描成功")
                return entries
            }
            if (page >= 1000) throw Halt("达到单目录分页上限，结果不完整")
            page++
        }
    }

    /**
     * Read only requested directory chains and their immediate children.
     * Missing optional targets are valid when their parent listing proves absence.
     * No unrelated descendant is opened, even if it appears in the returned listing.
     * A scoped result MUST NOT be passed off as a full inventory/joint scan.
     */
    internal fun scanPaths(
        area: String, required: Set<String>, optional: Set<String>,
        cookie: String?, ua: String?, cancelled: () -> Boolean = { false },
        reader: (String, Int, String?, String?) -> QuarkDrivePage = QuarkDriveBrowser::listFolder,
        descend: Set<String> = emptySet()
    ): ScannedArea {
        require(area == "Media" || area == "Library")
        val rootPath = "/$area"
        val budget = Budget()
        val listings = linkedMapOf<String, Pair<String, List<QuarkDriveEntry>>>()
        val items = linkedMapOf<String, ScannedCloudItem>()
        var rootId: String? = null
        fun list(id: String, path: String): List<QuarkDriveEntry> {
            listings[path]?.let {
                if (it.first != id) throw Halt("目录身份变化：" + path)
                return it.second
            }
            val children = readFolder(id, cookie, ua, cancelled, budget, MAX_ITEMS,
                path = path, reader = reader)
            if (path != "/") for (row in children) {
                val child = ScannedCloudItem(area, row.fid, id, "$path/${row.name}",
                    row.name, row.isDirectory, row.sizeBytes)
                if (child.fid == rootId || child.path.length > MAX_PATH ||
                    row.name.isBlank() || '/' in row.name ||
                    items[child.fid]?.let { it != child } == true)
                    throw Halt("目录身份或路径异常：" + path)
                items[child.fid] = child
                if (items.size > MAX_ITEMS) throw Halt("局部读取项目数量超限")
            }
            listings[path] = id to children
            return children
        }
        return try {
            val roots = list("0", "/").filter { it.name == area }
            if (roots.size != 1 || !roots.single().isDirectory)
                throw Halt("未找到唯一目录：" + rootPath)
            val root = roots.single().fid
            rootId = root
            list(root, rootPath)
            for (target in (required + optional + descend).sorted()) {
                val mandatory = target in required || target in descend
                if (target != rootPath && !target.startsWith("$rootPath/"))
                    throw Halt("路径不属于 " + area)
                val parts = target.removePrefix(rootPath).removePrefix("/").let {
                    if (it.isEmpty()) emptyList() else it.split('/')
                }
                if (parts.size > MAX_DEPTH || parts.any { it.isBlank() || it == "." || it == ".." })
                    throw Halt("目录路径异常：" + target)
                var path = rootPath
                var id = root
                for (part in parts) {
                    val matches = list(id, path).filter { it.name == part }
                    if (matches.isEmpty()) {
                        if (mandatory) throw Halt("目录不存在：" + target)
                        break
                    }
                    if (matches.size != 1 || !matches.single().isDirectory)
                        throw Halt("目录身份不唯一：" + path + "/" + part)
                    id = matches.single().fid
                    path += "/" + part
                    list(id, path)
                }
            }
            // Explicitly selected folders may be expanded, but never their siblings.
            val pending = ArrayDeque<Folder>()
            for (target in descend.sorted()) {
                val entry = listings[target] ?: throw Halt("未读取选中目录：" + target)
                pending.add(Folder(entry.first, target, target.count { it == '/' } - 1))
            }
            val expanded = hashSetOf<String>()
            while (pending.isNotEmpty()) {
                if (cancelled()) throw Halt("扫描已取消")
                val folder = pending.removeFirst()
                if (!expanded.add(folder.path)) continue
                if (expanded.size > MAX_FOLDERS || folder.depth > MAX_DEPTH)
                    throw Halt("选中目录递归读取超限")
                for (child in list(folder.id, folder.path)) {
                    if (child.isDirectory)
                        pending.add(Folder(child.fid, folder.path + "/" + child.name, folder.depth + 1))
                }
            }
            ScannedArea(area, root, items.values.toList(), true,
                "局部读取 ${listings.size - 1} 个目录", recursive = false,
                listedPaths = listings.keys.filter { it != "/" }.toSet())
        } catch (e: Halt) {
            ScannedArea(area, rootId, items.values.toList(), false, e.reason,
                recursive = false, listedPaths = listings.keys.filter { it != "/" }.toSet())
        }
    }

    /** First page for browsing; unlike a scan, this never walks later pages or descendants. */
    internal fun browseFirstPage(
        area: String, path: String, prior: ScannedArea?, cookie: String?, ua: String?,
        reader: (String, Int, String?, String?) -> QuarkDrivePage = QuarkDriveBrowser::listFolder
    ): Pair<ScannedArea, Boolean> {
        val rootPath = "/$area"
        val roots = if (prior?.rootFid == null || prior.name != area) {
            val response = reader("0", 1, cookie, ua)
            if (response.status != QuarkWebReadStatus.VERIFIED_READ || response.hasMore)
                return ScannedArea(area, null, emptyList(), false,
                    "根目录首分页无法确定唯一目标目录", recursive = false) to false
            response.entries.filter { it.isDirectory && it.name == area }
        } else emptyList()
        val root = prior?.rootFid ?: roots.singleOrNull()?.fid
            ?: return ScannedArea(area, null, emptyList(), false,
                "未找到唯一目录：" + rootPath, recursive = false) to false
        val fid = if (path == rootPath) root
            else prior?.entries?.singleOrNull { it.folder && it.path == path }?.fid
                ?: return ScannedArea(area, root, prior?.entries.orEmpty(), false,
                    "未找到目录：" + path, recursive = false) to false
        val response = reader(fid, 1, cookie, ua)
        if (response.status != QuarkWebReadStatus.VERIFIED_READ)
            return ScannedArea(area, root, prior?.entries.orEmpty(), false,
                "目录第一页读取失败：" + path + " · " + response.status,
                recursive = false) to false
        val kept = prior?.entries.orEmpty().filterNot { it.path.startsWith(path + "/") }
        val rows = response.entries.map {
            ScannedCloudItem(area, it.fid, fid, path + "/" + it.name,
                it.name, it.isDirectory, it.sizeBytes)
        }
        val completePaths = prior?.listedPaths.orEmpty().filterNot {
            it == path || it.startsWith(path + "/")
        }.toSet() + if (response.hasMore) emptySet() else setOf(path)
        return ScannedArea(area, root, (kept + rows).distinctBy { it.fid },
            true, "首分页已读取", recursive = false,
            listedPaths = completePaths) to response.hasMore
    }

    /** Browser navigation: use the already-known folder FID, not a recursive scan.
     * This is a browsing cache only. Operation engines independently revalidate.
     */
    internal fun browseFolder(
        area: String, path: String, prior: ScannedArea?, cookie: String?, ua: String?,
        cancelled: () -> Boolean,
        reader: (String, Int, String?, String?) -> QuarkDrivePage = QuarkDriveBrowser::listFolder
    ): ScannedArea {
        val rootPath = "/$area"
        if (prior?.rootFid == null || prior.name != area || path == rootPath)
            return scanPaths(area, setOf(path), emptySet(), cookie, ua, cancelled, reader)
        val folder = prior.entries.singleOrNull { it.folder && it.path == path }
            ?: return scanPaths(area, setOf(path), emptySet(), cookie, ua, cancelled, reader)
        return try {
            val children = readFolder(folder.fid, cookie, ua, cancelled, Budget(), MAX_ITEMS,
                path = path, reader = reader)
            val rows = children.map {
                ScannedCloudItem(area, it.fid, folder.fid, path + "/" + it.name,
                    it.name, it.isDirectory, it.sizeBytes)
            }
            if (rows.any { it.fid == prior.rootFid || it.fid == folder.fid ||
                    it.name.isBlank() || '/' in it.name || it.path.length > MAX_PATH })
                throw Halt("目录数据异常：" + path)
            // Refresh invalidates this subtree, not other cached directories.
            val old = prior.entries.filterNot { it.path.startsWith(path + "/") }
            val combined = old + rows
            if (combined.map { it.fid }.distinct().size != combined.size ||
                combined.size > MAX_ITEMS) throw Halt("目录缓存已变化，请刷新根目录")
            ScannedArea(area, prior.rootFid, combined, true, "当前目录已读取",
                recursive = false, listedPaths = prior.listedPaths
                    .filterNot { it.startsWith(path + "/") }.toSet() + path)
        } catch (e: Halt) {
            // Never authorize an incomplete listing from stale cache.
            ScannedArea(area, prior.rootFid,
                prior.entries.filterNot { it.path.startsWith(path + "/") },
                false, e.reason, recursive = false,
                listedPaths = prior.listedPaths.filterNot {
                    it == path || it.startsWith(path + "/")
                }.toSet())
        }
    }

    /** Read source and chosen destination for one cross-library task, not whole libraries. */
    internal fun scanOperation(
        source: ScannedCloudItem, target: ScannedCloudItem, optionalTarget: Set<String>,
        cookie: String?, ua: String?, cancelled: () -> Boolean = { false }
    ): DualScanResult {
        require(source.area in setOf("Library", "Media") &&
            target.area in setOf("Library", "Media") && source.area != target.area)
        val from = scanPaths(source.area, setOf(MediaDirectoryRules.parentPath(source.path)),
            emptySet(), cookie, ua, cancelled)
        val to = scanPaths(target.area, setOf(target.path), optionalTarget, cookie, ua, cancelled)
        return if (source.area == "Library") DualScanResult(from, to,
            operationScoped = from.complete && to.complete)
        else DualScanResult(to, from, operationScoped = from.complete && to.complete)
    }

    private fun missing(name: String, message: String) =
        ScannedArea(name, null, emptyList(), false, message)

    private fun scanArea(name: String, root: QuarkDriveEntry,
                         cookie: String?, ua: String?,
                         cancelled: () -> Boolean, progress: (String) -> Unit): ScannedArea {
        val pending = ArrayDeque<Folder>()
        pending.add(Folder(root.fid, "/" + name, 0))
        val seen = hashSetOf(root.fid)
        val all = ArrayList<ScannedCloudItem>()
        val budget = Budget()
        var folderCount = 0
        return try {
            while (!pending.isEmpty()) {
                if (cancelled()) throw Halt("扫描已取消")
                if (folderCount >= MAX_FOLDERS)
                    throw Halt("文件夹数量超过扫描上限，结果不完整")
                val folder = pending.removeFirst()
                folderCount++
                if (folderCount == 1 || folderCount % 8 == 0)
                    progress("正在扫描 " + folder.path + " · 第 " + folderCount + " 个目录")
                val children = readFolder(folder.id, cookie, ua, cancelled, budget,
                    MAX_ITEMS - all.size, path = folder.path)
                for (item in children) {
                    if (!seen.add(item.fid)) throw Halt("跨目录出现重复文件 ID，结果不可靠")
                    if (all.size >= MAX_ITEMS) throw Halt("项目数量超过扫描上限，结果不完整")
                    val path = folder.path + "/" + item.name
                    if (path.length > MAX_PATH) throw Halt("路径超过长度上限，结果不完整")
                    all.add(ScannedCloudItem(name, item.fid, folder.id, path,
                        item.name, item.isDirectory, item.sizeBytes))
                    if (item.isDirectory) {
                        if (folder.depth >= MAX_DEPTH)
                            throw Halt("目录层级超过上限，结果不完整")
                        pending.add(Folder(item.fid, path, folder.depth + 1))
                    }
                }
            }
            ScannedArea(name, root.fid, all, true,
                "已读取 " + folderCount + " 个目录，" + all.size + " 个项目")
        } catch(e: Halt) {
            ScannedArea(name, root.fid, all, false, e.reason)
        }
    }

    /** Worker-only: an independent scan lists only the chosen area (after a root lookup). */
    fun scanSelected(scope: ScanScope, cookie: String?, ua: String?,
                     cancelled: () -> Boolean, progress: (String) -> Unit): DualScanResult {
        val roots = try {
            readFolder("0", cookie, ua, cancelled, Budget(), MAX_ITEMS)
        } catch (e: Halt) {
            return DualScanResult(
                missing("Library", if (scope == ScanScope.MEDIA) "本次未扫描" else e.reason),
                missing("Media", if (scope == ScanScope.LIBRARY) "本次未扫描" else e.reason),
                scope == ScanScope.BOTH
            )
        }
        fun exact(name: String): Pair<QuarkDriveEntry?, String> {
            val found = roots.filter { it.isDirectory && it.name == name }
            return when (found.size) {
                1 -> found.single() to ""
                0 -> null to "网盘根目录不存在 /" + name
                else -> null to "存在多个同名 " + name + " 目录，拒绝猜测"
            }
        }
        val lib = if (scope != ScanScope.MEDIA) exact("Library") else null
        val med = if (scope != ScanScope.LIBRARY) exact("Media") else null
        return DualScanResult(
            if (lib == null) missing("Library", "本次未扫描")
            else if (lib.first == null) missing("Library", lib.second)
            else scanArea("Library", lib.first!!, cookie, ua, cancelled, progress),
            if (med == null) missing("Media", "本次未扫描")
            else if (med.first == null) missing("Media", med.second)
            else scanArea("Media", med.first!!, cookie, ua, cancelled, progress),
            scope == ScanScope.BOTH
        )
    }

    /** Existing policy integrity checks remain deliberately BOTH-only. */
    fun scan(cookie: String?, ua: String?, cancelled: () -> Boolean,
             progress: (String) -> Unit): DualScanResult =
        scanSelected(ScanScope.BOTH, cookie, ua, cancelled, progress)

}

/** Legacy preview shares the same Media inventory auditor. No guessed /Media paths. */
object MediaScanPlanner {
    fun preview(root: ScannedArea): List<ScanSuggestion> {
        val result = MediaInventoryAuditor.audit(root)
        if (!result.complete) return emptyList()
        return result.findings.map { issue ->
            ScanSuggestion(issue.path, issue.suggestion,
                issue.code, issue.message)
        }
    }
}
