package com.rexmee.app.ui

import android.app.Activity
import android.text.TextUtils
import android.text.Editable
import android.text.TextWatcher
import com.rexmee.app.core.LibraryResourcePolicy
import com.rexmee.app.core.LibraryCareState
import com.rexmee.app.core.MediaDirectoryRules
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.rexmee.app.core.DriveWebLoginPolicy
import com.rexmee.app.core.DualScanResult
import com.rexmee.app.core.MediaScanPlanner
import com.rexmee.app.core.MediaInventoryAuditor
import com.rexmee.app.core.QuarkDualLibraryScanner
import com.rexmee.app.core.QuarkWebSessionReader
import com.rexmee.app.core.ScanSuggestion
import com.rexmee.app.core.ScannedArea
import com.rexmee.app.core.ScannedCloudItem
import com.rexmee.app.core.ScanScope

/** Read-only scan panel: UI starts a bounded worker only after explicit user tap. */
internal class LibraryMediaScanPanel(
    private val activity: Activity,
    private val ui: HubWidgets,
    private val colors: RexMeeColors,
    private val onScan: (DualScanResult) -> Unit = {},
    private val onMediaAreaScanned: (ScannedArea) -> Unit = {},
    private val onLibraryFileTap: (ScannedCloudItem) -> Unit = {},
    private val primaryArea: String = "Library",
    private val onMediaFileTap: (ScannedCloudItem) -> Unit = {},
    private val workbenchMode: Boolean = false
) {
    @Volatile private var disposed = false
    @Volatile private var generation = 0
    private var scanning = false
    private var result: DualScanResult? = null
    private var lastLibraryAt: Long? = null
    private var lastMediaAt: Long? = null
    private var previews = emptyList<ScanSuggestion>()
    private var shownLibrary = 0
    private var shownMedia = 0
    private var shownPreview = 0
    private val pageSize = 40
    private var activeArea = if (primaryArea == "Media") "Media" else "Library"
    private var problemPaths = emptySet<String>()
    private val searchField = ui.input("搜索文件名或路径")
    private lateinit var librarySection: LinearLayout
    private lateinit var mediaSection: LinearLayout
    private lateinit var reviewSection: LinearLayout
    val view = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val status = ui.caption("未扫描：点击按钮后只读取云盘，不修改资源。")
    private val libraryButton = ui.action("扫描 Library") { start(ScanScope.LIBRARY) }
    private val mediaButton = ui.action("扫描 Media") { start(ScanScope.MEDIA) }
    private val allButton = ui.action("扫描全部", true) { start(ScanScope.BOTH) }
    private val libCount = ui.caption("尚未读取")
    private val medCount = ui.caption("尚未读取")
    private val previewCount = ui.caption("扫描 Media 后生成建议")
    private val libRows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val medRows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val previewRows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val moreLib = ui.action("Library · 加载更多") { more("Library") }
    private val moreMed = ui.action("Media · 加载更多") { more("Media") }
    private val morePreview = ui.action("审计问题 · 加载更多") { more("Preview") }
    private fun dp(n: Int) = activity.rexDp(n.toFloat()).toInt()

    init {
        val top = ui.panel()
        if (workbenchMode) {
            top.addView(ui.subheading("资源列表"))
            top.addView(ui.caption("按库查看真实网盘资源。浏览只读；操作前仍需实时核对。")
                .apply { setPadding(0, dp(6), 0, dp(9)) })
            top.addView(searchField, LinearLayout.LayoutParams(-1, dp(48)))
        } else {
            top.addView(ui.subheading("Library / Media · 只读扫描"))
            top.addView(ui.caption("只读扫描真实英文目录；点击 Library 的视频文件可交给上方上架面板。" +
                "扫描不会移动、重命名、删除或创建资源。").apply {
                setPadding(0, dp(7), 0, dp(12))
            })
            val buttons = ui.row()
            buttons.addView(libraryButton, LinearLayout.LayoutParams(0, dp(48), 1f))
            buttons.addView(mediaButton, LinearLayout.LayoutParams(0, dp(48), 1f))
            top.addView(buttons)
            top.addView(allButton, LinearLayout.LayoutParams(-1, dp(48)).apply {
                topMargin = dp(8)
            })
            top.addView(ui.caption("单库扫描供浏览与 TMDB 识别；上架／下架需同次双库扫描，执行前仍在线核验。")
                .apply { setPadding(0, dp(8), 0, dp(4)) })
        }
        top.addView(status.apply { setPadding(0, dp(10), 0, 0) })
        view.addView(top)
        librarySection = section("Library · 资源库", libCount, libRows, moreLib)
        mediaSection = section("Media · 发布库", medCount, medRows, moreMed)
        reviewSection = section("Media 存量审计问题 · 仅预览",
            previewCount, previewRows, morePreview)
        view.addView(librarySection,
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        view.addView(mediaSection,
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        view.addView(reviewSection,
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        moreLib.visibility = View.GONE
        moreMed.visibility = View.GONE
        morePreview.visibility = View.GONE
        if (workbenchMode) {
            searchField.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    displayRows()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
            setActiveArea(activeArea)
        }
    }
    private fun section(title: String, counter: TextView,
                        rows: LinearLayout, more: View): LinearLayout {
        val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        body.addView(counter.apply { setPadding(0, dp(6), 0, dp(10)) })
        body.addView(rows)
        body.addView(more, LinearLayout.LayoutParams(-1, dp(44)))
        return if (workbenchMode) ui.panel().apply {
            addView(ui.subheading(title))
            addView(body)
        } else ui.collapsible(title, body,
            initiallyExpanded = title.startsWith("Library") && primaryArea == "Library")
    }

    /** One scan instance serves both libraries, never fabricates a joint scan. */
    fun setActiveArea(area: String) {
        require(area == "Library" || area == "Media")
        activeArea = area
        if (!workbenchMode) return
        librarySection.visibility = if (area == "Library") View.VISIBLE else View.GONE
        mediaSection.visibility = if (area == "Media") View.VISIBLE else View.GONE
        reviewSection.visibility = View.GONE
        searchField.setText("")
        displayRows()
    }

    fun scanActiveArea() {
        if (!workbenchMode) return
        start(if (activeArea == "Library") ScanScope.LIBRARY else ScanScope.MEDIA)
    }

    fun scanBothAreas() { start(ScanScope.BOTH) }

    fun invalidateSnapshot() {
        if (disposed || scanning) return
        result = null
        previews = emptyList()
        problemPaths = emptySet()
        shownLibrary = 0; shownMedia = 0; shownPreview = 0
        libRows.removeAllViews(); medRows.removeAllViews(); previewRows.removeAllViews()
        moreLib.visibility = View.GONE
        moreMed.visibility = View.GONE
        morePreview.visibility = View.GONE
        libCount.text = "请重新扫描"; medCount.text = "请重新扫描"
        status.text = "上一步云端操作可能改变目录；原扫描结果已失效，请重新扫描。"
    }

    private fun displayRows() {
        if (!workbenchMode) return
        shownLibrary = 0; shownMedia = 0
        libRows.removeAllViews(); medRows.removeAllViews()
        more("Library"); more("Media")
    }

    /** Reuse a session snapshot for browsing only. No cached scan bypasses write-time GET. */
    fun acceptScan(snapshot: DualScanResult) {
        if (disposed || scanning) return
        result = snapshot
        lastLibraryAt = null
        lastMediaAt = null
        displaySnapshot(snapshot)
        status.text = "已恢复本次会话只读扫描结果；真实上架／下架前仍需重新核实。"
    }

    private fun displaySnapshot(snapshot: DualScanResult) {
        val audit = MediaInventoryAuditor.audit(snapshot.media)
        problemPaths = if (audit.complete) audit.findings.map { it.path }.toSet()
            else emptySet()
        previews = MediaScanPlanner.preview(snapshot.media)
        shownLibrary = 0; shownMedia = 0; shownPreview = 0
        libRows.removeAllViews(); medRows.removeAllViews(); previewRows.removeAllViews()
        libCount.text = summary(snapshot.library, lastLibraryAt)
        medCount.text = summary(snapshot.media, lastMediaAt)
        previewCount.text = if (audit.complete)
            audit.videoCount.toString() + " 个视频 · " +
            audit.reviewCount + " 个待审核问题 · " +
            audit.unclassifiedCount + " 个未归类视频" +
            if (audit.omittedFindings > 0) "（问题列表仅展示前 600 条）" else ""
        else "Media 扫描未完整完成，不能输出标准化建议"
        more("Library"); more("Media")
        if (!workbenchMode) more("Preview")
    }

    fun isRunning() = scanning

    fun dispose() {
        generation++
        disposed = true
    }

    private fun start(scope: ScanScope) {
        if (disposed || scanning || activity.isFinishing || activity.isDestroyed) return
        val ticket = ++generation
        scanning = true
        libraryButton.isEnabled = false
        mediaButton.isEnabled = false
        allButton.isEnabled = false
        status.text = when (scope) {
            ScanScope.LIBRARY -> "正在扫描 Library（只读）…"
            ScanScope.MEDIA -> "正在扫描 Media（只读）…"
            ScanScope.BOTH -> "正在依次扫描 Library / Media（只读）…"
        }
        // Android CookieManager must be consulted on the main thread.
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val ua = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        Thread {
            val scanned = QuarkDualLibraryScanner.scanSelected(scope, cookie, ua,
                { disposed || ticket != generation },
                { progress ->
                    activity.runOnUiThread {
                        if (!disposed && ticket == generation) status.text = progress
                    }
                })
            activity.runOnUiThread {
                if (disposed || ticket != generation ||
                    activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                scanning = false
                libraryButton.isEnabled = true
                mediaButton.isEnabled = true
                allButton.isEnabled = true
                val prior = result
                val stamp = System.currentTimeMillis()
                // Other-side snapshots can be displayed, never authorize a transaction.
                val snapshot = DualScanResult(
                    if (scope == ScanScope.MEDIA)
                        prior?.library ?: notScanned("Library") else scanned.library,
                    if (scope == ScanScope.LIBRARY)
                        prior?.media ?: notScanned("Media") else scanned.media,
                    scope == ScanScope.BOTH &&
                        scanned.library.complete && scanned.media.complete
                )
                if (scope != ScanScope.MEDIA) lastLibraryAt = stamp
                if (scope != ScanScope.LIBRARY) lastMediaAt = stamp
                result = snapshot
                onScan(snapshot)
                if (scope != ScanScope.LIBRARY) onMediaAreaScanned(scanned.media)
                displaySnapshot(snapshot)
                status.text = when {
                    snapshot.jointlyScanned ->
                        "双库已同次完整扫描 · 真正操作前仍重新核验"
                    (scope == ScanScope.LIBRARY && scanned.library.complete) ||
                        (scope == ScanScope.MEDIA && scanned.media.complete) ->
                        "单库扫描完成 · 其他库旧数据仅供浏览；上架／下架请扫描全部"
                    else -> "扫描未完整完成，仅展示已读取部分；请检查网络或目录"
                }
            }
        }.start()
    }

    private fun notScanned(name: String) =
        ScannedArea(name, null, emptyList(), false, "本次会话尚未扫描")

    private fun summary(area: ScannedArea, time: Long?): String {
        val at = time?.let {
            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it))
        } ?: "会话快照"
        return (if (area.complete) "完整" else "不完整") +
            " · 扫描于 " + at + "（会话快照） · " + area.folders +
            " 文件夹 · " + area.files + " 文件 · " + area.message
    }

    private fun more(which: String) {
        val current = result ?: return
        when (which) {
            "Library" -> {
                val entries = filtered(current.library.entries)
                val end = minOf(shownLibrary + pageSize, entries.size)
                for (i in shownLibrary until end) addItem(libRows, entries[i])
                shownLibrary = end
                moreLib.visibility = if (end < entries.size) View.VISIBLE else View.GONE
            }
            "Media" -> {
                val entries = filtered(current.media.entries)
                val end = minOf(shownMedia + pageSize, entries.size)
                for (i in shownMedia until end) addItem(medRows, entries[i])
                shownMedia = end
                moreMed.visibility = if (end < entries.size) View.VISIBLE else View.GONE
            }
            "Preview" -> {
                val end = minOf(shownPreview + pageSize, previews.size)
                for (i in shownPreview until end) addPreview(previews[i])
                shownPreview = end
                morePreview.visibility = if (end < previews.size) View.VISIBLE else View.GONE
            }
        }
    }

    private fun filtered(entries: List<ScannedCloudItem>): List<ScannedCloudItem> {
        if (!workbenchMode) return entries
        val q = searchField.text.toString().trim()
        return entries.filter { q.isEmpty() || it.path.contains(q, ignoreCase = true) }
    }

    private fun rowStatus(item: ScannedCloudItem): String {
        if (item.folder) return "文件夹"
        if (item.area == "Library") {
            return try {
                when (LibraryResourcePolicy.inspect(activity.applicationContext, item).state) {
                    LibraryCareState.NORMAL -> "普通"
                    LibraryCareState.PROTECTED -> "保全"
                    LibraryCareState.RESTRICTED -> "受限"
                }
            } catch (_: Exception) { "状态异常 · 禁止上架" }
        }
        if (!MediaDirectoryRules.video(item.name)) return "其他文件"
        if (item.path in problemPaths) return "待核对"
        val parent = MediaDirectoryRules.parentPath(item.path)
        val folder = MediaDirectoryRules.segments(parent).lastOrNull().orEmpty()
        return if (MediaDirectoryRules.movieWorkFolder(parent) &&
            MediaDirectoryRules.movieVideoMatchesFolder(item.name, folder)) "目录规范"
            else "待整理／待确认"
    }

    private fun addItem(host: LinearLayout, item: ScannedCloudItem) {
        val line = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val indent = (item.path.count { it == '/' } - 2).coerceIn(0, 5)
            setPadding(dp(indent * 8), dp(7), 0, dp(7))
        }
        val top = ui.row()
        top.addView(materialSymbolView(activity,
            if (item.folder) com.rexmee.app.R.drawable.ms_folder
            else QuarkFileTypeIcons.resourceFor(item.name),
            if (item.folder) colors.accent else colors.secondaryText),
            LinearLayout.LayoutParams(dp(20), dp(20)).apply { rightMargin = dp(8) })
        top.addView(ui.text(item.name, 12f, item.folder).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            contentDescription = item.path
        }, LinearLayout.LayoutParams(0, -2, 1f))
        line.addView(top)
        line.addView(ui.caption(
            (if (workbenchMode) rowStatus(item) + " · " else "") +
                item.path + " · ID: " + item.fid.take(10)).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.MIDDLE
        })
        if (item.area == "Library" && !item.folder &&
            result?.library?.complete == true) {
            line.isClickable = true
            line.isFocusable = true
            line.contentDescription = "选择 Library 资源（识别或审核）：" + item.path
            line.setOnClickListener { onLibraryFileTap(item) }
        } else if (workbenchMode && item.area == "Media" && !item.folder &&
            result?.media?.complete == true) {
            line.isClickable = true
            line.isFocusable = true
            line.contentDescription = "选择 Media 资源：" + item.path
            line.setOnClickListener { onMediaFileTap(item) }
        }
        host.addView(line)
        host.addView(ui.divider(), LinearLayout.LayoutParams(-1, dp(1)))
    }

    private fun addPreview(s: ScanSuggestion) {
        val line = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(9), 0, dp(9))
        }
        line.addView(ui.text(s.label, 13f, true))
        line.addView(ui.caption("现有：" + s.original))
        line.addView(ui.caption("建议：" + (s.suggested ?: "无法安全推断，等待人工核验")))
        line.addView(ui.caption(s.reason))
        previewRows.addView(line)
        previewRows.addView(ui.divider(), LinearLayout.LayoutParams(-1, dp(1)))
    }
}
