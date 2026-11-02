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
    val message: String
) {
    val folders: Int get() = entries.count { it.folder }
    val files: Int get() = entries.count { !it.folder }
}
/** A coherent pair is supplied by a single scan of BOTH areas, never assembled from cache. */
data class DualScanResult(
    val library: ScannedArea,
    val media: ScannedArea,
    val jointlyScanned: Boolean = false
)
enum class ScanScope { LIBRARY, MEDIA, BOTH }
data class ScanSuggestion(
    val original: String, val suggested: String?,
    val label: String, val reason: String
)

/**
 * Explicit read-only directory scanner. Bounded and fail-closed, including pagination
 * and repeated file IDs; no write endpoint or implicit retry.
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
                           limit: Int): List<QuarkDriveEntry> {
        val entries = ArrayList<QuarkDriveEntry>()
        val seen = HashSet<String>()
        var page = 1
        while (true) {
            if (cancelled()) throw Halt("扫描已取消")
            if (budget.calls >= MAX_REQUESTS) throw Halt("达到分页请求上限，结果不完整")
            budget.calls++
            val response = QuarkDriveBrowser.listFolder(fid, page, cookie, ua)
            if (response.status != QuarkWebReadStatus.VERIFIED_READ)
                throw Halt(error(response.status))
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
                    MAX_ITEMS - all.size)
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

/** Only a filename-level proposal: no TMDB lookup, cloud changes or player publishing. */
object MediaScanPlanner {
    private val videos = setOf("mkv", "mp4", "avi", "mov", "wmv", "webm",
        "m4v", "m2ts", "ts", "mpg", "mpeg")
    private fun ext(s: String) = s.substringAfterLast('.', "").lowercase(Locale.ROOT)
    fun preview(root: ScannedArea): List<ScanSuggestion> =
        root.entries.filter { !it.folder && ext(it.name) in videos }.map(::guess)

    private fun guess(file: ScannedCloudItem): ScanSuggestion {
        val path = file.path
        val folders = path.split('/').dropLast(1).map { it.lowercase(Locale.ROOT) }
        if (folders.any { it in setOf("music", "music videos", "concerts") })
            return ScanSuggestion(path, null, "需人工确认", "音乐类视频不自动归入影视")
        val movie = MediaNaming.movieIdentity(file.name)
        val ep = MediaNaming.episodeIdentity(file.name)
        val inMovies = folders.any { it in setOf("movies", "films") }
        val inShows = folders.any { it in setOf("tv shows", "tv show", "series") }
        val extension = ext(file.name)
        if (ep != null && !inMovies) {
            val title = MediaNaming.safeComponent(ep.title)
            val s = ep.season.toString().padStart(2, '0')
            val e = ep.episode.toString().padStart(2, '0')
            val target = "/Media/TV Shows/" + title + "/Season " + s +
                "/" + title + " - S" + s + "E" + e + "." + extension
            return ScanSuggestion(path, target,
                if (path == target) "符合建议" else "待审核迁移",
                "按季集标记推测，尚未使用 TMDB 确认作品")
        }
        if (movie != null && !inShows) {
            val title = MediaNaming.movieFolder(movie)
            val target = "/Media/Movies/" + title + "/" + title + "." + extension
            return ScanSuggestion(path, target,
                if (path == target) "符合建议" else "待审核迁移",
                "按文件名年份推测，尚未使用 TMDB 确认作品")
        }
        return ScanSuggestion(path, null, "需人工识别",
            if (ep != null || movie != null) "目录类型与文件名冲突，不自动决策"
            else "无法从文件名可靠判断电影年份或季集信息")
    }
}
