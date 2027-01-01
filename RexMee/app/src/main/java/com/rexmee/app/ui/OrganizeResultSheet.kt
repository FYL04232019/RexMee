package com.rexmee.app.ui

import android.app.Activity
import com.rexmee.app.core.DiscoveryTitle
import android.widget.LinearLayout
import com.rexmee.app.core.MediaAutoOutcome
import com.rexmee.app.core.extensions.OrganizeCompletion

/** Verified work results rendered through the shared information rows. */
internal object OrganizeResultSheet {
    fun show(activity: Activity, outcome: MediaAutoOutcome, requested: Int, verb: String = "整理",
             onRecheck: (() -> Unit)? = null, onDismiss: () -> Unit) {
        val colors = RexMeeDialogs.palette(activity)
        val ui = HubWidgets(activity, colors)
        val posters = MovieCandidatePosterRows(activity,ui)
        val completion = outcome.organizeCompletion
        val works = completion?.works.orEmpty()
        val unresolved = outcome.uncertain || outcome.stopped || works.isEmpty() ||
            completion?.needsAttention == true || outcome.finished != requested
        val tone = when {
            outcome.uncertain -> FlowTone.WARNING
            outcome.stopped || works.isEmpty() || outcome.finished != requested ->
                if (outcome.writes > 0 || outcome.finished > 0) FlowTone.WARNING else FlowTone.ERROR
            unresolved -> FlowTone.WARNING
            else -> FlowTone.DONE
        }
        val title = when {
            works.isEmpty() || outcome.uncertain && outcome.writes == 0 -> "${verb}结果未核实"
            outcome.stopped || outcome.uncertain || outcome.finished != requested -> "${verb}未完成"
            unresolved -> "${verb}完成 · 部分待补全"
            else -> "${verb}完成"
        }
        val grouped = completion?.hierarchy?.let { report ->
            report.items.groupBy { it.source.type to it.option.id }
        }
        val unit = if (grouped == null) completion?.unitLabel ?: "部电影" else when (grouped.keys.map { it.first }.distinct().singleOrNull()) {
            "movie" -> "部电影"
            "tv" -> "部剧集"
            else -> "部作品"
        }
        val total = grouped?.size ?: requested
        val finished = grouped?.values?.count { rows -> rows.all(requireNotNull(completion?.hierarchy)::complete) } ?: outcome.finished
        val updates = completion?.hierarchy?.updatedObjects ?: completion?.updates ?: 0
        val count = if (outcome.stopped || outcome.uncertain || works.isEmpty() || outcome.finished != requested)
            "$finished/$total $unit · ${outcome.writes} 步已核实"
        else "$total $unit · $updates 项更新"

        fun px(n: Int) = activity.rexDp(n.toFloat()).toInt()
        fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        fun params(top: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(top) }
        fun fullText(value: String, size: Float, bold: Boolean = false, secondary: Boolean = false) =
            ui.text(value, size, bold, secondary).apply {
                setSingleLine(false)
                maxLines = Int.MAX_VALUE
                ellipsize = null
                hyphenationFrequency = android.text.Layout.HYPHENATION_FREQUENCY_NONE
            }

        val status = FlowStatusCard(activity,colors,title,tone,count).apply {
            tag = "organize_result_status"
        }
        val body = column().apply {
            tag = "organize_result_body"
            setPadding(0, px(6), 0, px(6))
            addView(status, params())
            if (outcome.stopped || outcome.uncertain || works.isEmpty() || outcome.finished != requested) {
                val reason = if (outcome.stopped || outcome.uncertain) outcome.message else "暂无完整核实结果"
                addView(fullText("原因：$reason", 15f, true), params(10))
                if (outcome.uncertain)
                    addView(fullText("最后一步未核实，请刷新后核对。不要重复${verb}。", 14f), params(4))
            }
            completion?.categoryPath?.let { path ->
                addView(fullText("分类目录：已创建并核实 $path", 13f, secondary = true), params(8))
            }
        }
        val dialog = RexMeeDialogs.bottomDialog(activity)
        val report = completion?.hierarchy
        if (report != null) {
            val information = HierarchyInformation(report.items,report.steps,report)
            val pages = WorkPages(body,report.items,status)
            pages.attach(dialog)
            val category = information.category()
            if (category.isNotBlank()) pages.root.body.addView(fullText(category,13f,secondary=true),params(8))
            information.render(ui,pages,compound={ section,items,details ->
                val first = items.first()
                val option = first.option
                val movie = DiscoveryTitle(option.id,option.title,option.original,"",first.name.year.toString(),
                    null,option.poster,first.source.type)
                val paths = items.flatMap { it.assets }.flatMap { it.paths }.toSet()
                val problems = report.failures.filterKeys { it in paths }.values.distinct()
                val keys = items.mapTo(hashSetOf()) { it.key }
                val workSteps = report.steps.filter { it.owner in keys }
                val notStarted = report.stopped != null && workSteps.isNotEmpty() &&
                    workSteps.none { it in report.verifiedSteps || it == report.uncertainStep ||
                        it.reviewedTarget in report.failures }
                val state = when {
                    problems.isNotEmpty() -> "失败 · " + problems.joinToString("\n")
                    items.any { row -> row.assets.any { !it.available && it.replace == null } } &&
                        items.all(report::complete) -> "已核实 · 部分资料缺少来源"
                    items.all(report::complete) -> "已核实"
                    notStarted -> "未执行"
                    !report.checked || report.uncertainStep != null -> "待核实"
                    else -> report.stopped ?: "未完成"
                }
                posters.result(section,movie,details.body,state,first.name.title,details::enter)
                val missing = items.flatMap { it.assets }.filter { !it.available && it.replace == null }
                if (missing.isNotEmpty()) section.addView(fullText("缺失（待补全）",14f,true),params(12))
            })
            for (notice in report.skipped) pages.root.body.addView(ui.auditSummary("已跳过 · $notice",FlowTone.WARNING))
        } else for (versions in works.groupBy { it.identity?.id ?: it.finalPath ?: it.title }.values) {
            val first = versions.first()
            val section = column().apply { colorScope("result:" + (first.finalPath ?: first.title)) }
            val group = column()
            val movie = first.identity ?: DiscoveryTitle(0,first.title,"","","",null,null,"movie")
            val state = when {
                versions.any { !it.completed } -> if (outcome.uncertain) "待核实" else "未完成"
                versions.any { it.needsAttention } -> "已核实 · 部分待补全"
                else -> "已核实"
            }
            posters.result(section,movie,group,state,first.title)
            for (notice in versions.flatMap { it.notices }.distinct()) {
                section.addView(fullText(notice,14f,true),params(12))
            }
            val missing = versions.flatMap { it.rows }.filter { it.status == OrganizeCompletion.Status.MISSING }
            if (missing.isNotEmpty()) section.addView(fullText(missing.map { it.label }.distinct()
                .joinToString("、") + " · 缺失（待补全）",14f,true),params(12))
            for (work in versions.distinctBy { it.finalPath }) {
                if (work.finalPath != null) ui.businessDirectory(group,work.finalPath,work.originalPath,
                    work.directoryActions.map(::reviewedStepAction).distinct().joinToString(" · ").ifEmpty { "保留" },
                    result=true,locationTag=true,originals=versions.filter { it.finalPath == work.finalPath }
                        .mapNotNull { it.originalPath }.distinct())
            }
            fun status(detail: OrganizeCompletion.Row): String {
                val actions = detail.actions.map(::reviewedStepAction).toMutableList()
                when (detail.status) {
                    OrganizeCompletion.Status.UPDATED -> if (actions.isEmpty()) actions.add("随目录移动")
                    OrganizeCompletion.Status.UNCHANGED -> actions.add("保留")
                    OrganizeCompletion.Status.SUPPLIED -> actions.add(if (detail.label == "NFO") "生成" else "补齐")
                    OrganizeCompletion.Status.REPLACED -> actions.add("同名替换")
                    OrganizeCompletion.Status.MISSING, OrganizeCompletion.Status.VERIFIED_STEP -> Unit
                }
                return actions.distinct().joinToString(" · ")
            }
            val completed = versions.filter { it.completed }
            for (role in listOf(OrganizeCompletion.Role.PRIMARY,OrganizeCompletion.Role.COMPANION)) {
                for (work in completed) for (detail in work.rows.filter { it.role == role })
                    ui.businessFile(group,detail.name,detail.originalName,status(detail),result=true,
                        fullPath=work.finalPath?.let { path -> detail.name?.let { "$path/$it" } },
                        originalFullPath=detail.originalPath,companion=role == OrganizeCompletion.Role.COMPANION)
            }
            for (work in completed) ui.businessParameters(group,work.parameters)
            for (work in versions.filterNot { it.completed }) ui.group(group,work.rows.map {
                ui.businessActionRow(it.label,it.name,status(it),GroupRole.LIST)
            })
            val assets = completed.flatMap { it.rows }.filter { it.role == OrganizeCompletion.Role.ASSET }.distinct()
            ui.businessAssets(group,assets.map {
                BusinessAssetRow(if (it.label == "封面") "海报" else it.label,it.name.orEmpty(),
                    status(it),original = it.originalName,issue=if (it.status == OrganizeCompletion.Status.MISSING) "缺失（待补全）" else null)
            })
            if (group.childCount == 0) group.addView(ui.caption("暂无已核实步骤"))
            ui.addSection(body,section)
        }
        var rechecking = false
        if (onRecheck != null && outcome.stopped && !outcome.uncertain && outcome.writes == 0) {
            ui.addSection(body,ui.action("重新审核", ActionRole.PRIMARY) {
                rechecking = true
                dialog.dismiss()
                onRecheck()
            })
        }
        dialog.setOnDismissListener { posters.dispose(); if (!rechecking) onDismiss() }
        RexMeeDialogs.showBottomResult(activity, dialog, body)
    }
}
