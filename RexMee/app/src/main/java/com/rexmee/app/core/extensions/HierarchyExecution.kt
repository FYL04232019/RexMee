package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import com.rexmee.app.core.extensions.OrganizeCompletion.*
import com.rexmee.app.core.extensions.WorkTransfer.Kind

internal data class HierarchyStep(val owner: String, val kind: Kind, val target: String,
    val sourceId: String? = null, val asset: HierarchyAsset? = null) {
    val parent get() = target.substringBeforeLast('/')
    val name get() = target.substringAfterLast('/')
}

internal class HierarchyApproval private constructor(val plan: HierarchyPlan, val items: List<HierarchyItem>,
    val steps: List<HierarchyStep>, val skipped: List<String>) {
    companion object {
        fun freeze(plan: HierarchyPlan, selected: Set<String>, supplies: Set<String>): HierarchyApproval {
            val items = plan.items.filter { it.key in selected && it.reason == null }
            require(items.isNotEmpty() && items.size == selected.size) { "请选择无冲突的文件" }
            val steps = mutableListOf<HierarchyStep>()
            val entries = plan.snapshot.entries
            val dirs = entries.filter { it.folder }.mapTo(mutableSetOf()) { it.path }
            dirs.add("/" + plan.snapshot.name)
            val occupied = entries.mapTo(hashSetOf()) { it.path.lowercase() }
            fun add(step: HierarchyStep) {
                step.name.component()
                require(step.parent in dirs && occupied.add(step.target.lowercase())) { "中间路径冲突：${step.target}" }
                steps.add(step)
            }
            fun ensure(owner: String, path: String) {
                if (path in dirs) return
                require(path.startsWith("/${plan.snapshot.name}/"))
                ensure(owner,path.substringBeforeLast('/'))
                add(HierarchyStep(owner,Kind.CREATE,path))
                dirs.add(path)
            }
            fun schedule(row: HierarchyItem, member: HierarchyMember) {
                val file = member.file
                val target = member.target
                var path = file.path
                if (row.rename != null) path = row.directory.substringBeforeLast('/') + "/" + file.name
                if (path.substringBeforeLast('/') != row.directory) {
                    val intermediate = row.directory + "/" + file.name
                    add(HierarchyStep(row.key,Kind.MOVE,intermediate,file.fid))
                    path = intermediate
                }
                if (path != target) add(HierarchyStep(row.key,Kind.RENAME,target,file.fid))
            }
            val generated = mutableMapOf<String,HierarchyAsset>()
            for (phase in plan.phases) for (row in items) when (phase) {
                "directories" -> {
                    row.rename?.let { original ->
                        val work = row.directory.substringBeforeLast('/')
                        require(original.path.substringBeforeLast('/') == work.substringBeforeLast('/') &&
                            entries.filter { it.parentFid == original.fid }.all { child -> row.members.any { it.file == child } })
                        add(HierarchyStep(row.key,Kind.RENAME,work,original.fid))
                        dirs.add(work)
                    }
                    ensure(row.key,row.directory)
                }
                "members" -> schedule(row,row.members.first())
                "companions" -> row.members.drop(1).forEach { schedule(row,it) }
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
                current: () -> Boolean, progress: (String) -> Unit): MediaAutoOutcome {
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
            for ((i,step) in approval.steps.withIndex()) {
                progress("${i+1}/${approval.steps.size} · ${step.target}")
                val asset = step.asset
                val bytes = if (asset?.url != null) {
                    val result = images.getOrPut(asset.url) {
                        runCatching { active(); drive.image(asset.url) }
                    }
                    remaining[asset.url] = remaining.getValue(asset.url) - 1
                    if (remaining[asset.url] == 0) images.remove(asset.url)
                    if (result.isFailure) {
                        failed[step.target] = "图片下载失败"
                        continue
                    }
                    result.getOrThrow()
                } else asset?.xml?.toByteArray()
                if (i > 0 || bytes != null) unchanged()
                val folder = state.entries.singleOrNull { it.folder && it.path == step.parent }
                val parent = if (step.parent == "/" + state.name) requireNotNull(state.rootFid)
                    else requireNotNull(folder).fid
                val old = step.sourceId?.let { id -> state.entries.single { it.fid == id } }
                require(state.entries.none { it.path.equals(step.target,true) })
                when (step.kind) {
                    Kind.RENAME -> require(old != null && old.parentFid == parent)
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
                    if (old.folder) for (child in state.entries.filter { it.parentFid == old.fid }) {
                        expected.remove(child)
                        expected.add(child.copy(path=actual.path + "/" + child.name))
                    }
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
            unchanged()
        } catch (e: Exception) {
            stopped = e.message ?: "操作或回读失败"
        }
        val works = approval.items.map { row ->
            val steps = done.filter { it.owner == row.key }
            val complete = verified && row.members.all { member -> state.entries.singleOrNull {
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
            for (path in row.existing) details.add(Row("已有",Status.UNCHANGED,path))
            for (asset in row.assets) for (path in asset.paths) {
                if (done.any { it.target == path }) details.add(Row("资料",Status.SUPPLIED,path))
                else notices.add((failed[path] ?: if (!asset.available) "缺少来源" else if (approval.steps.none {
                    it.target == path }) "未选择" else "未核实") + " · " + path)
            }
            Work(row.name.work + " " + row.name.index,row.directory.takeIf { complete },details,notices,
                complete,row.source.file.path.substringBeforeLast('/'),row.name.shared.reviewParameters)
        } + approval.skipped.map { Work("已跳过",null,emptyList(),listOf(it),false) }
        return MediaAutoOutcome(works.count { it.completed },0,done.size,stopped != null,stopped.orEmpty(),
            uncertain=uncertain,organizeCompletion=OrganizeCompletion(works,false,unitLabel="个文件"))
    }
}
