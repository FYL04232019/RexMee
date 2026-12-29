package com.rexmee.app.core.extensions

/** Only verified ownership from the identification provider belongs in names.
 * Keys are immutable drive FIDs. Values come from the reviewed naming result.
 * A snapshot includes every sibling, both parents and all descendants of the work.
 */
internal object WorkTransfer {
    enum class Action { ORGANIZE, SCRAPE, PUBLISH, RETURN }
    data class Entry(val id: String, val parent: String, val name: String,
                     val directory: Boolean = false, val size: Long? = null)
    data class Inventory(val rows: Set<Entry>, val complete: Boolean,
                         val protectedRoots: Set<String>) {
        fun one(id: String) = rows.single { it.id == id }
        fun children(id: String) = rows.filter { it.parent == id }
        fun path(id: String): String {
            var cursor = id
            val seen = mutableSetOf<String>()
            val parts = mutableListOf<String>()
            while (cursor.isNotEmpty()) {
                require(seen.add(cursor)) { "目录循环" }
                val row = one(cursor)
                parts.add(row.name)
                cursor = row.parent
            }
            return parts.asReversed().joinToString("/", "/")
        }
    }
    data class Review(val action: Action, val video: String, val folder: String,
                      val names: Map<String,String>, val missing: Set<String>,
                      val destination: String?, val dedicated: Boolean, val selectedFolder: Boolean = false)
    enum class Kind { CREATE, MOVE, RENAME, SUPPLY, TRANSFER }
    data class Step(val kind: Kind, val id: String, val parent: String, val name: String)
    data class Plan(val before: Inventory, val review: Review, val steps: List<Step>,
                    val retained: Set<Entry>, val finalPath: String)
    private const val NEW = "@new-work"

    fun preview(state: Inventory, r: Review, policy: WorkPlanPolicy, guard: (String) -> Unit): Plan {
        require(state.complete && state.rows.map { it.id }.distinct().size == state.rows.size)
        require(state.rows.none { it.id.isBlank() || it.id == NEW })
        val video = state.one(r.video)
        val source = state.one(video.parent)
        require(!video.directory && source.directory && video.id in r.names)
        val siblings = state.children(source.id)
        val members = siblings.filter { it.id in r.names }
        require(members.size == r.names.size && members.none { it.directory })
        val left = (siblings - members.toSet()).toSet()
        val route = policy.route(r.action)
        require(route.transfer != "always" || r.destination != null)
        require(route.transfer != "never" || r.destination == null)
        val root = source.id in state.protectedRoots || source.parent.isEmpty()
        val reusable = policy.reuse(root,r.dedicated,left.isEmpty(),route.members)
        // Safety is independent of the recipe: never move a protected or mixed
        // directory as if all its contents had been reviewed.
        require(!reusable || !root && r.dedicated && (!route.members || left.isEmpty()))
        require(route.members || reusable) { "无法确认资料归属" }
        val work = if (reusable) source.id else NEW
        val staging = if (policy.stageInside(root,reusable,source.name.equals(r.folder,true),
            r.destination != null && r.destination != source.parent,
            route.stageMixedInside || r.selectedFolder)) source.id else source.parent
        require(staging.isNotEmpty())
        val target = r.destination ?: staging
        val folder = if (route.folder == "existing") source.name else r.folder
        fun valid(n: String) = n.isNotBlank() && n != "." && n != ".." &&
            n.none { it == '/' || it == '\\' || it.isISOControl() }
        require(valid(folder) && r.names.values.all(::valid) && r.missing.all(::valid))
        val finalPath = state.path(target) + "/" + folder
        if (r.destination != null) {
            require(state.one(target).directory && target in state.protectedRoots)
            require(state.path(video.id).startsWith("/${route.source}/") &&
                state.path(target) == route.movieTarget) { "流转方向不符" }
        }
        guard(state.path(video.id))
        guard(finalPath)
        guard(state.path(staging) + "/" + folder)
        for (parent in setOf(staging, target)) {
            require(state.children(parent).none { it.id != work && it.name.equals(folder,true) }) {
                "作品夹同名冲突：" + state.path(parent) + "/" + folder
            }
        }
        val steps = mutableListOf<Step>()
        val occupied = (if (work == NEW) members else siblings).associateBy {
            it.name.lowercase()
        }.toMutableMap()
        require(occupied.size == if (work == NEW) members.size else siblings.size)
        for (phase in policy.phases) when (phase) {
            "folder" -> {
                if (work == NEW) steps.add(Step(Kind.CREATE, NEW, staging, folder))
                else if (source.name != folder) steps.add(Step(Kind.RENAME, work, staging, folder))
            }
            "members" -> for (file in members.sortedBy { it.id }) {
                guard(state.path(file.id))
                if (!route.members) continue
                val name = r.names.getValue(file.id)
                guard("$finalPath/$name")
                if (work == NEW) steps.add(Step(Kind.MOVE, file.id, work, file.name))
                if (file.name != name) {
                    occupied.remove(file.name.lowercase())
                    require(occupied.put(name.lowercase(), file) == null) { "文件冲突：$name" }
                    steps.add(Step(Kind.RENAME, file.id, work, name))
                }
            }
            "supply" -> for (name in policy.supplyOrder(r.missing)) {
                require(occupied.put(name.lowercase(), video) == null) { "资料已存在：$name" }
                guard("$finalPath/$name")
                steps.add(Step(Kind.SUPPLY, "", work, name))
            }
            "transfer" -> if (route.transfer == "always" || route.transfer == "different" && staging != target)
                steps.add(Step(Kind.TRANSFER, work, target, folder))
            else -> error("不支持的计划阶段")
        }
        return Plan(state, r, steps, left, finalPath)
    }

