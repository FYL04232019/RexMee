package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import com.rexmee.app.core.extensions.OrganizeCompletion.*
import com.rexmee.app.core.extensions.WorkTransfer.Kind

internal data class HierarchyStep(val owner: String, val kind: Kind, val target: String,
    val sourceId: String? = null, val asset: HierarchyAsset? = null,
    val finalTarget: String? = null, val stagedFolderId: String? = null,
    val createdSource: String? = null) {
    val reviewedTarget get() = finalTarget ?: target
    val parent get() = target.substringBeforeLast('/')
    val name get() = target.substringAfterLast('/')
}

internal class SelectionReviewNeeded : IllegalArgumentException("目录含未选项目，请按所选范围重新审核")

internal class HierarchyApproval private constructor(val plan: HierarchyPlan, val items: List<HierarchyItem>,
    val steps: List<HierarchyStep>, val skipped: List<String>, val scope: Set<String>) {
    // Once any write is issued this approval cannot be replayed, even if the
    // transport failed before returning an ID or the directory looks unchanged.
    private val submitted = java.util.concurrent.atomic.AtomicBoolean()
    fun beginWrites() = check(submitted.compareAndSet(false,true)) { "本次审核已经提交，请重新扫描" }

    companion object {
        fun freeze(plan: HierarchyPlan, selected: Set<String>, supplies: Set<String>,
                   excludedCompanions: Set<String> = emptySet(),
                   subtitleOwners: Map<String,String> = plan.defaultSubtitleOwners.filterValues { it in selected }): HierarchyApproval {
            val optional = plan.items.flatMap { it.members.drop(1) + it.sharedMembers }
                .filter { it.reviewable }.mapTo(hashSetOf()) { it.file.fid }
            require(excludedCompanions.all { it in optional }) { "未授权的配套选择" }
            val assigned = subtitleOwners.entries.groupBy({ it.value }) { (fid,owner) ->
                require(owner in selected) { "字幕归属的正片未选中，请重新选择" }
                requireNotNull(plan.subtitleOptions[fid]?.get(owner)) { "字幕归属已变化，请重新审核" }
            }
            val observed = mutableSetOf<String>()
            val items = plan.items.filter { it.key in selected && it.reason == null }.map { row ->
                val members = row.members.filter { it.file.fid !in excludedCompanions &&
                    (!it.retainedSubtitle || observed.add(it.file.fid)) }
                row.copy(members=members + assigned[row.key].orEmpty(),
                    sharedMembers=row.sharedMembers.filter { it.file.fid !in excludedCompanions })
            }
            require(items.isNotEmpty() && items.size == selected.size) { "请选择无冲突的文件" }
            val files = items.flatMap { it.members }
            require(files.distinctBy { it.file.fid }.size == files.size) { "同一文件不能归属多份正片" }
            files.firstOrNull { it in plan.blockedSubtitles }?.let {
                error("字幕目标冲突，请取消该项或调整归属：${it.target}")
            }
            files.groupBy { it.target.lowercase() }.values.firstOrNull { it.size > 1 }?.let {
                error("配套目标重名，请调整选择：${it.first().target}")
            }
            val steps = mutableListOf<HierarchyStep>()
            val carried = items.flatMap { it.sharedMembers }.distinct()
            if (plan.items.any { row -> row.key !in selected && row.sharedMembers.any { it in carried } })
                throw SelectionReviewNeeded()
            val entries = plan.snapshot.entries
            // Simulate only the frozen, approved metadata entries. A folder move
            // rebases every descendant path but never changes its FID.
            val paths = entries.associate { it.fid to it.path }.toMutableMap()
            val dirs = entries.filter { it.folder }.mapTo(mutableSetOf()) { it.path }
            dirs.add("/" + plan.snapshot.name)
            dirs.add("/" + plan.review.before.name)
            val occupied = entries.mapTo(hashSetOf()) { it.path.lowercase() }
            val scope = plan.scope.toMutableSet()
            val generated = mutableMapOf<String,HierarchyAsset>()
            val stagedPaths = mutableSetOf<String>()
            fun add(step: HierarchyStep) {
                step.name.component()
                val old = step.asset?.replace
                if (old != null) {
                    val row = items.single { it.key == step.owner }
                    val moved = plan.reviewedMovieReplacement && row.source.type == "movie" && step.asset.chosen &&
                        (row.members.drop(1) + row.sharedMembers).any { it.file == old && it.target == step.target }
                    require(old in entries && !old.folder && paths[old.fid] == step.target &&
                        step.asset.url != null && step.asset.xml == null && step.asset.kind != null &&
                        (plan.review.action == WorkTransfer.Action.SCRAPE && old.path == step.target || moved) &&
                        !step.name.endsWith(".nfo",true)) { "所选替换图片不属于本次审核范围" }
                }
                require(step.parent in dirs && (old != null || occupied.add(step.target.lowercase()))) { "中间路径冲突：${step.target}" }
                steps.add(step)
            }
            fun ensure(owner: String, path: String) {
                if (path in dirs) return
                require(path.startsWith("/${plan.snapshot.name}/"))
                ensure(owner,path.substringBeforeLast('/'))
                add(HierarchyStep(owner,Kind.CREATE,path))
                dirs.add(path)
            }
            fun rebase(owner: String, kind: Kind, dir: ScannedCloudItem, target: String) {
                val prior = paths.getValue(dir.fid)
                if (prior == target) return
                require(!target.startsWith("$prior/"))
                val tree = paths.filterValues { it == prior || it.startsWith("$prior/") }
                val directories = dirs.filter { it == prior || it.startsWith("$prior/") }
                val next = tree.mapValues { (_, path) -> target + path.removePrefix(prior) }
                require(next.values.distinctBy { it.lowercase() }.size == next.size)
                val staged = stagedPaths.filter { it.startsWith("$prior/") }
                val rebased = staged.map { target + it.removePrefix(prior) }
                val leaving = (tree.values + staged).map { it.lowercase() }.toSet()
                val arriving = (next.values + rebased).map { it.lowercase() }
                val without = occupied - leaving
                require(arriving.distinct().size == arriving.size && arriving.none { it in without }) { "整夹流转路径冲突" }
                occupied.removeAll(leaving)
                add(HierarchyStep(owner,kind,target,dir.fid))
                occupied.addAll(arriving)
                stagedPaths.removeAll(staged.toSet())
                stagedPaths.addAll(rebased)
                dirs.removeAll(directories.toSet())
                for (old in directories) {
                    val new = target + old.removePrefix(prior)
                    dirs.add(new)
                    scope.add(old)
                    scope.add(new)
                }
                paths.putAll(next)
            }
            // Exact listed coverage, independent of media type or initial folder
            // spelling. A selected ancestor never authorizes unknown descendants.
            fun folderMap(dir: ScannedCloudItem, target: String, group: List<HierarchyItem>) =
                verifiedFolderMap(plan.snapshot,plan.protectedFolders,dir,target,group)
            fun selected(dir: ScannedCloudItem) = plan.review.selectedFolders.any { fid ->
                entries.singleOrNull { it.fid == fid }?.let { dir.path == it.path || dir.path.startsWith(it.path + "/") } == true
            }
            fun orderedAssets(group: List<HierarchyItem>) = group.flatMap { row -> row.assets.map { row to it } }
                .let { pairs -> if (group.first().source.type != "movie") pairs else pairs.sortedBy { (_,asset) ->
                    plan.movieSupplyOrder.indexOf(asset.paths.first().substringAfterLast('/')).let { if (it < 0) Int.MAX_VALUE else it }
                } }
            fun transfer(owner: String, mapping: Map<ScannedCloudItem,String>, group: List<HierarchyItem>) {
                val root = mapping.keys.first()
                val target = mapping.getValue(root)
                // Rename original children where required, then the original root;
                // every intermediate path is included in the metadata-only read scope.
                for ((dir,destination) in mapping.entries.sortedByDescending { it.key.path.count { c -> c == '/' } }) {
                    val old = paths.getValue(dir.fid)
                    val renamed = old.substringBeforeLast('/') + "/" + destination.substringAfterLast('/')
                    rebase(owner,Kind.RENAME,dir,renamed)
                }
                // Normalize approved member names in the original FID tree
                // before it crosses the library/category boundary. Remaining
                // scheduled member operations then become exact no-ops.
                val sourceRoot = paths.getValue(root.fid)
                val members = group.flatMap { row -> (row.members + row.sharedMembers).map { row.key to it } }
                    .distinctBy { it.second.file.fid }
                for ((key,member) in members) {
                    val old = paths.getValue(member.file.fid)
                    if (!old.startsWith("$sourceRoot/")) continue
                    val renamed = old.substringBeforeLast('/') + "/" + member.target.substringAfterLast('/')
                    if (renamed == old) continue
                    occupied.remove(old.lowercase())
                    add(HierarchyStep(key,Kind.RENAME,renamed,member.file.fid))
                    paths[member.file.fid] = renamed
                }
                // Strict publication retains the original complete source FID
                // until all approved missing supplies belonging to its tree
                // are verified. No staged source is guessed or reopened by name.
                if (plan.review.action in setOf(WorkTransfer.Action.ORGANIZE,WorkTransfer.Action.PUBLISH) && sourceRoot != target) {
                    for ((row,asset) in orderedAssets(group)) if (asset.available && asset.replace == null) {
                        for (path in asset.paths) {
                            if (path !in supplies) continue
                            val folder = mapping.entries.singleOrNull { it.value == path.substringBeforeLast('/') }?.key ?: continue
                            val physical = paths.getValue(folder.fid) + "/" + path.substringAfterLast('/')
                            val previous = generated.putIfAbsent(path,asset)
                            if (previous != null) { require(previous == asset); continue }
                            add(HierarchyStep(row.key,Kind.SUPPLY,physical,asset=asset,finalTarget=path,stagedFolderId=folder.fid))
                            stagedPaths.add(physical)
                        }
                    }
                }
                ensure(owner,target.substringBeforeLast('/'))
                rebase(owner,Kind.TRANSFER,root,target)
            }
            fun schedule(row: HierarchyItem, member: HierarchyMember, physicalTarget: String = member.target) {
                val file = member.file
                val target = physicalTarget
                var path = paths.getValue(file.fid)
                val destination = target.substringBeforeLast('/')
                if (path.substringBeforeLast('/') != destination) {
                    val intermediate = destination + "/" + path.substringAfterLast('/')
                    occupied.remove(path.lowercase())
                    add(HierarchyStep(row.key,Kind.MOVE,intermediate,file.fid))
                    path = intermediate
                }
                if (path != target) {
                    occupied.remove(path.lowercase())
                    add(HierarchyStep(row.key,Kind.RENAME,target,file.fid))
                }
                paths[file.fid] = target
            }
            // Fresh staging directory identity is resolved from the verified
            // CREATE, never from a pre-existing path or a fabricated FID.
            fun stageMovie(group: List<HierarchyItem>, stage: String, work: String) {
                val owner = group.first().key
                require(stage.substringBeforeLast('/') in dirs && !occupied.contains(stage.lowercase())) { "作品夹同名冲突：$stage" }
                add(HierarchyStep(owner,Kind.CREATE,stage,finalTarget=work))
                dirs.add(stage)
                scope.add(stage)
                val members = group.flatMap { row -> (row.members + row.sharedMembers).map { row to it } }
                    .distinctBy { it.second.file.fid }.sortedBy { it.second.file.fid }
                for ((row,member) in members) {
                    require(member.target.substringBeforeLast('/') == work)
                    schedule(row,member,"$stage/" + member.target.substringAfterLast('/'))
                }
                for ((row,asset) in orderedAssets(group)) if (asset.available && asset.replace == null) {
                    for (path in asset.paths) {
                        if (path !in supplies) continue
                        require(path.substringBeforeLast('/') == work)
                        val previous = generated.putIfAbsent(path,asset)
                        if (previous != null) { require(previous == asset); continue }
                        val physical = stage + "/" + path.substringAfterLast('/')
                        add(HierarchyStep(row.key,Kind.SUPPLY,physical,asset=asset,finalTarget=path,createdSource=stage))
                        stagedPaths.add(physical)
                    }
                }
                ensure(owner,work.substringBeforeLast('/'))
                val tree = paths.filterValues { it.startsWith("$stage/") }
                val next = tree.mapValues { (_,path) -> work + path.removePrefix(stage) }
                val staged = stagedPaths.filter { it.startsWith("$stage/") }
                val rebased = staged.map { work + it.removePrefix(stage) }
                val leaving = (tree.values + staged + stage).map { it.lowercase() }.toSet()
                val arriving = (next.values + rebased + work).map { it.lowercase() }
                require(arriving.distinct().size == arriving.size && arriving.none { it in occupied - leaving }) { "目标作品目录冲突" }
                occupied.removeAll(leaving)
                add(HierarchyStep(owner,Kind.TRANSFER,work,createdSource=stage))
                occupied.addAll(arriving)
                paths.putAll(next)
                dirs.remove(stage)
                dirs.add(work)
                stagedPaths.removeAll(staged.toSet())
                stagedPaths.addAll(rebased)
            }
            val scheduled = mutableSetOf<String>()
            // Each work is completely planned and verified before the next work
            // begins. A single selection is the same queue with one work.
            for (group in items.groupBy { it.source.type to it.option.id }.values) {
                val work = group.first().workPath
                require(group.all { it.workPath == work }) { "同一作品目标不一致" }
                if (plan.reviewedFolder) {
                    val dir = group.map { it.source.container }.distinct().singleOrNull()
                    val whole = dir?.takeIf { d ->
                        group.all { it.source.file.path.startsWith(d.path + "/") } &&
                            (group.first().source.type == "movie" || selected(d) || plan.review.before.recursive)
                    }?.let { folderMap(it,work,group) }
                    // The whole tree must cover ALL the group's owned members,
                    // not merely the members found inside one possible root.
                    val full = whole?.takeIf { map -> group.flatMap { it.members + it.sharedMembers }.all {
                        it.file.path.startsWith(map.keys.first().path + "/")
                    } }
                    if (full != null) transfer(group.first().key,full,group)
                    else if (group.first().source.type == "movie" && work !in dirs && work !in plan.requiredReuses) {
                        plan.movieStageParents[work]?.let { stageMovie(group,it + "/" + work.substringAfterLast('/'),work) }
                    } else if (group.first().source.type == "tv") {
                        for (season in group.groupBy { it.directory }.values) {
                            val original = season.map { it.source.file.parentFid }.distinct().singleOrNull()
                                ?.let { fid -> entries.singleOrNull { it.fid == fid && it.folder } }
                            if (original != null && selected(original) && season.all { it.source.nested }) {
                                val map = folderMap(original,season.first().directory,season)
                                if (map != null) transfer(season.first().key,map,season)
                            }
                        }
                    }
                }
                for ((target,fid) in plan.requiredReuses) if (target == work || group.any { it.directory == target }) {
                    require(paths[fid] == target) { "已有同一作品目录；必须完整选择该目录才能改名" }
                }
                for (phase in plan.phases) {
                    if (phase == "missing") {
                        val pairs = if (plan.review.action == WorkTransfer.Action.SCRAPE)
                            group.flatMap { row -> row.assets.map { row to it } } else orderedAssets(group)
                        for ((row,a) in pairs) if (a.available) for (path in a.paths) {
                            if (path !in supplies) continue
                            val previous = generated.putIfAbsent(path,a)
                            if (previous == null) add(HierarchyStep(row.key,Kind.SUPPLY,path,asset=a))
                            else require(previous == a) { "同一目标资料不一致" }
                        }
                        continue
                    }
                    for (row in group) when (phase) {
                        "directories" -> ensure(row.key,row.directory)
                        "members" -> row.members.take(1).filter { scheduled.add(it.file.fid) }.forEach { schedule(row,it) }
                        "companions" -> (row.members.drop(1) + row.sharedMembers).filter { scheduled.add(it.file.fid) }
                            .forEach { schedule(row,it) }
                    }
                }
            }
            val skipped = plan.skipped + plan.items.filterNot { it.key in selected }.map {
                it.source.file.path + " · " + (it.reason ?: "未选择")
            }
            return HierarchyApproval(plan,items,steps.toList(),skipped,scope.toSet())
        }
    }
}

