package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.widget.CheckBox
import android.widget.LinearLayout
import com.rexmee.app.core.DiscoveryTitle
import com.rexmee.app.core.extensions.*

internal fun WorkTransfer.Action.label() = when (this) {
    WorkTransfer.Action.ORGANIZE -> "整理"
    WorkTransfer.Action.SCRAPE -> "刮削"
    WorkTransfer.Action.PUBLISH -> "上架"
    WorkTransfer.Action.RETURN -> "下架"
}

internal class HierarchyReviewSheet(private val activity: Activity, private val colors: RexMeeColors,
                                   private val posters: MovieCandidatePosterRows) {
    private val ui = HubWidgets(activity,colors)
    private fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private fun body() = column().apply {
        val pad = activity.rexDp(12f).toInt()
        setPadding(pad,pad/2,pad,pad)
    }
    private fun CatalogOption.card() = DiscoveryTitle(id,title,original,"",year,null,poster,"tv")

    private fun notices(host: LinearLayout, skipped: List<String>) {
        for ((reason,paths) in skipped.groupBy { it.substringAfter(" · ") }) {
            host.addView(ui.auditSummary("$reason · ${paths.size} 项",FlowTone.WARNING))
            ui.addSection(host,ui.collapsible("查看文件",ui.caption(paths.joinToString("\n") {
                it.substringBefore(" · ")
            }),compact=true))
        }
    }

    fun identify(review: HierarchyReview, next: (Map<String,Int>) -> Unit) {
        val pending = review.rows.filter { it.id == null }.groupBy { it.group }
        if (pending.isEmpty() && review.rows.isNotEmpty()) return next(emptyMap())
        val choices = mutableMapOf<String,Int>()
        val host = body()
        val summary = FlowStatusCard(activity,colors,
            if (review.rows.isEmpty()) review.action.label() + "预览失败" else "预览审核",
            if (review.rows.isEmpty()) FlowTone.WARNING else FlowTone.PREVIEW)
        val dialog = RexMeeAlertBuilder(activity,FlowTone.PREVIEW)
            .setCustomTitle(flowHeading(activity,summary)).setView(host).setNegativeButton("取消",null)
            .apply { if (pending.isNotEmpty()) setPositiveButton("下一步",null) }.create()
        fun refresh() {
            val unresolved = pending.values.count { it.first().source.file.fid !in choices }
            val confirmed = review.rows.count { it.id != null || (choices[it.source.file.fid] ?: 0) > 0 }
            summary.updateSummary("待确认 $unresolved 部 · 已确认 $confirmed 项 · 跳过 ${review.skipped.size + choices.count { it.value == 0 }} 项")
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = unresolved == 0 && confirmed > 0
        }
        for (rows in pending.values) {
            val src = rows.first().source
            val list = column()
            host.addView(ui.subheading("${src.query} · ${rows.size} 项"))
            val options = rows.flatMap { it.options }.distinctBy { it.id }
            host.addView(ui.caption(if (options.size > 1) "有多个候选，请核对作品" else "请核对作品名称与身份"))
            fun display() {
                list.removeAllViews()
                val picked = choices[src.file.fid]
                for (option in options) posters.addRow(list,option.card(),src.year ?: option.year.toIntOrNull() ?: 0,
                    { dialog.isShowing },onClick={
                        rows.forEach { choices[it.source.file.fid] = option.id }
                        display()
                        refresh()
                    },selectionChecked=picked == option.id)
                val skip = CheckBox(activity).trailingChoice(colors).apply {
                    text = "跳过此作品"
                    isChecked = picked == 0
                    setOnClickListener {
                        for (row in rows) if (isChecked) choices[row.source.file.fid] = 0
                            else choices.remove(row.source.file.fid)
                        display()
                        refresh()
                    }
                }
                ui.group(list,listOf(skip),GroupRole.CHOICE)
            }
            host.addView(list)
            display()
            ui.addSection(host,ui.collapsible("原始文件",ui.caption(rows.groupBy {
                it.source.file.path.substringBeforeLast('/')
            }.entries.joinToString("\n") { (path,files) ->
                path + "\n" + files.joinToString("\n") { it.source.file.name }
            }),compact=true))
        }
        notices(host,review.skipped)
        dialog.show()
        refresh()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            dialog.dismiss()
            next(choices.toMap())
        }
    }

    fun show(plan: HierarchyPlan, execute: (HierarchyApproval) -> Unit, recheck: (HierarchyReview) -> Unit) {
        val host = body()
        val verb = plan.review.action.label()
        val selected = plan.items.filter { it.reason == null }.mapTo(mutableSetOf()) { it.key }
        val supplies = mutableSetOf<String>()
        val seen = mutableSetOf<List<String>>()
        val retained = mutableSetOf<String>()
        val summary = FlowStatusCard(activity,colors,verb + "审核",FlowTone.PREVIEW)
        val info = ui.caption("")
        val dialog = RexMeeAlertBuilder(activity,FlowTone.PREVIEW)
            .setCustomTitle(flowHeading(activity,summary)).setView(host)
            .setNegativeButton("取消",null).setPositiveButton("确认$verb",null).create()
        var approval: HierarchyApproval? = null
        var replan = false
        val available = mutableListOf<Pair<CheckBox,Set<String>>>()
        fun refresh() {
            for ((choice,owners) in available) choice.isEnabled = owners.any { it in selected }
            val result = runCatching { HierarchyApproval.freeze(plan,selected,supplies) }
            approval = result.getOrNull()?.takeIf { it.steps.isNotEmpty() }
            val steps = approval?.steps.orEmpty()
            summary.updateSummary("已选 ${selected.size} 项 · ${steps.size} 步 · 跳过 ${plan.skipped.size + plan.items.size - selected.size} 项")
            info.text = result.exceptionOrNull()?.message ?: steps.groupBy { it.parent }.entries.joinToString("\n") { (path,ops) ->
                path + "\n" + ops.joinToString("\n") {
                    val label = when (it.kind) {
                        WorkTransfer.Kind.CREATE -> "创建目录"
                        WorkTransfer.Kind.RENAME -> "改名"
                        WorkTransfer.Kind.MOVE -> "移入"
                        WorkTransfer.Kind.SUPPLY -> if (it.asset?.replace != null) "同名替换" else "补齐"
                        WorkTransfer.Kind.TRANSFER -> "整夹移动"
                    }
                    "$label · ${it.name}"
                }
            }.ifBlank { "已到位，无需写入" }
            replan = result.exceptionOrNull() is SelectionReviewNeeded
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
                text = if (replan) "按所选重新审核" else "确认$verb"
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
        fun assets(parent: LinearLayout, rows: List<HierarchyItem>, level: String) {
            val data = rows.filter { it.reason == null }.flatMap { it.assets }
                .filter { it.level == level && seen.add(it.paths) }
            val labels = data.map { asset ->
                val paths = asset.paths.joinToString("、") { it.substringAfterLast('/') }
                if (!asset.available) ui.caption("缺少来源 · $paths")
                else {
                    val replace = asset.replace != null
                    if (!replace) supplies.addAll(asset.paths)
                    val label = if (replace) "同名替换" else "补齐"
                    val toggle = choice("$label · $paths",!replace) {
                        if (it) supplies.addAll(asset.paths) else supplies.removeAll(asset.paths.toSet())
                    }
                    available.add(toggle to owners.getValue(asset.paths).toSet())
                    toggle
                }
            }
            if (labels.isNotEmpty()) ui.group(parent,listOf(ui.businessActionRow("刮削资料",null,"",GroupRole.ASSET,true)) +
                labels,GroupRole.ASSET)
        }
        for ((_,rows) in plan.items.groupBy { it.name.shared.metadataId }) {
            val work = column()
            val first = rows.first()
            first.option.let {
                posters.addRow(work,it.card(),first.name.year,{ dialog.isShowing },selectionChecked=true)
            }
            for ((path,group) in rows.groupBy { it.workPath }) {
                ui.businessDirectory(work,path,group.first().source.container?.path,verb)
                assets(work,group,"work")
                for ((_,season) in group.groupBy { it.source.branch to it.directory }) {
                    val branch = column()
                    val head = season.first()
                    if (head.directory != path) ui.businessDirectory(branch,head.directory,
                        head.source.file.path.substringBeforeLast('/'),verb)
                    assets(branch,season,"branch")
                    for (row in season) {
                        val file = row.source.file
                        val control = choice(row.name.index,row.key in selected) {
                            if (it) selected.add(row.key) else selected.remove(row.key)
                        }
                        control.isEnabled = row.reason == null
                        ui.group(branch,listOf(control),GroupRole.CHOICE)
                        row.reason?.let { branch.addView(ui.auditSummary(it,FlowTone.WARNING)) }
                        val member = column().apply { colorScope("cloud:" + file.fid) }
                        ui.businessFile(member,row.name.filename,file.name,
                            if (file.name == row.name.filename) "保留名称" else "改名",fullPath=row.target)
                        ui.businessParameters(member,row.name.shared.reviewParameters)
                        ui.businessAssets(member,(row.members.drop(1) + row.sharedMembers).filter {
                            retained.add(it.file.fid)
                        }.map { BusinessAssetRow("配套",it.target.substringAfterLast('/'),"随正片",original=it.file.name) } +
                            row.existing.filter { retained.add(it) }.map { BusinessAssetRow("已有",it.substringAfterLast('/'),"保留") })
                        assets(member,listOf(row),"leaf")
                        ui.addSection(member,ui.collapsible("原始路径",ui.caption(file.path),compact=true))
                        ui.addSection(branch,ui.collapsible(row.name.filename,member,season.size == 1,compact=true))
                    }
                    ui.addSection(work,ui.collapsible(head.name.branch + " · ${season.size} 项",branch,true))
                }
            }
            ui.addSection(host,work)
        }
        notices(host,plan.skipped)
        ui.addSection(host,ui.collapsible("操作明细",info,compact=true))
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
