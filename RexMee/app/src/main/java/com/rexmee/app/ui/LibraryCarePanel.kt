package com.rexmee.app.ui

import android.app.Activity
import android.app.Dialog
import android.text.TextUtils
import android.view.Gravity
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.rexmee.app.core.*
import com.rexmee.app.core.plugins.MediaOrganizerProvider

internal val LibraryCareState.label: String get() = when (this) {
    LibraryCareState.NORMAL -> "普通"
    LibraryCareState.PROTECTED -> "保全"
    LibraryCareState.RESTRICTED -> "限制"
}

internal fun markNotice(activity: Activity, item: ScannedCloudItem): String? {
    val state = LibraryResourcePolicy.inspect(activity.applicationContext, item).state
    return if (state == LibraryCareState.NORMAL) null else
        "此文件已${state.label}，仅可预览，解除后可上架。"
}

internal class LibraryCarePanel(
    private val activity: Activity,
    private val ui: HubWidgets,
    private val colors: RexMeeColors,
    private val organizer: MediaOrganizerProvider,
    private val onStatusChanged: (ScannedCloudItem) -> Unit,
    private val onBusyChanged: (Boolean) -> Unit
) {
    private var disposed = false
    private var busy = false
    private var sheet: Dialog? = null
    private var snapshot: DualScanResult? = null
    private fun dp(n: Int) = activity.rexDp(n.toFloat()).toInt()
    private fun setWriteBusy(value: Boolean) {
        busy = value
        onBusyChanged(value)
    }
    fun isRunning() = busy
    fun dispose() {
        disposed = true
        sheet?.dismiss()
        onBusyChanged(false)
    }
    fun acceptScan(scan: DualScanResult) {
        if (!busy) {
            sheet?.dismiss()
            snapshot = scan
        }
    }

    // Keep indivisible pixels outside the controls, even at fractional display densities.
    private fun equalRow(count: Int, inset: Int, gap: Int) = object : LinearLayout(activity) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val available = (MeasureSpec.getSize(widthMeasureSpec) - 2 * inset - gap).coerceAtLeast(0)
            setPadding(inset, paddingTop, inset + available % count, paddingBottom)
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    fun selectSource(file: ScannedCloudItem) {
        val scan = snapshot ?: return
        val area = if (file.area == "Library") scan.library else scan.media
        if (disposed || busy || sheet?.isShowing == true || !area.readable(file)) return
        val rules = runCatching { LibraryResourcePolicy.rules(activity.applicationContext) }
            .getOrElse {
                Toast.makeText(activity, it.message, Toast.LENGTH_LONG).show()
                return
            }
        val own = rules.effective(file.name).state
        val parent = MediaDirectoryRules.parentPath(file.path)
        val inherited = rules.effective(parent)
        var choice = own
        val dialog = RexMeeDialogs.bottomDialog(activity)
        sheet = dialog
        val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        body.addView(ui.text(file.name, 14f, secondary = true).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(6), 0, dp(14))
        })
        val strip = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        body.addView(strip, LinearLayout.LayoutParams(-1, -2))
        val hint = ui.caption("").apply {
            setPadding(dp(10), dp(10), dp(10), dp(10))
            accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        body.addView(hint, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        if (inherited.state != LibraryCareState.NORMAL)
            body.addView(ui.collapsible("查看上级来源", ui.caption(inherited.origin), compact = true))
        fun control(title: String) = ui.text(title, 15f, true).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            setPadding(0, dp(8), 0, dp(8))
            isFocusable = true
        }
        val options = LibraryCareState.entries.associateWith { state ->
            control(state.label).also {
                it.gravity = Gravity.CENTER_VERTICAL
                it.setPadding(dp(16), dp(8), dp(16), dp(8))
                strip.addView(it, ui.groupRow(it, state.ordinal, LibraryCareState.entries.size))
            }
        }
        val footer = equalRow(2, 0, dp(8)).apply { setPadding(0, dp(18), 0, dp(4)) }
        val cancel = control("取消").apply {
            setTextColor(colors.accent)
            setOnClickListener { if (!busy) dialog.dismiss() }
        }
        val confirm = control("确认").apply {
            background = roundedFill(activity, colors.accent, 14f)
            setTextColor(colors.buttonText)
        }
        footer.addView(cancel, LinearLayout.LayoutParams(0, -2, 1f))
        footer.addView(confirm, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(8) })
        fun render() {
            for ((state, button) in options) {
                button.isSelected = choice == state
                button.setTextColor(if (button.isSelected) colors.accent else colors.secondaryText)
                val indicator = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setSize(dp(16), dp(16))
                    if (button.isSelected) setColor(this@LibraryCarePanel.colors.accent)
                    else setStroke(dp(1), this@LibraryCarePanel.colors.secondaryText)
                }
                button.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, indicator, null)
            }
            val warn = inherited.state != LibraryCareState.NORMAL
            hint.background = if (warn) roundedFill(activity, 0x28ffac20, 12f) else null
            hint.text = if (warn) {
                val lead = if (choice == LibraryCareState.NORMAL && own != choice) "移除本项标记后，" else ""
                lead + "上级${inherited.state.label}仍然有效。"
            } else "仅修改网盘名称，不移动文件。"
        }
        options.forEach { (state, button) ->
            button.setOnClickListener { if (!busy && confirm.isEnabled) { choice = state; render() } }
        }
        render()
        confirm.setOnClickListener {
            if (!confirm.isEnabled || busy || disposed || !dialog.isShowing || snapshot !== scan) return@setOnClickListener
            val next = choice
            if (next == own) {
                dialog.dismiss()
                return@setOnClickListener
            }
            val cookie = CookieManager.getInstance().getCookie(QuarkWebSessionReader.COOKIE_ORIGIN)
            val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(WebSettings.getDefaultUserAgent(activity))
            setWriteBusy(true)
            dialog.setCancelable(false)
            hint.text = "正在核对并改名…"
            confirm.isEnabled = false
            Thread {
                val result = runCatching { organizer.mark(file, next, true, cookie, agent) }
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    setWriteBusy(false)
                    dialog.setCancelable(true)
                    val updated = result.getOrNull()?.verified
                    if (updated == null) {
                        hint.text = result.exceptionOrNull()?.message ?: "改名未核实，请刷新父目录，不要重复提交"
                        return@runOnUiThread
                    }
                    dialog.dismiss()
                    onStatusChanged(updated)
                    Toast.makeText(activity, "已设为" + next.label, Toast.LENGTH_SHORT).show()
                }
            }.start()
        }
        RexMeeDialogs.showBottomReview(activity, dialog, ui.heading("状态"),
            ScrollView(activity).apply { addView(body) }, footer)
    }
}