    interface Drive {
        fun read(): Inventory
        fun authorize(step: Step)
        fun write(step: Step)
    }
    // A missing remote image is not a failed cloud POST. Only the supply
    // adapter may signal this, and only an unchanged readback can skip it.
    class MissingSupply(message: String) : IllegalStateException(message)
    data class Result(val verified: List<Step>, val issue: String?, val uncertain: Boolean,
                      val missing: List<String> = emptyList())
    fun execute(plan: Plan, drive: Drive, confirmed: Boolean, beforeStep: (Step) -> Unit = {}, verifiedStep: (Step) -> Unit = {}, telemetry: (Step, String, Boolean) -> Unit = { _, _, _ -> }, cancelled: () -> Boolean): Result {
        val verified = mutableListOf<Step>()
        if (!confirmed) return Result(verified, "已取消", false)
        val missing = mutableListOf<String>()
        var expected = plan.before
        var created = ""
        var pending = false
        try {
            fun resolve(id: String) = if (id == NEW) created else id
            check(!cancelled()) { "已取消" }
            plan.steps.forEach { drive.authorize(it) }
            check(drive.read() == expected) { "网盘已变化，请重新预览" }
            for (raw in plan.steps) {
                val step = raw.copy(id = resolve(raw.id), parent = resolve(raw.parent))
                check(!cancelled()) { "已取消" }
                check(drive.read() == expected) { "目录已变化，请重新预览" }
                drive.authorize(step)
                check(!cancelled()) { "已取消" }
                val target = expected.path(step.parent).trimEnd('/') + "/" + step.name
                beforeStep(step)
                telemetry(step,target,false)
                pending = true
                val failure = runCatching { drive.write(step) }.exceptionOrNull()
                val actual = drive.read()
                check(actual.complete && actual.protectedRoots == expected.protectedRoots)
                if (step.kind == Kind.SUPPLY && failure is MissingSupply && actual == expected) {
                    pending = false
                    missing.add(failure.message.orEmpty())
                    continue
                }
                // A same-name delta cannot override rejected size/FID evidence.
                if (step.kind == Kind.SUPPLY && failure != null)
                    return Result(verified, failure.message ?: "新增资料未核实", true, missing)
                val prior = if (step.id.isEmpty()) null else expected.one(step.id)
                val next = if (prior == null) {
                    val added = (actual.rows - expected.rows).singleOrNull()
                    check(added != null && added.id.isNotBlank() && added.id != NEW &&
                        expected.rows.none { it.id == added.id } &&
                        added.parent == step.parent && added.name == step.name &&
                        added.directory == (step.kind == Kind.CREATE)) { "新增项未核实" }
                    if (added.directory) created = added.id
                    added
                } else prior.copy(name = step.name, parent = step.parent)
                expected = expected.copy(rows = expected.rows.filterNot { it == prior }.toSet() + next)
                check(expected == actual) { "源或目标回读不符，请核对残留后重新预览" }
                pending = false
                verified.add(step)
                verifiedStep(step)
                telemetry(step,target,true)
                if (failure != null) return Result(verified, "写入已回读，接口报错，已停止", false, missing)
            }
            return Result(verified, null, false, missing)
        } catch (e: Exception) {
            return Result(verified, e.message ?: "操作中止，请重新预览", pending, missing)
        }
    }
}
