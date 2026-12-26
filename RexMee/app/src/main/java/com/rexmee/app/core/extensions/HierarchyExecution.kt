package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import com.rexmee.app.core.extensions.OrganizeCompletion.*
import com.rexmee.app.core.extensions.WorkTransfer.Kind

internal data class HierarchyStep(val owner: String, val kind: Kind, val target: String,
    val sourceId: String? = null, val asset: HierarchyAsset? = null) {
    val parent get() = target.substringBeforeLast('/')
    val name get() = target.substringAfterLast('/')
}

internal class SelectionReviewNeeded : IllegalArgumentException("目录含未选项目，请按所选范围重新审核")

internal class HierarchyApproval private constructor(val plan: HierarchyPlan, val items: List<HierarchyItem>,
    val steps: List<HierarchyStep>, val skipped: List<String>) {
    companion object {
        fun freeze(plan: HierarchyPlan, selected: Set<String>, supplies: Set<String>): HierarchyApproval {
            val items = plan.items.filter { it.key in selected && it.reason == null }
            require(items.isNotEmpty() && items.size == selected.size) { "请选择无冲突的文件" }
            val steps = mutableListOf<HierarchyStep>()
            val carried = items.flatMap { it.sharedMembers }.distinct()
            if (plan.items.any { row -> row !in items && row.sharedMembers.any { it in carried } })
                throw SelectionReviewNeeded()
            val entries = plan.snapshot.entries
            val dirs = entries.filter { it.folder }.mapTo(mutableSetOf()) { it.path }
            dirs.add("/" + plan.snapshot.name)
            val occupied = entries.mapTo(hashSetOf()) { it.path.lowercase() }
            fun add(step: HierarchyStep) {
                step.name.component()
                val old = step.asset?.replace
                if (old != null) require(old in entries && !old.folder && old.path == step.target &&
                    step.asset.url != null && step.asset.xml == null && step.asset.kind != null &&
                    plan.review.action == WorkTransfer.Action.SCRAPE && !step.name.endsWith(".nfo",true))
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
            // Whole-work transfer is allowed only for an exact, fully enumerated
            // hierarchy. A loose file, unknown child, unlisted season, unselected
            // episode or second source for this work precludes moving the ancestor.
            val transfers = if (!plan.reviewedFolder) emptyMap() else items.groupBy { it.workPath }
                .mapNotNull { (work,group) ->
                    val dir = group.map { it.source.container }.distinct().singleOrNull() ?: return@mapNotNull null
                    if (work in dirs || dir.name != work.substringAfterLast('/') || group.any { !it.source.nested })
                        return@mapNotNull null
                    val children = entries.filter { it.path.startsWith(dir.path + "/") }
                    val seasons = group.associate { it.source.file.parentFid to it.directory }
                    val owned = group.flatMap { it.members + it.sharedMembers }.distinct()
                    if (children.filter { it.folder }.map { it.fid }.toSet() != seasons.keys ||
                        children.filterNot { it.folder }.toSet() != owned.map { it.file }.toSet() ||
                        children.filter { it.folder }.any { it.parentFid != dir.fid ||
                            seasons[it.fid] != work + "/" + it.name } ||
                        owned.any { it.target.substringBeforeLast('/') !=
                            work + it.file.path.removePrefix(dir.path).substringBeforeLast('/') })
                        return@mapNotNull null
                    work to dir
                }.toMap()
            val renamedBranches = mutableMapOf<String,String>()
            fun schedule(row: HierarchyItem, member: HierarchyMember) {
                val file = member.file
                val target = member.target
                var path = file.path
                transfers[row.workPath]?.let { path = row.workPath + file.path.removePrefix(it.path) }
                if (row.rename != null) path = row.workPath + file.path.removePrefix(row.rename.path)
                renamedBranches[file.parentFid]?.let { path = it + "/" + file.name }
                val destination = target.substringBeforeLast('/')
                if (path.substringBeforeLast('/') != destination) {
                    val intermediate = destination + "/" + file.name
                    add(HierarchyStep(row.key,Kind.MOVE,intermediate,file.fid))
                    path = intermediate
                }
                if (path != target) add(HierarchyStep(row.key,Kind.RENAME,target,file.fid))
            }
            val generated = mutableMapOf<String,HierarchyAsset>()
            val renamed = mutableSetOf<String>()
            val scheduled = mutableSetOf<String>()
            for (phase in plan.phases) for (row in items) when (phase) {
                "directories" -> {
                    transfers[row.workPath]?.takeIf { renamed.add(it.fid) }?.let { original ->
                        add(HierarchyStep(row.key,Kind.TRANSFER,row.workPath,original.fid))
                        dirs.add(row.workPath)
                        for (child in entries.filter { it.path.startsWith(original.path + "/") }) {
                            val path = row.workPath + child.path.removePrefix(original.path)
                            if (child.folder) dirs.add(path)
                            require(occupied.add(path.lowercase())) { "整夹流转路径冲突" }
                        }
                    }
                    row.rename?.takeIf { renamed.add(it.fid) }?.let { original ->
                        val work = row.workPath
                        val group = items.filter { it.rename == original }
                        val members = group.flatMap { it.members }.map { it.file }.toSet()
                        val nested = members.map { it.parentFid }.toSet()
                        require(original.path.substringBeforeLast('/') == work.substringBeforeLast('/') &&
                            group.all { it.workPath == work })
                        add(HierarchyStep(row.key,Kind.RENAME,work,original.fid))
                        dirs.add(work)
                        for (child in entries.filter { it.path.startsWith(original.path + "/") }) {
                            if (child !in members && (!child.folder || child.fid !in nested)) throw SelectionReviewNeeded()
                            val path = work + child.path.removePrefix(original.path)
                            if (child.folder) dirs.add(path)
                            require(occupied.add(path.lowercase())) { "目录改名后路径冲突" }
                        }
                    }
                    // Preserve the branch FID when an entire dedicated subtree is renamed.
                    val source = row.source.file
                    if (row.rename != null && row.source.nested && row.directory !in dirs &&
                        items.filter { it.source.file.parentFid == source.parentFid }.all { it.directory == row.directory }) {
                        val original = entries.single { it.fid == source.parentFid && it.folder }
                        val old = row.workPath + "/" + original.name
                        if (old in dirs && items.none { it.directory == old }) {
                            add(HierarchyStep(row.key,Kind.RENAME,row.directory,original.fid))
                            renamedBranches[original.fid] = row.directory
                            dirs.add(row.directory)
                            for (child in entries.filter { it.parentFid == original.fid })
                                require(occupied.add((row.directory + "/" + child.name).lowercase()))
                        }
                    }
                    ensure(row.key,row.directory)
                }
                "members" -> schedule(row,row.members.first())
                "companions" -> {
                    row.members.drop(1).forEach { schedule(row,it) }
                    row.sharedMembers.filter { scheduled.add(it.file.fid) }.forEach { schedule(row,it) }
                }
                "missing" -> for (a in row.assets) if (a.available) for (path in a.paths) {
                    if (path !in supplies) continue
                    val previous = generated.putIfAbsent(path,a)
                    if (previous == null) add(HierarchyStep(row.key,Kind.SUPPLY,path,asset=a))
                    else require(previous == a) { "同一目标资料不一致" }
                }
            }
            val skipped = plan.skipped + plan.items.filterNot { it in items }.map {
                it.source.file.path + " · " + (it.reason ?: "未选择")
            }
            return HierarchyApproval(plan,items,steps.toList(),skipped)
        }
    }
}

/** The scanner lists root children, while the root itself has a separately verified FID. */
internal fun ScannedArea.listedFolder(path: String): ScannedCloudItem? =
    if (path == "/$name" && complete && !rootFid.isNullOrBlank())
        ScannedCloudItem(name,rootFid,"0",path,name,true,null)
    else entries.singleOrNull { it.folder && it.path == path }

internal interface HierarchyDrive {
    fun read(paths: Set<String>): ScannedArea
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
        fun read(): ScannedArea {
            active()
            val now = drive.read(plan.scope)
            require(now.complete && now.rootFid == state.rootFid && now.name == state.name &&
                now.entries.distinctBy { it.fid }.size == now.entries.size) { "目录身份或清单未核实" }
            active()
            return now
        }
        fun unchanged() {
            val now = read()
            require(now.entries.toSet() == state.entries.toSet()) { "目录或文件已变化，请重新审核" }
            verified = true
        }
        try {
            unchanged()
            val owners = approval.items.withIndex().associate { it.value.key to
                ObjectPosition(it.index + 1, approval.items.size) }
            for ((i,step) in approval.steps.withIndex()) {
                val stage = when (step.kind) {
                    Kind.TRANSFER -> "整夹移动中…"
                    Kind.MOVE -> "文件移动中…"
                    Kind.CREATE -> "创建对象目录中…"
                    Kind.RENAME -> "对象重命名中…"
                    Kind.SUPPLY -> "资料补全中…"
                    else -> "核验中…"
                }
                progress(ExecutionStage("$stage\n${i+1}/${approval.steps.size} · ${step.target}",
                    owners[step.owner], done.size, approval.steps.size + 1))
                val asset = step.asset
                val bytes = if (asset?.url != null) {
                    val result = images.getOrPut(asset.url) {
                        runCatching { active(); drive.image(asset.url) }
                    }
                    remaining[asset.url] = remaining.getValue(asset.url) - 1
                    if (remaining[asset.url] == 0) images.remove(asset.url)
                    if (result.isFailure) {
                        failed[step.target] = "图片下载失败"
                        check(!plan.stopOnDownloadFailure) { "图片下载失败，已停止" }
                        continue
                    }
                    result.getOrThrow()
                } else asset?.xml?.toByteArray()
                if (i > 0 || bytes != null) unchanged()
                val folder = state.listedFolder(step.parent)
                val parent = requireNotNull(folder).fid
                val old = step.sourceId?.let { id -> state.entries.single { it.fid == id } }
                val replace = asset?.replace
                require(state.entries.filter { it.path.equals(step.target,true) } == listOfNotNull(replace))
                when (step.kind) {
                    Kind.RENAME -> require(old != null && old.parentFid == parent)
                    Kind.TRANSFER -> require(old != null && old.folder && old.name == step.name &&
                        plan.reviewedFolder && old.area != folder.area)
                    Kind.MOVE -> require(old != null && !old.folder && old.name == step.name)
                    Kind.CREATE -> require(old == null)
                    Kind.SUPPLY -> require(folder != null && bytes != null && asset != null && step.target in asset.paths)
                    else -> error("未经审核的操作")
                }
                active()
                uncertain = true
                val returned = if (bytes != null) drive.upload(state,requireNotNull(folder),step,bytes)
                    else { drive.mutate(step,parent); null }
                val fresh = read()
                val actual = fresh.entries.single { it.path == step.target }
                require(actual.parentFid == parent && actual.name == step.name &&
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
            }
            progress(ExecutionStage("核验中…", approval.steps.lastOrNull()?.let { owners[it.owner] }
                ?: owners.values.singleOrNull(), completed = done.size,
                denominator = approval.steps.takeIf { it.isNotEmpty() }?.let { it.size + 1 }))
            unchanged()
        } catch (e: Exception) {
            stopped = e.message ?: "操作或回读失败"
        }
        val reported = mutableSetOf<String>()
        val works = approval.items.map { row ->
            val steps = done.filter { it.owner == row.key }
            val complete = verified && approval.steps.filter { step ->
                step.owner == row.key || row.assets.any { step.target in it.paths }
            }.all { it in done } && (row.members + row.sharedMembers).all { member -> state.entries.singleOrNull {
                it.fid == member.file.fid && it.path == member.target && it.size == member.file.size
            } != null }
            val details = mutableListOf<Row>()
            val notices = mutableListOf<String>()
            if (complete) {
                row.members.forEachIndexed { n,m -> details.add(Row(if (n == 0) "正片" else "配套",
                    if (m.file.path == m.target) Status.UNCHANGED else Status.UPDATED,
                    m.target.substringAfterLast('/'),m.file.name)) }
            } else notices.add("未完成 · " + row.source.file.path)
            for (step in steps) if (!complete || step.kind == Kind.CREATE)
                details.add(Row(step.target,Status.VERIFIED_STEP))
            for (path in row.existing) if (approval.steps.none { it.target == path } && reported.add(path)) details.add(Row("已有",Status.UNCHANGED,path))
            for (asset in row.assets) for (path in asset.paths) {
                if (!reported.add(path)) continue
                if (done.any { it.target == path }) details.add(Row("资料",
                    if (asset.replace == null) Status.SUPPLIED else Status.REPLACED,path.substringAfterLast('/')))
                else notices.add((failed[path] ?: if (!asset.available) "缺少来源" else if (approval.steps.none {
                    it.target == path }) "未选择" else "未核实") + " · " + path)
            }
            Work(row.name.work + " " + row.name.index,row.directory.takeIf { complete },details,notices,
                complete,row.source.file.path.substringBeforeLast('/'),row.name.shared.reviewParameters,
                Episode(row.name.work,row.name.branch,row.name.index))
        } + approval.skipped.map { Work("已跳过",null,emptyList(),listOf(it),false) }
        return MediaAutoOutcome(works.count { it.completed },0,done.size,stopped != null,stopped.orEmpty(),
            uncertain=uncertain,organizeCompletion=OrganizeCompletion(works,false,unitLabel="个文件"))
    }
}
