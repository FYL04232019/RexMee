package com.rexmee.app.ui

import android.app.Activity
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.LinearLayout
import com.rexmee.app.core.DriveWebLoginPolicy
import com.rexmee.app.core.MediaInventoryAuditor
import com.rexmee.app.core.MediaInventoryReport
import com.rexmee.app.core.QuarkDualLibraryScanner
import com.rexmee.app.core.QuarkWebSessionReader
import com.rexmee.app.core.ScanScope
import com.rexmee.app.core.ScannedArea

/**
 * Media-first, independent GET-only audit. It never requests a write endpoint,
 * touches publication state, or treats incomplete scans as authoritative.
 */
internal class MediaInventoryAuditPanel(
    private val activity: Activity,
    private val ui: HubWidgets,
    private val colors: RexMeeColors,
    private val onAreaScanned: (ScannedArea) -> Unit = {},
    private val onBusyChanged: (Boolean) -> Unit = {}
) {
    @Volatile private var disposed = false
    @Volatile private var generation = 0
    private var scanning = false
    private var report: MediaInventoryReport? = null
    private var shown = 0
    private val pageSize = 25
    val view = ui.panel()
    private val status = ui.caption("").apply { visibility = View.GONE }
    private val summary = ui.auditSummary("")
    private val roots = ui.caption("")
    private val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val scanButton = ui.action("扫描并审计 Media（只读）", true) { scan() }
    private val moreButton = ui.action("查看更多审计问题") { more() }
    private fun dp(px: Int): Int = activity.rexDp(px.toFloat()).toInt()

    init {
        view.addView(ui.subheading("Media · 存量资源审计"))
        view.addView(scanButton, LinearLayout.LayoutParams(-1, dp(48)))
        view.addView(status.apply { setPadding(0, dp(10), 0, dp(8)) })
        view.addView(roots.apply { setPadding(0, dp(6), 0, dp(8)) })
        ui.addSection(view,summary)
        val issues = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        issues.addView(rows)
        issues.addView(moreButton, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(12) })
        ui.addSection(view, ui.collapsible("详细审计问题", issues, initiallyExpanded = false))
        moreButton.visibility = View.GONE
    }

    fun dispose() { generation++; disposed = true; onBusyChanged(false) }
    fun isRunning() = scanning

    fun acceptScan(area: ScannedArea) {
        if (disposed || scanning) return
        // Do not accept the "other side" cached from a Library-only scan.
        if (area.name != "Media") return
        report = MediaInventoryAuditor.audit(area)
        render()
    }

    private fun scan() {
        if (disposed || scanning || activity.isFinishing || activity.isDestroyed) return
        val ticket = ++generation
        scanning = true
        onBusyChanged(true)
        scanButton.isEnabled = false
        rows.removeAllViews()
        moreButton.visibility = View.GONE
        status.text = ""
        status.visibility = View.GONE
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        Thread {
            val snapshot = QuarkDualLibraryScanner.scanSelected(
                ScanScope.MEDIA, cookie, agent, { disposed || generation != ticket },
                { _ -> /* The centered loader owns ordinary scan progress. */ })
            activity.runOnUiThread {
                if (disposed || generation != ticket ||
                    activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                scanning = false
                onBusyChanged(false)
                scanButton.isEnabled = true
                report = MediaInventoryAuditor.audit(snapshot.media)
                onAreaScanned(snapshot.media)
                render()
            }
        }.start()
    }

    private fun render() {
        shown = 0
        rows.removeAllViews()
        val r = report ?: return
        status.text = if (r.complete) "" else "审计扫描未完成"
        status.visibility = if (r.complete) View.GONE else View.VISIBLE
        summary.flowBlock(if (r.complete) FlowTone.PREVIEW else FlowTone.WARNING,colors)
        if (!r.complete) {
            roots.text = "目录识别不可用"
            summary.text = "本次扫描不完整：不输出风险结论、不可据此整理。"
            moreButton.visibility = View.GONE
            return
        }
        roots.text = "标准电影目录：/Media/Movies" +
            (if (r.movieRoots.contains("/Media/Movies")) " · 已存在" else " · 待创建") +
            "\n标准剧集目录：/Media/TV Shows" +
            (if (r.seriesRoots.contains("/Media/TV Shows")) " · 已存在" else " · 待创建") +
            "\n旧目录只作为迁移来源，不作为目标标准。"
        summary.text = "视频文件 " + r.videoCount +
            " · 已识别规范 " + r.conformingCount +
            " · 待审核 " + r.reviewCount +
            " · 尚未归类 " + r.unclassifiedCount +
            "\n只报告问题，不会更改任何云端文件；结果由当前扫描生成，不跨次拼接。"
        more()
    }

    private fun more() {
        val r = report ?: return
        if (!r.complete) return
        val end = minOf(shown + pageSize, r.findings.size)
        for (i in shown until end) {
            val issue = r.findings[i]
            val line = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(8), dp(12), dp(8))
            }
            line.addView(ui.text(issue.code + " · 待人工审核", 13f, true))
            line.addView(ui.caption("现有：" + issue.path))
            line.addView(ui.caption(issue.message))
            if (issue.suggestion != null)
                line.addView(ui.caption("参考路径：" + issue.suggestion +
                    "（非自动重命名／Move）"))
            line.colorKey("audit:" + issue.code + ":" + issue.path)
            ui.appendGroupRow(rows, line)
        }
        shown = end
        moreButton.visibility = if (end < r.findings.size) View.VISIBLE else View.GONE
        if (end == 0 && r.reviewCount == 0)
            rows.addView(ui.caption(if (r.unclassifiedCount == 0)
                "本次规则未识别出需要人工审核的问题。"
            else "已识别分类内没有命名问题；仍有未归类视频需要人工确认。"))
        if (end == r.findings.size && r.omittedFindings > 0)
            rows.addView(ui.caption("还有 " + r.omittedFindings +
                " 条问题未在页面展开；请缩小 Media 扫描范围后重新核对。"))
    }
}
