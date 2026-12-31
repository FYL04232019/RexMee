package com.rexmee.app.ui

import android.app.Activity
import android.view.View
import android.widget.LinearLayout
import com.rexmee.app.core.*
import com.rexmee.app.core.extensions.CategoryApproval
import com.rexmee.app.core.extensions.CategoryAction
import com.rexmee.app.core.plugins.MediaOrganizerProvider

/** Manual standard category creation only; the signed Organizer owns the plan. */
internal class MediaMaintenancePanel(
    private val activity: Activity,
    private val ui: HubWidgets,
    private val onCloudMutation: () -> Unit = {},
    private val onBusyChanged: (Boolean) -> Unit = {},
    private val mediaOrganizer: MediaOrganizerProvider
) {
    @Volatile private var disposed = false
    @Volatile private var generation = 0
    private var busy = false
    private var execution: ExecutionProgress? = null
    private fun setWriteBusy(value: Boolean) {
        busy = value
        if (execution == null) onBusyChanged(busy)
        else if (!value) { execution?.close(); execution = null }
    }
    private var media: ScannedArea? = null
    val view = ui.panel()
    private val status = ui.caption("").apply { visibility = View.GONE }
    private val summary = ui.caption("")
    private val writeFeedback = ui.caption("").apply { visibility = View.GONE }
    private val rootControls = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
    }
    private val createMovies = ui.action("创建标准 Movies 分类目录", ActionRole.ORDINARY) {
        confirmRoot(MediaCollectionType.MOVIE)
    }
    private val createSeries = ui.action("创建标准 TV Shows 分类目录", ActionRole.ORDINARY) {
        confirmRoot(MediaCollectionType.SERIES)
    }
    private fun dp(x: Int) = activity.rexDp(x.toFloat()).toInt()

    init {
        view.addView(ui.subheading("创建标准分类目录"))
        view.addView(summary)
        view.addView(rootControls)
        rootControls.addView(createMovies, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        rootControls.addView(createSeries, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(8)
        })
        view.addView(status.apply { setPadding(0, dp(12), 0, dp(8)) })
        view.addView(writeFeedback.apply { setPadding(0, dp(8), 0, dp(10)) })
        refresh()
    }

    fun dispose() {
        generation++
        disposed = true
        execution?.close()
        onBusyChanged(false)
    }
    fun isRunning() = busy

    fun acceptScan(area: ScannedArea) {
        if (disposed || busy) return
        media = area
        generation++ // invalidate any pending category confirmation for an earlier snapshot
        onBusyChanged(false)
        status.text = if (area.complete && area.name == "Media") "" else "扫描未完成"
        status.visibility = if (area.complete && area.name == "Media")
            View.GONE else View.VISIBLE
        refresh()
    }

    private fun refresh() {
        val a = media
        val rootReady = !disposed && !busy && a?.name == "Media" && a.rootFid != null &&
            (a.complete || "/Media" in a.browsedPaths)
        createMovies.isEnabled = rootReady
        createSeries.isEnabled = rootReady
        summary.text = if (rootReady)
            "选择要创建的标准分类目录，将先核实网盘清单"
        else "请先完成 Media 只读扫描"
    }

    private fun session(): Pair<String?, String?> {
        val (cookie, agent) = DriveWebCredentials.capture(activity)
        return cookie to agent
    }

    private fun confirmRoot(type: MediaCollectionType) {
        if (disposed || busy) return
        val a = media ?: return
        val root = a.rootFid
        if (root == null || (!a.recursive && "/Media" !in a.listedPaths && "/Media" !in a.browsedPaths)) {
            showOutcome(MediaMaintainResult(false,"请先完成 Media 根目录清单扫描"))
            return
        }
        val ticket = ++generation
        setWriteBusy(true)
        refresh()
        val account = session()
        Thread {
            val result = runCatching {
                mediaOrganizer.previewCategory(type,root,account.first,account.second) {
                    disposed || generation != ticket
                }
            }
            activity.runOnUiThread {
                if (disposed || generation != ticket || activity.isDestroyed || activity.isFinishing)
                    return@runOnUiThread
                setWriteBusy(false)
                refresh()
                val approved = result.getOrElse {
                    showOutcome(MediaMaintainResult(false,"无法预览分类创建：" +
                        (it.message ?: "请在官方目录安装、更新并启用 Media Organizer 和夸克网盘")))
                    return@runOnUiThread
                }
                when (approved.plan.action) {
                    CategoryAction.EXISTS -> {
                        writeFeedback.text = approved.plan.target + " 已存在，无需创建"
                        writeFeedback.visibility = View.VISIBLE
                        RexMeeAlertBuilder(activity).setTitle("目录已存在").setMessage(writeFeedback.text.toString()).show()
                    }
                    CategoryAction.BLOCK -> showOutcome(MediaMaintainResult(false,approved.plan.target + " 存在同名文件或大小写冲突，禁止创建"))
                    CategoryAction.CREATE -> RexMeeAlertBuilder(activity,
                        actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY))
                        .setTitle("真实创建标准分类目录")
                        .setView(ui.column().apply {
                            ui.businessDirectory(this,approved.plan.target,null,"创建")
                            addView(ui.caption("仅创建这个目录；不会移动、改名或删除旧目录。操作前将重新核实 Media 根和目录清单。"))
                        })
                        .setNegativeButton("取消", null)
                        .setPositiveButton("确认创建") { _, _ ->
                            if (generation == ticket && media === a && session() == account)
                                startRoot(approved,account)
                            else showOutcome(MediaMaintainResult(false,"审核后网盘会话或扫描已变化，请重新审核"))
                        }.show()
                }
            }
        }.start()
    }

    /** Readable success/failure feedback at the action, not at a distant panel top. */
    private fun showOutcome(result: MediaMaintainResult) {
        writeFeedback.text = result.message
        writeFeedback.visibility = View.VISIBLE
        RexMeeAlertBuilder(activity)
            .setTitle(if (result.verified) "已通过云端只读核实"
                else "本次操作未完成")
            .setMessage(result.message)
            .show()
    }

    private fun startRoot(approved: CategoryApproval, account: Pair<String?, String?>) {
        if (disposed || busy) return
        onCloudMutation()
        val ticket = ++generation
        execution = ExecutionProgress(activity, "创建分类目录中",
            ExecutionStage("正在真实创建唯一标准分类目录并核实…\n" + approved.plan.target))
        setWriteBusy(true)
        refresh()
        writeFeedback.visibility = View.GONE
        val (cookie, agent) = account
        Thread {
            val result = mediaOrganizer.executeCategory(approved,true,cookie,agent) {
                disposed || generation != ticket
            }
            activity.runOnUiThread {
                if (disposed || generation != ticket ||
                    activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                setWriteBusy(false)
                media = null
                status.text = result.message
                refresh()
                showOutcome(result)
            }
        }.start()
    }

}
