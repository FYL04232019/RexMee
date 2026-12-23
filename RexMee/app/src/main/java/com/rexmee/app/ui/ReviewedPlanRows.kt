package com.rexmee.app.ui

import android.view.View
import android.widget.LinearLayout
import com.rexmee.app.core.extensions.WorkApproval
import com.rexmee.app.core.extensions.WorkBatchTransfer
import com.rexmee.app.core.extensions.WorkTransfer.Kind

/** Presentation of the frozen plan only: never reconstruct a plan from labels or issue I/O. */
internal fun HubWidgets.showReviewedPlan(host: LinearLayout, approval: WorkApproval?) {
    host.removeAllViews()
    val role = GroupRole.PLAN
    fun single(vararg rows: View) = group(host, rows.toList(), role)
    if (approval == null) {
        single(field("执行计划", "未核实", role))
        return
    }
    host.colorScope("review:" + approval.source.fid)
    val plan = approval.plan
    val entries = plan.before.rows.associateBy { it.id }.toMutableMap()
    fun path(id: String): String {
        if (id.isEmpty()) return "/"
        val parts = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        var cursor = id
        while (cursor.isNotEmpty()) {
            val entry = entries[cursor] ?: return "未核实"
            if (!seen.add(cursor)) return "未核实"
            parts.add(entry.name)
            cursor = entry.parent
        }
        return parts.asReversed().joinToString("/", "/")
    }
    if (plan.review.destination == WorkBatchTransfer.PENDING_MOVIES)
        single(field("创建缺失分类目录", "/Media/Movies（本次仅一次）", role))
    val pendingRows = mutableListOf<View>()
    var pendingKind: Kind? = null
    fun flush() {
        group(host, pendingRows.toList(), role)
        pendingRows.clear()
    }
    for ((index, step) in plan.steps.withIndex()) {
        if (pendingKind != step.kind || step.kind == Kind.RENAME) flush()
        pendingKind = step.kind
        val old = entries[step.id]
        val target = path(step.parent)
        val label = when (step.kind) {
            Kind.CREATE -> "创建作品目录"
            Kind.MOVE -> "归入作品夹"
            Kind.RENAME -> if (old?.directory == true) "目录重命名" else
                if (step.id == plan.review.video) "正片重命名" else "文件重命名"
            Kind.SUPPLY -> "补齐"
            Kind.TRANSFER -> "整夹移动"
        }
        val rows = mutableListOf<View>()
        val stepKey = "plan:" + step.kind.name + ":" + step.id + ":" + step.parent
        val title = field(label, step.name, role).apply { colorKey("$stepKey:title"); tag = "review_step_$index" }
        if (step.kind == Kind.RENAME) {
            rows.add(groupText(label, role, 16f, true).apply {
                colorKey("$stepKey:heading")
                val h = context.rexDp(12f).toInt()
                val v = context.rexDp(8f).toInt()
                setPadding(h, v, h, v)
            })
            rows.add(field("原名称", old?.name ?: "未核实", role).apply { colorKey("$stepKey:original") })
            rows.add(field("新名称", step.name, role).apply { colorKey("$stepKey:final"); tag = "review_step_$index" })
        } else rows.add(title)
        if (step.kind != Kind.RENAME && step.kind != Kind.SUPPLY) rows.add(field("目标目录", target, role).apply { colorKey("$stepKey:target") })
        pendingRows.addAll(rows)
        // Keep a display-only view of the names and parents of preceding steps,
        // so the following step's target follows the exact reviewed sequence.
        when (step.kind) {
            Kind.CREATE -> entries[step.id] = com.rexmee.app.core.extensions.WorkTransfer.Entry(
                step.id, step.parent, step.name, directory = true)
            Kind.MOVE, Kind.RENAME, Kind.TRANSFER -> if (old != null)
                entries[step.id] = old.copy(parent = step.parent, name = step.name)
            Kind.SUPPLY -> Unit
        }
    }
    flush()
    if (plan.steps.isEmpty() && approval.artwork.isEmpty())
        single(field("执行计划", "已到位，无需写入", role))
    group(host, approval.artwork.map { field("已选同名图片替换", it.name, role) }, role)
    group(host, approval.missingAssets.map { field("待补全", it, role) }, role)
    group(host, plan.review.names.entries.map { (id, name) -> field("最终文件", name, role).apply { colorKey("plan-final:$id"); tag = "review_final_file" } }, role)
    group(host, plan.retained.filter { it.id != WorkBatchTransfer.PENDING_MOVIES }.map {
        field("原位保留", it.name, role).apply { colorKey("plan-retained:" + it.id) }
    }, role)
}
