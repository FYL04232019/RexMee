package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.LinearLayout
import com.rexmee.app.core.DriveWebLoginPolicy
import com.rexmee.app.core.QuarkDriveEntry
import com.rexmee.app.core.QuarkMoveProbe
import com.rexmee.app.core.QuarkMoveTestEnvironment
import com.rexmee.app.core.QuarkWebSessionReader

/** Isolated, one-file Quark move proof; no production Media entries are selectable. */
internal class QuarkMoveProbePanel(
    private val activity: Activity,
    private val ui: HubWidgets,
    private val colors: RexMeeColors
) {
    @Volatile private var disposed = false
    @Volatile private var generation = 0
    private var busy = false
    private var fromLibrary = true
    private var inspected: QuarkMoveTestEnvironment? = null
    private val status = ui.caption("只允许指定测试目录与 .txt 测试文件。")
    private val candidates = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
    }
    private val checkButton = ui.action("检查测试目录", true) { inspect() }
    private val forward = ui.action("Library → Media") { choose(true) }
    private val reverse = ui.action("Media → Library") { choose(false) }
    private val recheck = ui.action("核实上次移动（只读）") { reconcile() }
    val view = ui.panel()

    private fun dp(n: Int) = activity.rexDp(n.toFloat()).toInt()

    init {
        view.addView(ui.subheading("原生 Move · 隔离测试"))
        view.addView(ui.caption("必须先在夸克网盘手工建立以下两个目录：" +
            "\\n/Library/RexMee-Move-Test" +
            "\\n/Media/RexMee-Move-Test" +
            "\\n只允许移动文件名以 RexMee-move-test- 开头、扩展名为 .txt、" +
            "不大于 1 MB 的普通文件。不会创建目录、复制或删除。").apply {
            setPadding(0, dp(8), 0, dp(12))
        })
        val row = ui.row()
        row.addView(forward, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
            rightMargin = dp(4)
        })
        row.addView(reverse, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
            leftMargin = dp(4)
        })
        view.addView(row)
        view.addView(checkButton, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        view.addView(status.apply { setPadding(0, dp(10), 0, dp(10)) })
        view.addView(candidates)
        view.addView(recheck, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(6)
        })
        refreshButtons()
    }

    private fun refreshButtons() {
        checkButton.isEnabled = !busy && !disposed
        forward.isEnabled = !busy && !disposed
        reverse.isEnabled = !busy && !disposed
        recheck.isEnabled = !busy && !disposed
        forward.alpha = if (fromLibrary) 1f else 0.56f
        reverse.alpha = if (fromLibrary) 0.56f else 1f
    }

    fun dispose() {
        generation++
        disposed = true
        // Submitted operations continue to resolve on worker; persistent pending
        // record prevents a second POST after navigation, recreation or process exit.
    }

    private fun session(): Pair<String?, String?> {
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val ua = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        return cookie to ua
    }

    private fun choose(direction: Boolean) {
        if (disposed || busy) return
        fromLibrary = direction
        inspected = null
        candidates.removeAllViews()
        status.text = if (direction) "方向：Library → Media。请检查测试目录。"
            else "方向：Media → Library。请检查测试目录。"
        refreshButtons()
    }

    private fun inspect() {
        if (disposed || busy) return
        val ticket = ++generation
        busy = true
        inspected = null
        candidates.removeAllViews()
        refreshButtons()
        status.text = "正在只读检查两个测试目录…"
        val (cookie, ua) = session()
        Thread {
            val env = try { QuarkMoveProbe.inspect(cookie, ua) } catch (_: Exception) { null }
            activity.runOnUiThread {
                if (disposed || generation != ticket ||
                    activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                busy = false
                inspected = env
                if (env == null) {
                    status.text = "未能完整核实两个测试目录，请检查登录、路径或分页后重试"
                } else {
                    val ready = env.source(fromLibrary).filter(QuarkMoveProbe::eligible)
                    status.text = if (QuarkMoveProbe.hasPending(activity))
                        "存在未核实的移动操作，禁止新提交；请点击“核实上次移动”"
                    else "已核实两个真实测试目录 · " + ready.size + " 个合规测试文件"
                    for (file in ready) addCandidate(file, env, ticket)
                    if (ready.isEmpty())
                        candidates.addView(ui.caption("当前方向没有符合规则的测试 .txt 文件。"))
                }
                refreshButtons()
            }
        }.start()
    }

    private fun addCandidate(file: QuarkDriveEntry, env: QuarkMoveTestEnvironment, ticket: Int) {
        val direction = fromLibrary
        val source = if (direction) "Library" else "Media"
        val target = if (direction) "Media" else "Library"
        val btn = ui.action("测试移动：" + file.name) {
            if (busy || disposed || generation != ticket || inspected !== env) return@action
            if (QuarkMoveProbe.hasPending(activity)) {
                status.text = "已有未核实请求，请先核实，不允许重复移动"
                return@action
            }
            AlertDialog.Builder(activity).setTitle("确认真实文件移动（实验性）")
                .setMessage("来源：/" + source + "/" + QuarkMoveProbe.FOLDER +
                    "/" + file.name +
                    "\\n目标：/" + target + "/" + QuarkMoveProbe.FOLDER +
                    "\\n文件 ID：" + file.fid +
                    "\\n\\n只提交一次 POST。移动后将核查两侧文件 ID。" +
                    "\\n网盘接口尚未经真实账户验证；失败或超时不自动重试。" +
                    "\\n此操作会真实改变你的测试文件位置。")
                .setNegativeButton("取消", null)
                .setPositiveButton("确认移动测试") { _, _ ->
                    submit(file, direction)
                }.show()
        }
        candidates.addView(btn, LinearLayout.LayoutParams(-1, dp(46)).apply {
            bottomMargin = dp(6)
        })
    }

    private fun submit(file: QuarkDriveEntry, direction: Boolean) {
        if (disposed || busy || QuarkMoveProbe.hasPending(activity)) return
        val ticket = ++generation
        busy = true
        candidates.removeAllViews()
        refreshButtons()
        status.text = "重新核对目标位置，再执行一次 Move；请勿重复点击…"
        val (cookie, ua) = session()
        Thread {
            val outcome = QuarkMoveProbe.execute(activity.applicationContext,
                direction, file.fid, file.name, cookie, ua)
            activity.runOnUiThread {
                if (disposed || generation != ticket ||
                    activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                busy = false
                inspected = null
                status.text = outcome.message + if (outcome.confirmed)
                    "。可重新检查测试目录进行反向移动。" else
                    "。后续请点击“核实上次移动”；不要重复提交。"
                refreshButtons()
            }
        }.start()
    }

    private fun reconcile() {
        if (disposed || busy) return
        if (!QuarkMoveProbe.hasPending(activity)) {
            status.text = "当前没有需要核实的移动请求"
            return
        }
        val ticket = ++generation
        busy = true
        candidates.removeAllViews()
        refreshButtons()
        status.text = "仅 GET 核实上一次操作的来源与目标位置…"
        val (cookie, ua) = session()
        Thread {
            val outcome = QuarkMoveProbe.reconcile(activity.applicationContext, cookie, ua)
            activity.runOnUiThread {
                if (disposed || generation != ticket ||
                    activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                busy = false
                inspected = null
                status.text = outcome.message + if (outcome.confirmed)
                    "。测试防重复锁已解除。" else "。保留锁定，禁止重复移动。"
                refreshButtons()
            }
        }.start()
    }
}
