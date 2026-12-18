package com.rexmee.app.core.extensions

/** Preparation for a single batch approval: compose only existing WorkTransfer plans
 * from a coherent union of their operation scopes. Never reclassify ownership or
 * generate names after a preceding item changes the directory. The caller must
 * establish the authenticated WorkSession approvals, provide the same union read
 * throughout execution and display every plan before invoking execute().
 * Not connected to the production entry until differing legacy behaviors are resolved.
 */
internal object WorkBatchTransfer {
    data class Approval(val before: WorkTransfer.Inventory, val plans: List<WorkTransfer.Plan>)
    data class Result(val items: List<WorkTransfer.Result>, val issue: String?, val uncertain: Boolean)

    /** Structural composition only: the work rules and conflict provider still own
     * the individual plans. No network access or mutation occurs here. */
    fun preview(plans: List<WorkTransfer.Plan>): Approval {
        require(plans.size > 1) { "需审核多部作品" }
        val before = plans.first().before
        require(before.complete && plans.all { it.before == before &&
            it.review.action == WorkTransfer.Action.ORGANIZE }) { "需使用同一完整批量审核快照" }
        val owned = mutableSetOf<String>()
        val paths = mutableListOf<String>()
        for (plan in plans) {
            require(plan.review.video in plan.review.names && plan.review.names.keys.all { owned.add(it) }) {
                "批量作品或配套文件重复归属"
            }
            require(plan.steps.none { it.kind == WorkTransfer.Kind.TRANSFER }) { "批量仅限原地整理" }
            val path = plan.finalPath.lowercase(java.util.Locale.ROOT)
            require(paths.none { it == path || it.startsWith("$path/") || path.startsWith("$it/") }) {
                "批量作品目标目录冲突：" + plan.finalPath
            }
            paths.add(path)
        }
        // A reused folder may never be renamed around some other plan's source
        // or target. Shared source folders can still contribute individually owned
        // files to separate new work folders in their frozen review order.
        for (plan in plans) for (step in plan.steps) {
            if (step.kind != WorkTransfer.Kind.RENAME || !before.one(step.id).directory) continue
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
                cancelled: () -> Boolean): Result {
        val results = mutableListOf<WorkTransfer.Result>()
        fun stop(reason: String, uncertain: Boolean = false) = Result(results.toList(),reason,uncertain)
        if (!confirmed || cancelled()) return stop("已取消")
        try {
            require(preview(approval.plans) == approval) { "批量审核已变化" }
            // All write permissions and the complete initial inventory must be
            // checked before launching the first work, not lazily on the last.
            for (plan in approval.plans) for (step in plan.steps) {
                check(!cancelled()) { "已取消" }
                drive.authorize(step)
            }
            check(drive.read() == approval.before) { "批量审核后网盘已变化，请重新审核" }
            var expected = approval.before
            for (plan in approval.plans) {
                if (cancelled()) return stop("已取消")
                var lastRead: WorkTransfer.Inventory? = null
                val observed = object : WorkTransfer.Drive by drive {
                    override fun read(): WorkTransfer.Inventory = drive.read().also { lastRead = it }
                }
                val result = WorkTransfer.execute(plan.copy(before=expected), observed, true, cancelled)
                results.add(result)
                if (result.issue != null || result.uncertain)
                    return stop(result.issue ?: "网盘写入结果未核实",result.uncertain)
                // No extra GET is used to adopt unexpected changes between items.
                expected = checkNotNull(lastRead)
            }
            return Result(results.toList(),null,false)
        } catch (error: Exception) {
            return stop(error.message ?: "批量审核已失效")
        }
    }
}
