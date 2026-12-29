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
                                   private val posters: MovieCandidatePosterRows) {
    private val ui = HubWidgets(activity,colors)
    private fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private fun body() = column().apply {
        val pad = activity.rexDp(12f).toInt()
        setPadding(pad,pad/2,pad,pad)
    }
    private fun CatalogOption.card(type: String) = DiscoveryTitle(id,title,original,"",year,null,poster,type)

    private fun candidate(host: LinearLayout, option: CatalogOption, src: IndexedSource,
                          language: String, chosen: MovieTitleChoice?, selected: Boolean,
                          valid: () -> Boolean, pick: (() -> Unit)? = null,
                          change: (MovieTitleChoice) -> Unit) {
        val title = chosen?.title ?: if (language == "original") option.original else option.title
        val key = option.choices.firstOrNull { it.title == title && it.key == (chosen?.key ?: language) }?.key
        posters.addRow(host,option.card(src.type),src.year ?: 0,valid,onClick=pick,
            initialNamingTitle=title,initialNamingLocale=key.orEmpty(),titles=option.choices,
            onNamingSelected=change,selectionChecked=selected,
            matchingSummary=option.score?.let { "匹配评分：" + it + if (option.exact) " · 精确匹配" else "" })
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
        val choices = mutableMapOf<String,Int>()
        val recommendations = mutableSetOf<String>()
        for (rows in pending.values) {
            val recommended = rows.map { it.recommendedId }.distinct().singleOrNull()
            if (recommended != null && rows.all { row -> row.options.singleOrNull()?.id == recommended })
                rows.forEach {
                    choices[it.source.file.fid] = recommended
                    recommendations.add(it.source.file.fid)
                }
        }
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
            val preselected = recommendations.size
            val suggested = if (preselected > 0) " · 已预选 $preselected 项" else ""
            summary.updateSummary("待确认 $unresolved 部 · 已确认 ${confirmed-preselected} 项$suggested · 跳过 ${review.skipped.size + choices.count { it.value == 0 }} 项")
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
                for (option in options) {
                    fun select() {
                        rows.forEach {
                            choices[it.source.file.fid] = option.id
                            recommendations.remove(it.source.file.fid)
                        }
                        display()
                        refresh()
                    }
                    candidate(list,option,src,review.language,named.title(src,option.id),picked == option.id,
                        { dialog.isShowing },::select) {
                        named = named.titled(src,option.id,it)
                        select()
                    }
                }
                val skip = CheckBox(activity).trailingChoice(colors).apply {
                    text = "跳过此作品"
                    isChecked = picked == 0
                    setOnClickListener {
                        for (row in rows) {
                            recommendations.remove(row.source.file.fid)
                            if (isChecked) choices[row.source.file.fid] = 0
                            else choices.remove(row.source.file.fid)
                        }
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
            next(named,choices.toMap())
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
        val info = ui.caption("")
        val dialog = RexMeeAlertBuilder(activity,FlowTone.PREVIEW)
            .setCustomTitle(flowHeading(activity,summary)).setView(host)
            .setNegativeButton("取消",null).setPositiveButton("确认$verb",null).create()
        var approval: HierarchyApproval? = null
        var replan = false
        val information = HierarchyInformation(plan.items,emptyList())
        val available = mutableListOf<Pair<CheckBox,Set<String>>>()
        val boxes = mutableListOf<CheckBox>()
        val all = CheckBox(activity).trailingChoice(colors).apply { text = "全选" }
        val selectable = plan.items.count { it.reason == null }
        var updating = false
        fun refresh() {
            if (updating) return
            all.isChecked = selected.size == selectable && selectable > 0
            for ((choice,owners) in available) choice.isEnabled = owners.any { it in selected }
            val result = runCatching { HierarchyApproval.freeze(plan,selected,supplies) }
            approval = result.getOrNull()?.takeIf { it.steps.isNotEmpty() }
            val steps = approval?.steps.orEmpty()
            summary.updateSummary("已选 ${selected.size} 项 · ${steps.size} 步 · 跳过 ${plan.skipped.size + plan.items.size - selected.size} 项")
            val current = HierarchyInformation(plan.items,steps)
            information.refresh(current,selected,result.isSuccess)
            category.text = current.category()
            category.visibility = if (category.text.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
            info.text = result.exceptionOrNull()?.message ?: steps.filter { step ->
                step.kind != WorkTransfer.Kind.CREATE && step.kind != WorkTransfer.Kind.SUPPLY
            }.groupBy { it.parent }.entries.joinToString("\n") { (path,ops) ->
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
            }.ifBlank { if (steps.isEmpty()) "已到位，无需写入" else "仅目录与资料操作" }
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
        if (selectable > 1) {
            all.setOnClickListener {
                updating = true
                boxes.forEach { it.isChecked = all.isChecked }
                updating = false
                refresh()
            }
            ui.group(host,listOf(all),GroupRole.CHOICE)
        }
        information.render(ui,host,
            candidate = { work,first ->
                val option = first.option
                candidate(work,option,first.source,plan.review.language,plan.review.title(first.source,option.id),
                    true,{ dialog.isShowing }) { title ->
                    if (title.title != first.name.title) {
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
                choice(row.name.index,row.key in selected) {
                    if (it) selected.add(row.key) else selected.remove(row.key)
                }.apply { isEnabled = row.reason == null; if (isEnabled) boxes.add(this) }
            },
            toggle = { asset ->
                owners[asset.paths]?.let { keys ->
                    val replace = asset.replace != null
                    if (!replace) supplies.addAll(asset.paths)
                    choice("",!replace) {
                        if (it) supplies.addAll(asset.paths) else supplies.removeAll(asset.paths.toSet())
                    }.apply {
                        contentDescription = (if (replace) "同名替换" else "补齐") + " · " + asset.paths.joinToString("、")
                        available.add(this to keys.toSet())
                    }
                }
            })
        notices(host,plan.skipped)
        ui.addSection(host,ui.collapsible("操作明细",info,compact=true))
        dialog.show()
        refresh()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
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
