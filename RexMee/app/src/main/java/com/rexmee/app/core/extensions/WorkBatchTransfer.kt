package com.rexmee.app.core.extensions

/** Preparation for a single batch approval: compose only existing WorkTransfer plans
 * from a coherent union of their operation scopes. Never reclassify ownership or
 * generate names after a preceding item changes the directory. The caller must
 * establish the authenticated WorkSession approvals, provide the same union read
 * throughout execution and display every plan before invoking execute().
 * Used by both the single and multi-work organize entry.
 */
internal object WorkBatchTransfer {
    // A missing canonical category is the reviewed automatic transfer prerequisite.
    // Its FID is bound only after exactly one reviewed and verified CREATE.
    const val PENDING_CATEGORY = "@reviewed-category"
    data class Approval(val before: WorkTransfer.Inventory, val plans: List<WorkTransfer.Plan>)
    class AfterFailure(message: String, val uncertain: Boolean) : IllegalStateException(message)
    data class Result(val items: List<WorkTransfer.Result>, val issue: String?, val uncertain: Boolean, val completed: Int, val categoryCreated: Boolean)

    /** Structural composition only: the work rules and conflict provider still own
     * the individual plans. No network access or mutation occurs here. */
    fun preview(plans: List<WorkTransfer.Plan>): Approval {
        require(plans.isNotEmpty()) { "需审核作品" }
        val before = plans.first().before
        require(before.complete && plans.all { it.before == before &&
            it.review.action == plans.first().review.action &&
            (it.review.action == WorkTransfer.Action.ORGANIZE || plans.size == 1 && it.review.action == WorkTransfer.Action.PUBLISH) }) { "需使用同一完整批量审核快照" }
        val owned = mutableSetOf<String>()
        val paths = mutableListOf<String>()
        for (plan in plans) {
            require(plan.review.video in plan.review.names && plan.review.names.keys.all { owned.add(it) }) {
                "批量作品或配套文件重复归属"
            }
            require(plan.steps.filter { it.kind == WorkTransfer.Kind.TRANSFER }.all {
                it.parent == plan.review.destination && it.parent in before.protectedRoots
            }) { "整理目标不一致" }
            val path = plan.finalPath.lowercase(java.util.Locale.ROOT)
            val staging = plan.steps.firstOrNull { it.kind == WorkTransfer.Kind.CREATE }?.let {
                (before.path(it.parent) + "/" + it.name).lowercase(java.util.Locale.ROOT)
            }
            require(paths.none { it == path || it.startsWith("$path/") || path.startsWith("$it/") }) {
                "批量作品目标目录冲突：" + plan.finalPath
            }
            require(staging == null || paths.none { it == staging || it.startsWith("$staging/") || staging.startsWith("$it/") }) {
                "批量暂存目录冲突"
            }
            paths.add(path)
            if (staging != null && staging != path) paths.add(staging)
        }
        // A reused folder may never be renamed around some other plan's source
        // or target. Shared source folders can still contribute individually owned
        // files to separate new work folders in their frozen review order.
        for (plan in plans) for (step in plan.steps) {
            if (step.kind !in setOf(WorkTransfer.Kind.RENAME,WorkTransfer.Kind.TRANSFER) ||
                step.id == "@new-work" || !before.one(step.id).directory) continue
            val old = before.path(step.id).lowercase(java.util.Locale.ROOT)
            for (other in plans.filter { it !== plan }) {
                val referenced = other.review.names.keys.map { before.path(it) } + other.finalPath
                require(referenced.none { it.lowercase(java.util.Locale.ROOT).let { p ->
                    p == old || p.startsWith("$old/")
                } }) { "批量目录相互依赖，请重新审核" }
            }
        }
        return Approval(before,plans.toList())
    }

    /** The only rebased field is the expected inventory obtained from the last
     * fully verified item. Original review, final path and exact steps stay intact.
     * WorkTransfer itself checks every readback and never retries a write. */
    fun execute(approval: Approval, drive: WorkTransfer.Drive, confirmed: Boolean,
                cancelled: () -> Boolean): Result = execute(approval, { drive }, cancelled, confirmed)

