package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.text.TextUtils
import android.text.Editable
import android.text.TextWatcher
import com.rexmee.app.core.LibraryResourcePolicy
import com.rexmee.app.core.LibraryCareState
import com.rexmee.app.core.LibraryCareBlocked
import com.rexmee.app.core.MediaDirectoryRules
import com.rexmee.app.core.MediaMixedNameSort
import android.view.View
import android.view.Gravity
import android.widget.FrameLayout
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.LinearLayout
import android.widget.TextView
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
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
    private val workbenchMode: Boolean = false,
    private val onAutoSelected: (List<ScannedCloudItem>) -> Unit = {},
    private val onSelectionChanged: (Boolean, Int, Boolean, String) -> Unit = { _, _, _, _ -> },
    private val canSelect: () -> Boolean = { true },
    private val onBusyChanged: (Boolean) -> Unit = {}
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
    private var browsingFolder = "/Library"
    private var cloudPage = 1
    private var cloudMore = false
    private var cloudFolder = ""
    private var cloudLoading = false
    private var selecting = false
    // Persist selection across folder navigation, never across a cloud rescan.
    private val selectedResources = LinkedHashMap<String, ScannedCloudItem>()
    private val browserRows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val browserPath = ui.caption("/Library")
    private val browserEmpty = ui.caption("").apply { visibility = View.GONE }
    private val browserMore = ui.action("加载更多") {
        val area = if (activeArea == "Library") result?.library else result?.media
        val count = filtered(area?.entries.orEmpty()).size
        val shown = if (activeArea == "Library") shownLibrary else shownMedia
        if (shown < count) more(activeArea)
        else if (cloudFolder == browsingFolder && cloudMore && searchField.text.isNullOrBlank())
            loadCloudPage()
    }
    val view = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val status = ui.caption("").apply { visibility = View.GONE }
    private val libraryButton = ui.action("扫描 Library") { start(ScanScope.LIBRARY) }
    private val mediaButton = ui.action("扫描 Media") { start(ScanScope.MEDIA) }
    private val allButton = ui.action("扫描全部", true) { start(ScanScope.BOTH) }
    private val libCount = ui.caption("尚未读取")
    private val medCount = ui.caption("尚未读取")
    private val previewCount = ui.caption("尚未扫描")
    private val libRows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val medRows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val previewRows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val moreLib = ui.action("Library · 加载更多") { more("Library") }
    private val moreMed = ui.action("Media · 加载更多") { more("Media") }
    private val morePreview = ui.action("审计问题 · 加载更多") { more("Preview") }
    private fun dp(n: Int) = activity.rexDp(n.toFloat()).toInt()

    init {
        if (workbenchMode) {
            // Mirror the native Drive file browser: compact controls, path and flat rows.
            // No enclosing resource card or duplicated scan-panel controls.
            // Search controls are hosted by the global floating-search controller.
            // Keep searchField as the read-only snapshot filter owner.
            // Single path line: the global header Back handles folder navigation.
            view.addView(browserPath.apply {
                gravity = Gravity.CENTER_VERTICAL
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.START
            }, LinearLayout.LayoutParams(-1, dp(40)).apply {
                topMargin = dp(8)
            })
            // Breadcrumb is the folder navigator while taps toggle selection.
            browserPath.setOnClickListener { showFolderNavigator() }
            view.addView(status.apply {
                maxLines = 2
                visibility = View.GONE
            }, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(8)
            })
            view.addView(browserEmpty)
            view.addView(browserRows)
            view.addView(browserMore, LinearLayout.LayoutParams(-1, dp(44)).apply {
                topMargin = dp(8)
            })
            browserMore.visibility = View.GONE
            searchField.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    displayRows()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
            setActiveArea(activeArea)
        } else {
            val top = ui.panel()
            top.addView(ui.subheading("Library / Media · 只读扫描"))
            val buttons = ui.row()
            buttons.addView(libraryButton, LinearLayout.LayoutParams(0, dp(48), 1f))
            buttons.addView(mediaButton, LinearLayout.LayoutParams(0, dp(48), 1f))
            top.addView(buttons)
            top.addView(allButton, LinearLayout.LayoutParams(-1, dp(48)).apply {
                topMargin = dp(8)
            })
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
        }
        moreLib.visibility = View.GONE
        moreMed.visibility = View.GONE
        morePreview.visibility = View.GONE
    }
    private fun section(title: String, counter: TextView,
                        rows: LinearLayout, more: View): LinearLayout {
        val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        body.addView(counter.apply { setPadding(0, dp(6), 0, dp(10)) })
        body.addView(rows)
        body.addView(more, LinearLayout.LayoutParams(-1, dp(44)))
        return ui.collapsible(title, body,
            initiallyExpanded = title.startsWith("Library") && primaryArea == "Library")
    }

    /** The right-side circle, not long-press or a Select button, starts selection. */
    private fun completeCurrentArea(): Boolean =
        if (activeArea == "Library") result?.library?.complete == true
        else result?.media?.complete == true

    fun startSelection(): Boolean {
        if (!workbenchMode || disposed || scanning || !canSelect() || !completeCurrentArea()) return false
        selecting = true
        updateSelectionBar()
        displayRows()
        return true
    }

    fun clearSelection() {
        selecting = false
        selectedResources.clear()
        if (workbenchMode) {
            updateSelectionBar()
            displayRows()
        }
    }

    fun selectedItems(): List<ScannedCloudItem> =
        if (selecting && completeCurrentArea()) selectedResources.values.toList()
        else emptyList()

    private fun toggleSelected(item: ScannedCloudItem) {
        if (!workbenchMode || disposed || scanning || !canSelect() || !completeCurrentArea()) {
            Toast.makeText(activity, "请先完成当前库的只读扫描", Toast.LENGTH_SHORT).show()
            return
        }
        val entries = if (activeArea == "Library") result?.library?.entries
            else result?.media?.entries
        if (item.area != activeArea || entries?.count { it == item } != 1) return
        if (selectedResources.containsKey(item.fid))
            selectedResources.remove(item.fid)
        else selectedResources[item.fid] = item
        // Quark-like: removing the final check restores ordinary browsing.
        selecting = selectedResources.isNotEmpty()
        updateSelectionBar()
        displayRows()
    }

    private fun updateSelectionBar() {
        if (!workbenchMode) return
        browserPath.isClickable = selecting
        browserPath.setTextColor(if (selecting) colors.accent else colors.secondaryText)
        val entries = if (activeArea == "Library") result?.library?.entries.orEmpty()
            else result?.media?.entries.orEmpty()
        val current = filtered(entries)
        val allCurrent = current.isNotEmpty() &&
            current.all { selectedResources.containsKey(it.fid) }
        onSelectionChanged(selecting, selectedResources.size, allCurrent, activeArea)
    }

    /** Select all means this folder or explicit search, never unrelated Media files. */
    fun toggleSelectAllCurrent() {
        if (disposed || scanning || !selecting || !canSelect() || !completeCurrentArea()) return
        val entries = if (activeArea == "Library") result?.library?.entries.orEmpty()
            else result?.media?.entries.orEmpty()
        val current = filtered(entries)
        if (current.isEmpty()) return
        val all = current.all { selectedResources.containsKey(it.fid) }
        for (item in current) {
            if (all) selectedResources.remove(item.fid)
            else selectedResources[item.fid] = item
        }
        selecting = selectedResources.isNotEmpty()
        updateSelectionBar()
        displayRows()
    }

    /** The existing Media batch engine receives ONLY explicitly selected FIDs. */
    fun autoOrganizeSelected() {
        if (disposed || scanning || !selecting || activeArea != "Media" ||
            result?.media?.complete != true || selectedResources.isEmpty()) return
        onAutoSelected(selectedResources.values.toList())
    }

    fun selectionActive(): Boolean = selecting

    /** Normal tap opens folders; while selecting use breadcrumb to navigate. */
    private fun showFolderNavigator() {
        if (!workbenchMode || disposed || scanning || !selecting ||
            !completeCurrentArea()) return
        val root = "/$activeArea"
        val entries = if (activeArea == "Library") result?.library?.entries.orEmpty()
            else result?.media?.entries.orEmpty()
        val folders = entries.filter { it.folder &&
            MediaDirectoryRules.parentPath(it.path) == browsingFolder }
            .let { MediaMixedNameSort.sorted(it) }
        val choices = mutableListOf<Pair<String, String>>()
        if (browsingFolder != root) {
            val parent = browsingFolder.substringBeforeLast('/', root)
                .takeIf { it.startsWith(root) && it.isNotBlank() } ?: root
            choices.add("..  返回上一级" to parent)
        }
        for (folder in folders) choices.add(folder.name to folder.path)
        if (choices.isEmpty()) return
        RexMeeDialogs.options(activity, "目录导航 · " + browsingFolder,
            choices.map { it.first }.toTypedArray()) { index ->
            if (disposed || scanning || !selecting) return@options
            browsingFolder = choices[index].second
            searchField.setText("")
            loadBrowsingFolder()
        }
    }


    /** Used by Organize's global back control before leaving the library detail. */
    fun navigateUp(): Boolean {
        if (disposed || scanning || !workbenchMode) return false
        // Back clears a global search before leaving the library browser.
        if (searchField.text.toString().isNotBlank()) {
            searchField.setText("")
            return true
        }
        if (browsingFolder == "/$activeArea") return false
        navigateParent()
        return true
    }

    private fun navigateParent() {
        if (!workbenchMode || scanning) return
        val root = "/$activeArea"
        if (browsingFolder == root) return
        browsingFolder = browsingFolder.substringBeforeLast('/', root)
            .takeIf { it.startsWith(root) && it.isNotBlank() } ?: root
        loadBrowsingFolder()
    }

    private fun updateEmptyState(count: Int, complete: Boolean) {
        if (!workbenchMode) return
        browserEmpty.visibility = View.GONE
    }

    /** One scan instance serves both libraries, never fabricates a joint scan. */
    fun setActiveArea(area: String) {
        require(area == "Library" || area == "Media")
        activeArea = area
        if (!workbenchMode) return
        selecting = false
        selectedResources.clear()
        updateSelectionBar()
        browsingFolder = "/$area"
        searchField.setText("")
        displayRows()
    }

    fun floatingFilter(): String = searchField.text.toString()

    fun filterFromFloating(query: String) {
        if (disposed || scanning || !workbenchMode || selecting) return
        searchField.setText(query)
        val area = if (activeArea == "Library") result?.library else result?.media
        // An explicit search retains its all-directory semantics; browsing does not.
        if (query.isNotBlank() && area?.recursive != true) {
            start(if (activeArea == "Library") ScanScope.LIBRARY else ScanScope.MEDIA)
        } else displayRows()
    }

    private fun loadBrowsingFolder(force: Boolean = false) {
        if (disposed || scanning || !workbenchMode) return
        val area = if (activeArea == "Library") result?.library else result?.media
        if (!force && area?.complete == true &&
            (area.recursive || browsingFolder in area.listedPaths)) {
            displayRows()
            return
        }
        if (force) cloudFolder = ""
        loadCloudPage(reset = true)
    }

    fun scanActiveArea() {
        if (!workbenchMode) return
        if (searchField.text.toString().isNotBlank())
            start(if (activeArea == "Library") ScanScope.LIBRARY else ScanScope.MEDIA)
        else loadBrowsingFolder(force = true)
    }

    fun openCurrentFolder() = loadBrowsingFolder()

    private fun loadCloudPage(reset: Boolean = false) {
        if (disposed || scanning || cloudLoading || activity.isFinishing || activity.isDestroyed) return
        val areaName = activeArea
        val path = browsingFolder
        val prior = if (areaName == "Library") result?.library else result?.media
        val fid = if (path == "/$areaName") prior?.rootFid
            else prior?.entries?.singleOrNull { it.folder && it.path == path }?.fid
        if (fid == null) {
            val ticket = ++generation
            cloudLoading = true
            onBusyChanged(true)
            val cookie = CookieManager.getInstance().getCookie(QuarkWebSessionReader.COOKIE_ORIGIN)
            val ua = DriveWebLoginPolicy.desktopBrowserUserAgent(WebSettings.getDefaultUserAgent(activity))
            Thread {
                val (listing, morePages) = QuarkDualLibraryScanner.browseFirstPage(
                    areaName, path, prior, cookie, ua)
                activity.runOnUiThread {
                    if (disposed || ticket != generation || activity.isFinishing || activity.isDestroyed)
                        return@runOnUiThread
                    cloudLoading = false
                    onBusyChanged(false)
                    if (!listing.complete) {
                        status.text = listing.message
                        status.visibility = View.VISIBLE
                        return@runOnUiThread
                    }
                    val pair = result
                    result = DualScanResult(
                        if (areaName == "Library") listing else pair?.library ?: notScanned("Library"),
                        if (areaName == "Media") listing else pair?.media ?: notScanned("Media"))
                    cloudFolder = path
                    cloudPage = 2
                    cloudMore = morePages
                    status.visibility = View.GONE
                    displayRows()
                }
            }.start()
            return
        }
        val page = if (reset || cloudFolder != path) 1 else cloudPage
        if (page > 1 && !cloudMore) return
        val ticket = ++generation
        cloudLoading = true
        onBusyChanged(true)
        browserMore.visibility = View.GONE
        val cookie = CookieManager.getInstance().getCookie(QuarkWebSessionReader.COOKIE_ORIGIN)
        val ua = DriveWebLoginPolicy.desktopBrowserUserAgent(WebSettings.getDefaultUserAgent(activity))
        Thread {
            val response = QuarkDriveBrowser.listFolder(fid, page, cookie, ua)
            activity.runOnUiThread {
                if (disposed || ticket != generation || activity.isFinishing || activity.isDestroyed)
                    return@runOnUiThread
                cloudLoading = false
                onBusyChanged(false)
                if (response.status != QuarkWebReadStatus.VERIFIED_READ) {
                    status.text = "第 " + page + " 页读取失败：" + response.status
                    status.visibility = View.VISIBLE
                    cloudMore = true
                    browserMore.visibility = View.VISIBLE
                    return@runOnUiThread
                }
                val retained = if (page == 1) prior?.entries.orEmpty().filterNot {
                    it.path.startsWith(path + "/")
                } else prior?.entries.orEmpty()
                val rows = response.entries.map {
                    ScannedCloudItem(areaName, it.fid, fid, path + "/" + it.name,
                        it.name, it.isDirectory, it.sizeBytes)
                }
                val updated = ScannedArea(areaName, prior?.rootFid,
                    (retained + rows).distinctBy { it.fid }, true, "当前目录分页",
                    recursive = false, listedPaths = prior?.listedPaths.orEmpty()
                        .filterNot { page == 1 && (it == path || it.startsWith(path + "/")) }
                        .toSet() + if (response.hasMore) emptySet() else setOf(path))
                val previousPair = result
                result = DualScanResult(
                    if (areaName == "Library") updated else previousPair?.library ?: notScanned("Library"),
                    if (areaName == "Media") updated else previousPair?.media ?: notScanned("Media"))
                cloudFolder = path
                cloudPage = page + 1
                cloudMore = response.hasMore
                status.visibility = View.GONE
                displayRows()
            }
        }.start()
    }

    fun scanBothAreas() { start(ScanScope.BOTH) }

    fun invalidateSnapshot() {
        if (disposed || scanning) return
        result = null
        cloudFolder = ""
        cloudMore = false
        cloudPage = 1
        previews = emptyList()
        selectedResources.clear()
        selecting = false
        updateSelectionBar()
        problemPaths = emptySet()
        shownLibrary = 0; shownMedia = 0; shownPreview = 0
        libRows.removeAllViews(); medRows.removeAllViews(); previewRows.removeAllViews()
        moreLib.visibility = View.GONE
        moreMed.visibility = View.GONE
        morePreview.visibility = View.GONE
        libCount.text = "请重新扫描"; medCount.text = "请重新扫描"
        status.text = "资源位置已更新，点击刷新重新读取。"
        if (workbenchMode) status.visibility = View.GONE
        if (workbenchMode) displayRows()
    }

    private fun displayRows() {
        if (!workbenchMode) return
        val area = if (activeArea == "Library") result?.library else result?.media
        if (area?.complete == true &&
            browsingFolder != "/$activeArea" &&
            area.entries.none { it.folder && it.path == browsingFolder }) {
            browsingFolder = "/$activeArea"
        }
        shownLibrary = 0; shownMedia = 0
        browserRows.removeAllViews()
        browserPath.text = browsingFolder +
            (if (searchField.text.toString().isNotBlank()) " · 搜索全部目录" else "")
        more(activeArea)
        if (cloudFolder == browsingFolder && searchField.text.isNullOrBlank())
            browserMore.visibility = if (cloudMore || shownLibrary < filtered(result?.library?.entries.orEmpty()).size && activeArea == "Library" || shownMedia < filtered(result?.media?.entries.orEmpty()).size && activeArea == "Media") View.VISIBLE else View.GONE
        updateEmptyState(filtered(area?.entries.orEmpty()).size, area?.complete == true)
        // Refresh the top select-all state when the breadcrumb changes folders.
        updateSelectionBar()
    }

    /** Reuse a session snapshot for browsing only. No cached scan bypasses write-time GET. */
    fun acceptScan(snapshot: DualScanResult) {
        if (disposed || scanning) return
        result = snapshot
        selectedResources.clear()
        selecting = false
        updateSelectionBar()
        lastLibraryAt = null
        lastMediaAt = null
        displaySnapshot(snapshot)
        status.text = "已恢复本次会话只读扫描结果；真实上架／下架前仍需重新核实。"
        if (workbenchMode) status.visibility = if ((if (activeArea == "Library") snapshot.library else snapshot.media).complete) View.GONE else View.VISIBLE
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
        if (workbenchMode) displayRows()
        else { more("Library"); more("Media"); more("Preview") }
    }

    fun isRunning() = scanning

    fun dispose() {
        generation++
        disposed = true
        onBusyChanged(false)
    }

    private fun start(scope: ScanScope, folderRead: Boolean = false) {
        if (disposed || scanning || activity.isFinishing || activity.isDestroyed) return
        val ticket = ++generation
        scanning = true
        onBusyChanged(true)
        // Preserve only unchanged selections during ordinary folder navigation.
        if (!folderRead) { selectedResources.clear(); selecting = false }
        updateSelectionBar()
        libraryButton.isEnabled = false
        mediaButton.isEnabled = false
        allButton.isEnabled = false
        status.visibility = View.GONE
        status.text = ""
        // Android CookieManager must be consulted on the main thread.
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val ua = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        val priorRead = result
        val requestedPath = browsingFolder
        val requestedArea = activeArea
        Thread {
            val scanned = if (folderRead) {
                val prior = if (requestedArea == "Library") priorRead?.library else priorRead?.media
                val listing = QuarkDualLibraryScanner.browseFolder(requestedArea, requestedPath,
                    prior, cookie, ua, { disposed || ticket != generation })
                DualScanResult(if (requestedArea == "Library") listing else notScanned("Library"),
                    if (requestedArea == "Media") listing else notScanned("Media"), false)
            } else QuarkDualLibraryScanner.scanSelected(scope, cookie, ua,
                { disposed || ticket != generation },
                { _ -> /* Scanning stays silent. */ })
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
                val current = if (requestedArea == "Library") snapshot.library else snapshot.media
                selectedResources.entries.removeAll { (_, item) ->
                    !current.complete || current.entries.none { it == item }
                }
                selecting = selectedResources.isNotEmpty()
                onScan(snapshot)
                if (scope != ScanScope.LIBRARY) onMediaAreaScanned(scanned.media)
                displaySnapshot(snapshot)
                val complete = (scope == ScanScope.LIBRARY && scanned.library.complete) ||
                    (scope == ScanScope.MEDIA && scanned.media.complete) || snapshot.jointlyScanned
                status.text = if (complete) "" else if (folderRead) current.message else "扫描未完成"
                status.visibility = if (complete) View.GONE else View.VISIBLE
                onBusyChanged(false)
            }
        }.start()
    }

    private fun notScanned(name: String) =
        ScannedArea(name, null, emptyList(), false, "本次会话尚未扫描")

    private fun summary(area: ScannedArea, time: Long?): String {
        val at = time?.let {
            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it))
        } ?: "会话快照"
        return (if (area.complete && area.recursive) "完整" else if (area.complete) "局部" else "不完整") +
            " · 扫描于 " + at + "（会话快照） · " + area.folders +
            " 文件夹 · " + area.files + " 文件 · " + area.message
    }

    private fun more(which: String) {
        val current = result ?: return
        when (which) {
            "Library" -> {
                val entries = filtered(current.library.entries)
                val end = minOf(shownLibrary + pageSize, entries.size)
                for (i in shownLibrary until end)
                    addItem(if (workbenchMode) browserRows else libRows, entries[i])
                shownLibrary = end
                if (workbenchMode) browserMore.visibility =
                    if (activeArea == "Library" && end < entries.size) View.VISIBLE else View.GONE
                else moreLib.visibility = if (end < entries.size) View.VISIBLE else View.GONE
            }
            "Media" -> {
                val entries = filtered(current.media.entries)
                val end = minOf(shownMedia + pageSize, entries.size)
                for (i in shownMedia until end)
                    addItem(if (workbenchMode) browserRows else medRows, entries[i])
                shownMedia = end
                if (workbenchMode) browserMore.visibility =
                    if (activeArea == "Media" && end < entries.size) View.VISIBLE else View.GONE
                else moreMed.visibility = if (end < entries.size) View.VISIBLE else View.GONE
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
        val visible = if (q.isNotEmpty())
            entries.filter { it.path.contains(q, ignoreCase = true) }
        else entries.filter {
            MediaDirectoryRules.parentPath(it.path) == browsingFolder
        }
        // Same local mixed Pinyin/English ordering for folders, normal rows and search.
        return MediaMixedNameSort.sorted(visible)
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
            } catch (e: LibraryCareBlocked) {
                // A local publication-policy inconsistency is independent of
                // the explicitly requested, read-only media plugin operation.
                "上架状态待核对 · " + e.detail.take(60)
            } catch (_: Exception) {
                "本地上架状态无法确认 · 不影响只读媒体分析"
            }
        }
        if (!MediaDirectoryRules.video(item.name)) return "其他文件"
        if (item.path in problemPaths) return "待核对"
        val parent = MediaDirectoryRules.parentPath(item.path)
        val folder = MediaDirectoryRules.segments(parent).lastOrNull().orEmpty()
        return if (MediaDirectoryRules.movieWorkFolder(parent) &&
            MediaDirectoryRules.movieVideoMatchesFolder(item.name, folder)) "目录规范"
            else "待整理／待确认"
    }

    private fun addBrowserItem(host: LinearLayout, item: ScannedCloudItem) {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(11), 0, dp(11))
            minimumHeight = dp(60)
            isFocusable = true
            contentDescription = (if (item.folder) "文件夹 " else "文件 ") + item.name
        }
        row.addView(materialSymbolView(activity,
            if (item.folder) com.rexmee.app.R.drawable.ms_folder
            else QuarkFileTypeIcons.resourceFor(item.name),
            if (item.folder) colors.accent else colors.secondaryText),
            LinearLayout.LayoutParams(dp(24), dp(24)).apply { rightMargin = dp(12) })
        val labels = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(ui.text(item.name, 14f, item.folder).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        })
        labels.addView(ui.caption(rowStatus(item) +
            (if (searchField.text.toString().isNotBlank()) " · " + item.path else "")).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.MIDDLE
        })
        row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
        // Official Google Material Symbols only, bundled as Android vectors.
        // Tapping the circle selects; tapping the file/folder body retains browsing.
        val checked = selectedResources.containsKey(item.fid)
        row.isSelected = checked
        if (checked) row.background = roundedFill(activity, colors.selected, 12f)
        val circleControl = FrameLayout(activity).apply {
            isClickable = true
            isFocusable = true
            contentDescription = (if (checked) "取消选择：" else "选择资源：") + item.name
            val circleRes = if (checked)
                com.rexmee.app.R.drawable.ms_check_circle_filled
            else com.rexmee.app.R.drawable.ms_radio_button_unchecked
            addView(materialSymbolView(activity, circleRes,
                if (checked) colors.accent else colors.secondaryText),
                FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
            setOnClickListener { toggleSelected(item) }
        }
        if (item.folder) {
            row.isClickable = true
            row.setOnClickListener {
                if (scanning || disposed) return@setOnClickListener
                browsingFolder = item.path
                searchField.setText("")
                loadBrowsingFolder()
            }
        } else if (item.area == "Library" && result?.library?.complete == true) {
            row.isClickable = true
            row.setOnClickListener { if (!scanning) onLibraryFileTap(item) }
        } else if (item.area == "Media" && result?.media?.complete == true) {
            row.isClickable = true
            row.setOnClickListener { if (!scanning) onMediaFileTap(item) }
        }
        row.addView(circleControl, LinearLayout.LayoutParams(dp(44), dp(44)))
        host.addView(row)
    }

    private fun addItem(host: LinearLayout, item: ScannedCloudItem) {
        if (workbenchMode) {
            addBrowserItem(host, item)
            return
        }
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
            if (workbenchMode) rowStatus(item) +
                (if (searchField.text.toString().isNotBlank()) " · " + item.path else "")
            else item.path + " · ID: " + item.fid.take(10)).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.MIDDLE
        })
        if (workbenchMode && item.folder) {
            line.isClickable = true
            line.isFocusable = true
            line.contentDescription = "进入文件夹：" + item.path
            line.setOnClickListener {
                browsingFolder = item.path
                searchField.setText("")
                displayRows()
            }
        } else if (item.area == "Library" && !item.folder &&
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
