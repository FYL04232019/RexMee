package com.rexmee.app.ui

import com.rexmee.app.core.MetadataCapabilityHost
import com.rexmee.app.core.extensions.FilenameAnalysis
import com.rexmee.app.core.extensions.OrganizeConflictStatus
import com.rexmee.app.core.extensions.OrganizeConflictTarget
import com.rexmee.app.core.ScannedArea
import com.rexmee.app.core.plugins.filenameAnalysisFailure

import android.app.Activity
import android.app.AlertDialog
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.ScaleDrawable
import android.text.TextUtils
import android.content.res.ColorStateList
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
import android.widget.CheckBox
import android.widget.ProgressBar
import android.widget.ScrollView
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.rexmee.app.core.DualScanResult
import com.rexmee.app.core.DiscoveryTitle
import com.rexmee.app.core.ApprovedScrape
import com.rexmee.app.core.ScrapeResumePreview
import com.rexmee.app.core.extensions.WorkTransfer
import com.rexmee.app.core.extensions.FolderPublicationScope
import com.rexmee.app.core.extensions.WorkApproval
import com.rexmee.app.core.MediaAutoItem
import com.rexmee.app.core.MediaAutoObjectProgress
import com.rexmee.app.core.MediaResultFormatter
import com.rexmee.app.core.MediaAutoOrganize
import com.rexmee.app.core.MediaAutoPreview
import com.rexmee.app.core.MediaAutoOutcome
import com.rexmee.app.core.ScanScope
import com.rexmee.app.core.QuarkDualLibraryScanner
import com.rexmee.app.core.RexMeeDiagnostics
import com.rexmee.app.core.MediaScrapeNaming
import com.rexmee.app.core.MediaSidecarPlanner
import com.rexmee.app.core.QuarkScrapeAssetUploader
import com.rexmee.app.core.QuarkSidecarReplacement
import com.rexmee.app.core.TmdbArtworkGallery
import com.rexmee.app.core.MediaCompanionSelection
import com.rexmee.app.core.MovieTitleChoice
import com.rexmee.app.core.DriveWebLoginPolicy
import com.rexmee.app.core.QuarkWebSessionReader
import com.rexmee.app.storage.DiscoverySettingsStore
import com.rexmee.app.core.MediaDirectoryRules
import com.rexmee.app.core.QuarkLibraryPublisher
import com.rexmee.app.core.QuarkMediaReturner
import com.rexmee.app.core.QuarkMovieOrganizer
import com.rexmee.app.core.ScannedCloudItem

/**
 * Organize is a single resource-oriented workstation.
 *
 * Scan -> choose Library/Media file -> choose one permitted operation.
 * The original, separately guarded write engines remain the only writers.
 * No scan, selection, or page switch sends a cloud write.
 */
