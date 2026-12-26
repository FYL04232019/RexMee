package com.rexmee.app.ui

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.rexmee.app.core.MediaAutoOutcome
import com.rexmee.app.core.extensions.OrganizeCompletion

/** Verified movie organization results rendered through the shared information rows. */
internal object OrganizeResultSheet {
    fun show(activity: Activity, outcome: MediaAutoOutcome, requested: Int, verb: String = "整理", onDismiss: () -> Unit) {
        val colors = RexMeeDialogs.palette(activity)
        val ui = HubWidgets(activity, colors)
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
        val unit = completion?.unitLabel ?: "部电影"
        val count = if (outcome.stopped || outcome.uncertain || works.isEmpty() || outcome.finished != requested)
            "${outcome.finished}/$requested $unit · ${outcome.writes} 步已核实"
        else "$requested $unit · ${completion?.updates ?: 0} 项更新"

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
                    addView(fullText("请刷新并核对网盘现状，不要重复${verb}。", 14f), params(4))
            }
            completion?.categoryPath?.let { path ->
                addView(fullText("分类目录：已创建并核实 $path", 13f, secondary = true), params(8))
            }
        }
        val seasons = mutableMapOf<Triple<String,String,String?>,LinearLayout>()
        val shown = mutableSetOf<String>()
        for (work in works) {
            val episode = work.episode
            val parent = if (episode == null) body else seasons.getOrPut(
                Triple(episode.work,episode.season,work.finalPath)) {
                if (shown.add(episode.work)) body.addView(fullText(episode.work,18f,true),params(16))
                val section = column()
                if (work.finalPath != null) ui.businessDirectory(section,work.finalPath,work.originalPath,
                    "已核实",result = true,locationTag = true)
                ui.addSection(body,ui.collapsible(episode.season,section,true))
                section
            }
            val group = column().apply {
                tag = "organize_result_work"
                colorScope("result:" + (work.finalPath ?: work.title))
            }
            group.addView(fullText(episode?.index ?: work.title, 18f, true), params())
            if (episode == null && work.finalPath != null) ui.businessDirectory(group,work.finalPath,work.originalPath,
                "已核实",result = true,locationTag = true)
            for (notice in work.notices) {
                group.addView(fullText(notice, 14f, true), params(8))
            }
            val rows = column().apply { tag = "organize_result_details" }
            fun status(detail: OrganizeCompletion.Row) = when (detail.status) {
                OrganizeCompletion.Status.UPDATED -> "已${verb}并核验"
                OrganizeCompletion.Status.UNCHANGED -> if (detail.label == "正片") "原本已就绪" else "原本已就绪"
                OrganizeCompletion.Status.SUPPLIED -> "已补全"
                OrganizeCompletion.Status.REPLACED -> "已替换"
                OrganizeCompletion.Status.MISSING -> "缺失（待补全）"
                OrganizeCompletion.Status.VERIFIED_STEP -> "已核实"
            }
            if (work.completed) {
                for (detail in work.rows.filter { it.label == "正片" })
                    ui.businessFile(rows,detail.name,detail.originalName,status(detail),result = true,
                        fullPath = work.finalPath?.let { path -> detail.name?.let { "$path/$it" } })
                ui.businessParameters(rows,work.parameters)
                ui.businessAssets(rows,work.rows.filter { it.label != "正片" }.map {
                    BusinessAssetRow(if (it.label == "封面") "海报" else it.label,it.name.orEmpty(),
                        status(it),original = it.originalName)
                })
            } else ui.group(rows,work.rows.map {
                ui.businessActionRow(it.label,it.name,status(it),GroupRole.LIST)
            })
            if (work.needsAttention) {
                // Incomplete work and missing assets must not be concealed.
                if (work.rows.isNotEmpty()) group.addView(rows, params(10))
            } else if (work.rows.isNotEmpty()) {
                val fold = ui.collapsible("查看详情", rows, compact = true)
                fold.getChildAt(0).tag = "organize_result_toggle"
                ui.addSection(group, fold)

            }
            parent.addView(group, params(16))
        }
        val dialog = RexMeeDialogs.bottomDialog(activity)
        dialog.setOnDismissListener { onDismiss() }
        RexMeeDialogs.showBottomResult(activity, dialog, body)
    }
}