/** Both preflight and final approval use the same exact ownership proof. */
internal fun verifiedFolderMap(snapshot: ScannedArea, protectedFolders: Set<String>, dir: ScannedCloudItem, target: String, group: List<HierarchyItem>): Map<ScannedCloudItem,String>? {
    val entries = snapshot.entries
    if (dir !in entries || !dir.folder || dir.fid in protectedFolders || target.startsWith(dir.path + "/")) return null
    if (target != dir.path && entries.any { it.path.equals(target,true) && it.fid != dir.fid }) return null
    val children = entries.filter { it.path.startsWith(dir.path + "/") }
    val subdirs = children.filter { it.folder }
    if ((listOf(dir) + subdirs).any { !snapshot.recursive && it.path !in snapshot.listedPaths }) return null
    val owned = group.flatMap { it.members + it.sharedMembers }.distinct()
        .filter { it.file.path.startsWith(dir.path + "/") }
    if (owned.isEmpty() || children.filterNot { it.folder }.map { it.fid }.toSet() !=
        owned.map { it.file.fid }.toSet()) return null
    val result = linkedMapOf(dir to target)
    for (child in subdirs.sortedBy { it.path.count { c -> c == '/' } }) {
        val parent = result.entries.singleOrNull { it.key.fid == child.parentFid }?.value ?: return null
        val targets = owned.filter { it.file.path.startsWith(child.path + "/") }
            .map { member ->
                val depth = member.file.path.removePrefix(child.path + "/").count { it == '/' }
                var dest = member.target.substringBeforeLast('/')
                repeat(depth) { dest = dest.substringBeforeLast('/') }
                dest
            }.distinct()
        val next = targets.singleOrNull()?.takeIf { it.substringBeforeLast('/') == parent } ?: return null
        result[child] = next
    }
    if (result.values.distinctBy { it.lowercase() }.size != result.size ||
        owned.any { member -> result.entries.singleOrNull { it.key.fid == member.file.parentFid }?.value !=
            member.target.substringBeforeLast('/') }) return null
    return result
}

