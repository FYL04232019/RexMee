package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.widget.CheckBox
import android.widget.LinearLayout
import com.rexmee.app.core.extensions.*

/** Renders structured provider results using the same target, file, parameter,
 * selection and status components as the rest of the workbench. */
internal class HierarchyReviewSheet(private val activity: Activity, private val colors: RexMeeColors) {
    private val ui = HubWidgets(activity,colors)
    private fun body() = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        val pad = activity.rexDp(12f).toInt()
        setPadding(pad,pad/2,pad,pad)
    }
    fun identify(review: HierarchyReview, next: (Map<String,Int>) -> Unit) {
        val pending = review.rows.filter { it.id == null }.groupBy { it.source.query to it.source.year }
        if (pending.isEmpty() && review.rows.isNotEmpty()) return next(emptyMap())
        val choices = mutableMapOf<String,Int>()
        val body = body()
        for ((hint,rows) in pending) {
            val options = rows.first().options
            val choice = ui.text("选择作品",15f,true)
            val labels = options.map { "${it.title} (${it.year}) · TMDB ${it.id}" } + "跳过"
            choice.setOnClickListener {
                RexMeeDialogs.options(activity,hint.first,labels.toTypedArray(),
                    options.indexOfFirst { it.id == choices[rows.first().source.file.fid] }.takeIf { it >= 0 }) { i ->
                    for (row in rows) {
                        val key = row.source.file.fid
                        if (i in options.indices) choices[key] = options[i].id else choices.remove(key)
                    }
                    choice.text = labels[i]
                }
            }
            body.addView(ui.subheading(hint.first))
            ui.group(body,listOf(choice) + rows.map { ui.caption(it.source.file.path) },GroupRole.CHOICE)
        }
        review.skipped.forEach { body.addView(ui.caption(it)) }
        val dialog = RexMeeAlertBuilder(activity,FlowTone.PREVIEW)
            .setCustomTitle(flowHeading(activity,"预览审核",FlowTone.PREVIEW,
                "待审核 ${review.rows.size} 项 · 跳过 ${review.skipped.size} 项"))
            .setView(body).setNegativeButton("取消",null)
        if (review.rows.isNotEmpty()) dialog.setPositiveButton("下一步") { _,_ -> next(choices.toMap()) }
        dialog.show()
    }
    fun show(plan: HierarchyPlan, execute: (HierarchyApproval) -> Unit, recheck: (HierarchyReview) -> Unit) {
        val body = body()
        val selected = plan.items.filter { it.reason == null }.mapTo(mutableSetOf()) { it.key }
        val supplies = mutableSetOf<String>()
        val seen = mutableSetOf<List<String>>()
        val summary = FlowStatusCard(activity,RexMeeDialogs.palette(activity),"整理与刮削审核",FlowTone.PREVIEW)
        val info = ui.caption("")
        val dialog = RexMeeAlertBuilder(activity,FlowTone.PREVIEW)
            .setCustomTitle(flowHeading(activity,summary)).setView(body)
            .setNegativeButton("取消",null).setPositiveButton("确认整理",null).create()
        var approval: HierarchyApproval? = null
        var replan = false
        val available = mutableListOf<Pair<CheckBox,Set<String>>>()
        fun refresh() {
            for ((choice,owners) in available) choice.isEnabled = owners.any { it in selected }
            val result = runCatching { HierarchyApproval.freeze(plan,selected,supplies) }
            approval = result.getOrNull()
            val steps = approval?.steps.orEmpty()
            summary.updateSummary("已选 ${selected.size} 项 · ${steps.size} 步 · 跳过 ${plan.skipped.size + plan.items.size - selected.size} 项")
            info.text = result.exceptionOrNull()?.message ?: steps.joinToString("\n") {
                val label = when (it.kind) {
                    WorkTransfer.Kind.CREATE -> "创建目录"
                    WorkTransfer.Kind.RENAME -> "改名"
                    WorkTransfer.Kind.MOVE -> "移入"
                    WorkTransfer.Kind.SUPPLY -> "补齐"
                    WorkTransfer.Kind.TRANSFER -> error("不支持的操作")
                }
                "$label · ${it.target}"
            }.ifBlank { "已到位，无需写入" }
            replan = result.exceptionOrNull() is SelectionReviewNeeded
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
                text = if (replan) "按所选重新审核" else "确认整理"
                isEnabled = approval != null || replan
            }
        }
        fun choice(label: String, checked: Boolean, change: (Boolean) -> Unit) =
            CheckBox(activity).trailingChoice(colors).apply {
                text = label
                minimumHeight = activity.rexDp(48f).toInt()
                isChecked = checked
                setOnCheckedChangeListener { _,value -> change(value); refresh() }
            }
        val owners = plan.items.filter { it.reason == null }.flatMap { row -> row.assets.map { it.paths to row.key } }
            .groupBy({ it.first },{ it.second })
        for ((work,rows) in plan.items.groupBy { it.name.work }) {
            body.addView(ui.subheading(work))
            for (row in rows) {
                val file = row.source.file
                val group = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    colorScope("cloud:" + file.fid)
                }
                val control = choice(row.name.index,row.key in selected) {
                    if (it) selected.add(row.key) else selected.remove(row.key)
                }
                control.isEnabled = row.reason == null
                ui.group(group,listOf(control),GroupRole.CHOICE)
                row.reason?.let { group.addView(ui.auditSummary(it,FlowTone.WARNING)) }
                ui.businessDirectory(group,row.directory,file.path.substringBeforeLast('/'),
                    if (row.reason != null) "冲突" else if (row.directory == file.path.substringBeforeLast('/')) "原位" else "整理")
                ui.businessFile(group,row.name.filename,file.name,
                    if (file.name == row.name.filename) "保留名称" else "改名",fullPath=row.target)
                ui.businessParameters(group,row.name.shared.reviewParameters)
                ui.businessAssets(group,row.members.drop(1).map {
                    BusinessAssetRow("配套",it.target.substringAfterLast('/'),"随正片",original=it.file.name)
                } + row.existing.map { BusinessAssetRow("已有",it,"保留") })
                if (row.reason == null) for (asset in row.assets) {
                    if (!seen.add(asset.paths)) continue
                    val paths = asset.paths.joinToString("\n")
                    if (!asset.available) group.addView(ui.caption("缺少来源 · $paths"))
                    else {
                        supplies.addAll(asset.paths)
                        val toggle = choice("补齐 · $paths",true) {
                            if (it) supplies.addAll(asset.paths) else supplies.removeAll(asset.paths.toSet())
                        }
                        available.add(toggle to owners.getValue(asset.paths).toSet())
                        ui.group(group,listOf(toggle),GroupRole.CHOICE)
                    }
                }
                ui.addSection(body,group)
            }
        }
        plan.skipped.forEach { body.addView(ui.caption(it)) }
        ui.addSection(body,ui.collapsible("操作明细",info,compact=true))
        dialog.show()
        refresh()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (replan) {
                dialog.dismiss()
                recheck(plan.restrictTo(selected))
                return@setOnClickListener
            }
            val frozen = approval ?: return@setOnClickListener
            dialog.dismiss()
            execute(frozen)
        }
    }
}
