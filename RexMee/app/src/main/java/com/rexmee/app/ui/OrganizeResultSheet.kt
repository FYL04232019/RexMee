package com.rexmee.app.ui

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.rexmee.app.R
import com.rexmee.app.core.MediaAutoOutcome
import com.rexmee.app.core.extensions.OrganizeCompletion

/** Only the completion sheet of movie organization. Other flows retain their UI. */
internal object OrganizeResultSheet {
    fun show(activity: Activity, outcome: MediaAutoOutcome, requested: Int, onDismiss: () -> Unit) {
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
            works.isEmpty() || outcome.uncertain && outcome.writes == 0 -> "整理结果未核实"
            outcome.stopped || outcome.uncertain || outcome.finished != requested -> "整理未完成"
            unresolved -> "整理完成 · 部分待补全"
            else -> "整理完成"
        }
        val count = if (outcome.stopped || outcome.uncertain || works.isEmpty() || outcome.finished != requested)
            "${outcome.finished}/$requested 部电影 · ${outcome.writes} 步已核实"
        else "$requested 部电影 · ${completion?.updates ?: 0} 项更新"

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

        val status = column().apply {
            tag = "organize_result_status"
            flowBlock(tone, colors)
            addView(fullText(title, 21f, true), params())
            addView(fullText(count, 14f, secondary = true), params(2))
        }
        val body = column().apply {
            tag = "organize_result_body"
            setPadding(0, px(6), 0, px(6))
            addView(status, params())
            if (outcome.stopped || outcome.uncertain || works.isEmpty() || outcome.finished != requested) {
                val reason = if (outcome.stopped || outcome.uncertain) outcome.message else "暂无完整核实结果"
                addView(fullText("原因：$reason", 15f, true), params(10))
                if (outcome.uncertain)
                    addView(fullText("请刷新并核对网盘现状，不要重复整理。", 14f), params(4))
            }
            if (completion?.categoryCreated == true)
                addView(fullText("分类目录：已创建并核实 /Media/Movies", 13f, secondary = true), params(8))
        }
        for (work in works) {
            val group = column().apply { tag = "organize_result_work" }
            group.addView(fullText(work.title, 18f, true), params())
            work.finalPath?.let { path ->
                group.addView(column().apply {
                    tag = "organize_result_location"
                    flowBlock(FlowTone.ACTIVE, colors)
                    addView(fullText("最终位置", 13f, secondary = true), params())
                    addView(fullText(path, 16f).apply { tag = "organize_result_path" }, params(3))
                }, params(10))
            }
            for (notice in work.notices) {
                group.addView(fullText(notice, 14f, true), params(8))
            }
            val rows = column().apply { tag = "organize_result_details" }
            for ((index, detail) in work.rows.withIndex()) {
                val label = when (detail.status) {
                    OrganizeCompletion.Status.UPDATED -> "已整理并核验"
                    OrganizeCompletion.Status.UNCHANGED -> if (detail.label == "正片") "原本已整理好" else "原本已就绪"
                    OrganizeCompletion.Status.SUPPLIED -> "已补全"
                    OrganizeCompletion.Status.REPLACED -> "已替换"
                    OrganizeCompletion.Status.MISSING -> "缺失（待补全）"
                    OrganizeCompletion.Status.VERIFIED_STEP -> "已核实"
                }
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(px(12), px(10), px(12), px(10))
                    addView(fullText(detail.label, 14f), LinearLayout.LayoutParams(0, -2, 1f))
                    addView(fullText(label, 13f, secondary = detail.status != OrganizeCompletion.Status.MISSING).apply {
                        gravity = Gravity.END
                    }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = px(8) })
                }
                rows.addView(row, ui.groupRow(row, index, work.rows.size))
            }
            if (work.needsAttention) {
                // Incomplete work and missing assets must not be concealed.
                if (work.rows.isNotEmpty()) group.addView(rows, params(10))
            } else if (work.rows.isNotEmpty()) {
                val toggle = LinearLayout(activity).apply {
                    tag = "organize_result_toggle"
                    orientation = LinearLayout.HORIZONTAL
                    minimumHeight = px(48)
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(px(4), px(6), px(4), px(6))
                    isClickable = true
                    isFocusable = true
                }
                val label = fullText("查看详情", 16f, true)
                val arrow = materialSymbolView(activity, R.drawable.ms_chevron_right, colors.text)
                toggle.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
                toggle.addView(arrow, LinearLayout.LayoutParams(px(24), px(24)))
                fun display(expanded: Boolean) {
                    rows.visibility = if (expanded) View.VISIBLE else View.GONE
                    label.text = if (expanded) "收起详情" else "查看详情"
                    arrow.rotation = if (expanded) -90f else 90f
                    toggle.contentDescription = if (expanded) "收起详情，已展开" else "查看详情，已收起"
                    toggle.isSelected = expanded
                }
                display(false)
                toggle.setOnClickListener { display(rows.visibility != View.VISIBLE) }
                group.addView(toggle, params(8))
                group.addView(rows, params())
            }
            body.addView(group, params(16))
        }
        val dialog = RexMeeDialogs.bottomDialog(activity)
        dialog.setOnDismissListener { onDismiss() }
        RexMeeDialogs.showBottomResult(activity, dialog, body)
    }
}
