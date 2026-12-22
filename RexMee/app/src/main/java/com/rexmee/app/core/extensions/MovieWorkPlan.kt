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
    excluded: Set<String> = emptySet(), approvedCompanions: List<MediaCompanionSelection>? = null,
    supplyName: ((String) -> String?)? = null,
    folderScope: FolderPublicationScope? = null, versionNames: Map<String,String> = emptyMap()): WorkTransfer.Plan {
    val state = scan.workInventory()
    val area = if (video.area == sourceArea) scan.library else scan.media
    require(video in area.entries && video.path == state.path(video.fid))
    require(video.name.substringAfterLast('.').lowercase() in extensions)
    require(MediaDirectoryRules.episode(video.name) == null) { "剧集不能套用电影目录规则" }
    val parent = state.one(video.parentFid)
    val siblings = area.entries.filter { it.parentFid == parent.id }
    val selected = approvedCompanions?.associateBy { it.source.fid }
    if (selected != null) {
        require(selected.size == approvedCompanions.size)
        val candidates = MediaSidecarPlanner.candidates(area,video,workId.takeIf { action == Action.PUBLISH }).associateBy { it.source.fid }
        for ((fid, companion) in selected) {
            val candidate = requireNotNull(candidates[fid]) { "配套文件已变化" }
            require(candidate.selectable && candidate.source == companion.source &&
                candidate.kind == companion.kind &&
                MediaSidecarPlanner.targetName(fileName,candidate) == companion.targetName) { "配套审核已变化" }
        }
    }
    val bundle = if (folderScope == null) MovieOwnership.classify(video,siblings,fileName,workId,parent.name,
        parent.id in state.protectedRoots,excluded + if (selected == null) emptySet()
        else siblings.map { it.fid }.filter { it != video.fid && it !in selected })
    else {
        require(action == Action.PUBLISH && folderScope.representative == video &&
            folderScope.folder.fid == parent.id && folderScope.hash == packageHash &&
            versionNames.keys == folderScope.versions.map { it.fid }.toSet())
        folderScope.verify(area)
        require(folderScope.identity == null || folderScope.identity == workId) { "作品 ID 已变化" }
        val groups = folderScope.versions.map { version ->
            MovieOwnership.classify(version,siblings,versionNames.getValue(version.fid),workId,parent.name,
                parent.id in state.protectedRoots,selectedDedicated = folderScope.allVideos)
        }
        val owned = linkedMapOf<String,String>()
        for (group in groups) for ((fid,name) in group.names) {
            require(owned.putIfAbsent(fid,name).let { it == null || it == name }) { "配套归属冲突：$name" }
        }
        require(owned.values.distinctBy { it.lowercase() }.size == owned.size) { "多版本或配套文件存在目标重名，未移动" }
        MovieOwnership.Bundle(owned,groups.map { it.missing }.reduce { a,b -> a intersect b },
            siblings.filterNot { it.fid in owned }, folderScope.allVideos)
    }
    require(selected == null || bundle.names.keys == selected.keys + video.fid) { "配套归属未核实" }
    val names = if (selected == null) bundle.names else
        mapOf(video.fid to fileName) + selected.mapValues { it.value.targetName }
    val target = when (action) {
        Action.PUBLISH, Action.ORGANIZE -> MediaDirectoryRules.collectionRoots(scan.media,MediaCollectionType.MOVIE)
            .singleOrNull()?.fid ?: error("找不到唯一电影分类")
        Action.RETURN -> requireNotNull(scan.library.rootFid)
        else -> null
    }
    val missing = bundle.missing.mapNotNull { slot ->
        if (supplyName != null) supplyName(slot) else if (slot == "movie.nfo") slot else "$slot.jpg"
    }.toSet()
    if (target != null) require(state.children(target).none {
        it.id != parent.id && it.directory && it.name.contains("{tmdb-$workId}",ignoreCase=true)
    }) { "目标已有相同作品 ID，不能自动合并版本" }
    return WorkTransfer.preview(state,Review(action,video.fid,folderName,names,missing,
        target,bundle.dedicated, folderScope != null),::guardPath)
}

/** List both ends before and after rename or transfer, including every ancestor. */
internal fun readMovieScope(file: ScannedCloudItem, action: Action, approvedFolder: String?,
    cookie: String?, agent: String?, reader: (String,Int,String?,String?) -> QuarkDrivePage,
    cancelled: () -> Boolean): DualScanResult {
    return readMovieScopes(listOf(file to approvedFolder),action,cookie,agent,reader,cancelled=cancelled)
}

internal fun readMovieScopes(files: List<Pair<ScannedCloudItem,String?>>, action: Action,
    cookie: String?, agent: String?, reader: (String,Int,String?,String?) -> QuarkDrivePage,
    folderPublication: Boolean = false, cancelled: () -> Boolean): DualScanResult {
    require(files.isNotEmpty())
    if (files.any { MediaDirectoryRules.episode(it.first.name) != null })
        return QuarkDualLibraryScanner.scanSelected(ScanScope.BOTH,cookie,agent,cancelled,{},reader)
    val paths = mutableSetOf<String>()
    for ((file, approvedFolder) in files) {
        val source = MediaDirectoryRules.parentPath(file.path)
        val name = approvedFolder ?: source.substringAfterLast('/')
        require(name.isNotBlank() && '/' !in name)
        val root = source == "/" + file.area || (source.count { it == '/' } == 2 &&
            source.substringAfterLast('/').lowercase() in workCategoryNames)
        val staging = if (root) source else MediaDirectoryRules.parentPath(source)
        paths.addAll(listOf(source,staging,"$staging/$name"))
        if ((action == Action.ORGANIZE || folderPublication && approvedFolder != null) && !root && source.substringAfterLast('/').equals(name,true))
            paths.add("$source/$name")
        when (action) {
            Action.PUBLISH, Action.ORGANIZE -> paths.add(MediaDirectoryRules.MOVIES + "/" + name)
            Action.RETURN -> paths.add("/Library/$name")
            else -> Unit
        }
    }
    fun read(area: String) = QuarkDualLibraryScanner.scanPaths(area,setOf("/$area"),
        paths.filter { it.startsWith("/$area/") }.toSet(),cookie,agent,cancelled,reader)
    val library = read("Library")
    val media = read("Media")
    return DualScanResult(library,media,operationScoped=library.complete && media.complete)
}