    // Each work has its own reviewed assets and authorization adapter. Only the
    // last verified inventory is carried forward; no later work is re-planned.
    fun execute(approval: Approval, driveFor: (Int) -> WorkTransfer.Drive,
                cancelled: () -> Boolean, confirmed: Boolean = true,
                preflight: (Int) -> Unit = {},
                progress: (Int, WorkTransfer.Step?, String?, Boolean) -> Unit = { _, _, _, _ -> },
                after: (Int, WorkTransfer.Inventory) -> WorkTransfer.Inventory = { _, inventory -> inventory }): Result {
        val results = mutableListOf<WorkTransfer.Result>()
        var completed = 0
        var categoryCreated = false
        fun stop(reason: String, uncertain: Boolean = false) = Result(results.toList(),reason,uncertain,completed,categoryCreated)
        if (!confirmed || cancelled()) return stop("已取消")
        try {
            require(preview(approval.plans) == approval) { "批量审核已变化" }
            // All write permissions and the complete initial inventory must be
            // checked before launching the first work, not lazily on the last.
            for ((index, plan) in approval.plans.withIndex()) {
                check(!cancelled()) { "已取消" }
                preflight(index)
                val drive = driveFor(index)
                for (step in plan.steps) drive.authorize(step)
            }
            val virtual = approval.before.rows.singleOrNull { it.id == PENDING_CATEGORY }
            var expected = if (virtual == null) approval.before else approval.before.copy(
                rows=approval.before.rows-virtual,protectedRoots=approval.before.protectedRoots-PENDING_CATEGORY)
            val rootDrive = driveFor(0)
            val rootStep = virtual?.let {
                check(it.directory && it.parent in approval.before.protectedRoots &&
                    it.id in approval.before.protectedRoots && approval.plans.any { plan -> plan.review.destination == it.id })
                WorkTransfer.Step(WorkTransfer.Kind.CREATE,"",it.parent,it.name)
            }
            rootStep?.let(rootDrive::authorize)
            check(rootDrive.read() == expected) { "批量审核后网盘已变化，请重新审核" }
            var actualRoot: String? = null
            if (rootStep != null) {
                if (cancelled()) return stop("已取消")
                rootDrive.authorize(rootStep)
                if (cancelled()) return stop("已取消")
                progress(0,rootStep,expected.path(rootStep.parent) + "/" + rootStep.name,false)
                val failure = runCatching { rootDrive.write(rootStep) }.exceptionOrNull()
                val actual = runCatching { rootDrive.read() }.getOrElse { return stop("分类目录创建未核实",true) }
                val added = (actual.rows-expected.rows).singleOrNull()
                if (added == null || added.id.isBlank() || added.id in expected.rows.map { it.id } ||
                    added.parent != rootStep.parent || added.name != rootStep.name || !added.directory ||
                    actual != expected.copy(rows=expected.rows+added,protectedRoots=expected.protectedRoots+added.id))
                    return stop("分类目录创建未核实",true)
                actualRoot = added.id
                expected = actual
                categoryCreated = true
                progress(0,rootStep,expected.path(rootStep.parent) + "/" + rootStep.name,true)
                if (failure != null) return stop("分类目录已核实，但接口报错，停止")
            }
            fun bind(id: String) = if (id == PENDING_CATEGORY) checkNotNull(actualRoot) else id
            for ((index, original) in approval.plans.withIndex()) {
                // Bind only the returned category FID, never regenerate a source or target.
                val plan = if (actualRoot == null) original else original.copy(
                    review=original.review.copy(destination=original.review.destination?.let(::bind)),
                    steps=original.steps.map { it.copy(id=bind(it.id),parent=bind(it.parent)) })

                if (cancelled()) return stop("已取消")
                progress(index,null,null,false)
                val drive = driveFor(index)
                var lastRead: WorkTransfer.Inventory? = null
                val observed = object : WorkTransfer.Drive by drive {
                    override fun read(): WorkTransfer.Inventory = drive.read().also { lastRead = it }
                }
                val result = WorkTransfer.execute(plan.copy(before=expected), observed, true,
                    telemetry = { step,path,verified -> progress(index,step,path,verified) }, cancelled = cancelled)
                results.add(result)
                if (result.issue != null || result.uncertain)
                    return stop(result.issue ?: "网盘写入结果未核实",result.uncertain)
                // No extra GET is used to adopt unexpected changes between items.
                expected = checkNotNull(lastRead)
                require(plan.review.names.all { (id,name) ->
                    val beforePath = original.before.path(id)
                    val wholeTree = original.steps.singleOrNull()?.takeIf { it.kind == WorkTransfer.Kind.TRANSFER &&
                        original.before.one(it.id).directory }?.let { original.before.path(it.id) }
                    if (wholeTree != null && beforePath.startsWith("$wholeTree/"))
                        expected.one(id).name == name && expected.path(id) == plan.finalPath + beforePath.removePrefix(wholeTree)
                    else expected.path(id) == plan.finalPath + "/" + name
                }) { "最终作品路径或文件名回读不符，请重新核对" }
                try { expected = after(index,expected) }
                catch (e: Exception) { return stop(e.message ?: "图片替换结果未核实", (e as? AfterFailure)?.uncertain ?: true) }
                completed++
            }
            return Result(results.toList(),null,false,completed,categoryCreated)
        } catch (error: Exception) {
            return stop(error.message ?: "批量审核已失效")
        }
    }
}
