package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import com.rexmee.app.core.extensions.WorkTransfer.Action
import com.rexmee.app.core.extensions.WorkTransfer.Entry
import com.rexmee.app.core.extensions.WorkTransfer.Inventory
import com.rexmee.app.core.extensions.WorkTransfer.Review

/** Never infer a parent from the on-screen page or a local publication record. */
internal fun DualScanResult.workInventory(): Inventory {
    require(jointlyScanned) { "需要同时核实两库" }
    val roots = mutableSetOf<String>()
    val rows = mutableListOf<Entry>()
    for (area in listOf(library,media)) {
        require(area.complete && area.recursive) { "未读全" + area.name + "：" + area.message }
        val id = requireNotNull(area.rootFid)
        roots.add(id)
        rows.add(Entry(id,"",area.name,true))
        for (item in area.entries) {
            require(item.area == area.name && item.name.isNotBlank() && '/' !in item.name)
            if (item.folder && item.parentFid == id && item.name.lowercase() in setOf("movie","movies","films","tv shows","tv show","shows","series"))
                roots.add(item.fid)
            rows.add(Entry(item.fid,item.parentFid,item.name,item.folder,
                if (item.folder) null else item.size))
        }
    }
    require(rows.distinctBy { it.id }.size == rows.size) { "跨库 FID 重复" }
    val inventory = Inventory(rows.toSet(),true,roots)
    val folders = rows.filter { it.directory }.map { it.id }.toSet()
    for (row in rows) if (row.parent.isNotEmpty()) require(row.parent in folders)
    return inventory
}

internal fun MediaOrganizerRules.movieWorkPlan(scan: DualScanResult, video: ScannedCloudItem,
    action: Action, workId: Int, folderName: String, fileName: String,
    nfoIds: Map<String,Int>): WorkTransfer.Plan {
    val state = scan.workInventory()
    val area = if (video.area == sourceArea) scan.library else scan.media
    require(video in area.entries && video.path == state.path(video.fid))
    require(video.name.substringAfterLast('.').lowercase() in extensions)
    require(MediaDirectoryRules.episode(video.name) == null) { "剧集不能套用电影目录规则" }
    val parent = state.one(video.parentFid)
    val bundle = MovieOwnership.classify(video,area.entries.filter { it.parentFid == parent.id },
        fileName,workId,parent.name,parent.id in state.protectedRoots,nfoIds)
    val target = when (action) {
        Action.PUBLISH -> MediaDirectoryRules.collectionRoots(scan.media,MediaCollectionType.MOVIE)
            .singleOrNull()?.fid ?: error("找不到唯一电影分类")
        Action.RETURN -> requireNotNull(scan.library.rootFid)
        else -> null
    }
    val missing = bundle.missing.map { if (it == "movie.nfo") it else "$it.jpg" }.toSet()
    return WorkTransfer.preview(state,Review(action,video.fid,folderName,bundle.names,missing,
        target,bundle.dedicated),::guardPath)
}