internal class OrganizeWorkbenchPanel(
    private val activity: Activity,
    private val colors: RexMeeColors,
    private val onPageChanged: (String?) -> Unit = {},
    private val onPublicationPageChanged: (Boolean) -> Unit = {},
    private val onSearchContextChanged: (String?) -> Unit = {},
    private val onSelectionChanged: (Boolean, Int, Boolean, String) -> Unit = { _, _, _, _ -> },
    private val readFolder: (String, Int, String?, String?) -> com.rexmee.app.core.QuarkDrivePage,
    private val onSuggestFilename: (String) -> FilenameAnalysis,
    private val onCheckConflicts: (List<OrganizeConflictTarget>, ScannedArea) ->
        List<OrganizeConflictStatus>?,
    private val mediaOrganizer: com.rexmee.app.core.plugins.MediaOrganizerProvider,
    private val onRootAvailable: (Boolean) -> Unit = {},
    private val onBusyChanged: (Boolean) -> Unit = {},
    private val cleanup: com.rexmee.app.core.plugins.MediaCleanupProvider? = null,
    private val cleanupSession: () -> String? = {
        CookieManager.getInstance().getCookie(QuarkWebSessionReader.COOKIE_ORIGIN)
    }
) {
    private val ui = HubWidgets(activity, colors)
    private val candidatePosterRows = MovieCandidatePosterRows(activity, ui)
    val view = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    @Volatile private var disposed = false
    private val readOwners = mutableSetOf<Any>()
    private fun readBusySink(): (Boolean) -> Unit {
        val owner = Any()
        return { active ->
            if (active) readOwners.add(owner) else readOwners.remove(owner)
            if (!disposed) onBusyChanged(readOwners.isNotEmpty())
        }
    }
    @Volatile private var batchBusy = false
    @Volatile private var batchCancel = false
    private var activeArea = "Library"
    private var atHome = true
    private var scanResult: DualScanResult? = null
    private var selected: ScannedCloudItem? = null
    private var folderPublication: FolderPublicationScope? = null
    private enum class Operation { NONE, PUBLISH, RETURN, ROOTS }
    private var operation = Operation.NONE
    private var publicationPageVisible = false

    private fun dp(n: Int) = activity.rexDp(n.toFloat()).toInt()
    private val status = ui.caption("")
    private val homeList = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val selectionCard = ui.panel()
    private val selectionText = ui.text("", 16f, true).apply {
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
    }
    private val details = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val markRow = ui.text("", 14f, true).apply {
        setSingleLine(true)
        minimumHeight = dp(48)
        gravity = android.view.Gravity.CENTER_VERTICAL
        setOnClickListener { if (guardIdle()) selected?.let { care.selectSource(it) } }
    }
    private val currentAction = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

    private val maintenance = MediaMaintenancePanel(activity, ui,
        onCloudMutation = { invalidateAfterCloudAction() },
        onBusyChanged = readBusySink(), mediaOrganizer = mediaOrganizer)
    private val care = LibraryCarePanel(activity, ui, colors, mediaOrganizer,
        onStatusChanged = ::markUpdated, onBusyChanged = readBusySink())

    private val scanner = LibraryMediaScanPanel(activity, ui, colors, readFolder,
        onScan = { acceptScan(it) },
        onLibraryFileTap = { selectFile(it) },
        onLibraryPublish = { selectAndOpen(it, Operation.PUBLISH) },
        primaryArea = "Library",
        onMediaFileTap = { selectFile(it) },
        workbenchMode = true,
        onAutoSelected = { picked -> previewAutoMovies(picked) },
        onSelectionChanged = { active, count, all, area ->
            onSelectionChanged(active, count, all, area)
        },
        onRootAvailable = { available -> onRootAvailable(available && searchAllowed()) },
        canSelect = { !isRunning() },
        onBusyChanged = readBusySink())
    private val browserCard = ui.panel()
    // A task-only progress strip: never reserve a permanent card in Media.
    private enum class BatchPhase { IDLE, PREVIEW, EXECUTE, STOPPING }
    private var batchPhase = BatchPhase.IDLE
    private val batchFraction = Regex("""\b(\d{1,3})/(\d{1,3})\b""")
    private val batchBar = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        setPadding(dp(12), 0, dp(12), dp(8))
    }
    private val batchTitle = ui.text("", 14f, true).apply {
        gravity = Gravity.CENTER_VERTICAL
        setSingleLine(true)
    }
    private val batchSubtitle = ui.caption("").apply {
        gravity = Gravity.CENTER_VERTICAL
        setSingleLine(true)
        ellipsize = TextUtils.TruncateAt.END
        visibility = View.GONE
    }
    private val batchProgress = ProgressBar(
        activity, null, android.R.attr.progressBarStyleHorizontal).apply {
        val backgroundTrack = GradientDrawable().apply {
            setColor(this@OrganizeWorkbenchPanel.colors.outline)
            cornerRadius = dp(2).toFloat()
        }
        val filledTrack = GradientDrawable().apply {
            setColor(this@OrganizeWorkbenchPanel.colors.accent)
            cornerRadius = dp(2).toFloat()
        }
        progressDrawable = LayerDrawable(arrayOf(backgroundTrack,
            ScaleDrawable(filledTrack, Gravity.LEFT, 1f, -1f))).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
        }
        max = 1000
        progress = 0
        isIndeterminate = true
    }
    private val batchStop = ui.text("停止", 14f, true).apply {
        gravity = Gravity.CENTER
        setTextColor(colors.accent)
        isClickable = true
        isFocusable = true
        contentDescription = "停止自动整理（完成当前核验后）"
        setOnClickListener {
            if (!batchBusy || batchCancel) return@setOnClickListener
            batchCancel = true
            batchPhase = BatchPhase.STOPPING
            batchTitle.text = "停止中"
            batchSubtitle.text = ""
            batchSubtitle.visibility = View.GONE
            isEnabled = false
            visibility = View.GONE
        }
    }

    private var executionSheet: android.app.Dialog? = null

    private fun showExecution(title: String) {
        if (disposed || activity.isFinishing || activity.isDestroyed) return
        val dialog = RexMeeDialogs.bottomDialog(activity)
        executionSheet = dialog
        dialog.setCancelable(false)
        val step = ui.text("", 15f).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setPadding(0, dp(12), 0, dp(12))
        }
        val stop = ui.text("停止", 15f, true).apply {
            minimumHeight = dp(48)
            gravity = Gravity.CENTER
            setTextColor(colors.accent)
            setOnClickListener {
                batchStop.performClick()
                isEnabled = false
                text = "停止中"
            }
        }
        val watcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                step.text = listOf(batchTitle.text, batchSubtitle.text)
                    .filter { it.isNotBlank() }.joinToString("\n")
            }
        }
        batchSubtitle.text = ""
        batchTitle.text = title
        step.text = "正在处理，请稍候"
        batchTitle.addTextChangedListener(watcher)
        batchSubtitle.addTextChangedListener(watcher)
        dialog.setOnDismissListener {
            batchTitle.removeTextChangedListener(watcher)
            batchSubtitle.removeTextChangedListener(watcher)
        }
        RexMeeDialogs.showBottomReview(activity, dialog,
            flowHeading(activity, title, FlowTone.ACTIVE),
            ScrollView(activity).apply { addView(step) }, flowActions(colors, stop))
    }

    private fun showBatchProgress(phase: BatchPhase) {
        batchPhase = phase
        batchTitle.text = if (phase == BatchPhase.PREVIEW) "预览中" else "整理中"
        batchSubtitle.visibility = View.GONE
        batchProgress.isIndeterminate = true
        batchProgress.progress = 0
        batchStop.isEnabled = true
        batchStop.visibility = View.VISIBLE
        val publishing = activeArea == "Library" && phase == BatchPhase.EXECUTE &&
            selected?.area == "Library"
        if (publishing) {
            batchTitle.text = "复核来源、目标与素材"
            batchStop.contentDescription = "停止电影上架（完成当前核验后）"
            batchBar.post {
                if (!disposed && batchBar.isShown && activeArea == "Library")
                    batchBar.requestRectangleOnScreen(android.graphics.Rect(0, 0, batchBar.width, batchBar.height), true)
            }
        }
        batchBar.visibility = if (!atHome && (activeArea == "Media" || publishing))
            View.VISIBLE else View.GONE
    }

    private fun updateBatchProgress(phase: BatchPhase, message: String) {
        if (disposed || !batchBusy || batchCancel || batchPhase != phase) return
        val fraction = batchFraction.find(message)
        val index = fraction?.groupValues?.get(1)?.toIntOrNull()
        val total = fraction?.groupValues?.get(2)?.toIntOrNull()
        val label = if (phase == BatchPhase.PREVIEW) "预览中" else "整理中"
        if (index != null && total != null && total in 1..999 && index in 1..total) {
            batchTitle.text = "$label · $index/$total"
            // Before confirmation, this only reports scan position.
        } else {
            batchTitle.text = label
        }
    }

    /** Show the real worker stage, including companion files and scrape uploads. */
    private fun updateExecutionMessage(message: String) {
        if (disposed || !batchBusy || batchCancel || batchPhase != BatchPhase.EXECUTE) return
        batchTitle.text = message
        batchSubtitle.visibility = View.GONE
        // Later cloud scans and uploads have no trustworthy byte-level percentage.
        batchProgress.isIndeterminate = true
    }

    private fun updateObjectProgress(event: MediaAutoObjectProgress) {
        if (disposed || !batchBusy || batchCancel ||
            batchPhase != BatchPhase.EXECUTE || event.current !in 1..event.total) return
        batchTitle.text = "整理中 · ${event.current}/${event.total}"
        batchSubtitle.text = when (event.operation) {
            "mkdir_root" -> "创建分类目录中…"
            "mkdir_work" -> "创建对象目录中…"
            "move" -> "文件移动中…"
            "rename" -> "对象重命名中…"
            "supply" -> "资料补全中…"
            else -> "核验中…"
        }
        batchSubtitle.visibility = View.VISIBLE
        val planned = event.plannedWrites
        if (event.completed) {
            // This only finishes the movie's placement, not companions or scraping.
            batchSubtitle.text = "正片已核验，继续处理配套及刮削资料"
            batchProgress.isIndeterminate = true
        } else if (planned == null) {
            batchProgress.isIndeterminate = true
        } else {
            // One additional milestone is the final verified no-op GET.
            val verified = event.verifiedWrites.coerceAtLeast(0)
            val scaled = (verified * 1000L / (planned + 1)).toInt().coerceIn(0, 990)
            batchProgress.isIndeterminate = false
            batchProgress.setProgress(scaled, true)
        }
    }

    private fun hideBatchProgress() {
        executionSheet?.dismiss()
        executionSheet = null
        batchPhase = BatchPhase.IDLE
        if (activeArea == "Library") {
            batchTitle.text = ""
            batchStop.contentDescription = "停止自动整理（完成当前核验后）"
        }
        batchBar.visibility = View.GONE
        batchStop.visibility = View.GONE
    }

    init {
        // The organizing home uses the exact card grammar of Sources and Drives.
        listOf("Library", "Media").forEach { area ->
            val panel = ui.panel().apply {
                contentDescription = "$area，进入资源库"
                isClickable = true
                isFocusable = true
                setOnClickListener { openArea(area) }
            }
            val row = ui.row().apply { gravity = Gravity.CENTER_VERTICAL }
            val iconBox = FrameLayout(activity).apply {
                background = roundedFill(activity, colors.selected, 13f)
                addView(materialSymbolView(activity,
                    if (area == "Library") com.rexmee.app.R.drawable.ms_folder
                    else com.rexmee.app.R.drawable.ms_video_file, colors.accent),
                    FrameLayout.LayoutParams(dp(25), dp(25), Gravity.CENTER))
            }
            row.addView(iconBox, LinearLayout.LayoutParams(dp(52), dp(52)).apply {
                rightMargin = dp(12)
            })
            val body = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
            }
            body.addView(ui.threadLabel(area))
            body.addView(ui.caption(if (area == "Library") "/Library" else "/Media").apply {
                setPadding(0, dp(5), 0, 0)
            })
            row.addView(body, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(ui.pill(if (area == "Library") "资源库" else "媒体库"))
            panel.addView(row)
            homeList.addView(panel, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(10)
            })
        }
        view.addView(homeList)
        val batchRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        batchRow.addView(batchTitle, LinearLayout.LayoutParams(-2, dp(48)))
        batchRow.addView(batchSubtitle, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
            leftMargin = dp(8)
        })
        batchRow.addView(batchStop, LinearLayout.LayoutParams(dp(60), dp(48)))
        batchBar.addView(batchRow, LinearLayout.LayoutParams(-1, -2))
        batchBar.addView(batchProgress, LinearLayout.LayoutParams(-1, dp(4)))
        view.addView(batchBar, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(4)
        })
        // Like Quark Drive detail: browse files inside one native surface.
        // Entering a library is a separate screen, not a tab shown above the cards.
        browserCard.addView(scanner.view)
        view.addView(browserCard, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(4)
        })
        selectionCard.addView(selectionText)
        selectionCard.addView(details)
        selectionCard.addView(markRow, LinearLayout.LayoutParams(-1, -2))
        selectionCard.addView(status.apply { setPadding(0, dp(7), 0, dp(5)) })
        view.addView(selectionCard, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(12)
        })
        view.addView(currentAction, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(10); bottomMargin = dp(12)
        })
        currentAction.addView(maintenance.view)
        showActivePanel()
        // The home itself is read-only and requires no cloud requests.
    }

    /** Only the visible Library/Media file list exposes a page-level search. */
    fun searchContext(): String? = if (!atHome && selected == null &&
        operation == Operation.NONE && !scanner.selectionActive() && !batchBusy)
        activeArea else null
    fun searchAllowed(): Boolean = searchContext() != null
    fun canReturnToRoot() = !disposed && searchAllowed() && scanner.canReturnToRoot()
    fun returnToRoot(): Boolean {
        if (!canReturnToRoot() || maintenance.isRunning() || care.isRunning()) return false
        scanner.returnToRoot()
        return true
    }
    fun currentFileFilter(): String = scanner.floatingFilter()
    fun filterCurrentResources(keyword: String) {
        if (searchAllowed()) scanner.filterFromFloating(keyword)
    }

    fun isRunning(): Boolean = batchBusy || scanner.isRunning() ||
        maintenance.isRunning() || care.isRunning()

    fun dispose() {
        batchCancel = true
        disposed = true
        hideBatchProgress()
        candidatePosterRows.dispose()
        scanner.dispose()
        maintenance.dispose()
        care.dispose()
        readOwners.clear()
        onBusyChanged(false)
    }

    private fun guardIdle(): Boolean {
        if (disposed) return false
        if (isRunning()) {
            Toast.makeText(activity, "当前扫描或操作尚未结束", Toast.LENGTH_SHORT).show()
            return false
        }
        return true
    }

    /** Enter the Library/Media detail page; only its file listing is scanned. */
    private fun openArea(area: String) {
        if (!guardIdle() || (area != "Library" && area != "Media")) return
        activeArea = area
        atHome = false
        selected = null
        folderPublication = null
        operation = Operation.NONE
        val cached = if (area == "Library") scanResult?.library else scanResult?.media
        val needsRead = cached == null || (!cached.recursive &&
            "/$area" !in cached.browsedPaths && "/$area" !in cached.listedPaths) ||
            (cached.recursive && !cached.complete)
        scanner.setActiveArea(area)
        status.text = ""
        showActivePanel()
        onPageChanged(area)
        if (needsRead) view.post {
            if (!disposed && !atHome && activeArea == area && !scanner.isRunning())
                scanner.openCurrentFolder()
        }
    }

    data class SelectionAction(val label: String, val iconRes: Int,
                               val run: () -> Unit)

    /**
     * Only existing, verified single-resource commands or the M6-34 Media
     * batch engine are exposed. No invented batch publishing/returning.
     */
    fun selectedActions(): List<SelectionAction> {
        if (disposed || atHome || isRunning() || !scanner.selectionActive()) return emptyList()
        val picked = scanner.selectedItems()
        if (picked.isEmpty() || picked.any { it.area != activeArea }) return emptyList()
        val area = if (activeArea == "Library") scanResult?.library else scanResult?.media
        if (area == null || picked.any { file -> !area.readable(file) }) return emptyList()
        val choices = mutableListOf<SelectionAction>()
        fun add(label: String, icon: Int, run: () -> Unit) {
            choices.add(SelectionAction(label, icon, run))
        }
        if (picked.size == 1) {
            val item = picked.single()
            add("状态", com.rexmee.app.R.drawable.ms_tune) {
                if (guardIdle()) care.selectSource(item)
            }
            if (!item.folder) {
                if (activeArea == "Library") {
                    if (MediaDirectoryRules.video(item.name))
                        add("上架", com.rexmee.app.R.drawable.ms_publish) {
                            if (guardIdle()) selectAndOpen(item, Operation.PUBLISH)
                        }
                } else {
                    if (MediaDirectoryRules.video(item.name)) {
                        add("整理", com.rexmee.app.R.drawable.ms_drive_file_move) {
                            organizeSelectedResources()
                        }
                        add("刮削", com.rexmee.app.R.drawable.ms_auto_mode) {
                            previewMissingScrape(item)
                        }
                    }
                    if (MediaDirectoryRules.video(item.name))
                        add("下架", com.rexmee.app.R.drawable.ms_move_to_inbox) {
                            if (guardIdle()) selectAndOpen(item, Operation.RETURN)
                        }
                }
            } else if (activeArea == "Library") {
                add("上架", com.rexmee.app.R.drawable.ms_publish) {
                    if (guardIdle()) selectAndOpen(item, Operation.PUBLISH)
                }
            } else if (activeArea == "Media") {
                add("整理", com.rexmee.app.R.drawable.ms_drive_file_move) {
                    organizeSelectedResources()
                }
            }
            // Last action is Details; tapping a file body already opens its own
            // detail page, so avoid two nearly identical footer buttons.
            add("详情", com.rexmee.app.R.drawable.ms_info) {
                if (guardIdle()) showResourceInfo(item)
            }
        } else if (activeArea == "Media" &&
            picked.any { it.folder || MediaDirectoryRules.video(it.name) }) {
            add("整理", com.rexmee.app.R.drawable.ms_drive_file_move) {
                organizeSelectedResources()
            }
        }
        return choices
    }

    /** Shared native pull; cloud activity is strictly a bounded read-only scan. */
    fun refreshFromPull(): Boolean {
        if (disposed || isRunning() || scanner.selectionActive()) return false
        if (atHome) {
            showActivePanel()
            return true
        }
        scanner.scanActiveArea()
        return true
    }

    /** Display-layer commands; batch write safety still belongs to M6-34 engine. */
    fun toggleSelectAllCurrentFolder() = scanner.toggleSelectAllCurrent()

    fun organizeSelectedResources() {
        if (!guardIdle() || atHome || activeArea != "Media" ||
            !scanner.selectionActive()) return
        scanner.autoOrganizeSelected()
    }

    fun leaveMultiSelection() {
        if (disposed || atHome || !scanner.selectionActive() || !guardIdle()) return
        scanner.clearSelection()
    }

    private fun returnHome() {
        if (!guardIdle() || atHome) return
        scanner.clearSelection()
        atHome = true
        selected = null
        folderPublication = null
        operation = Operation.NONE
        showActivePanel()
        onPageChanged(null)
    }

    /** The global toolbar/Android Back handles detail, folders, then home. */
    fun navigateBack(): Boolean {
        if (atHome) return false
        if (!guardIdle()) return true
        if (selected != null || operation != Operation.NONE) {
            returnToResources()
            return true
        }
        if (scanner.selectionActive()) {
            scanner.clearSelection()
            return true
        }
        if (scanner.navigateUp()) return true
        returnHome()
        return true
    }

    private fun scanCurrent() {
        if (!guardIdle()) return
        scanner.scanActiveArea()
    }

    private fun acceptScan(newResult: DualScanResult) {
        if (disposed) return
        val old = selected
        val chosenOperation = operation
        scanResult = newResult
        maintenance.acceptScan(newResult.media)
        care.acceptScan(newResult)
        // Preserve selection only if FID, path, name and size still match a complete scan.
        val area = if (activeArea == "Library") newResult.library else newResult.media
        selected = if (old != null && area.readable(old) && old.area == activeArea)
            area.entries.singleOrNull { it.folder == old.folder && it.fid == old.fid &&
                it.path == old.path && it.name == old.name && it.size == old.size }
        else null
        folderPublication = null
        operation = Operation.NONE
        status.text = if (area.complete || area.browsedPaths.isNotEmpty()) "" else area.message
        if (selected != null) {
            showSelectedActions()
            if (chosenOperation != Operation.ROOTS)
                openOperation(chosenOperation)
        } else showActivePanel()
    }

    private fun selectFile(file: ScannedCloudItem) {
        if (!guardIdle()) return
        val area = if (file.area == "Library") scanResult?.library else scanResult?.media
        if ((file.folder && file.area != "Library") || area?.readable(file) != true || file.area != activeArea) {
            status.text = "文件不在当前已读取的目录中，请刷新。"
            return
        }
        // Item detail is a different screen; exit the selector before opening.
        if (scanner.selectionActive()) scanner.clearSelection()
        selected = file
        folderPublication = null
        operation = Operation.NONE
        showSelectedActions()
        status.text = ""
        showActivePanel()
    }

    private fun returnToResources() {
        if (!guardIdle()) return
        selected = null
        folderPublication = null
        operation = Operation.NONE
        showActivePanel()
        scanner.openCurrentFolder()
    }

    private fun showSelectedActions() {
        val file = selected ?: return
        selectionText.text = file.name
        details.removeAllViews()
        val info = runCatching { com.rexmee.app.core.LibraryResourcePolicy.inspect(activity, file) }.getOrNull()
        val origin = info?.origin?.takeIf { it.isNotEmpty() && it != file.path }
        val extra = if (origin == null) "" else "\n上级来源：" + origin
        details.addView(ui.collapsible("文件详情", ui.caption(file.name + "\n" + file.path + extra), compact = true))
        markRow.text = "状态     " + (if (origin != null) "上级" else "") +
            (info?.state?.label ?: "待核对") + "  ›"
    }

    private fun markUpdated(item: ScannedCloudItem) {
        if (selected?.fid == item.fid) {
            selected = item
            showSelectedActions()
        }
        scanner.clearSelection()
        scanner.scanActiveArea()
    }

    /** Same top-right overflow convention as the existing Drive detail screen. */
    fun showMoreActions() {
        if (!guardIdle() || atHome) return
        val actions = mutableListOf<RexMeeDialogs.Action>()
        fun option(label: String, action: () -> Unit) {
            actions.add(RexMeeDialogs.Action(label, action))
        }
        val file = selected
        if (file == null) {
            val area = activeArea
            option("清理") { cleanArea(area) }
            option("刷新") { scanCurrent() }
            if (activeArea == "Media") option("批量整理") { previewAutoMovies() }
            if (activeArea == "Media" && operation == Operation.NONE && !scanner.selectionActive())
                option("创建标准分类目录") { openRoots() }
            option("默认片名") {
                val preference = com.rexmee.app.storage.DefaultMovieTitle(activity)
                val languages = com.rexmee.app.storage.DefaultMovieTitle.languages
                val keys = languages.keys.toList()
                RexMeeDialogs.options(activity, "默认片名", languages.values.toTypedArray(),
                    keys.indexOf(preference.key())) { index ->
                    preference.set(keys[index])
                }
            }
        } else {
            option("详情") { showResourceInfo(file) }
            option("状态") { if (guardIdle()) care.selectSource(file) }
            if (file.area == "Library") {
                if (MediaDirectoryRules.video(file.name))
                    option("上架至 Media") { openOperation(Operation.PUBLISH) }
            } else {
                if (MediaDirectoryRules.video(file.name))
                    option("补全刮削资料／图片洗版（审核）") { previewMissingScrape(file) }
                if (MediaDirectoryRules.video(file.name))
                    option("下架回 Library") { openOperation(Operation.RETURN) }
            }
        }
        val values = if (file == null) mapOf("默认片名" to
            com.rexmee.app.storage.DefaultMovieTitle.languages.getValue(
                com.rexmee.app.storage.DefaultMovieTitle(activity).key())) else emptyMap()
        RexMeeDialogs.actions(activity, "更多操作", actions, values)
    }

    private fun cleanArea(area: String) {
        if (!guardIdle() || atHome || area != activeArea || selected != null) return
        val provider = cleanup ?: return
        batchBusy = true
        batchCancel = false
        showBatchProgress(BatchPhase.EXECUTE)
        batchBar.visibility = View.VISIBLE
        batchTitle.text = "清理 · /$area"
        batchStop.contentDescription = "停止清理"
        val cookie = cleanupSession()
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(WebSettings.getDefaultUserAgent(activity))
        Thread {
            val outcome = provider.clean(area, cookie, agent, { cleanupSession() == cookie },
                { batchCancel || disposed }) { path ->
                activity.runOnUiThread {
                    if (!disposed && batchBusy && !batchCancel) {
                        batchSubtitle.text = path
                        batchSubtitle.visibility = View.VISIBLE
                    }
                }
            }
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                if (outcome.cleared > 0 || outcome.message.startsWith("云端")) {
                    invalidateAfterCloudAction()
                    scanner.scanActiveArea()
                }
                RexMeeAlertBuilder(activity).setTitle(outcome.message)
                    .setMessage("/$area · 已核实清理 ${outcome.cleared} 个目录，跳过 ${outcome.skipped} 个")
                    .show()
            }
        }.start()
    }

    /**
     * Start from a complete Media scan. The preview only looks up TMDB metadata;
     * the single approval dialog enumerates every eligible FID/title/target.
     */
    private fun previewAutoMovies(selectedTargets: List<ScannedCloudItem>? = null) {
        if (!guardIdle() || atHome || activeArea != "Media") return
        workDirection = null
        previewMovies(selectedTargets, publishing = false)
    }

    private fun previewMovies(selectedTargets: List<ScannedCloudItem>?, publishing: Boolean, cloudId: Int? = null) {
        val area = if (publishing) "Library" else "Media"
        if (!guardIdle() || atHome || activeArea != area) return
        if (publishing && (selected == null || selectedTargets?.singleOrNull() != selected)) return
        val folderScope = if (publishing) folderPublication else null
        val organizing = !publishing && (workDirection == null || workDirection == WorkTransfer.Action.ORGANIZE)
        // The explicit task owns its scan; ordinary browsing never requires a full inventory.
        val token = try { DiscoverySettingsStore(activity.applicationContext).token() }
            catch (_: Exception) { null }
        batchCancel = false
        batchBusy = true
        showBatchProgress(BatchPhase.PREVIEW)
        val ctx = activity.applicationContext
        val cookie = CookieManager.getInstance().getCookie(QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(WebSettings.getDefaultUserAgent(activity))
        Thread {
            var reviewedArea: com.rexmee.app.core.ScannedArea? = null
            val filenameSuggestions = mutableMapOf<String, Result<FilenameAnalysis>>()
            fun analyzeFilename(name: String): FilenameAnalysis? {
                if (batchCancel || disposed) return null
                return filenameSuggestions.getOrPut(name) {
                    runCatching { onSuggestFilename(name) }
                }.getOrNull()
            }
            val preview = try {
                fun scan(): com.rexmee.app.core.ScannedArea {
                    val media = if (selectedTargets == null)
                        QuarkDualLibraryScanner.scanSelected(ScanScope.MEDIA, cookie, agent,
                            { batchCancel || disposed }, {}, reader = readFolder).media
                    else QuarkDualLibraryScanner.scanPaths(area,
                        selectedTargets.map { if (it.folder) it.path else MediaDirectoryRules.parentPath(it.path) }.toSet(),
                        emptySet(), cookie, agent, { batchCancel || disposed }, reader = readFolder,
                        descend = selectedTargets.filter { it.folder }.map { it.path }.toSet(),
                        expectedDirectories = selectedTargets.filter { it.folder }.associate { it.path to it.fid })
                    check(media.complete) { media.message }
                    folderScope?.verify(media)
                    folderScope?.hash?.let(mediaOrganizer::requireTransferRecognitionCurrent)
                    reviewedArea = media
                    return media
                }
                fun progress(message: String) {
                    activity.runOnUiThread { updateBatchProgress(BatchPhase.PREVIEW, message) }
                }
                if (organizing) {
                    val result = mediaOrganizer.previewOrganize(ctx, ::scan, selectedTargets, token,
                        { batchCancel || disposed }, ::progress, ::analyzeFilename)
                    require(result.organizePreviewHash != null) {
                        "Media Organizer 未返回已验证的整理预览规则"
                    }
                    result
                } else {
                    val file = requireNotNull(selectedTargets).single()
                    if (cloudId != null) mediaOrganizer.identifiedMovie(ctx,scan(),file,cloudId,token)
                    else {
                        val result = mediaOrganizer.previewTransferRecognition(::scan,file,
                            if (publishing) WorkTransfer.Action.PUBLISH else requireNotNull(workDirection),
                            token,{ batchCancel || disposed },::progress,::analyzeFilename)
                        require(result.transferRecognitionHash != null && result.reviews.all { it.manualPolicy != null }) {
                            "Media Organizer 未返回已验证的流转影片识别规则"
                        }
                        result
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (!disposed) {
                        batchBusy = false
                        hideBatchProgress()
                        RexMeeAlertBuilder(activity, FlowTone.ERROR).setTitle("预览失败")
                            .setMessage(e.message ?: "扫描或元数据异常")
                            .show()
                    }
                }
                return@Thread
            }
            val selectedFiles = selectedTargets.orEmpty().filterNot { it.folder }.toSet()
            val reviewedFiles = (preview.items.map { it.source } + preview.reviews.map { it.source })
                .filter { it in selectedFiles }.toSet()
            for (file in reviewedFiles) {
                if (batchCancel || disposed) break
                analyzeFilename(file.name)
            }

            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                if (batchCancel) {
                    RexMeeAlertBuilder(activity).setTitle("预览已取消")
                        .show()
                    return@runOnUiThread
                }
                showAutoPosterConfirmation(preview, selectedTargets != null, token,
                    reviewedArea ?: return@runOnUiThread, reviewedFiles, filenameSuggestions)

            }
        }.start()
    }

    private fun requireRecognitionCurrent(preview: MediaAutoPreview) {
        preview.organizePreviewHash?.let(mediaOrganizer::requirePreviewCurrent)
        preview.transferRecognitionHash?.let(mediaOrganizer::requireTransferRecognitionCurrent)
    }

    /**
     * Show exactly the manual TMDB candidate poster row for each automatic match.
     * This is ONE batch identity/write approval, not a manual Move/Rename wizard.
     */
    private fun showAutoPosterConfirmation(preview: MediaAutoPreview,
                                           selectedOnly: Boolean,
                                           token: String?,
                                           mediaSnapshot: com.rexmee.app.core.ScannedArea,
                                           filenameReviewFiles: Set<ScannedCloudItem>,
                                           filenameSuggestions: Map<String, Result<FilenameAnalysis>>) {
        if (disposed || atHome || activeArea != mediaSnapshot.name) return
        val publishing = mediaSnapshot.name == "Library"
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(8))
        }
        body.addView(ui.caption(
            "待审核 " + (preview.items.size + preview.reviews.size) +
            " 项 · 跳过 " + preview.skipped.size + " 项"
        ).apply { setPadding(0, dp(4), 0, dp(12)) })
        if (!publishing && (preview.items.isNotEmpty() || preview.reviews.isNotEmpty())) {
            body.addView(ui.caption("核对片名与配套文件，下一步查看新文件名和目标目录。").apply {
                setPadding(0, 0, 0, dp(10))
            })
        }
        val scroll = ScrollView(activity).apply { addView(body) }
        val dialog = RexMeeAlertBuilder(activity, FlowTone.PREVIEW)
            .setTitle("预览审核")
            .setView(scroll)
            .setNegativeButton("取消", null)
            .create()
        var dialogActive = true
        val titleChoices = mutableMapOf<String, MovieTitleChoice>()
        val pendingTitles = mutableSetOf<String>()
        val defaultLocale = com.rexmee.app.storage.DefaultMovieTitle(activity).key()
        val companionSelections = mutableMapOf<String, MutableSet<String>>()
        fun addFilenameSuggestion(owner: ScannedCloudItem, manualSearch: Boolean = false) {
            val result = filenameSuggestions[owner.name] ?: return
            val analysis = result.getOrElse { error ->
                body.addView(ui.caption(filenameAnalysisFailure(error)))
                return
            }
            if (manualSearch) {
                body.addView(ui.caption("Media Intelligence 未识别出片名，请手动搜索"))
            }
            if (owner !in filenameReviewFiles) return
            val details = reviewFilenameDetails(analysis, owner)
            body.addView(ui.caption(details).apply { setPadding(0, dp(4), 0, dp(8)) })
        }
        val multiple = preview.items.size + preview.reviews.size > 1
        if (multiple && !publishing && preview.reviews.isNotEmpty())
            body.addView(ui.caption("未选定作品的文件将保持原样"))
        var ordinal = 0
        fun startSource(owner: ScannedCloudItem) {
            if (!publishing && multiple) {
                body.addView(ui.subheading("作品 ${++ordinal} · " + owner.name).apply {
                    setPadding(0, dp(12), 0, dp(6))
                })
            }
        }
        fun addCompanionChoices(owner: ScannedCloudItem) {
            if (publishing) return
            body.addView(ui.collapsible("原路径", ui.caption(owner.path), compact = true))
            val candidates = MediaSidecarPlanner.candidates(mediaSnapshot, owner)
            if (candidates.isEmpty()) return
            body.addView(ui.subheading(if (multiple) "作品 $ordinal · 配套文件" else "配套文件"))
            val picked = mutableSetOf<String>()
            companionSelections[owner.fid] = picked
            for (candidate in candidates) {
                val check = CheckBox(activity).apply {
                    minimumHeight = dp(48)
                    text = candidate.kind.label + " · " + candidate.source.name +
                        "\n" + candidate.reason
                    textSize = 12f
                    isEnabled = candidate.selectable
                    isChecked = candidate.selectable && candidate.suggested
                    if (isChecked) picked.add(candidate.source.fid)
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) picked.add(candidate.source.fid)
                        else picked.remove(candidate.source.fid)
                    }
                }
                body.addView(check, LinearLayout.LayoutParams(-1, -2))
            }
        }
        val pickers = mutableListOf<Pair<com.rexmee.app.core.MediaAutoReview, TmdbCandidateReview>>()
        dialog.setOnDismissListener {
            dialogActive = false
            pickers.forEach { it.second.close() }
        }
        val valid = { dialogActive && !disposed && !atHome &&
            activeArea == mediaSnapshot.name && !activity.isFinishing && !activity.isDestroyed }

        // Use the identity just resolved from the cloud listing.
        for (item in preview.items) {
            val movie = item.candidate ?: DiscoveryTitle(
                item.tmdbId, item.title, item.originalTitle, "",
                item.year.toString(), null, null, "movie")
            startSource(item.source)
            candidatePosterRows.addRow(body, movie, item.year,
                valid = valid,
                sourcePath = if (publishing) item.source.name else null,
                posterToken = token,
                initialNamingTitle = item.title,
                initialNamingLocale = item.selectedLocale,
                autoSelectNamingLocale = defaultLocale,
                onNamingLoading = { pending ->
                    if (pending) pendingTitles.add(item.source.fid)
                    else pendingTitles.remove(item.source.fid)
                },
                onNamingSelected = { choice ->
                    titleChoices[item.source.fid] = choice
                },
                showDivider = false)
            addFilenameSuggestion(item.source)
            addCompanionChoices(item.source)
        }

        // New IDs are only suggestions until this same dialog's Confirm action.
        // An empty search result remains actionable using the inline TMDB search.
        for (review in preview.reviews) {
            startSource(review.source)
            val picker = TmdbCandidateReview(activity, ui, candidatePosterRows,
                (if (publishing || !multiple) review.source.name else ""), review.hints, review.candidates, token, valid,
                showSelectedSource = publishing,
                candidatePolicy = review.candidatePolicy,
                requireCurrent = { requireRecognitionCurrent(preview) },
                manualPolicy = review.manualPolicy)
            pickers.add(review to picker)
            body.addView(picker.view, LinearLayout.LayoutParams(-1, -2))
            addFilenameSuggestion(review.source, manualSearch = review.hints == null)
            addCompanionChoices(review.source)
        }

        if (preview.skipped.isNotEmpty()) {
            body.addView(ui.subheading("不参与本次执行的资源").apply {
                setPadding(0, dp(10), 0, dp(8))
            })
            for (reason in preview.skipped.take(24)) {
                body.addView(ui.caption("跳过：" + reason).apply {
                    setPadding(0, 0, 0, dp(7))
                })
            }
        }
        if (preview.items.isNotEmpty() || preview.reviews.isNotEmpty()) {
            // Only confirmed rows advance to the final path preview.
            if (publishing) dialog.setButton(AlertDialog.BUTTON_POSITIVE, "查看上架预览") { _, _ -> }
            else dialog.setButton(AlertDialog.BUTTON_POSITIVE, "下一步") { _, _ -> }
            dialog.setOnShowListener {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                    if (!valid()) return@setOnClickListener
                    if (pendingTitles.isNotEmpty() || pickers.any { it.second.namingPending }) {
                        Toast.makeText(activity, "正在读取片名，请稍候", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    try { requireRecognitionCurrent(preview) }
                    catch (e: Exception) {
                        Toast.makeText(activity, e.message ?: "Media Organizer 不可用，请重新预览", Toast.LENGTH_LONG).show()
                        return@setOnClickListener
                    }
                    val approvedItems = preview.items.map { item ->
                        val selectedName = titleChoices[item.source.fid]
                        if (selectedName == null) item else item.copy(
                            title = MediaScrapeNaming.safeTitle(selectedName.title),
                            selectedLocale = selectedName.key)
                    }.toMutableList()
                    for ((review, picker) in pickers) {
                        val movie = picker.selected
                        if (movie == null || movie.id <= 0 ||
                            movie.mediaType != "movie") {
                            if (multiple && !publishing) continue
                            Toast.makeText(activity, "请选择 TMDB 作品",
                                Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                        val year = movie.year.toIntOrNull()
                        if (year == null || year !in 1900..2099) {
                            if (multiple && !publishing) continue
                            Toast.makeText(activity, "TMDB 发行年份无效",
                                Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                        val original = movie.originalTitle.ifBlank { movie.title }
                        val choice = picker.namingChoice
                        val name = try {
                            val safe = MediaScrapeNaming.safeTitle(
                                choice?.title ?: original)
                            safe
                        } catch (e: Exception) {
                            if (multiple && !publishing) continue
                            Toast.makeText(activity, e.message ?: "整理目标不安全",
                                Toast.LENGTH_LONG).show()
                            return@setOnClickListener
                        }
                        approvedItems.add(MediaAutoItem(
                            review.source, name, year, movie.id,
                            movie, original, choice?.key ?: "original"))
                    }
                    if (approvedItems.isEmpty()) {
                        Toast.makeText(activity, "没有选定的作品，文件保持原样", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    val selectedCompanions = companionSelections.mapValues { it.value.toSet() }
                    dialog.dismiss()
                    showScrapeReview(preview.copy(items = approvedItems), token,
                        mediaSnapshot, selectedCompanions)
                }
            }
        }
        dialog.show()
    }


    /**
     * Already-organized movie sidecar recovery, not a new organizer entry.
     * Fresh Media GET + exact file/FID before exposing the manual write approval.
     */
    private fun previewMissingScrape(file: ScannedCloudItem) {
        if (!guardIdle() || atHome || activeArea != "Media" || file.folder ||
            !MediaDirectoryRules.video(file.name)) return
        batchBusy = true
        batchCancel = false
        showBatchProgress(BatchPhase.PREVIEW)
        val ctx = activity.applicationContext
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        val token = try { DiscoverySettingsStore(ctx).token() }
            catch (_: Exception) { null }
        Thread {
            val result = try {
                Result.success(mediaOrganizer.previewScrape(ctx, file,
                    cookie, agent, token) { batchCancel || disposed })
            } catch (e: Exception) {
                RexMeeDiagnostics.error("scrape-resume", "preview-failed", e)
                Result.failure<ScrapeResumePreview>(e)
            }
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                if (batchCancel || atHome || activeArea != "Media") return@runOnUiThread
                result.fold(onSuccess = { review ->
                    val details = review.item.scrape
                    val message = "待补资料：" + review.missing.joinToString("、").ifBlank { "无" } +
                        "\n作品目录：" + review.folderPath +
                        "\nTMDB ID：" + review.item.tmdbId +
                        "\n电影：" + (details?.title ?: review.item.title) +
                        "\n已有资料（默认保留不覆盖）：" +
                        review.existing.joinToString("、").ifBlank { "无" } +
                        "\n原位保留：" + review.retained.joinToString("、").ifBlank { "无" } +
                        "\n已经整理的正片：" + review.item.source.path +
                        (if (review.unavailable.isEmpty()) "" else
                            "\n无法补全：" + review.unavailable.joinToString("、")) +
                        "\n\n不选择图片：补全缺失项并保留已有图片。选择已存在的图片：经确认同名洗版，不留副本。"
                    val body = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(12), dp(6), dp(12), dp(8))
                    }
                    val summary = ui.caption(message)
                    body.addView(summary)
                    var approved: ApprovedScrape? = mediaOrganizer.confirmScrape(review,null,null)
                    fun showPlan(plan: ApprovedScrape?) {
                        summary.text = message + "\n\n本次确认动作：\n" +
                            (plan?.plan?.steps?.joinToString("\n") { step ->
                                step.label + "：" + when (step.action) {
                                    com.rexmee.app.core.extensions.ScrapeAction.RETAIN -> "保留 " + step.name
                                    com.rexmee.app.core.extensions.ScrapeAction.REPLACE -> "同名替换 " + step.name
                                    com.rexmee.app.core.extensions.ScrapeAction.DOWNLOAD -> "补全 " + step.name
                                    com.rexmee.app.core.extensions.ScrapeAction.GENERATE -> "生成 " + step.name
                                    com.rexmee.app.core.extensions.ScrapeAction.UNAVAILABLE -> step.reason.orEmpty()
                                }
                            } ?: "选图计划不可用，请重新选择")
                    }
                    showPlan(approved)
                    lateinit var picker: TmdbArtworkPicker
                    picker = TmdbArtworkPicker(activity, ui, review.item.gallery,
                        review.item.selectedLocale, details?.originalLanguage.orEmpty(),
                        review.existing.contains("poster"),
                        review.existing.contains("fanart"), onSelectionChanged = {
                            approved = runCatching { mediaOrganizer.confirmScrape(review,
                                picker.selectedPosterUrl(), picker.selectedBackdropUrl()) }.getOrNull()
                            showPlan(approved)
                        })
                    if (review.titleChoices.isNotEmpty()) {
                        var locale = review.item.selectedLocale
                        val language = ui.text("图片候选语言（点选）： " + locale, 14f, true).apply {
                            setTextColor(colors.accent)
                            setPadding(0, dp(14), 0, dp(10))
                            isClickable = true
                            isFocusable = true
                        }
                        language.setOnClickListener {
                            RexMeeDialogs.titleOptions(activity, review.titleChoices, locale) { choice ->
                                locale = choice.key
                                language.text = "图片候选语言（点选）： " + choice.label
                                picker.setLocale(choice.key)
                            }
                        }
                        body.addView(language)
                        body.addView(ui.caption("仅影响图片候选排序，不修改现有片名或目录"))
                    }
                    body.addView(picker.view)
                    val dialog = RexMeeAlertBuilder(activity, FlowTone.PREVIEW)
                        .setTitle("刮削资料补全与洗版审核")
                        .setView(body).setNegativeButton("取消", null)
                        .setPositiveButton("确认补全/洗版") { _, _ ->
                            val frozen = approved
                            if (frozen != null) executeMissingScrape(frozen)
                            else RexMeeAlertBuilder(activity, FlowTone.ERROR).setTitle("无法生成补全计划")
                                .setMessage("选图计划不可用，请重新审核").show()
                        }.create()
                    dialog.setOnDismissListener { picker.close() }
                    dialog.show()
                }, onFailure = { error ->
                    RexMeeAlertBuilder(activity, FlowTone.ERROR).setTitle("无法生成补全计划")
                        .setMessage(error.message ?: "未完成安全核实")
                        .show()
                })
            }
        }.start()
    }

    private fun executeMissingScrape(review: ApprovedScrape) {
        if (!guardIdle() || atHome || activeArea != "Media") return
        batchBusy = true
        batchCancel = false
        showBatchProgress(BatchPhase.EXECUTE)
        showExecution("刮削中")
        // No previously cached snapshot authorizes writes.
        invalidateAfterCloudAction()
        val ctx = activity.applicationContext
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        Thread {
            val result = try {
                mediaOrganizer.executeScrape(ctx, review, cookie, agent,
                    { batchCancel || disposed }, { message ->
                        activity.runOnUiThread {
                            if (!disposed) batchTitle.text = message
                        }
                    })
            } catch (e: Exception) {
                RexMeeDiagnostics.error("scrape-resume", "execute-failed", e)
                com.rexmee.app.core.MediaScrapeOutcome(
                    stoppedReason = "本机异常：" + (e.message ?: "请核对云端状态"))
            }
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                val details = MediaResultFormatter.compact(
                    listOf("《" + review.item.title + "》（" + review.item.year + "）") +
                        result.assetResults)
                RexMeeAlertBuilder(activity, when {
                    result.stoppedReason != null || details.isEmpty() -> FlowTone.ERROR
                    result.missing.isNotEmpty() || MediaResultFormatter.hasIssue(details) -> FlowTone.WARNING
                    else -> FlowTone.DONE
                }).setTitle(when {
                    details.isEmpty() -> "补全结果未核实"
                    result.stoppedReason != null -> "补全未完成"
                    result.missing.isNotEmpty() || MediaResultFormatter.hasIssue(details) ->
                        "补全完成 · 部分待补全"
                    else -> "补全完成"
                })
                    .setMessage(buildString {
                        append(if (details.isEmpty()) "暂无可核实的结果"
                            else details.joinToString("\n"))
                        if (result.stoppedReason != null)
                            append("\n\n原因：" + result.stoppedReason)
                    })
                    .show()
            }
        }.start()
    }

    private fun namingParameterLabel(field: String): String = when (field) {
        "source" -> "片源"
        "resolution" -> "分辨率"
        "videoCodec" -> "视频编码"
        "bitDepth" -> "位深"
        "audio" -> "音频"
        "spatialAudio" -> "空间音频"
        "hdr" -> "HDR"
        "edition" -> "版本"
        "releaseGroup" -> "发布组"
        else -> "其他"
    }

    /** Explicit second-stage GET-only scrape and resource-group preview. */
    private fun showScrapeReview(preview: MediaAutoPreview, token: String?,
                                 mediaSnapshot: com.rexmee.app.core.ScannedArea,
                                 companionSelections: Map<String, Set<String>>) {
        if (!guardIdle() || preview.items.isEmpty()) return
        val returning = mediaSnapshot.name == "Media" && workDirection == WorkTransfer.Action.RETURN
        val publishing = mediaSnapshot.name == "Library"
        val transferring = returning || publishing
        val folderScope = if (publishing) folderPublication else null
        if (transferring && (preview.items.size != 1 || preview.items.single().source != selected)) return
        batchBusy = true
        batchCancel = false
        showBatchProgress(BatchPhase.PREVIEW)
        val cookie = CookieManager.getInstance().getCookie(QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(WebSettings.getDefaultUserAgent(activity))
        Thread {
            val grouped = try {
                requireRecognitionCurrent(preview)
                val used = mutableSetOf<String>()
                preview.items.map { item ->
                    check(!batchCancel && !disposed) { "预览已取消" }
                    val naming = MediaScrapeNaming.propose(item.source.name, item.title,
                        item.year, item.tmdbId)
                    val chosen = companionSelections[item.source.fid].orEmpty()
                    val associations = if (folderScope != null) emptyList() else
                        MediaSidecarPlanner.candidates(mediaSnapshot, item.source,
                        item.tmdbId.takeIf { publishing })
                        .filter { it.selectable && (if (publishing) it.suggested else it.source.fid in chosen) }
                        .map { candidate ->
                            MediaCompanionSelection(candidate.source,
                                MediaSidecarPlanner.targetName(naming.filename, candidate),
                                candidate.kind)
                        }
                    require(associations.all { used.add(it.source.fid) }) {
                        "同一配套文件不能分配给多部电影，请调整勾选"
                    }
                    require(associations.map { it.targetName }.distinct().size == associations.size) {
                        "配套文件存在目标重名，请调整选择"
                    }
                    item.copy(companions = associations, approvedNaming = naming)
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    batchBusy = false
                    hideBatchProgress()
                    if (!batchCancel) RexMeeAlertBuilder(activity, FlowTone.ERROR).setTitle("规范命名不可用")
                        .setMessage(e.message ?: "请启用并更新 Media Intelligence")
                        .show()
                }
                return@Thread
            }
            val targetPaths = if (transferring) emptySet() else grouped.map { item ->
                MediaDirectoryRules.MOVIES + "/" + requireNotNull(item.approvedNaming).folder
            }.toSet()
            // RETURN has its own signed work plan and conflict check. Do not scan
            // or check the ordinary organize destination as a transfer target.
            val targetInventory = if (transferring) null else QuarkDualLibraryScanner.scanPaths("Media", setOf("/Media"),
                targetPaths, cookie, agent, { batchCancel || disposed }, reader = readFolder)
            val targetsBySource = if (transferring) emptyMap() else grouped.associate { item ->
                val name = requireNotNull(item.approvedNaming)
                val folder = MediaDirectoryRules.MOVIES + "/" + name.folder
                item.source.fid to (listOf(OrganizeConflictTarget(
                    "$folder/${name.filename}", item.source.fid)) + item.companions.map {
                    OrganizeConflictTarget("$folder/${it.targetName}", it.source.fid)
                })
            }
            fun checkConflicts(items: List<MediaAutoItem>) = runCatching {
                if (transferring) emptyMap()
                else {
                    val targets = items.flatMap { targetsBySource.getValue(it.source.fid) }
                    if (targets.isEmpty()) emptyMap()
                    else onCheckConflicts(targets, requireNotNull(targetInventory))?.let { targets.zip(it).toMap() }
                }
            }
            val initialConflicts = checkConflicts(grouped)
            val enriched = grouped.map { item ->
                if (batchCancel || disposed || token.isNullOrBlank()) item
                else {
                    val details = try { MetadataCapabilityHost.movieDetail(item.tmdbId, token) }
                        catch (_: Exception) { null }
                    item.copy(scrape = details)
                }
            }
            fun planItems(items: List<MediaAutoItem>) = runCatching {
                requireRecognitionCurrent(preview)
                if (items.isEmpty()) emptyList()
                else if (transferring) {
                    val item = items.single()
                    val action = if (publishing) WorkTransfer.Action.PUBLISH else WorkTransfer.Action.RETURN
                    mediaOrganizer.work(item.source, action, requireNotNull(item.approvedNaming).folder,
                        cookie, agent, { batchCancel || disposed }, onCheckConflicts,
                        folderPublication = folderScope != null) {
                        listOf(requireNotNull(if (folderScope == null) it.review(item.source, action, item)
                            else it.review(item.source, action, item, folderScope)))
                    }
                } else mediaOrganizer.workItems(items,cookie,agent,{ batchCancel || disposed },onCheckConflicts) {
                    it.reviewBatch(items)
                }
            }
            val organizing = !publishing && !returning && (workDirection == null || workDirection == WorkTransfer.Action.ORGANIZE)
            val plannedReview = organizing || transferring
            val initialPlans = if (plannedReview) planItems(enriched) else null
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                if (batchCancel || atHome || activeArea != mediaSnapshot.name) return@runOnUiThread
                // A bad filename or layout error must not terminate the process.
                try {
                val body = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), 0, dp(14), dp(4))
                }
                preview.reviews.filter { review -> grouped.none { it.source == review.source } }.forEach {
                    body.addView(ui.caption("未确认，保持原样：" + it.source.name))
                }
                val snapshot = targetInventory?.takeIf { it.complete }
                val artworkPickers = mutableMapOf<String, TmdbArtworkPicker>()
                val loadingArtworks = mutableSetOf<String>()
                var reviewOpen = true
                fun LinearLayout.addNamingField(label: String, value: String, primary: Boolean = false) {
                    addView(ui.text(label, 13f, bold = primary, secondary = !primary).apply {
                        includeFontPadding = false
                        if (primary) setTextColor(colors.accent)
                        setPadding(0, dp(3), 0, dp(3))
                    })
                    addView(ui.text(value, if (primary) 17f else 14f, bold = primary).apply {
                        includeFontPadding = false
                    })
                }
                val skippedIds = mutableSetOf<String>()
                fun includedItems() = enriched.filterNot { it.source.fid in skippedIds }
                val publicationCompanions = enriched.associate { it.source.fid to it.companions.toMutableList() }
                fun selectedItems() = includedItems().map { item ->
                    val picker = artworkPickers[item.source.fid]
                    item.copy(selectedPosterUrl = picker?.selectedPosterUrl(),
                        selectedBackdropUrl = picker?.selectedBackdropUrl(),
                        gallery = picker?.candidateGallery ?: item.gallery,
                        companions = if (publishing) publicationCompanions.getValue(item.source.fid).toList() else item.companions)
                }
                var plans = initialPlans
                val planLabels = mutableMapOf<String,TextView>()
                val returnTargets = mutableMapOf<String,Pair<TextView,TextView>>()
                val publicationPaths = mutableMapOf<String,TextView>()
                val publicationAssets = mutableMapOf<String,TextView>()

                val reviewStatus = ui.caption("").apply { visibility = View.GONE }
                body.addView(reviewStatus)
                val itemUpdates = mutableListOf<() -> Unit>()
                var conflictResults = initialConflicts
                var checkingConflicts = false
                val blocked = if (!publishing) null else runCatching {
                    markNotice(activity, enriched.single().source)
                }.getOrElse { it.message ?: "无法核实状态" }
                val publicationError = if (!publishing) null else blocked
                var confirmButton: Button? = null
                fun refreshReview() {
                    val lines = mutableListOf<String>()
                    blocked?.let {
                        reviewStatus.background = roundedFill(activity, 0x28ffac20, 12f)
                        reviewStatus.setPadding(dp(12), dp(10), dp(12), dp(10))
                        lines.add(it)
                    }
                    if (skippedIds.isNotEmpty()) {
                        lines.add("将执行 ${enriched.size - skippedIds.size} 项 · 已跳过 ${skippedIds.size} 项")
                    }
                    when {
                        checkingConflicts -> lines.add("正在重新检查目标…")
                        conflictResults.isFailure -> lines.add("Organize Conflict Check 未能完成检查。")
                    }
                    if (plannedReview && plans?.isFailure == true)
                        lines.add(plans?.exceptionOrNull()?.message ?: "实际执行计划无法核实")
                    if (publicationError != null || conflictResults.isFailure || plans?.isFailure == true)
                        reviewStatus.flowBlock(FlowTone.WARNING, colors)
                    reviewStatus.text = lines.joinToString("\n")
                    reviewStatus.visibility = if (lines.isEmpty()) View.GONE else View.VISIBLE
                    confirmButton?.apply {
                        isEnabled = publicationError == null &&
                            !checkingConflicts && (!transferring || loadingArtworks.isEmpty()) && skippedIds.size < enriched.size &&
                            (!plannedReview || plans?.getOrNull()?.let { current ->
                                current.map { it.item } == selectedItems() && current.all { ap ->
                                    val naming = requireNotNull(ap.item?.approvedNaming)
                                    val destination = if (returning) "/Library" else MediaDirectoryRules.MOVIES
                                    ap.action == (if (publishing) WorkTransfer.Action.PUBLISH else if (returning) WorkTransfer.Action.RETURN else WorkTransfer.Action.ORGANIZE) &&
                                        ap.plan.finalPath == destination + "/" + naming.folder &&
                                        ap.plan.review.names[ap.source.fid] == naming.filename
                                }
                            } == true)
                        alpha = if (isEnabled) 1f else 0.5f
                    }
                    for ((id,label) in planLabels) {
                        val plan = plans?.getOrNull()?.singleOrNull { it.source.fid == id }
                        label.text = plan?.describe().orEmpty()
                    }
                    for ((id,labels) in returnTargets) {
                        val plan = plans?.getOrNull()?.singleOrNull { it.source.fid == id }
                        labels.first.text = plan?.plan?.finalPath ?: "未核实"
                        labels.second.text = plan?.plan?.review?.names?.get(id) ?: "未核实"
                    }
                    for ((id,label) in publicationPaths) {
                        val plan = plans?.getOrNull()?.singleOrNull { it.source.fid == id }
                        label.text = plan?.let { it.plan.finalPath + "/" + it.plan.review.names.getValue(id) } ?: "未核实"
                    }
                    for ((id,label) in publicationAssets) {
                        val plan = plans?.getOrNull()?.singleOrNull { it.source.fid == id }
                        label.text = if (checkingConflicts || plan == null) "资料计划尚未核实" else {
                            fun action(slot: String): String {
                                val kept = plan.plan.review.names.values.filter { it.substringBeforeLast('.').equals(slot,true) }
                                val supplied = plan.plan.steps.filter { it.kind == WorkTransfer.Kind.SUPPLY &&
                                    it.name.substringBeforeLast('.').equals(slot,true) }
                                return when {
                                    kept.isNotEmpty() -> "保留 " + kept.joinToString("、")
                                    supplied.isNotEmpty() -> (if (slot == "movie") "生成 " else "从 TMDB 补全 ") + supplied.joinToString("、") { it.name }
                                    else -> "未安排"
                                }
                            }
                            listOf("海报：" + action("poster"), "背景图：" + action("fanart"), "NFO：" + action("movie")).joinToString("\n")
                        }
                    }
                    itemUpdates.forEach { it() }
                }
                var revision = 0
                fun refreshPlans() {
                    if (!reviewOpen || !plannedReview) return
                    val request = ++revision
                    val remaining = selectedItems()
                    checkingConflicts = true
                    refreshReview()
                    Thread {
                        val updated = checkConflicts(remaining)
                        val prepared = planItems(remaining)
                        activity.runOnUiThread {
                            if (!reviewOpen || disposed || activity.isDestroyed || revision != request) return@runOnUiThread
                            conflictResults = updated
                            plans = prepared
                            checkingConflicts = false
                            refreshReview()
                        }
                    }.start()
                }
                fun toggleSkipped(sourceId: String) {
                    if (checkingConflicts || !reviewOpen) return
                    if (!skippedIds.remove(sourceId)) skippedIds.add(sourceId)
                    if (organizing) refreshPlans()
                    else {
                        val remaining = includedItems()
                        checkingConflicts = true
                        refreshReview()
                        Thread {
                            val updated = checkConflicts(remaining)
                            activity.runOnUiThread {
                                if (!reviewOpen || disposed || activity.isDestroyed) return@runOnUiThread
                                conflictResults = updated
                                checkingConflicts = false
                                refreshReview()
                            }
                        }.start()
                    }
                }

                for (item in enriched) {
                    val sourceId = item.source.fid
                    val name = requireNotNull(item.approvedNaming)
                    MediaScrapeNaming.requireCurrent(name)
                    val planned = plans?.getOrNull()?.singleOrNull { it.source.fid == sourceId }
                    val folder = planned?.plan?.finalPath ?: if (transferring) "未核实" else MediaDirectoryRules.MOVIES + "/" + name.folder
                    val finalName = planned?.plan?.review?.names?.getValue(sourceId) ?: if (transferring) "未核实" else name.filename
                    val firstRow = body.childCount
                    val result = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        background = roundedFill(activity, colors.subtle, 14f)
                        setPadding(dp(14), dp(8), dp(14), dp(10))
                        val targetLabel = run {
                            addNamingField("目标目录", folder)
                            val label = getChildAt(childCount - 1) as TextView
                            addView(ui.gap(4))
                            label
                        }
                        addNamingField("最终文件名", finalName, primary = true)
                        if (transferring) returnTargets[sourceId] = targetLabel to (getChildAt(childCount - 1) as TextView)
                        addView(ui.gap(4))
                        if (publishing) {
                            val pathLabel = ui.caption("")
                            publicationPaths[sourceId] = pathLabel
                            addView(ui.collapsible("完整上架路径", pathLabel, compact = true))
                        }
                    }
                    if (plannedReview) {
                        val planLabel = ui.caption("")
                        planLabels[sourceId] = planLabel
                        if (folderScope != null) result.addView(planLabel)
                        else result.addView(ui.collapsible("查看执行计划",planLabel,compact=true))
                    }
                    body.addView(result, LinearLayout.LayoutParams(-1, -2).apply {
                        topMargin = dp(3)
                        bottomMargin = dp(10)
                    })
                    val conflictNotice = ui.caption("").apply { flowBlock(FlowTone.WARNING, colors) }
                    val skip = ui.action("跳过此项") { toggleSkipped(sourceId) }.apply {
                        contentDescription = "跳过此项 · " + item.source.path
                    }
                    body.addView(conflictNotice)
                    body.addView(skip, LinearLayout.LayoutParams(-2, -2).apply { skip.minimumHeight = dp(48) })
                    if (name.reviewParameters.isNotEmpty()) {
                        body.addView(ui.subheading("文件名里保留的参数").apply {
                            setPadding(dp(3), 0, dp(3), dp(5))
                        })
                        for ((index, parameter) in name.reviewParameters.withIndex()) {
                            val row = LinearLayout(activity).apply {
                                orientation = LinearLayout.HORIZONTAL
                                isBaselineAligned = false
                                gravity = Gravity.CENTER_VERTICAL
                                minimumHeight = dp(32)
                                setPadding(dp(3), dp(4), dp(3), dp(4))
                            }
                            val label = ui.text(namingParameterLabel(parameter.field), 14f, secondary = true)
                                .apply { includeFontPadding = false }
                            val value = ui.text(parameter.value).apply { includeFontPadding = false }
                            // Measure the cells at usable widths immediately so wrapped text sets the height.
                            row.addView(label, LinearLayout.LayoutParams(dp(108), -2))
                            row.addView(value, LinearLayout.LayoutParams(-1, -2))
                            body.addView(row, LinearLayout.LayoutParams(-1, -2))
                            if (index < name.reviewParameters.lastIndex) {
                                body.addView(ui.divider(), LinearLayout.LayoutParams(-1, 1))
                            }
                        }
                    }
                    if (name.reviewNotes.isNotEmpty()) {
                        body.addNamingField("命名审核提示", name.reviewNotes.joinToString("\n"))
                    }
                    val original = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        addNamingField("原文件名", item.source.name)
                        addNamingField("原路径", item.source.path)
                    }
                    body.addView(ui.divider(), LinearLayout.LayoutParams(-1, 1).apply {
                        topMargin = dp(8)
                    })
                    body.addView(ui.collapsible("原文件名与原路径", original, compact = true))
                    val scrapeDetails = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                    }
                    if (!publishing && item.companions.isNotEmpty()) {
                        scrapeDetails.addView(ui.caption("已有配套文件：\n" +
                            item.companions.joinToString("\n") {
                                it.source.name + " → " + it.targetName
                            }))
                    }
                    val known = if (transferring) planned?.plan?.review?.names?.values.orEmpty().toList()
                    else snapshot?.entries?.filter {
                        !it.folder && MediaDirectoryRules.parentPath(it.path) == folder
                    }?.map { it.name }.orEmpty() + item.companions.map { it.targetName }
                    val hasPoster = known.any { it.startsWith("poster.", true) }
                    val hasFanart = known.any { it.startsWith("fanart.", true) }
                    val hasNfo = known.any { it.equals("movie.nfo", true) }
                    fun keptArtwork(slot: String) = if (folderScope != null)
                        plans?.getOrNull()?.singleOrNull { it.source.fid == sourceId }?.plan?.review?.names?.values
                            .orEmpty().any { it.substringBeforeLast('.').equals(slot,true) }
                    else publicationCompanions.getValue(sourceId).any {
                        it.targetName.substringBeforeLast('.').equals(slot,true)
                    }
                    if (publishing) {
                        val candidates = if (folderScope != null) emptyList()
                            else MediaSidecarPlanner.candidates(mediaSnapshot,item.source,item.tmdbId)
                        if (candidates.isNotEmpty()) body.addView(ui.subheading("配套文件"))
                        for (candidate in candidates) {
                            val choice = MediaCompanionSelection(candidate.source,
                                MediaSidecarPlanner.targetName(name.filename,candidate),candidate.kind)
                            val selections = publicationCompanions.getValue(sourceId)
                            body.addView(CheckBox(activity).apply {
                                minimumHeight = dp(48)
                                text = candidate.kind.label + " · " + candidate.source.name + "\n" +
                                    (if (candidate.selectable) "目标：" + choice.targetName else candidate.reason)
                                setTextColor(colors.text)
                                isEnabled = candidate.selectable
                                isChecked = choice in selections
                                setOnCheckedChangeListener { _, checked ->
                                    if (checked) selections.add(choice) else selections.remove(choice)
                                    artworkPickers[sourceId]?.updateExisting(keptArtwork("poster"),keptArtwork("fanart"))
                                    refreshPlans()
                                }
                            })
                        }
                        body.addView(ui.subheading("上架资料"))
                        val assetLabel = ui.caption("")
                        publicationAssets[sourceId] = assetLabel
                        body.addView(assetLabel)
                    } else if (!returning && snapshot == null) body.addView(ui.caption("目标资料将在执行时重新读取；当前未核实。"))
                    else scrapeDetails.addView(ui.caption(
                        "封面：" + (if (hasPoster) "保留已有" else if (item.scrape?.posterUrl != null)
                            "从 TMDB 补全" else "无可用来源") +
                        " · 背景图：" + (if (hasFanart) "保留已有"
                            else if (item.scrape?.backdropUrl != null) "从 TMDB 补全"
                            else "无可用来源") +
                        " · NFO：" + (if (hasNfo) "保留已有"
                            else if (item.scrape != null) "生成 movie.nfo"
                            else "未获取 TMDB 详情，待补全")))
                    if (!publishing && item.scrape == null)
                        body.addView(ui.caption(if (returning) "TMDB 详情读取失败或未配置；必要资料缺失时不能下架。"
                            else "TMDB 详情读取失败或未配置；仅已确认资源继续整理，缺失资料明确报告。"))
                    if (!publishing) scrapeDetails.addView(ui.caption("字幕、外挂音轨、截图仅处理已有资源，不伪造缺失文件。"))
                    // Load image candidates only when this movie's picker is opened.
                    // A collapsed picker has no effect on the verified M6-95 flow.
                    val host = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        visibility = View.GONE
                    }
                    val openChoicesLabel =
                        "选择海报与背景图（各最多${TmdbArtworkGallery.MAX_VISIBLE_CANDIDATES}张）"
                    val openChoices = ui.text(openChoicesLabel, 14f, true).apply {
                        setTextColor(colors.accent)
                        setPadding(0, dp(10), 0, dp(8))
                        isClickable = true
                        isFocusable = true
                    }
                    openChoices.setOnClickListener {
                        val existingPicker = artworkPickers[item.source.fid]
                        if (existingPicker != null) {
                            host.visibility = if (host.visibility == View.VISIBLE)
                                View.GONE else View.VISIBLE
                            openChoices.text = if (host.visibility == View.VISIBLE)
                                "收起图片候选" else openChoicesLabel
                        } else if (loadingArtworks.add(item.source.fid)) {
                            if (transferring) refreshReview()
                            openChoices.text = "正在读取 TMDB 图片候选…"
                            Thread {
                                val gallery = try {
                                    token?.takeIf { it.isNotBlank() }?.let {
                                        MetadataCapabilityHost.movieImages(item.tmdbId, it)
                                    }
                                } catch (_: Exception) { null }
                                activity.runOnUiThread {
                                    loadingArtworks.remove(item.source.fid)
                                    if (!reviewOpen || disposed || activity.isDestroyed)
                                        return@runOnUiThread
                                    val picker = TmdbArtworkPicker(activity, ui, gallery,
                                        item.selectedLocale,
                                        item.scrape?.originalLanguage.orEmpty(),
                                        if (publishing) keptArtwork("poster") else hasPoster,
                                        if (publishing) keptArtwork("fanart") else hasFanart, missingOnly = transferring,
                                        onSelectionChanged = { refreshPlans() })
                                    artworkPickers[item.source.fid] = picker
                                    refreshPlans()
                                    host.addView(picker.view)
                                    host.visibility = View.VISIBLE
                                    openChoices.text = "收起图片候选"
                                }
                            }.start()
                        }
                    }
                    scrapeDetails.addView(openChoices)
                    scrapeDetails.addView(host)
                    body.addView(ui.collapsible("刮削资料", scrapeDetails, compact = true))
                    // Keep review rows in the scroll body's vertical layout.
                    val reviewRows = (firstRow until body.childCount).map(body::getChildAt)
                    val skippedLabel = ui.caption("已跳过 · " + item.source.path)
                    val restore = ui.action("恢复此项") { toggleSkipped(sourceId) }.apply {
                        contentDescription = "恢复此项 · " + item.source.path
                    }
                    body.addView(skippedLabel)
                    restore.minimumHeight = dp(48)
                    body.addView(restore, LinearLayout.LayoutParams(-2, -2))
                    itemUpdates.add {
                        val skipped = sourceId in skippedIds
                        reviewRows.forEach { it.visibility = if (skipped) View.GONE else View.VISIBLE }
                        skippedLabel.visibility = if (skipped) View.VISIBLE else View.GONE
                        restore.visibility = skippedLabel.visibility
                        restore.isEnabled = !checkingConflicts
                        val results = conflictResults.getOrNull().takeUnless { checkingConflicts || skipped }
                        val notices = mutableListOf<String>()
                        var hasConflict = false
                        if (!transferring && results != null) {
                            for (target in targetsBySource.getValue(sourceId)) {
                                when (results.getValue(target)) {
                                    OrganizeConflictStatus.BATCH_CONFLICT -> {
                                        notices.add("本批次目标重名：${target.path}")
                                        hasConflict = true
                                    }
                                    OrganizeConflictStatus.OCCUPIED -> {
                                        notices.add("目标已被占用：${target.path}")
                                        hasConflict = true
                                    }
                                    OrganizeConflictStatus.INCOMPLETE ->
                                        notices.add("目标未核实：${target.path}")
                                    OrganizeConflictStatus.SAME_FILE, OrganizeConflictStatus.AVAILABLE -> Unit
                                }
                            }
                        }
                        conflictNotice.text = notices.joinToString("\n")
                        conflictNotice.visibility = if (notices.isEmpty()) View.GONE else View.VISIBLE
                        skip.visibility = if (!publishing && !returning && (hasConflict || plans?.isFailure == true) && !skipped) View.VISIBLE else View.GONE
                    }
                }
                val tone = if (publicationError == null) FlowTone.PREVIEW else FlowTone.WARNING
                val title = if (returning) flowHeading(activity, "下架审核", tone)
                    else flowHeading(activity, if (publishing) "上架预览" else "整理与刮削审核", tone)
                val scroll = ScrollView(activity).apply {
                    isFillViewport = false
                    isVerticalScrollBarEnabled = false
                    addView(body, FrameLayout.LayoutParams(-1, -2))
                }
                refreshReview()
                RexMeeAlertBuilder(activity, tone).setCustomTitle(title)
                    .setView(scroll).setNegativeButton("取消", null)
                    .setPositiveButton("确认执行") { _, _ ->
                        try {
                            preview.transferRecognitionHash?.let(mediaOrganizer::requireTransferRecognitionCurrent)
                            check(publicationError == null && !checkingConflicts && (!transferring || loadingArtworks.isEmpty()))
                            val items = selectedItems()
                            val approved = if (!plannedReview) emptyList() else requireNotNull(plans).getOrThrow()
                            check(!plannedReview || approved.map { it.item } == items)
                            if (transferring) {
                                val frozen = approved.single()
                                check(frozen.action == (if (publishing) WorkTransfer.Action.PUBLISH else WorkTransfer.Action.RETURN) &&
                                    frozen.source == selected && frozen.folderScope == folderScope)
                                workDirection = null
                                reviewFolder(frozen.source, frozen.action, frozen.item, frozen, preview.transferRecognitionHash)
                            } else startAutoMovies(preview.copy(items = items), approved)
                        } catch (e: Exception) {
                            android.util.Log.e("RexMeeOrganize",
                                "M6-87 confirmed review action failed", e)
                            RexMeeAlertBuilder(activity, FlowTone.ERROR).setTitle(if (publishing) "上架未执行" else if (returning) "下架未执行" else "整理未执行")
                                .setMessage("确认后发生本机异常；请核实当前云端状态。" +
                                    "\n错误：" + e.javaClass.simpleName + " · " +
                                    (e.message ?: "未知 UI 异常"))
                                .show()
                        }
                    }.create().also { dialog ->
                        dialog.setOnDismissListener {
                            reviewOpen = false
                            artworkPickers.values.forEach { it.close() }
                        }
                        dialog.show()
                        confirmButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                        if (blocked != null) confirmButton?.text = "禁止上架"
                        styleFlowButtons(dialog, colors)
                        refreshReview()
                    }
                } catch (e: Exception) {
                    android.util.Log.e("RexMeeOrganize",
                        "M6-87 scrape review render failed", e)
                    RexMeeAlertBuilder(activity, FlowTone.ERROR).setTitle("预览审核异常")
                        .setMessage("审核界面未能显示；没有由该界面发起网盘写入。" +
                            "\n错误：" + e.javaClass.simpleName + " · " +
                            (e.message ?: "无法生成审核内容"))
                        .show()
                }
            }
        }.start()
    }

    private fun startAutoMovies(preview: MediaAutoPreview, approved: List<WorkApproval>) {
        check(workDirection != WorkTransfer.Action.RETURN && workDirection != WorkTransfer.Action.PUBLISH) {
            "流转必须执行已审核的流转计划"
        }
        workDirection = null
        if (!guardIdle() || atHome || activeArea != "Media" || preview.items.isEmpty()) return
        batchCancel = false
        batchBusy = true
        RexMeeDiagnostics.record("organize", "confirmed-execution",
            "approved-items=" + preview.items.size)
        showBatchProgress(BatchPhase.EXECUTE)
        showExecution("整理中")
        invalidateAfterCloudAction()
        val ctx = activity.applicationContext
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        Thread {
            val outcome = try {
                require(approved.map { it.item } == preview.items)
                mediaOrganizer.requirePreviewCurrent(requireNotNull(preview.organizePreviewHash))
                mediaOrganizer.workItems(preview.items,cookie,agent,{ batchCancel || disposed },onCheckConflicts) {
                    it.executeBatch(ctx,approved,{ batchCancel || disposed },
                        { event -> activity.runOnUiThread { updateObjectProgress(event) } },
                        { message -> activity.runOnUiThread { updateExecutionMessage(message) } })
                }
            } catch (e: Exception) {
                MediaAutoOutcome(0,0,0,true,e.message ?: "审核已失效")
            }
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                if (!outcome.stopped) {
                    batchProgress.isIndeterminate = false
                    batchProgress.setProgress(1000, false)
                }
                batchBusy = false
                hideBatchProgress()
                OrganizeResultSheet.show(activity, outcome, preview.items.size) {
                    if (!disposed && !atHome && operation == Operation.NONE)
                        scanner.openCurrentFolder()
                }
            }
        }.start()
    }

    private fun showResourceInfo(file: ScannedCloudItem) {
        val dialog = RexMeeDialogs.bottomDialog(activity)
        val heading = ui.subheading(file.name).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val info = runCatching { com.rexmee.app.core.LibraryResourcePolicy.inspect(activity, file) }.getOrNull()
        val origin = info?.origin?.takeIf { it.isNotEmpty() && it != file.path }
        val description = file.name + "\n路径：" + file.path + "\nFID：" + file.fid +
            (origin?.let { "\n上级来源：" + it } ?: "")
        val scroll = ScrollView(activity).apply {
            addView(ui.collapsible("查看完整详情", ui.caption(description), compact = true))
        }
        val row = ui.text("状态    " + (if (origin != null) "上级" else "") +
            (info?.state?.label ?: "待核对") + "  ›", 14f, true).apply {
            minimumHeight = dp(48)
            gravity = android.view.Gravity.CENTER_VERTICAL
            setSingleLine(true)
            setOnClickListener {
                dialog.dismiss()
                if (guardIdle()) care.selectSource(file)
            }
        }
        RexMeeDialogs.showBottomReview(activity, dialog, heading, scroll, row)
    }

    private fun selectAndOpen(file: ScannedCloudItem, next: Operation) {
        selectFile(file) // Existing complete-scan, identity and in-flight guards.
        val actual = selected
        if (actual != null && actual.fid == file.fid && actual.path == file.path &&
            actual.name == file.name && actual.area == file.area) openOperation(next)
    }

    /** The UI only chooses a folder and displays the organizer's work candidates. */
    private fun openFolderPublication(folder: ScannedCloudItem) {
        if (!guardIdle() || atHome || activeArea != "Library" || !folder.folder) return
        selected = folder
        folderPublication = null
        batchBusy = true
        batchCancel = false
        showBatchProgress(BatchPhase.PREVIEW)
        val cookie = CookieManager.getInstance().getCookie(QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(WebSettings.getDefaultUserAgent(activity))
        Thread {
            val result = runCatching {
                mediaOrganizer.folderPublicationCandidates(folder,cookie,agent,
                    { batchCancel || disposed }) { name -> runCatching { onSuggestFilename(name) }.getOrNull() }
            }
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                if (batchCancel || atHome || activeArea != "Library" || selected != folder) return@runOnUiThread
                result.onFailure {
                    RexMeeAlertBuilder(activity, FlowTone.ERROR).setTitle("上架预览失败")
                        .setMessage(it.message ?: "无法核实选中目录").show()
                }.onSuccess { works ->
                    fun choose(scope: FolderPublicationScope) {
                        if (!guardIdle() || selected != folder || atHome || activeArea != "Library") return
                        folderPublication = scope
                        selected = scope.representative
                        reviewFolder(scope.representative,WorkTransfer.Action.PUBLISH)
                    }
                    if (works.size == 1) choose(works.single())
                    else RexMeeDialogs.actions(activity,"选择上架作品",works.map { scope ->
                        RexMeeDialogs.Action(scope.label, { choose(scope) })
                    })
                }
            }
        }.start()
    }

    private var workDirection: WorkTransfer.Action? = null

    private fun reviewFolder(file: ScannedCloudItem, action: WorkTransfer.Action,
                             item: MediaAutoItem? = null, approved: WorkApproval? = null,
                             recognitionHash: String? = null) {
        if (!guardIdle() || atHome || activeArea != file.area) return
        val folderScope = if (action == WorkTransfer.Action.PUBLISH) approved?.folderScope ?: folderPublication else null
        batchBusy = true
        batchCancel = false
        showBatchProgress(if (approved == null) BatchPhase.PREVIEW else BatchPhase.EXECUTE)
        val verb = when (action) {
            WorkTransfer.Action.RETURN -> "下架"
            WorkTransfer.Action.PUBLISH -> "上架"
            WorkTransfer.Action.ORGANIZE -> "整理"
            else -> "刮削"
        }
        if (approved != null) showExecution(verb + "中")
        val cookie = CookieManager.getInstance().getCookie(QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(WebSettings.getDefaultUserAgent(activity))
        val ctx = activity.applicationContext
        Thread {
            var cloudId: Int? = null
            var outcome: WorkTransfer.Result? = null
            val result = runCatching {
                recognitionHash?.let(mediaOrganizer::requireTransferRecognitionCurrent)
                folderScope?.hash?.let(mediaOrganizer::requireTransferRecognitionCurrent)
                mediaOrganizer.work(file,action,item?.approvedNaming?.folder,cookie,agent,{ batchCancel || disposed },onCheckConflicts,
                    folderPublication = folderScope != null) { session ->
                    if (approved == null) (if (folderScope == null) session.review(file,action,item)
                        else session.review(file,action,item,folderScope)).also { cloudId = session.recognizedId }
                    else {
                        outcome = session.execute(ctx,approved) { batchCancel || disposed }
                        approved
                    }
                }
            }
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                val done = outcome
                val reReview = action == WorkTransfer.Action.PUBLISH && approved != null && (approved.item != null || folderScope != null) &&
                    !batchCancel && (done == null || done.issue != null && done.verified.isEmpty() && !done.uncertain)
                if (approved != null && !reReview) invalidateAfterCloudAction()
                if (approved == null && (batchCancel || atHome || activeArea != file.area)) return@runOnUiThread
                val review = result.getOrNull()
                fun reopenPublication() {
                    val review = requireNotNull(approved)
                    if (folderScope != null) openFolderPublication(folderScope.folder)
                    else if (recognitionHash == null) reviewFolder(review.source,action)
                    else previewMovies(listOf(review.source), publishing = true)
                }
                when {
                    result.isFailure -> {
                        val failure = result.exceptionOrNull()?.message ?: "未核实，请重新预览"
                        val reason = if (action == WorkTransfer.Action.RETURN && approved != null)
                            failure + "。请重新审核下架目标。"
                        else if (reReview)
                            failure + "。未写入，请重新审核上架目标。"
                        else if (action == WorkTransfer.Action.PUBLISH && approved?.item != null && done != null)
                            failure + "。请刷新并核对已完成步骤，不要重复上架。" else failure
                        val conflict = listOf("冲突", "占用", "重名").any { it in reason }
                        RexMeeAlertBuilder(activity, if (conflict) FlowTone.WARNING else FlowTone.ERROR)
                            .setTitle(if (conflict) "发现冲突" else "流程已停止")
                            .setMessage(reason).apply {
                                if (reReview) setNegativeButton("取消",null)
                                    .setPositiveButton("重新审核") { _, _ -> reopenPublication() }
                            }.show()
                    }
                    done != null -> {
                        val complete = done.issue == null && !done.uncertain
                        val tone = when {
                            complete -> FlowTone.DONE
                            done.uncertain || done.verified.isNotEmpty() -> FlowTone.WARNING
                            else -> FlowTone.ERROR
                        }
                        val body = LinearLayout(activity).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(dp(16), dp(8), dp(16), dp(8))
                            done.issue?.let { addView(ui.text(it.toString(), 15f, true)) }
                            if (action == WorkTransfer.Action.PUBLISH && approved?.item != null &&
                                done.issue != null && done.verified.isEmpty() && !done.uncertain)
                                addView(ui.text("未写入，请刷新后重新审核上架目标。"))
                            if (done.uncertain) addView(ui.text("最后一步未核实，请刷新后重新预览"))
                            addView(ui.subheading("已核实 " + done.verified.size + " 步"))
                            approved?.let { addView(ui.text("目标位置：" + it.plan.finalPath)) }
                            if (done.verified.isNotEmpty()) addView(ui.collapsible("查看逐项记录",
                                ui.text(done.verified.joinToString("\n") { it.name }), compact = true))
                        }
                        RexMeeAlertBuilder(activity, tone)
                            .setTitle(if (complete) verb + "完成" else "操作未全部完成")
                            .setView(body).apply {
                                if (reReview) setNegativeButton("取消",null)
                                    .setPositiveButton("重新审核") { _, _ -> reopenPublication() }
                            }.show()
                    }
                    review == null -> {
                        workDirection = action
                        previewMovies(listOf(file), publishing = action == WorkTransfer.Action.PUBLISH, cloudId = cloudId)
                    }
                    else -> {
                        val summary = LinearLayout(activity).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(dp(16), dp(8), dp(16), dp(8))
                            val steps = review.plan.steps
                            if (steps.isEmpty()) addView(ui.text("已到位，无需写入"))
                            for (step in steps.filter { it.kind == WorkTransfer.Kind.RENAME }) {
                                addView(ui.caption("新名称"))
                                addView(ui.text(step.name, 17f, true))
                            }
                            addView(ui.caption("最终位置"))
                            addView(ui.text(review.plan.finalPath, 15f, true))
                            if (steps.isNotEmpty()) addView(ui.text(verb + " · 共 " + steps.size + " 步"))
                            addView(ui.collapsible("查看原名及逐项计划", ui.text(review.describe()), compact = true))
                        }
                        val dialog = RexMeeAlertBuilder(activity, FlowTone.PREVIEW).setTitle("作品目录审核")
                            .setView(summary).setNegativeButton("取消", null)
                        if (review.plan.steps.isNotEmpty()) dialog.setPositiveButton("确认执行") { _, _ ->
                            reviewFolder(file,action,item,review,recognitionHash)
                        }
                        dialog.show()
                    }
                }
            }
        }.start()
    }

    private fun openOperation(next: Operation) {
        if (!guardIdle()) return
        val file = selected
        if (next != Operation.NONE && next != Operation.ROOTS &&
            file == null) return
        if (next == Operation.RETURN && file != null) {
            reviewFolder(file, WorkTransfer.Action.RETURN)
            return
        }
        if (next == Operation.PUBLISH) {
            val blocker = mediaOrganizer.unavailableReason()
            if (blocker != null) {
                RexMeeAlertBuilder(activity, FlowTone.ERROR).setTitle("暂时无法上架")
                    .setMessage(blocker)
                    .show()
                return
            }
            if (file != null) {
                if (file.folder) openFolderPublication(file)
                else reviewFolder(file, WorkTransfer.Action.PUBLISH)
                return
            }
        }
        operation = next
        showActivePanel()
    }

    private fun openRoots() {
        if (!guardIdle() || activeArea != "Media") return
        operation = Operation.ROOTS
        selected = null
        folderPublication = null
        status.text = "仅在确认后创建缺少的标准分类目录；不会自动移动资源。"
        showActivePanel()
    }


    private fun showActivePanel(revealPublication: Boolean = false) {
        val publishing = !atHome && operation == Operation.PUBLISH
        val selectedVisible = selected != null &&
            operation != Operation.ROOTS && !publishing
        val inDetail = publishing || selected != null ||
            operation == Operation.ROOTS
        homeList.visibility = if (atHome) View.VISIBLE else View.GONE
        if (atHome) batchBar.visibility = View.GONE
        browserCard.visibility = if (!atHome && !inDetail) View.VISIBLE else View.GONE
        selectionCard.visibility = if (!atHome && selectedVisible) View.VISIBLE else View.GONE
        currentAction.visibility = if (atHome || operation == Operation.NONE) View.GONE else View.VISIBLE
        maintenance.view.visibility = if (operation == Operation.ROOTS) View.VISIBLE else View.GONE
        if (publishing != publicationPageVisible || revealPublication) {
            publicationPageVisible = publishing
            onPublicationPageChanged(publishing)
        }
        onSearchContextChanged(searchContext())
    }

    private fun invalidateAfterCloudAction() {
        // A prior location can never authorize another action after a cloud write.
        scanResult = null
        scanner.invalidateSnapshot()
        selected = null
        folderPublication = null
        status.text = "正在核对云端操作结果。旧位置已失效，刷新当前目录即可。"
        // Leave the active operation pane visible so its success / pending feedback
        // and GET-only recovery button remain reachable after the worker completes.
        showActivePanel()
    }
}

internal fun reviewFilenameDetails(analysis: FilenameAnalysis, owner: ScannedCloudItem) = buildString {
    append("Media Intelligence · 文件名推断")
    if (analysis.title.isNotBlank()) append("\n").append(analysis.title)
    analysis.year?.let { append(" · ").append(it) }
    val tags = analysis.tags.map { it.canonical }.distinct()
    if (tags.isNotEmpty()) append("\n").append(tags.joinToString(" · ", limit = 6))
    analysis.suggestedName?.takeIf { it != owner.name }?.let {
        append("\n命名建议：").append(it)
    }
}
