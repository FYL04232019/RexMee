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

/**
 * Manual Library care management, no file/cloud mutation.
 * A complete live Quark scan is repeated before any persistent status change.
 */
internal class LibraryCarePanel(
    private val activity: Activity,
    private val ui: HubWidgets,
    private val colors: RexMeeColors,
    private val onStatusChanged: () -> Unit = {}
) {
    @Volatile private var disposed = false
    @Volatile private var generation = 0
    private var busy = false
    private var snapshot: DualScanResult? = null
    private var selected: ScannedCloudItem? = null
    val view = ui.panel()
    private val selectedText = ui.caption("未选择文件。请先完整扫描，并点击 Library 文件列表中的一项。")
    private val stateText = ui.caption("资源状态：未选中")
    private val statusText = ui.caption("状态只保存在本机；不会修改夸克网盘上的文件。")
    private val audit = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val stateButton = ui.action("修改保全 / 受限状态", true) { selectState() }
    private fun dp(value: Int) = activity.rexDp(value.toFloat()).toInt()

    init {
        view.addView(ui.subheading("Library · 保全与限制"))
        view.addView(ui.caption("选择资源列表中的 Library 单文件，设置普通、保全或受限。" +
            "保全和受限将从真实 Move 入口阻止上架；解除受限需填写理由并再次确认。" +
            "「已回库」根据核实过的下架记录展示，不覆盖保全／受限状态。").apply {
            setPadding(0, dp(8), 0, dp(10))
        })
        view.addView(selectedText)
        view.addView(stateText.apply { setPadding(0, dp(8), 0, dp(8)) })
        view.addView(stateButton, LinearLayout.LayoutParams(-1, dp(48)))
        view.addView(statusText.apply { setPadding(0, dp(8), 0, dp(10)) })
        view.addView(ui.collapsible("最近状态审计", audit, initiallyExpanded = false))
        refresh()
    }

    fun isRunning() = busy

    fun dispose() {
        generation++
        disposed = true
    }

    fun acceptScan(scan: DualScanResult) {
        if (disposed || busy) return
        snapshot = scan
        selected = null
        statusText.text = if (scan.library.complete)
            "Library 扫描完成，可查看本机保全状态；变更前将重新扫描真实双库。"
        else "Library 扫描不完整；禁止更改状态。"
        refresh()
    }

    fun selectSource(file: ScannedCloudItem) {
        if (disposed || busy) return
        val current = snapshot ?: return
        if (!current.library.complete ||
            file.area != "Library" || file.folder ||
            current.library.entries.count { it == file } != 1) {
            statusText.text = "文件不在完整的 Library 扫描结果中，拒绝选择。"
            return
        }
        selected = file
        statusText.text = "已选择真实 Library 文件，可查看或变更本机状态。"
        refresh()
    }

    private fun label(state: LibraryCareState): String = when (state) {
        LibraryCareState.NORMAL -> "普通（可申请上架）"
        LibraryCareState.PROTECTED -> "保全（禁止直接上架）"
        LibraryCareState.RESTRICTED -> "受限（禁止直接上架）"
    }

    private fun refresh() {
        val file = selected
        selectedText.text = "Library 文件：" + (file?.path ?: "未选择")
        audit.removeAllViews()
        if (file == null) {
            stateText.text = "资源状态：未选中"
        } else {
            try {
                val info = LibraryResourcePolicy.inspect(activity.applicationContext, file)
                stateText.text = "当前：" + label(info.state) +
                    (if (info.returned) " · 已核实回库历史" else "") +
                    (if (info.reason.isNotBlank()) " · 原因：" + info.reason else "")
            } catch (_: Exception) {
                stateText.text = "本机状态记录不一致或损坏：禁止上架与修改"
            }
            for (row in LibraryResourcePolicy.history(activity.applicationContext, file.fid))
                audit.addView(ui.caption(row).apply { setPadding(0, dp(3), 0, dp(3)) })
        }
        stateButton.isEnabled = !busy && !disposed && file != null &&
            snapshot?.library?.complete == true &&
            !QuarkLibraryPublisher.hasPending(activity.applicationContext) &&
            !QuarkMediaReturner.hasPending(activity.applicationContext) &&
            !QuarkMoveProbe.hasPending(activity.applicationContext) &&
            !com.rexmee.app.core.QuarkOrganizeProbe.hasPending(activity.applicationContext) &&
            !com.rexmee.app.core.QuarkMovieOrganizer.hasPending(activity.applicationContext) &&
            !com.rexmee.app.core.QuarkMediaMaintainer.hasPending(activity.applicationContext)
    }

    private fun selectState() {
        if (disposed || busy || selected == null) return
        val item = selected ?: return
        val current = try { LibraryResourcePolicy.inspect(activity.applicationContext, item) }
            catch (_: Exception) {
                statusText.text = "本机记录异常；为了避免解除限制，拒绝编辑"
                return
            }
        val labels = arrayOf("普通（解除保全或限制）", "保全", "受限")
        AlertDialog.Builder(activity).setTitle("选择 Library 管理状态")
            .setItems(labels) { _, which ->
                val next = when (which) {
                    0 -> LibraryCareState.NORMAL
                    1 -> LibraryCareState.PROTECTED
                    else -> LibraryCareState.RESTRICTED
                }
                if (next == current.state) {
                    statusText.text = "状态没有变化，无需重复操作。"
                    return@setItems
                }
                showReason(item, current.state, next)
            }.setNegativeButton("取消", null).show()
    }

    private fun showReason(file: ScannedCloudItem, old: LibraryCareState,
                           next: LibraryCareState) {
        val reason = EditText(activity).apply {
            hint = "填写状态变更原因（1–200 字）"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setSingleLine(false)
            minLines = 2
            maxLines = 4
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val warning = "文件：" + file.path + "\n" +
            "原状态：" + label(old) + "\n新状态：" + label(next) +
            "\n\n状态只影响 RexMee 内的上架授权，不修改云盘文件。" +
            "\n必须写明原因，状态变更将在本机留存审计记录。"
        AlertDialog.Builder(activity).setTitle("审核资源状态变更")
            .setMessage(warning).setView(reason)
            .setNegativeButton("取消", null)
            .setPositiveButton("继续") { _, _ ->
                val explanation = reason.text.toString().trim()
                if (explanation.isBlank() || explanation.length > 200) {
                    statusText.text = "原因不能为空且不能超过 200 字；本次未修改。"
                    return@setPositiveButton
                }
                if (old == LibraryCareState.RESTRICTED && next != LibraryCareState.RESTRICTED) {
                    AlertDialog.Builder(activity).setTitle("再次确认解除受限")
                        .setMessage("你正在解除受限文件的上架封锁。\n" +
                            file.path + "\n原因：" + explanation +
                            "\n\n解除后文件仍需经过人工上架审核，不能自动发布。")
                        .setNegativeButton("保持受限", null)
                        .setPositiveButton("确认解除限制") { _, _ ->
                            save(file, next, explanation, explicitlyClear = true)
                        }.show()
                } else {
                    save(file, next, explanation, explicitlyClear = false)
                }
            }.show()
    }

    private fun save(file: ScannedCloudItem, next: LibraryCareState,
                     explanation: String, explicitlyClear: Boolean) {
        val scan = snapshot ?: return
        if (disposed || busy || selected != file) return
        val cookie = CookieManager.getInstance().getCookie(QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        val ticket = ++generation
        busy = true
        statusText.text = "正在重新核对真实网盘 ID 与完整目录，尚未修改状态…"
        refresh()
        Thread {
            val outcome = LibraryResourcePolicy.change(activity.applicationContext, scan, file,
                next, explanation, explicitlyClear, cookie, agent)
            activity.runOnUiThread {
                if (disposed || ticket != generation ||
                    activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                busy = false
                statusText.text = outcome.message
                refresh()
                if (outcome.saved) onStatusChanged()
            }
        }.start()
    }
}
