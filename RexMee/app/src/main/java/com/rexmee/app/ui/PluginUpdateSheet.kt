package com.rexmee.app.ui

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView

/** Same app-owned state block and standard sheet actions as AppUpdates. */
internal fun pluginUpdateBody(host: Activity, name: String, version: String, previous: String,
                              details: String, risks: String): View {
    val palette = RexMeeDialogs.palette(host)
    val ui = HubWidgets(host, palette)
    fun px(n: Int) = host.rexDp(n.toFloat()).toInt()
    fun versionLabel(value: String) = "v" + value.trimStart('v', 'V')
    val body = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(px(16), px(8), px(16), px(8))
    }
    val versions = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(px(16), px(10), px(16), px(10))
        addView(ui.text(name, 16f))
        addView(ui.text(versionLabel(version), 16f, bold = true).apply {
            setPadding(0, px(4), 0, 0)
        })
        addView(ui.text("当前 " + versionLabel(previous), 14f, secondary = true).apply {
            setPadding(0, px(4), 0, 0)
        })
    }
    body.addView(versions, ui.groupRow(versions, 0, 1, role = GroupRole.TARGET))
    if (risks.isNotBlank()) {
        body.addView(ui.text(risks, 14f, true).apply {
            flowBlock(FlowTone.ERROR, palette)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(12) })
    }
    val detail = ui.text(details, 13f, secondary = true).apply {
        setPadding(px(4), 0, px(4), px(8))
        visibility = View.GONE
    }
    ui.addSection(body, ui.collapsible("查看详情", detail, compact = true, role = GroupRole.ORIGINAL))
    return ScrollView(host).apply { addView(body) }
}
