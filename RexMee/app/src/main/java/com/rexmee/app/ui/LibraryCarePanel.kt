package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.EditText
import android.widget.LinearLayout
import com.rexmee.app.core.DriveWebLoginPolicy
import com.rexmee.app.core.DualScanResult
import com.rexmee.app.core.LibraryCareState
import com.rexmee.app.core.LibraryResourcePolicy
import com.rexmee.app.core.QuarkLibraryPublisher
import com.rexmee.app.core.QuarkMediaReturner
import com.rexmee.app.core.QuarkMoveProbe
import com.rexmee.app.core.QuarkWebSessionReader
import com.rexmee.app.core.ScannedCloudItem

internal class LibraryCarePanel(
    private val activity: Activity,
    private val ui: HubWidgets,
    private val colors: RexMeeColors,
    private val organizer: com.rexmee.app.core.plugins.MediaOrganizerProvider,
    private val onStatusChanged: () -> Unit = {},
    private val onBusyChanged: (Boolean) -> Unit = {}
) {
    @Volatile private var disposed = false
    @Volatile private var generation = 0
    private var busy = false
    private fun setWriteBusy(value: Boolean) {
        busy = value
        onBusyChanged(value)
    }
    private var snapshot: DualScanResult? = null
    private var selected: ScannedCloudItem? = null
    val view = ui.panel()
    private val selectedText = ui.caption("未选择文件")
    private val stateText = ui.caption("资源状态：未选中")
    private val statusText = ui.caption("")
    private val stateButton = ui.action("设置或解除标记", true) { selectState() }
    private fun dp(value: Int) = activity.rexDp(value.toFloat()).toInt()

    init {
        view.addView(ui.subheading("网盘名称标记"))
        view.addView(selectedText)
        view.addView(stateText.apply { setPadding(0, dp(8), 0, dp(8)) })
        view.addView(stateButton, LinearLayout.LayoutParams(-1, dp(48)))
        view.addView(statusText.apply { setPadding(0, dp(8), 0, dp(10)) })
        refresh()
    }

    fun isRunning() = busy

    fun dispose() {
        generation++
        disposed = true
        onBusyChanged(false)
    }
    fun acceptScan(scan: DualScanResult) {
        if (!disposed && !busy) {
            snapshot = scan
            selected = null
            refresh()
        }
    }

    fun selectSource(file: ScannedCloudItem) {
        val scan = snapshot ?: return
        val area = if (file.area == "Library") scan.library else scan.media
        if (disposed || busy || !area.readable(file)) return
        selected = file
        statusText.text = ""
        refresh()
    }

    private fun refresh() {
        val item = selected
        selectedText.text = item?.path.orEmpty()
        stateText.text = if (item == null) "" else runCatching {
            LibraryResourcePolicy.inspect(activity.applicationContext, item).reason
        }.getOrElse { it.message.orEmpty() }
        stateButton.isEnabled = !disposed && !busy && item != null
    }

    private fun selectState() {
        val item = selected ?: return
        if (disposed || busy) return
        RexMeeDialogs.options(activity, "只修改当前项名称", arrayOf("解除自身标记", "保全", "受限")) { i ->
            runMark(item, LibraryCareState.entries[i], false)
        }
    }

    private fun runMark(item: ScannedCloudItem, next: LibraryCareState, confirmed: Boolean) {
        if (disposed || busy || selected != item) return
        val cookie = CookieManager.getInstance().getCookie(QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(WebSettings.getDefaultUserAgent(activity))
        setWriteBusy(true)
        stateButton.isEnabled = false
        statusText.text = if (confirmed) "正在核对并改名…" else "正在读取网盘…"
        Thread {
            val result = runCatching { organizer.mark(item, next, confirmed, cookie, agent) }
            activity.runOnUiThread {
                if (!disposed) {
                    setWriteBusy(false)
                    val message = result.getOrElse { it.message ?: "请检查官方 Media Organizer 和夸克插件版本并刷新网盘" }
                    statusText.text = message
                    refresh()
                    if (confirmed) {
                        selected = null
                        refresh()
                        onStatusChanged()
                        RexMeeAlertBuilder(activity).setTitle("网盘标记结果").setMessage(message).show()
                    } else if (result.isSuccess) {
                        RexMeeAlertBuilder(activity).setTitle("确认网盘改名").setMessage(message)
                            .setNegativeButton("取消", null)
                            .setPositiveButton("确认改名") { _, _ -> runMark(item, next, true) }.show()
                    }
                }
            }
        }.start()
    }
}