/** The scanner lists root children, while the root itself has a separately verified FID. */
internal fun ScannedArea.listedFolder(path: String): ScannedCloudItem? =
    if (path == "/$name" && complete && !rootFid.isNullOrBlank())
        ScannedCloudItem(name,rootFid,"0",path,name,true,null)
    else entries.singleOrNull { it.folder && it.path == path }

internal interface HierarchyDrive {
    fun read(paths: Set<String>): ScannedArea
    // Only the already submitted operation may settle after user cancellation.
    fun settle(paths: Set<String>): ScannedArea = read(paths)
    fun mutate(step: HierarchyStep, parent: String)
    fun image(url: String): ByteArray
    fun upload(area: ScannedArea, folder: ScannedCloudItem, step: HierarchyStep, bytes: ByteArray): String
}

/** Every acknowledged mutation advances the exact expected metadata snapshot.
 * Reading a cloud object or repeating an uncertain write is not an operation. */
internal object HierarchyExecution {
    fun execute(approval: HierarchyApproval, confirmed: Boolean, drive: HierarchyDrive,
                current: () -> Boolean, progress: (ExecutionStage) -> Unit): MediaAutoOutcome {
        if (!confirmed || !current()) return MediaAutoOutcome(0,0,0,true,"已取消")
        val plan = approval.plan
        var state = plan.snapshot
        val images = mutableMapOf<String,Result<ByteArray>>()
        val remaining = approval.steps.mapNotNull { it.asset?.url }.groupingBy { it }.eachCount().toMutableMap()
        val done = mutableListOf<HierarchyStep>()
        val failed = mutableMapOf<String,String>()
        var uncertain = false
        var stopped: String? = null
        var verified = false
        fun active() = check(current()) { "已取消或插件授权已变化" }
        fun read(settling: Boolean = false): ScannedArea {
            if (!settling) active()
            val now = if (settling) drive.settle(approval.scope) else drive.read(approval.scope)
            require(now.complete && now.rootFid == state.rootFid && now.name == state.name &&
                now.entries.distinctBy { it.fid }.size == now.entries.size) { "目录身份或清单未核实" }
            if (!settling) active()
            return now
        }
        fun unchanged() {
            val now = read()
            require(now.entries.toSet() == state.entries.toSet()) { "目录或文件已变化，请重新审核" }
            verified = true
        }
        try {
            unchanged()
            val owners = approval.items.map { it.key }.zip(
                workPositions(approval.items.map { it.source.type to it.option.id })).toMap()
            val workKeys = approval.items.associate { it.key to (it.source.type to it.option.id) }
            var activeWork: Pair<String,Int>? = null
            for ((i,step) in approval.steps.withIndex()) {
                val key = workKeys.getValue(step.owner)
                if (key != activeWork) {
                    activeWork = key
                    // Strict publication/supply policy must not move this work and
                    // THEN discover that an approved source image is unavailable.
                    // Only new TMDB assets are downloaded, never existing cloud bytes.
                    if (plan.stopOnDownloadFailure) {
                        val needed = approval.steps.filter { workKeys.getValue(it.owner) == key }
                            .mapNotNull { it.asset?.url }.distinct()
                        for (url in needed) {
                            active()
                            progress(ExecutionStage("资料核验中…", owners[step.owner], done.size, approval.steps.size + 1))
                            val result = images.getOrPut(url) { runCatching { drive.image(url) } }
                            if (result.isFailure) {
                                val target = approval.steps.first { workKeys.getValue(it.owner) == key && it.asset?.url == url }.reviewedTarget
                                failed[target] = "图片下载失败"
                                error("图片下载失败，当前作品未开始写入")
                            }
                        }
                        unchanged()
                    }
                }
                val stage = when (step.kind) {
                    Kind.TRANSFER -> "整夹移动中…"
                    Kind.MOVE -> "文件移动中…"
                    Kind.CREATE -> "创建对象目录中…"
                    Kind.RENAME -> "对象重命名中…"
                    Kind.SUPPLY -> "资料补全中…"
                    else -> "核验中…"
                }
                progress(ExecutionStage(stage, owners[step.owner], done.size, approval.steps.size + 1,
                    OperationStep(i+1,approval.steps.size,step.target)))
                val asset = step.asset
                val bytes = if (asset?.url != null) {
                    val result = images.getOrPut(asset.url) {
                        runCatching { active(); drive.image(asset.url) }
                    }
                    remaining[asset.url] = remaining.getValue(asset.url) - 1
                    if (remaining[asset.url] == 0) images.remove(asset.url)
                    if (result.isFailure) {
                        failed[step.reviewedTarget] = "图片下载失败"
                        check(!plan.stopOnDownloadFailure) { "图片下载失败，已停止" }
                        continue
                    }
                    result.getOrThrow()
                } else asset?.xml?.toByteArray()
                if (i > 0 || bytes != null) unchanged()
                val folder = state.listedFolder(step.parent) ?: plan.review.before.let { original ->
                    if (step.parent == "/${original.name}") original.listedFolder(step.parent) else null
                }
                val parent = requireNotNull(folder).fid
                val old = step.sourceId?.let { id -> state.entries.single { it.fid == id } }
                    ?: step.createdSource?.takeIf { step.kind == Kind.TRANSFER }?.let { source ->
                        require(done.any { it.kind == Kind.CREATE && it.target == source && it.reviewedTarget == step.target })
                        state.entries.single { it.folder && it.path == source }
                    }
                val replace = asset?.replace?.let { original ->
                    state.entries.single { it.fid == original.fid && it.path == step.target && it.size == original.size && !it.folder }
                }
                require(state.entries.filter { it.path.equals(step.target,true) } ==
                    listOfNotNull(replace ?: old?.takeIf { it.path.equals(step.target,true) }))
                when (step.kind) {
                    Kind.RENAME -> require(old != null && old.parentFid == parent && (!old.folder || plan.reviewedFolder))
                    Kind.TRANSFER -> require(old != null && old.folder && old.name == step.name &&
                        plan.reviewedFolder && old.fid !in plan.protectedFolders && old.parentFid != parent)
                    Kind.MOVE -> require(old != null && !old.folder && old.name == step.name)
                    Kind.CREATE -> require(old == null)
                    Kind.SUPPLY -> require(folder != null && bytes != null && asset != null && step.reviewedTarget in asset.paths &&
                        (step.stagedFolderId == null && step.createdSource == null && step.finalTarget == null ||
                         step.finalTarget != null && asset.replace == null && plan.reviewedFolder &&
                         plan.review.action in setOf(WorkTransfer.Action.PUBLISH,WorkTransfer.Action.ORGANIZE,WorkTransfer.Action.RETURN) &&
                         (step.stagedFolderId == folder.fid || step.createdSource == folder.path &&
                            done.any { it.kind == Kind.CREATE && it.target == folder.path })))
                    else -> error("未经审核的操作")
                }
                active()
                if (done.isEmpty()) approval.beginWrites()
                uncertain = true
                val returned = if (bytes != null) drive.upload(state,requireNotNull(folder),step,bytes)
                    else {
                        // Resolve only the exact newly-created directory already
                        // verified above. The frozen original step is retained
                        // for reporting and may never be replayed.
                        val concrete = if (step.kind == Kind.TRANSFER && step.createdSource != null)
                            step.copy(sourceId=requireNotNull(old).fid) else step
                        drive.mutate(concrete,parent)
                        null
                    }
                val fresh = read(settling = true)
                val actual = requireNotNull(fresh.entries.singleOrNull { it.path == step.target }) { "目标路径未核实：${step.target}" }
                require(actual.area == folder.area && actual.parentFid == parent && actual.name == step.name &&
                    actual.folder == (old?.folder ?: (step.kind == Kind.CREATE)) &&
                    actual.fid.isNotBlank() && actual.fid != "0" && actual.fid != state.rootFid)
                val expected = state.entries.toMutableSet()
                if (old != null) {
                    require(actual.fid == old.fid && actual.size == old.size)
                    expected.remove(old)
                    if (old.folder) for (child in state.entries.filter { it.path.startsWith(old.path + "/") }) {
                        expected.remove(child)
                        expected.add(child.copy(area=actual.area,path=actual.path + child.path.removePrefix(old.path)))
                    }
                } else if (replace != null) {
                    require(returned == actual.fid && actual.size != null && actual.size > 0 &&
                        state.entries.none { it.fid == actual.fid } && expected.remove(replace))
                } else {
                    require(state.entries.none { it.fid == actual.fid })
                    if (bytes != null) require(returned == actual.fid && actual.size == bytes.size.toLong())
                }
                expected.add(actual)
                require(fresh.entries.toSet() == expected) { "回读清单与审核不一致" }
                state = fresh
                done.add(step)
                uncertain = false
                active()
            }
            progress(ExecutionStage("核验中…", approval.steps.lastOrNull()?.let { owners[it.owner] }
                ?: owners.values.singleOrNull(), completed = done.size,
                denominator = approval.steps.takeIf { it.isNotEmpty() }?.let { it.size + 1 }))
            unchanged()
        } catch (e: Exception) {
            stopped = e.message ?: "操作或回读失败"
        }
        val report = HierarchyReport.from(approval,done,failed,verified,state,uncertain,stopped)
        val works = report.items.map { row ->
            val complete = report.complete(row)
            Work(row.name.work + " " + row.name.index,row.directory.takeIf { complete },emptyList(),
                listOfNotNull(("未完成 · " + row.source.file.path).takeUnless { complete }),
                complete,row.source.file.path.substringBeforeLast('/'),row.name.shared.reviewParameters,
                Episode(row.name.work,row.name.branch,row.name.index).takeIf { row.workPath != row.directory })
        } + approval.skipped.map { Work("已跳过",null,emptyList(),listOf(it),false) }
        return MediaAutoOutcome(works.count { it.completed },0,done.size,stopped != null,stopped.orEmpty(),
            uncertain=uncertain,organizeCompletion=OrganizeCompletion(works,false,unitLabel="个文件",hierarchy=report))
    }
}
