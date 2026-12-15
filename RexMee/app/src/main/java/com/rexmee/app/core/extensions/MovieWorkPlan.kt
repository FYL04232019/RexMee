package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import com.rexmee.app.core.extensions.WorkTransfer.Action
import com.rexmee.app.core.extensions.WorkTransfer.Entry
import com.rexmee.app.core.extensions.WorkTransfer.Inventory
import com.rexmee.app.core.extensions.WorkTransfer.Review

internal val workCategoryNames = setOf("movie","movies","films","tv shows","tv show","shows","series")

/** Never infer a parent from the on-screen page or a local publication record. */
internal fun DualScanResult.workInventory(): Inventory {
    require(jointlyScanned || operationScoped) { "需要同时核实两库" }
    val roots = mutableSetOf<String>()
    val rows = mutableListOf<Entry>()
    for (area in listOf(library,media)) {
        require(area.complete && (area.recursive || operationScoped && ("/"+area.name) in area.listedPaths)) { "未读全" + area.name + "：" + area.message }
        val id = requireNotNull(area.rootFid)
        roots.add(id)
        rows.add(Entry(id,"",area.name,true))
        for (item in area.entries) {
            require(item.area == area.name && item.name.isNotBlank() && '/' !in item.name)
            if (item.folder && item.parentFid == id && item.name.lowercase() in workCategoryNames)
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
    nfoIds: Map<String,Int>, excluded: Set<String> = emptySet()): WorkTransfer.Plan {
    val state = scan.workInventory()
    val area = if (video.area == sourceArea) scan.library else scan.media
    require(video in area.entries && video.path == state.path(video.fid))
    require(video.name.substringAfterLast('.').lowercase() in extensions)
    require(MediaDirectoryRules.episode(video.name) == null) { "剧集不能套用电影目录规则" }
    val parent = state.one(video.parentFid)
    val bundle = MovieOwnership.classify(video,area.entries.filter { it.parentFid == parent.id },
        fileName,workId,parent.name,parent.id in state.protectedRoots,nfoIds,excluded)
    val target = when (action) {
        Action.PUBLISH -> MediaDirectoryRules.collectionRoots(scan.media,MediaCollectionType.MOVIE)
            .singleOrNull()?.fid ?: error("找不到唯一电影分类")
        Action.RETURN -> requireNotNull(scan.library.rootFid)
        else -> null
    }
    val missing = bundle.missing.map { if (it == "movie.nfo") it else "$it.jpg" }.toSet()
    if (target != null) require(state.children(target).none {
        it.directory && it.name.contains("{tmdb-$workId}",ignoreCase=true)
    }) { "目标已有相同作品 ID，不能自动合并版本" }
    return WorkTransfer.preview(state,Review(action,video.fid,folderName,bundle.names,missing,
        target,bundle.dedicated),::guardPath)
}

/** List both ends before and after rename or transfer, including every ancestor. */
internal fun readMovieScope(file: ScannedCloudItem, action: Action, approvedFolder: String?,
    cookie: String?, agent: String?, reader: (String,Int,String?,String?) -> QuarkDrivePage,
    cancelled: () -> Boolean): DualScanResult {
    if (MediaDirectoryRules.episode(file.name) != null)
        return QuarkDualLibraryScanner.scanSelected(ScanScope.BOTH,cookie,agent,cancelled,{},reader)
    val source = MediaDirectoryRules.parentPath(file.path)
    val name = approvedFolder ?: source.substringAfterLast('/')
    require(name.isNotBlank() && '/' !in name)
    val root = source == "/" + file.area || (source.count { it == '/' } == 2 &&
        source.substringAfterLast('/').lowercase() in workCategoryNames)
    val staging = if (root) source else MediaDirectoryRules.parentPath(source)
    val paths = mutableSetOf(source,staging,"$staging/$name")
    when (action) {
        Action.PUBLISH -> paths.add(MediaDirectoryRules.MOVIES + "/" + name)
        Action.RETURN -> paths.add("/Library/$name")
        else -> Unit
    }
    fun read(area: String) = QuarkDualLibraryScanner.scanPaths(area,setOf("/$area"),
        paths.filter { it.startsWith("/$area/") }.toSet(),cookie,agent,cancelled,reader)
    val library = read("Library")
    val media = read("Media")
    return DualScanResult(library,media,operationScoped=library.complete && media.complete)
}
