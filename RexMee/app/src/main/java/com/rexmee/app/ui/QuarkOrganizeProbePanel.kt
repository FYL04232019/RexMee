package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.LinearLayout
import com.rexmee.app.core.DriveWebLoginPolicy
import com.rexmee.app.core.OrganizeTestEnvironment
import com.rexmee.app.core.QuarkOrganizeProbe
import com.rexmee.app.core.QuarkWebSessionReader

/**
 * M6-22: isolated test-only cloud write UI. No production file is selectable.
 */
internal class QuarkOrganizeProbePanel(
    private val activity: Activity,
    private val ui: HubWidgets,
    private val colors: RexMeeColors
) {
    @Volatile private var disposed = false
    @Volatile private var generation = 0
    private var busy = false
    private var inspected: OrganizeTestEnvironment? = null
    val view = ui.panel()
    private val status = ui.caption("仅允许 Library 下指定测试目录中的测试操作。")
    private val files = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val inspectButton = ui.action("检查整理测试环境", true) { inspect() }
    private val mkdirButton = ui.action("真实创建测试子文件夹") { confirmCreate() }
    private val reconcileButton = ui.action("只读核实未决整理操作") { reconcile() }

    private fun dp(n: Int) = activity.rexDp(n.toFloat()).toInt()

    init {
        view.addView(ui.subheading("Create Folder / Rename · 隔离测试"))
        view.addView(ui.caption(
            "仅允许操作 /Library/" + QuarkOrganizeProbe.TEST_PARENT +
            "（该父目录须先在夸克网页手工建立）。\n" +
            "创建测试子目录：" + QuarkOrganizeProbe.TEST_CHILD +
            "\n重命名测试文件：" + QuarkOrganizeProbe.ORIGINAL +
            " ↔ " + QuarkOrganizeProbe.RENAMED +
            "\n只允许不超过 1 MiB 的普通 .txt 文件。不会改动其他目录、正式影片或 Media。" +
            "\n所有写入需二次确认、只提交一次；响应未知时仅能只读核实，不能重试。"
        ).apply { setPadding(0, dp(8), 0, dp(12)) })
        view.addView(inspectButton, LinearLayout.LayoutParams(-1, dp(48)))
        view.addView(mkdirButton, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        view.addView(status.apply { setPadding(0, dp(10), 0, dp(10)) })
        view.addView(files)
        view.addView(reconcileButton, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        refresh()
    }

    fun dispose() {
        generation++
        disposed = true
        // A posted write continues on its worker and has a persistent anti-repeat record.
    }

    private fun refresh() {
        val pending = QuarkOrganizeProbe.hasPending(activity.applicationContext)
        inspectButton.isEnabled = !disposed && !busy
        mkdirButton.isEnabled = !disposed && !busy && !pending && inspected != null &&
            inspected?.items?.none { it.name == QuarkOrganizeProbe.TEST_CHILD } == true
        reconcileButton.isEnabled = !disposed && !busy && pending
    }

    private fun session(): Pair<String?, String?> {
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        return cookie to agent
    }

    private fun inspect() {
        if (busy || disposed) return
        val ticket = ++generation
        busy = true
        inspected = null
        files.removeAllViews()
        status.text = "正在通过 GET 核对测试父目录和测试文件…"
        refresh()
        val (cookie, ua) = session()
        Thread {
            val env = try { QuarkOrganizeProbe.inspect(cookie, ua) }
                catch (_: Exception) { null }
            activity.runOnUiThread {
                if (disposed || generation != ticket || activity.isFinishing ||
                    activity.isDestroyed) return@runOnUiThread
                busy = false
                inspected = env
                if (env == null) {
                    status.text = "无法读取唯一测试父目录；请确认网盘已登录且手工建立该目录。"
                } else if (QuarkOrganizeProbe.hasPending(activity.applicationContext)) {
                    status.text = "存在未核实的整理写入；请先点击「只读核实」。"
                } else {
                    val children = env.items.filter { it.name == QuarkOrganizeProbe.TEST_CHILD }
                    val available = env.items.filter(QuarkOrganizeProbe::eligible)
                    status.text = "已读取测试目录 · 子目录：" +
                        (if (children.isEmpty()) "未创建" else "已存在或名称冲突") +
                        " · 合规 txt 文件：" + available.size +
                        "；这些操作不会自动整理真实电影。"
                    if (available.isEmpty()) files.addView(
                        ui.caption("若要测试 Rename，请在该目录手工上传指定名称的小型 txt 文件。"))
                    for (item in available) {
                        val selectedName = item.name
                        val button = ui.action("重命名测试文件：" + item.name) {
                            if (busy || disposed || generation != ticket || inspected !== env ||
                                QuarkOrganizeProbe.hasPending(activity.applicationContext))
                                return@action
                            confirmRename(item.fid, selectedName)
                        }
                        files.addView(button, LinearLayout.LayoutParams(-1, dp(46)).apply {
                            bottomMargin = dp(6)
                        })
                    }
                }
                refresh()
            }
        }.start()
    }

    private fun confirmCreate() {
        val env = inspected ?: return
        if (busy || disposed || QuarkOrganizeProbe.hasPending(activity.applicationContext) ||
            env.items.any { it.name == QuarkOrganizeProbe.TEST_CHILD }) return
        AlertDialog.Builder(activity).setTitle("确认真实创建测试文件夹")
            .setMessage("目标：/Library/" + QuarkOrganizeProbe.TEST_PARENT +
                "/" + QuarkOrganizeProbe.TEST_CHILD +
                "\n\n这是非官方夸克 PC 接口实验；只提交一次 POST，未知结果不能重试。" +
                "\n不会在真实 Media 中建目录，也不移动任何文件。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认创建测试目录") { _, _ ->
                startWrite("mkdir", null)
            }.show()
    }

    private fun confirmRename(fid: String, name: String) {
        val env = inspected ?: return
        val file = env.items.singleOrNull { it.fid == fid && it.name == name } ?: return
        if (busy || disposed || !QuarkOrganizeProbe.eligible(file) ||
            QuarkOrganizeProbe.hasPending(activity.applicationContext)) return
        val target = if (name == QuarkOrganizeProbe.ORIGINAL)
            QuarkOrganizeProbe.RENAMED else QuarkOrganizeProbe.ORIGINAL
        if (env.items.any { it.name == target }) {
            status.text = "目标测试文件名称已存在，不能覆盖。"
            return
        }
        AlertDialog.Builder(activity).setTitle("确认真实重命名测试文件")
            .setMessage("来源：/Library/" + QuarkOrganizeProbe.TEST_PARENT +
                "/" + name + "\n目标名称：" + target +
                "\nFID：" + fid +
                "\n\n仅允许该小型测试文件；单次 POST 后重新读取并验证 FID 和大小。" +
                "\n未知结果保持防重锁，不自动反向重命名。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认测试 Rename") { _, _ ->
                startWrite("rename", fid)
            }.show()
    }

    private fun startWrite(action: String, fileId: String?) {
        if (disposed || busy || QuarkOrganizeProbe.hasPending(activity.applicationContext)) return
        val ticket = ++generation
        busy = true
        inspected = null
        files.removeAllViews()
        refresh()
        status.text = "重新 GET 校验并持久化防重记录，然后只提交一次测试 POST…"
        val (cookie, ua) = session()
        Thread {
            val outcome = if (action == "mkdir")
                QuarkOrganizeProbe.createTestFolder(activity.applicationContext, cookie, ua)
            else QuarkOrganizeProbe.renameTestFile(
                activity.applicationContext, fileId ?: "", cookie, ua)
            activity.runOnUiThread {
                if (disposed || ticket != generation || activity.isFinishing ||
                    activity.isDestroyed) return@runOnUiThread
                busy = false
                status.text = outcome.message +
                    if (outcome.verified) "。可重新检查测试环境。" else
                        "。若有未决记录，只使用只读核实。"
                refresh()
            }
        }.start()
    }

    private fun reconcile() {
        if (disposed || busy || !QuarkOrganizeProbe.hasPending(activity.applicationContext)) return
        val ticket = ++generation
        busy = true
        inspected = null
        files.removeAllViews()
        refresh()
        status.text = "正在 GET-only 核实原测试请求；不会发出 POST…"
        val (cookie, ua) = session()
        Thread {
            val outcome = QuarkOrganizeProbe.reconcile(activity.applicationContext, cookie, ua)
            activity.runOnUiThread {
                if (disposed || ticket != generation || activity.isFinishing ||
                    activity.isDestroyed) return@runOnUiThread
                busy = false
                status.text = outcome.message
                refresh()
            }
        }.start()
    }
}
