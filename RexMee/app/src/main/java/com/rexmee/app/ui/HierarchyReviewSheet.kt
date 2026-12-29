package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.widget.CheckBox
import android.widget.LinearLayout
import com.rexmee.app.core.DiscoveryTitle
import com.rexmee.app.core.MovieTitleChoice
import com.rexmee.app.core.extensions.*

internal fun WorkTransfer.Action.label() = when (this) {
    WorkTransfer.Action.ORGANIZE -> "整理"
    WorkTransfer.Action.SCRAPE -> "刮削"
    WorkTransfer.Action.PUBLISH -> "上架"
    WorkTransfer.Action.RETURN -> "下架"
}

internal class HierarchyReviewSheet(private val activity: Activity, private val colors: RexMeeColors,
                                   private val posters: MovieCandidatePosterRows,
                                   private val token: String? = null) {
    private val ui = HubWidgets(activity,colors)
    // File names can change on replan. A replacement can only retain consent
    // for the same existing FID and image. Never carry it across works.
    private data class Slot(val type: String, val id: Int, val level: String,
        val season: Int?, val file: String?, val kind: String?, val replacement: String?, val url: String?)
    private val remembered = mutableMapOf<Slot,Boolean>()
    private fun slot(row: HierarchyItem, asset: HierarchyAsset) =
        Slot(row.source.type,row.option.id,asset.level,row.source.branch.takeIf { asset.level == "branch" },
            row.key.takeIf { asset.level == "leaf" },asset.kind,asset.replace?.fid,asset.url)

    private fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private fun body() = column().apply {
        val pad = activity.rexDp(12f).toInt()
        setPadding(pad,pad/2,pad,pad)
    }
    private fun CatalogOption.card(type: String) = DiscoveryTitle(id,title,original,"",year,null,poster,type)

    private fun candidate(host: LinearLayout, option: CatalogOption, src: IndexedSource,
                          language: String, chosen: MovieTitleChoice?, selected: Boolean,
                          valid: () -> Boolean, pick: (() -> Unit)? = null,
                          controls: ReviewCardControls? = null,
                          change: (MovieTitleChoice) -> Unit) {
        val title = chosen?.title ?: if (pick != null && language == "original")
            option.original.ifBlank { option.title } else option.title
        val key = chosen?.key ?: option.choices.firstOrNull { it.title == title && it.key == language }?.key
        val lookup = token.takeIf { pick != null && src.type == "movie" && option.choices.isEmpty() }
        posters.addRow(host,option.card(src.type),src.year ?: 0,valid,onClick=pick,
            initialNamingTitle=title,initialNamingLocale=key.orEmpty(),titles=option.choices.takeUnless { lookup != null },
            posterToken=lookup,
            onNamingSelected=change,selectionChecked=selected.takeIf { pick != null || controls != null },controls=controls,
            matchingSummary=option.score?.let { MatchEvidence(it,option.exact).label })
    }

    private fun notices(host: LinearLayout, skipped: List<String>) {
        for ((reason,paths) in skipped.groupBy { it.substringAfter(" · ") }) {
            host.addView(ui.auditSummary("$reason · ${paths.size} 项",FlowTone.WARNING))
            ui.addSection(host,ui.collapsible("查看文件",ui.caption(paths.joinToString("\n") {
                it.substringBefore(" · ")
            }),compact=true))
        }
    }

    fun identify(review: HierarchyReview, next: (HierarchyReview,Map<String,Int>) -> Unit) {
        val pending = review.rows.filter { it.id == null }.groupBy { it.group }
        if (pending.isEmpty() && review.rows.isNotEmpty()) return next(review,emptyMap())
        var named = review
        // A recommendation initializes the editable selection only. Never assign
        // IndexReview.id: that is an independently verified identity.
        val decisions = pending.mapValues { (_,rows) ->
            val recommended = rows.map { it.recommendedId }.distinct().singleOrNull()
            WorkSelection(recommended?.takeIf { id -> rows.all {
                it.options.singleOrNull()?.let { o -> o.id == id && o.complete && o.exact } == true
            } })
        }
        val host = body()
        val summary = FlowStatusCard(activity,colors,
            if (review.rows.isEmpty()) review.action.label() + "预览失败" else "预览审核",
            if (review.rows.isEmpty()) FlowTone.WARNING else FlowTone.PREVIEW)
        val dialog = RexMeeAlertBuilder(activity,FlowTone.PREVIEW)
            .setCustomTitle(flowHeading(activity,summary)).setView(host).setNegativeButton("取消",null)
            .apply { if (review.rows.isNotEmpty()) setPositiveButton("下一步",null) }.create()
        fun refresh() {
            val unresolved = decisions.values.count { it.id == null }
            val confirmed = review.rows.count { it.id != null || (decisions[it.group]?.id ?: 0) > 0 }
            val preselected = review.rows.count { decisions[it.group]?.preselected == true }
            val suggested = if (preselected > 0) " · 已预选 $preselected 项" else ""
            summary.updateSummary("待确认 $unresolved 部 · 已确认 ${confirmed-preselected} 项$suggested · 跳过 ${review.skipped.size + review.rows.count { decisions[it.group]?.skipped == true }} 项")
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = unresolved == 0 && confirmed > 0
        }
        for (rows in review.rows.filter { it.id != null }.groupBy { it.source.type to it.id }.values) {
            val first = rows.first()
            val option = rows.flatMap { it.options }.firstOrNull { it.id == first.id }
            if (option == null) {
                host.addView(ui.auditSummary("已核实身份 · " + first.source.query,FlowTone.PREVIEW))
            } else candidate(host,option,first.source,review.language,named.title(first.source,option.id),
                true,{ dialog.isShowing }) { choice -> named = named.titled(first.source,option.id,choice) }
        }
        for ((group,rows) in pending) {
            val decision = decisions.getValue(group)
            val section = column()
            ui.addSection(host,section)
            val src = rows.first().source
            val list = column()

            val options = rows.flatMap { it.options }.distinctBy { it.id }
            val expanded = mutableMapOf<Int,Boolean>()
            fun display() {
                list.removeAllViews()
                val picked = decision.id
                if (picked == null && options.size > 1) list.addView(ui.caption("待确认 · " + src.query))
                for (option in options) {
                    val details = ui.column()
                    val controls = ReviewCardControls(details,onSelect={
                        decision.toggle(option.id); display(); refresh()
                    },initiallyExpanded=expanded[option.id] ?: (picked == null && options.size > 1),
                        onExpandedChanged={ expanded[option.id] = it })
                    candidate(list,option,src,review.language,named.title(src,option.id),picked == option.id,
                        { dialog.isShowing },pick={ decision.toggle(option.id); display(); refresh() },controls=controls) {
                        named = named.titled(src,option.id,it)
                        // A naming choice is not an identity-selection operation.
                        refresh()
                    }
                    if (options.size > 1 || picked == null)
                        details.addView(ui.caption(rows.joinToString("\n") { it.source.file.path }))
                    details.addView(ui.action(if (picked == 0) "取消排除" else "排除此作品") {
                        decision.skip(picked != 0); display(); refresh()
                    })
                    ui.addSection(list,details)
                }
                if (options.isEmpty()) {
                    list.addView(ui.auditSummary("无匹配候选 · " + src.query,FlowTone.WARNING))
                    list.addView(ui.caption(rows.joinToString("\n") { it.source.file.path }))
                    list.addView(ui.action(if (picked == 0) "取消排除" else "排除此作品") {
                        decision.skip(picked != 0); display(); refresh()
                    })
                }
                if (picked == 0) list.addView(ui.caption("已排除 · " + src.query))
            }
            section.addView(list)
            display()

        }
        notices(host,review.skipped)
        dialog.show()
        refresh()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            if (!it.isEnabled || !dialog.isShowing) return@setOnClickListener
            val choices = pending.values.flatten().associate { row ->
                row.source.file.fid to requireNotNull(decisions.getValue(row.group).id)
            }
            dialog.dismiss()
            next(named,choices)
        }
    }

    fun show(plan: HierarchyPlan, execute: (HierarchyApproval) -> Unit, excluded: Set<String>,
             recheck: (HierarchyReview, Set<String>) -> Unit) {
        val host = body()
        val verb = plan.review.action.label()
        val selected = plan.items.filter { it.reason == null && it.key !in excluded }.mapTo(mutableSetOf()) { it.key }
        val supplies = mutableSetOf<String>()
        val category = ui.caption("")
        host.addView(category)
        val summary = FlowStatusCard(activity,colors,verb + "审核",FlowTone.PREVIEW)
        val failure = ui.auditSummary("",FlowTone.WARNING)
        host.addView(failure)
        val dialog = RexMeeAlertBuilder(activity,FlowTone.PREVIEW)
            .setCustomTitle(flowHeading(activity,summary)).setView(host)
            .setNegativeButton("取消",null).setPositiveButton("确认$verb",null).create()
        var approval: HierarchyApproval? = null
        var replan = false
        val information = HierarchyInformation(plan.items,emptyList())
        val available = mutableListOf<Pair<CheckBox,Set<String>>>()
        val boxes = mutableMapOf<String,CheckBox>()
        val workControls = mutableListOf<Pair<ReviewCardControls,Set<String>>>()
        val all = CheckBox(activity).trailingChoice(colors).apply { text = "全选" }
        val selectable = plan.items.count { it.reason == null }
        var updating = false
        fun refresh() {
            if (updating) return
            all.isChecked = selected.size == selectable && selectable > 0
            workControls.forEach { (control,keys) -> control.refresh(workChoice(keys,selected)) }
            for ((choice,owners) in available) choice.isEnabled = owners.any { it in selected }
            val result = runCatching { HierarchyApproval.freeze(plan,selected,supplies) }
            approval = result.getOrNull()?.takeIf { it.steps.isNotEmpty() }
            val steps = approval?.steps.orEmpty()
            summary.updateSummary("已选 ${selected.size} 项 · ${steps.size} 步 · 跳过 ${plan.skipped.size + plan.items.size - selected.size} 项")
            val current = HierarchyInformation(plan.items,steps)
            information.refresh(current,selected,result.isSuccess)
            category.text = current.category()
            category.visibility = if (category.text.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
            val problem = result.exceptionOrNull()
            failure.text = if (problem == null) "" else problem.message?.takeIf { it.isNotBlank() }
                ?: "执行计划无法核实，请重新审核"
            failure.visibility = if (problem == null) android.view.View.GONE else android.view.View.VISIBLE
            if (problem == null && steps.isEmpty() && selected.isNotEmpty()) {
                failure.text = "已到位，无需写入"
                failure.visibility = android.view.View.VISIBLE
            }
            replan = result.exceptionOrNull() is SelectionReviewNeeded
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
                text = if (replan) "按所选重新审核" else "确认$verb"
                isEnabled = selected.isNotEmpty() && (approval != null || replan)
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
        if (selectable > 1) {
            all.setOnClickListener {
                updating = true
                boxes.values.forEach { it.isChecked = all.isChecked }
                updating = false
                refresh()
            }
            ui.group(host,listOf(all),GroupRole.CHOICE)
        }
        information.render(ui,host,
            candidate = { _,_ -> },
            compound = { work,rows,details ->
                val first = rows.first()
                val option = first.option
                val keys = rows.filter { it.reason == null }.mapTo(linkedSetOf()) { it.key }
                val controls = ReviewCardControls(details,onSelect={
                    updating = true
                    toggleWork(keys,selected)
                    keys.forEach { key -> boxes[key]?.isChecked = key in selected }
                    updating = false
                    refresh()
                },enabled=keys.isNotEmpty())
                workControls.add(controls to keys)
                candidate(work,option,first.source,plan.review.language,plan.review.title(first.source,option.id),
                    keys.any { it in selected },{ dialog.isShowing },controls=controls) { title ->
                    if (title != plan.review.title(first.source,option.id)) {
                        approval = null
                        dialog.dismiss()
                        val unchecked = plan.items.filter { it.reason == null && it.key !in selected }
                            .mapTo(mutableSetOf()) { it.key }
                        val review = plan.review.copy(
                            rows=plan.review.rows.filter { row -> plan.items.any { it.key == row.source.file.fid } },
                            skipped=plan.skipped).titled(first.source,option.id,title)
                        recheck(review,unchecked)
                    }
                }
            },
            select = { row ->
                choice("",row.key in selected) {
                    if (it) selected.add(row.key) else selected.remove(row.key)
                }.apply {
                    contentDescription = "选择 " + row.name.filename
                    isEnabled = row.reason == null; if (isEnabled) boxes[row.key] = this
                }
            },
            toggle = { asset ->
                owners[asset.paths]?.let { keys ->
                    val replace = asset.replace != null
                    val slot = slot(plan.items.first { it.key == keys.first() },asset)
                    val checked = remembered[slot] ?: !replace
                    if (checked) supplies.addAll(asset.paths)
                    choice("",checked) {
                        remembered[slot] = it
                        if (it) supplies.addAll(asset.paths) else supplies.removeAll(asset.paths.toSet())
                    }.apply {
                        contentDescription = (if (replace) "同名替换" else "补齐") + " · " + asset.paths.joinToString("、")
                        available.add(this to keys.toSet())
                    }
                }
            })
        notices(host,plan.skipped)
        dialog.show()
        refresh()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (!it.isEnabled || !dialog.isShowing) return@setOnClickListener
            if (replan) {
                dialog.dismiss()
                recheck(plan.restrictTo(selected),emptySet())
                return@setOnClickListener
            }
            val frozen = approval ?: return@setOnClickListener
            dialog.dismiss()
            execute(frozen)
        }
    }
}
