package com.rexmee.app.core

/** Shared category root check result; not an execution authorization. */
data class MediaMaintainStep(
    val operation: String?,
    val from: String,
    val to: String,
    val title: String,
    val year: Int,
    val movieFolder: String,
    val filename: String,
    val rootId: String?,
    val movieFolderId: String?,
    val summary: String,
    val approvedNaming: ScrapeReadyMovieName? = null
)
data class MediaMaintainResult(val verified: Boolean, val message: String)
internal class MediaMaintainBlocked(val reason: String) : Exception()

/** Read-only canonical category check retained for WorkSession review. */
object QuarkMediaMaintainer {
    private fun need(pass: Boolean, reason: String) {
        if (!pass) throw MediaMaintainBlocked(reason)
    }

    private fun common(area: ScannedArea) {
        need(area.name == "Media" && area.complete &&
            area.rootFid != null && QuarkDriveBrowser.validFolderId(area.rootFid),
            "必须使用完整 Media 扫描")
        need(area.entries.map { it.fid }.distinct().size == area.entries.size,
            "Media 出现重复 FID，无法确定资源身份")
    }

    /** Canonical category root creation, independent of source files. */
    fun rootStep(area: ScannedArea, type: MediaCollectionType): MediaMaintainStep? =
        rootStep(area, MediaDirectoryRules.canonicalRoot(type))

    internal fun rootStep(area: ScannedArea, target: String): MediaMaintainStep? {
        common(area)
        need(target.substringBeforeLast('/') == "/" + area.name, "分类目标不在已核实根目录")
        val name = target.substringAfterLast('/')
        val same = area.entries.filter {
            it.parentFid == area.rootFid && it.name.equals(name, ignoreCase = true)
        }
        need(same.size <= 1, "Media 根目录存在同名项目，拒绝覆盖")
        if (same.isNotEmpty()) {
            need(same.single().folder && same.single().path == target,
                "目标分类根与现有非目录文件冲突")
            return null
        }
        return MediaMaintainStep("mkdir_root", "/Media", target, "", 0, "",
            name, area.rootFid, null, "创建标准分类目录：" + target)
    }

}
