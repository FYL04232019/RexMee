package com.rexmee.app.core.extensions

import com.rexmee.app.core.*

/** Immutable, plugin-resolved selection of one work within an explicitly chosen
 * directory. The entire immediate listing (including retained rows) is evidence.
 * The signed work recipe remains authoritative for placement and execution.
 */
internal data class FolderPublicationScope(
    val folder: ScannedCloudItem,
    val rows: Set<ScannedCloudItem>,
    val representative: ScannedCloudItem,
    val versions: List<ScannedCloudItem>,
    val identity: Int?,
    val allVideos: Boolean,
    val hash: String
) {
    fun verify(area: ScannedArea) {
        require(checkedRows(area,folder) == rows) { "选中目录成员已变化，请重新审核" }
        require(representative in versions && versions.all { it in rows }) { "作品归属已变化" }
    }

    val label: String get() = representative.name + if (versions.size > 1) " · ${versions.size} 个版本" else ""

    companion object {
        fun checkedRows(area: ScannedArea, folder: ScannedCloudItem): Set<ScannedCloudItem> {
            require(area.name == "Library" && area.complete && folder.folder &&
                folder.area == area.name && folder in area.entries &&
                area.entries.map { it.fid }.distinct().size == area.entries.size &&
                (area.recursive || folder.path in area.listedPaths)) {
                "选中目录清单不完整或 FID 已变化"
            }
            require(folder.fid != area.rootFid && !(folder.parentFid == area.rootFid &&
                folder.name.lowercase() in workCategoryNames)) { "请选择具体作品目录" }
            return area.entries.filter { it.parentFid == folder.fid }.toSet()
        }
    }
}
