package com.rexmee.app.ui

import com.rexmee.app.core.MetadataCapabilityHost
import com.rexmee.app.core.extensions.PublicationReview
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
import com.rexmee.app.core.MediaScrapeRecovery
import com.rexmee.app.core.ScrapeResumePreview
import com.rexmee.app.core.MediaAutoItem
import com.rexmee.app.core.MediaAutoObjectProgress
import com.rexmee.app.core.MediaResultFormatter
import com.rexmee.app.core.MediaAutoOrganize
import com.rexmee.app.core.MediaAutoPreview
import com.rexmee.app.core.MediaAutoOutcome
import com.rexmee.app.core.EmptyFolderReview
import com.rexmee.app.core.QuarkMediaEmptyFolderCleaner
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
import com.rexmee.app.core.QuarkMediaMaintainer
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
    private val onBusyChanged: (Boolean) -> Unit = {}
) {
    private val ui = HubWidgets(activity, colors)
    private val candidatePosterRows = MovieCandidatePosterRows(activity, ui)
    val view = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private var disposed = false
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
    private enum class Operation { NONE, PUBLISH, CARE, ORGANIZE, RETURN, ROOTS, RECOVERY }
    private var operation = Operation.NONE
    private var publicationPageVisible = false

    private fun dp(n: Int) = activity.rexDp(n.toFloat()).toInt()
    private val status = ui.caption("")
    private val homeList = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val selectionCard = ui.panel()
    private val selectionText = ui.text("", 14f, true)
    private val currentAction = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

    private val maintenance = MediaMaintenancePanel(activity, ui, colors,
        onCloudMutation = { invalidateAfterCloudAction() },
        embedded = true, onBusyChanged = readBusySink(),
        onAnalyzeFilename = onSuggestFilename)
    private val publisher = LibraryPublishPanel(activity, ui, colors,
        posterRows = candidatePosterRows, analyze = onSuggestFilename,
        mediaOrganizer = mediaOrganizer,
        onCloudMutation = { invalidateAfterCloudAction() },
        onBusyChanged = readBusySink())
    private val returner = MediaReturnPanel(activity, ui, colors,
        onCloudMutation = { invalidateAfterCloudAction() }, embedded = true,
        onBusyChanged = readBusySink())
    private val care = LibraryCarePanel(activity, ui, colors,
        onStatusChanged = {
            publisher.refreshLibraryPolicy()
            scanResult?.let { scanner.acceptScan(it) } // read-only policy labels refresh
        }, onBusyChanged = readBusySink())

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
            batchSubtitle.visibility = View.GONE
            isEnabled = false
            visibility = View.GONE
        }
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
            row.addView(ui.iconAction(
                com.rexmee.app.R.drawable.ms_more_horiz, "$area · 更多操作") {
                showHomeAreaMenu(area)
            }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { leftMargin = dp(8) })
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
        selectionCard.addView(status.apply { setPadding(0, dp(7), 0, dp(5)) })
        view.addView(selectionCard, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(12)
        })
        view.addView(currentAction, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(10); bottomMargin = dp(12)
        })
        currentAction.addView(maintenance.view)
        currentAction.addView(publisher.view)
        currentAction.addView(returner.view)
        currentAction.addView(care.view)
        showActivePanel()
        // The home itself is read-only and requires no cloud requests.
    }

    /** Only the visible Library/Media file list exposes a page-level search. */
    fun searchContext(): String? = if (!atHome && selected == null &&
        operation == Operation.NONE && !scanner.selectionActive() && !batchBusy)
        activeArea else null
    fun searchAllowed(): Boolean = searchContext() != null
    fun currentFileFilter(): String = scanner.floatingFilter()
    fun filterCurrentResources(keyword: String) {
        if (searchAllowed()) scanner.filterFromFloating(keyword)
    }

    fun isRunning(): Boolean = batchBusy || scanner.isRunning() ||
        maintenance.isRunning() || publisher.isRunning() ||
        returner.isRunning() || care.isRunning()

    fun dispose() {
        batchCancel = true
        disposed = true
        if (activeArea == "Library") hideBatchProgress()
        candidatePosterRows.dispose()
        scanner.dispose()
        maintenance.dispose()
        publisher.dispose()
        returner.dispose()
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
    private fun openArea(area: String, autoRead: Boolean = true) {
        if (!guardIdle() || (area != "Library" && area != "Media")) return
        activeArea = area
        atHome = false
        selected = null
        operation = Operation.NONE
        val cached = if (area == "Library") scanResult?.library else scanResult?.media
        val needsRead = cached == null || (!cached.recursive &&
            "/$area" !in cached.browsedPaths && "/$area" !in cached.listedPaths) ||
            (cached.recursive && !cached.complete)
        scanner.setActiveArea(area)
        status.text = ""
        showActivePanel()
        onPageChanged(area)
        if (autoRead && needsRead) view.post {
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
            if (!item.folder) {
                if (activeArea == "Library") {
                    if (MediaDirectoryRules.video(item.name))
                        add("上架", com.rexmee.app.R.drawable.ms_publish) {
                            if (guardIdle()) selectAndOpen(item, Operation.PUBLISH)
                        }
                    add("保全／限制", com.rexmee.app.R.drawable.ms_policy) {
                        if (guardIdle()) selectAndOpen(item, Operation.CARE)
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
                    if (returner.canReturn(item))
                        add("下架", com.rexmee.app.R.drawable.ms_move_to_inbox) {
                            if (guardIdle()) selectAndOpen(item, Operation.RETURN)
                        }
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

    private fun showHomeAreaMenu(area: String) {
        if (!guardIdle() || !atHome) return
        val options = mutableListOf<Pair<String, () -> Unit>>()
        options.add("打开 $area" to { openArea(area) })
        options.add("扫描全部（只读）" to {
            openArea(area, autoRead = false)
            scanBoth()
        })
        if (hasPending()) options.add("核实未决操作（只读）" to {
            openArea(area, autoRead = false)
            openRecovery()
        })
        showOptions(area, options)
    }

    private fun scanCurrent() {
        if (!guardIdle()) return
        scanner.scanActiveArea()
    }

    private fun scanBoth() {
        if (!guardIdle()) return
        status.text = ""
        scanner.scanBothAreas()
    }

    private fun acceptScan(newResult: DualScanResult) {
        if (disposed) return
        val old = selected
        val chosenOperation = operation
        scanResult = newResult
        maintenance.acceptScan(newResult.media)
        publisher.acceptScan(newResult)
        returner.acceptScan(newResult)
        care.acceptScan(newResult)
        // Preserve selection only if FID, path, name and size still match a complete scan.
        val area = if (activeArea == "Library") newResult.library else newResult.media
        selected = if (old != null && area.readable(old) && old.area == activeArea)
            area.entries.singleOrNull { !it.folder && it.fid == old.fid &&
                it.path == old.path && it.name == old.name && it.size == old.size }
        else null
        operation = Operation.NONE
        status.text = if (area.complete || area.browsedPaths.isNotEmpty()) "" else area.message
        if (selected != null) {
            showSelectedActions()
            if (chosenOperation != Operation.RECOVERY && chosenOperation != Operation.ROOTS)
                openOperation(chosenOperation)
        } else showActivePanel()
    }

    private fun selectFile(file: ScannedCloudItem) {
        if (!guardIdle()) return
        val area = if (file.area == "Library") scanResult?.library else scanResult?.media
        if (file.folder || area?.readable(file) != true || file.area != activeArea) {
            status.text = "文件不在当前已读取的目录中，请刷新。"
            return
        }
        // Item detail is a different screen; exit the selector before opening.
        if (scanner.selectionActive()) scanner.clearSelection()
        selected = file
        operation = Operation.NONE
        showSelectedActions()
        status.text = ""
        showActivePanel()
    }

    private fun returnToResources() {
        if (!guardIdle()) return
        selected = null
        operation = Operation.NONE
        showActivePanel()
        scanner.openCurrentFolder()
    }

    private fun showSelectedActions() {
        val file = selected ?: return
        selectionText.text = file.name + "\n" + file.path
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
            if (activeArea == "Media") {
                // Preserve the original M6-34 all-Media automation as a separate entry.
                option("自动整理电影（全库预览）") { previewAutoMovies() }
                option("清理空目录") { previewEmptyFolders() }
            }
            option("刷新当前目录") { scanCurrent() }
            option("扫描全部（只读）") { scanBoth() }
        } else {
            option("详情") { showResourceInfo(file) }
            if (file.area == "Library") {
                if (MediaDirectoryRules.video(file.name))
                    option("上架至 Media") { openOperation(Operation.PUBLISH) }
                option("保全／限制状态") { openOperation(Operation.CARE) }
            } else {
                if (MediaDirectoryRules.video(file.name))
                    option("补全刮削资料／图片洗版（审核）") { previewMissingScrape(file) }
                if (returner.canReturn(file))
                    option("下架回 Library") { openOperation(Operation.RETURN) }
            }
            // Joint scanning is only a read, never permission to skip write-time GET checks.
            if (operation == Operation.PUBLISH || operation == Operation.RETURN ||
                operation == Operation.CARE)
                option("扫描全部（跨库核对）") { scanBoth() }
        }
        if (hasPending()) option("核实未决操作（只读）") { openRecovery() }
        RexMeeDialogs.actions(activity, if (file == null) "整理 · 更多操作" else file.name, actions)
    }

    /** Fresh independent Media scan; no cached snapshot authorizes deletion. */
    private fun previewEmptyFolders() {
        if (!guardIdle() || atHome || activeArea != "Media") return
        if (hasPending()) {
            RexMeeAlertBuilder(activity).setTitle("清理空目录")
                .setMessage("存在待核实网盘操作，请先核实。")
                .show()
            return
        }
        batchBusy = true
        batchCancel = false
        showBatchProgress(BatchPhase.PREVIEW)
        batchTitle.text = "检查空目录中"
        batchStop.contentDescription = "停止检查空目录"
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        Thread {
            val area = QuarkDualLibraryScanner.scanSelected(
                ScanScope.MEDIA, cookie, agent, { batchCancel || disposed }, {}, reader = readFolder).media
            val review = try { QuarkMediaEmptyFolderCleaner.review(area) }
                         catch (_: Exception) { null }
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                val cancelled = batchCancel
                batchBusy = false
                hideBatchProgress()
                when {
                    cancelled -> status.text = "已停止空目录检查"
                    review == null -> RexMeeAlertBuilder(activity)
                        .setTitle("检查失败")
                        .setMessage("Media 完整扫描或目录校验失败：" + area.message +
                            "。未执行任何删除。")
                        .show()
                    review.candidates.isEmpty() -> RexMeeAlertBuilder(activity)
                        .setTitle("清理空目录")
                        .setMessage("没有需要清理的空目录。")
                        .show()
                    else -> showEmptyFolderReview(review)
                }
            }
        }.start()
    }

    /** Default checked, but each candidate can be deselected before consent. */
    private fun showEmptyFolderReview(review: EmptyFolderReview) {
        if (disposed || atHome || activeArea != "Media") return
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(8))
        }
        body.addView(ui.caption("发现 " + review.candidates.size +
            " 个空目录（含空目录树）。仅保护 /Media、/Media/Movies、/Media/TV Shows。").apply {
            setPadding(0, dp(2), 0, dp(10))
        })
        val selectedIds = LinkedHashSet<String>()
        for (folder in review.candidates) {
            selectedIds.add(folder.fid)
            val check = CheckBox(activity).apply {
                text = folder.path
                textSize = 13f
                setTextColor(colors.text)
                buttonTintList = ColorStateList.valueOf(colors.accent)
                isChecked = true
                setPadding(dp(4), dp(4), dp(4), dp(4))
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedIds.add(folder.fid)
                    else selectedIds.remove(folder.fid)
                }
            }
            body.addView(check, LinearLayout.LayoutParams(-1, -2))
        }
        val dialog = RexMeeAlertBuilder(activity).setTitle("清理空目录 · 审核")
            .setView(body)
            .setNegativeButton("取消", null)
            .setPositiveButton("下一步", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                if (selectedIds.isEmpty()) {
                    Toast.makeText(activity, "请至少选择一个空目录",
                        Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val approved = selectedIds.toSet()
                dialog.dismiss()
                confirmEmptyFolderCleanup(review, approved)
            }
        }
        dialog.show()
    }

    private fun confirmEmptyFolderCleanup(review: EmptyFolderReview,
                                          approved: Set<String>) {
        if (!guardIdle() || atHome || activeArea != "Media") return
        RexMeeAlertBuilder(activity).setTitle("确认清理空目录")
            .setMessage("将 " + approved.size + " 个已审核空目录移入夸克回收站。" +
                "\n\n执行前重新扫描 Media；每个目录删除前再次核对" +
                "真实路径与空状态，删除后核实结果。\n\n确定执行吗？")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认清理") { _, _ ->
                executeEmptyFolderCleanup(review, approved)
            }.show()
    }

    private fun executeEmptyFolderCleanup(review: EmptyFolderReview,
                                          approved: Set<String>) {
        if (!guardIdle() || atHome || activeArea != "Media") return
        batchBusy = true
        batchCancel = false
        showBatchProgress(BatchPhase.EXECUTE)
        batchTitle.text = "清理空目录中"
        batchStop.contentDescription = "停止清理空目录（完成当前核验后）"
        // Keep the last visible tree during execution; batchBusy blocks edits.
        // After the result, invalidate it and immediately start a new Media scan.
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        Thread {
            val outcome = QuarkMediaEmptyFolderCleaner.clean(
                activity.applicationContext, review, approved, true, cookie, agent,
                { batchCancel || disposed },
                { index, total, path ->
                    activity.runOnUiThread {
                        if (!disposed && batchBusy) {
                            batchTitle.text = "清理空目录 · " + index + "/" + total
                            batchSubtitle.text = path
                            batchSubtitle.visibility = View.VISIBLE
                        }
                    }
                })
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                invalidateAfterCloudAction()
                scanner.scanActiveArea() // Restore the real Media tree without manual steps.
                RexMeeAlertBuilder(activity)
                    .setTitle(if (outcome.stopped) "清理已停止" else "清理已结束")
                    .setMessage("已核实清理 " + outcome.cleared + " 个；跳过 " +
                        outcome.skipped + " 个。\n" + outcome.message +
                        "\nMedia 正在重新扫描，请核对实际目录。")
                    .show()
            }
        }.start()
    }

    private fun recoverEmptyFolderCleanup() {
        if (!guardIdle()) return
        batchBusy = true
        batchCancel = false
        showBatchProgress(BatchPhase.PREVIEW)
        batchTitle.text = "核实空目录清理中"
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        Thread {
            val outcome = QuarkMediaEmptyFolderCleaner.recover(
                activity.applicationContext, cookie, agent)
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                RexMeeAlertBuilder(activity).setTitle("空目录清理 · 只读核实")
                    .setMessage(outcome.message)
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
        previewMovies(selectedTargets, publishing = false)
    }

    private fun previewMovies(selectedTargets: List<ScannedCloudItem>?, publishing: Boolean) {
        val area = if (publishing) "Library" else "Media"
        if (!guardIdle() || atHome || activeArea != area) return
        if (publishing && (selected == null || selectedTargets?.singleOrNull() != selected)) return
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
                val media = if (selectedTargets == null)
                    QuarkDualLibraryScanner.scanSelected(ScanScope.MEDIA, cookie, agent,
                        { batchCancel || disposed }, {}, reader = readFolder).media
                else QuarkDualLibraryScanner.scanPaths(area,
                    selectedTargets.map { MediaDirectoryRules.parentPath(it.path) }.toSet(),
                    emptySet(), cookie, agent, { batchCancel || disposed }, reader = readFolder,
                    descend = selectedTargets.filter { it.folder }.map { it.path }.toSet())
                check(media.complete) { media.message }
                reviewedArea = media
                MediaAutoOrganize.preview(ctx, media, token,
                    { batchCancel || disposed },
                    { message ->
                        activity.runOnUiThread {
                            updateBatchProgress(BatchPhase.PREVIEW, message)
                        }
                    },
                    selectedTargets, ::analyzeFilename)
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (!disposed) {
                        batchBusy = false
                        hideBatchProgress()
                        RexMeeAlertBuilder(activity).setTitle("预览失败")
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
        val scroll = ScrollView(activity).apply { addView(body) }
        val dialog = RexMeeAlertBuilder(activity)
            .setTitle("预览审核")
            .setView(scroll)
            .setNegativeButton("取消", null)
            .create()
        var dialogActive = true
        val titleChoices = mutableMapOf<String, MovieTitleChoice>()
        val companionSelections = mutableMapOf<String, MutableSet<String>>()
        fun addFilenameSuggestion(owner: ScannedCloudItem, manualSearch: Boolean = false) {
            val result = filenameSuggestions[owner.name] ?: return
            val analysis = result.getOrElse { error ->
                body.addView(ui.caption(filenameAnalysisFailure(error)))
                return
            }
            if (manualSearch) {
                body.addView(ui.caption("Media Intelligence 未识别出片名或年份，请手动搜索"))
            }
            if (owner !in filenameReviewFiles) return
            val details = reviewFilenameDetails(analysis, owner)
            body.addView(ui.caption(details).apply { setPadding(0, dp(4), 0, dp(8)) })
        }
        fun addCompanionChoices(owner: ScannedCloudItem) {
            if (publishing) return
            val candidates = MediaSidecarPlanner.candidates(mediaSnapshot, owner)
            if (candidates.isEmpty()) return
            body.addView(ui.subheading("配套文件 · " + owner.name))
            val picked = mutableSetOf<String>()
            companionSelections[owner.fid] = picked
            for (candidate in candidates) {
                val check = CheckBox(activity).apply {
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

        // Existing FID bindings stay pinned to their previously confirmed ID.
        for (item in preview.items) {
            val movie = item.candidate ?: DiscoveryTitle(
                item.tmdbId, item.title, item.originalTitle, "",
                item.year.toString(), null, null, "movie")
            candidatePosterRows.addRow(body, movie, item.year,
                valid = valid,
                sourcePath = item.source.path,
                posterToken = token,
                initialNamingTitle = item.title,
                initialNamingLocale = item.selectedLocale,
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
            val picker = TmdbCandidateReview(activity, ui, candidatePosterRows,
                review.source.path, review.hints, review.candidates, token, valid)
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
            // Use an explicit click listener so invalid/unselected IDs cannot
            // dismiss the review dialog or start a partial cloud batch.
            if (publishing) dialog.setButton(AlertDialog.BUTTON_POSITIVE, "查看上架预览") { _, _ -> }
            else dialog.setButton(AlertDialog.BUTTON_POSITIVE, "确认") { _, _ -> }
            dialog.setOnShowListener {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                    if (!valid()) return@setOnClickListener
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
                            Toast.makeText(activity, "请选择 TMDB 作品",
                                Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                        val year = movie.year.toIntOrNull()
                        if (year == null || year !in 1900..2099) {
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
                            Toast.makeText(activity, e.message ?: "整理目标不安全",
                                Toast.LENGTH_LONG).show()
                            return@setOnClickListener
                        }
                        approvedItems.add(MediaAutoItem(
                            review.source, name, year, movie.id,
                            movie, original, choice?.key ?: "original"))
                    }
                    if (approvedItems.isEmpty()) return@setOnClickListener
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
        if (hasPending()) {
            RexMeeAlertBuilder(activity).setTitle("暂不能补全")
                .setMessage("仍存在未决云端操作，先完成核实或人工审核。")
                .show()
            return
        }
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
                Result.success(MediaScrapeRecovery.preview(ctx, file,
                    cookie, agent, token))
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
                    val message = "已经整理的正片：" + review.item.source.path +
                        "\n作品目录：" + review.folderPath +
                        "\nTMDB ID：" + review.item.tmdbId +
                        "\n电影：" + (details?.title ?: review.item.title) +
                        "\n已有资料（默认保留不覆盖）：" +
                        review.existing.joinToString("、").ifBlank { "无" } +
                        "\n待补资料：" + review.missing.joinToString("、").ifBlank { "无" } +
                        (if (review.unavailable.isEmpty()) "" else
                            "\n无法补全：" + review.unavailable.joinToString("、")) +
                        "\n\n不选择图片：按 M6-95 原流程补全或保留。选择已存在的图片：经确认同名洗版，不留副本。"
                    val body = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(12), dp(6), dp(12), dp(8))
                    }
                    body.addView(ui.caption(message))
                    val picker = TmdbArtworkPicker(activity, ui, review.item.gallery,
                        review.item.selectedLocale, details?.originalLanguage.orEmpty(),
                        review.existing.contains("poster"),
                        review.existing.contains("fanart"))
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
                    val dialog = RexMeeAlertBuilder(activity)
                        .setTitle("刮削资料补全与洗版审核")
                        .setView(body).setNegativeButton("取消", null)
                        .setPositiveButton("确认补全/洗版") { _, _ ->
                            if (review.missing.isNotEmpty() || picker.hasSelection())
                                executeMissingScrape(review.copy(item = review.item.copy(
                                    selectedPosterUrl = picker.selectedPosterUrl(),
                                    selectedBackdropUrl = picker.selectedBackdropUrl())))
                        }.create()
                    dialog.setOnDismissListener { picker.close() }
                    dialog.show()
                }, onFailure = { error ->
                    RexMeeAlertBuilder(activity).setTitle("无法生成补全计划")
                        .setMessage(error.message ?: "未完成安全核实")
                        .show()
                })
            }
        }.start()
    }

    private fun executeMissingScrape(review: ScrapeResumePreview) {
        if (!guardIdle() || hasPending() || atHome || activeArea != "Media") return
        batchBusy = true
        batchCancel = false
        showBatchProgress(BatchPhase.EXECUTE)
        // No previously cached snapshot authorizes writes.
        invalidateAfterCloudAction()
        val ctx = activity.applicationContext
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        Thread {
            val result = try {
                MediaScrapeRecovery.execute(ctx, review, cookie, agent,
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
                RexMeeAlertBuilder(activity).setTitle(when {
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
        "source" -> "来源"
        "resolution" -> "分辨率"
        "videoCodec" -> "编码"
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
        batchBusy = true
        batchCancel = false
        showBatchProgress(BatchPhase.PREVIEW)
        val cookie = CookieManager.getInstance().getCookie(QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(WebSettings.getDefaultUserAgent(activity))
        Thread {
            val grouped = try {
                val used = mutableSetOf<String>()
                preview.items.map { item ->
                    check(!batchCancel && !disposed) { "预览已取消" }
                    val naming = MediaScrapeNaming.propose(item.source.name, item.title,
                        item.year, item.tmdbId)
                    val chosen = companionSelections[item.source.fid].orEmpty()
                    val associations = if (mediaSnapshot.name == "Library") emptyList() else MediaSidecarPlanner.candidates(mediaSnapshot, item.source)
                        .filter { it.selectable && it.source.fid in chosen }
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
                    if (!batchCancel) RexMeeAlertBuilder(activity).setTitle("规范命名不可用")
                        .setMessage(e.message ?: "请启用并更新 Media Intelligence")
                        .show()
                }
                return@Thread
            }
            val targetPaths = grouped.map { item ->
                MediaDirectoryRules.MOVIES + "/" + requireNotNull(item.approvedNaming).folder
            }.toSet()
            val targetInventory = QuarkDualLibraryScanner.scanPaths("Media", setOf("/Media"),
                targetPaths, cookie, agent, { batchCancel || disposed }, reader = readFolder)
            val targetsBySource = grouped.associate { item ->
                val name = requireNotNull(item.approvedNaming)
                val folder = MediaDirectoryRules.MOVIES + "/" + name.folder
                item.source.fid to (listOf(OrganizeConflictTarget(
                    "$folder/${name.filename}", item.source.fid)) + item.companions.map {
                    OrganizeConflictTarget("$folder/${it.targetName}", it.source.fid)
                })
            }
            fun checkConflicts(items: List<MediaAutoItem>) = runCatching {
                val targets = items.flatMap { targetsBySource.getValue(it.source.fid) }
                if (targets.isEmpty()) emptyMap()
                else onCheckConflicts(targets, targetInventory)?.let { targets.zip(it).toMap() }
            }
            val initialConflicts = checkConflicts(grouped)
            val publishing = mediaSnapshot.name == "Library"
            val publication = if (publishing) runCatching {
                mediaOrganizer.reviewMovie(grouped.single(), mediaSnapshot, targetInventory)
            } else null
            val enriched = grouped.map { item ->
                if (batchCancel || disposed || token.isNullOrBlank()) item
                else {
                    val details = try { MetadataCapabilityHost.movieDetail(item.tmdbId, token) }
                        catch (_: Exception) { null }
                    item.copy(scrape = details)
                }
            }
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
                val snapshot = targetInventory.takeIf { it.complete }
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

                val reviewStatus = ui.caption("").apply { visibility = View.GONE }
                body.addView(reviewStatus)
                val itemUpdates = mutableListOf<() -> Unit>()
                var conflictResults = initialConflicts
                var checkingConflicts = false
                val publicationError = if (!publishing) null else when {
                    publication?.isSuccess != true -> publication?.exceptionOrNull()?.message
                        ?: "无法确定唯一作品目录"
                    initialConflicts.getOrNull()?.values?.singleOrNull() != OrganizeConflictStatus.AVAILABLE ->
                        "目标已占用或冲突检查未完成，不能上架"
                    enriched.single().scrape?.id != enriched.single().tmdbId ->
                        "未取得匹配的 TMDB 资料，请检查配置后重试"
                    else -> null
                }
                val assets = publication?.getOrNull()?.assets
                val requireRetention = assets?.files?.isNotEmpty() == true
                var retained = false
                var confirmButton: Button? = null
                fun refreshReview() {
                    val lines = mutableListOf<String>()
                    publicationError?.let { lines.add(it) }
                    if (skippedIds.isNotEmpty()) {
                        lines.add("将执行 ${enriched.size - skippedIds.size} 项 · 已跳过 ${skippedIds.size} 项")
                    }
                    when {
                        checkingConflicts -> lines.add("正在重新检查目标…")
                        conflictResults.isFailure -> lines.add("Organize Conflict Check 未能完成检查。")
                    }
                    reviewStatus.text = lines.joinToString("\n")
                    reviewStatus.visibility = if (lines.isEmpty()) View.GONE else View.VISIBLE
                    confirmButton?.apply {
                        isEnabled = publicationError == null && (!requireRetention || retained) &&
                            !checkingConflicts && skippedIds.size < enriched.size
                        alpha = if (isEnabled) 1f else 0.5f
                    }
                    itemUpdates.forEach { it() }
                }
                fun toggleSkipped(sourceId: String) {
                    if (checkingConflicts || !reviewOpen) return
                    if (!skippedIds.remove(sourceId)) skippedIds.add(sourceId)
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

                for (item in enriched) {
                    val sourceId = item.source.fid
                    val name = requireNotNull(item.approvedNaming)
                    MediaScrapeNaming.requireCurrent(name)
                    val folder = MediaDirectoryRules.MOVIES + "/" + name.folder
                    val firstRow = body.childCount
                    val result = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        background = roundedFill(activity, colors.selected, 12f)
                        setPadding(dp(14), dp(8), dp(14), dp(10))
                        addNamingField("最终文件名", name.filename, primary = true)
                        addView(ui.gap(4))
                        addNamingField("目标目录", folder)
                        if (publishing) addNamingField("上架路径", "$folder/${name.filename}")
                    }
                    body.addView(result, LinearLayout.LayoutParams(-1, -2).apply {
                        topMargin = dp(3)
                        bottomMargin = dp(10)
                    })
                    val conflictNotice = ui.caption("")
                    val skip = ui.action("跳过此项") { toggleSkipped(sourceId) }.apply {
                        contentDescription = "跳过此项 · " + item.source.path
                    }
                    body.addView(conflictNotice)
                    body.addView(skip, LinearLayout.LayoutParams(-2, dp(44)))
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
                    if (item.companions.isNotEmpty()) {
                        scrapeDetails.addView(ui.caption("已有配套文件：\n" +
                            item.companions.joinToString("\n") {
                                it.source.name + " → " + it.targetName
                            }))
                    }
                    val known = snapshot?.entries?.filter {
                        !it.folder && it.path.startsWith(folder + "/")
                    }?.map { it.name }.orEmpty() +
                        item.companions.map { it.targetName }
                    val hasPoster = assets?.names("poster")?.isNotEmpty() ?: known.any { it.startsWith("poster.", true) }
                    val hasFanart = assets?.names("fanart")?.isNotEmpty() ?: known.any { it.startsWith("fanart.", true) }
                    val hasNfo = known.any { it.equals("movie.nfo", true) }
                    if (publishing && assets != null) {
                        fun action(slot: String, missing: String): String {
                            val names = assets.names(slot)
                            return if (names.isEmpty()) missing else "保留 " + names.joinToString("、")
                        }
                        body.addView(ui.subheading("上架资料"))
                        body.addView(ui.caption(listOf(
                            "海报：" + action("poster", if (item.scrape?.posterUrl != null)
                                "从 TMDB 补全" else "无默认图片，可选择候选"),
                            "背景图：" + action("fanart", if (item.scrape?.backdropUrl != null)
                                "从 TMDB 补全" else "无默认图片，可选择候选"),
                            "NFO：" + action("movie", if (item.scrape != null)
                                "生成 movie.nfo" else "未取得资料，无法生成")
                        ).joinToString("\n")))
                        if (requireRetention) body.addView(CheckBox(activity).apply {
                            text = "保留以上已有素材，不替换"
                            setTextColor(colors.text)
                            setOnCheckedChangeListener { _, checked ->
                                retained = checked
                                refreshReview()
                            }
                        })
                    } else if (publishing) {
                        body.addView(ui.caption("未能核实目标资料，无法上架。"))
                    } else if (snapshot == null) body.addView(ui.caption("目标资料将在执行时重新读取；当前未核实。"))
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
                        body.addView(ui.caption("TMDB 详情读取失败或未配置；仅已确认资源继续整理，缺失资料明确报告。"))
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
                                        hasPoster, hasFanart, missingOnly = publishing)
                                    artworkPickers[item.source.fid] = picker
                                    host.addView(picker.view)
                                    host.visibility = View.VISIBLE
                                    openChoices.text = "收起图片候选"
                                }
                            }.start()
                        }
                    }
                    scrapeDetails.addView(openChoices)
                    scrapeDetails.addView(host)
                    if (!publishing || !hasPoster || !hasFanart)
                        body.addView(ui.collapsible("刮削资料", scrapeDetails, compact = true))
                    // Keep review rows in the scroll body's vertical layout.
                    val reviewRows = (firstRow until body.childCount).map(body::getChildAt)
                    val skippedLabel = ui.caption("已跳过 · " + item.source.path)
                    val restore = ui.action("恢复此项") { toggleSkipped(sourceId) }.apply {
                        contentDescription = "恢复此项 · " + item.source.path
                    }
                    body.addView(skippedLabel)
                    body.addView(restore, LinearLayout.LayoutParams(-2, dp(44)))
                    itemUpdates.add {
                        val skipped = sourceId in skippedIds
                        reviewRows.forEach { it.visibility = if (skipped) View.GONE else View.VISIBLE }
                        skippedLabel.visibility = if (skipped) View.VISIBLE else View.GONE
                        restore.visibility = skippedLabel.visibility
                        restore.isEnabled = !checkingConflicts
                        val results = conflictResults.getOrNull().takeUnless { checkingConflicts || skipped }
                        val notices = mutableListOf<String>()
                        var hasConflict = false
                        if (results != null) {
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
                        skip.visibility = if (!publishing && hasConflict) View.VISIBLE else View.GONE
                    }
                }
                val title = ui.text("整理与刮削审核", 24f, bold = true).apply {
                    if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
                    setPadding(dp(20), dp(20), dp(20), dp(9))
                }
                val scroll = ScrollView(activity).apply {
                    isFillViewport = false
                    isVerticalScrollBarEnabled = false
                    addView(body, FrameLayout.LayoutParams(-1, -2))
                }
                refreshReview()
                RexMeeAlertBuilder(activity).setCustomTitle(title)
                    .setView(scroll).setNegativeButton("取消", null)
                    .setPositiveButton("确认执行") { _, _ ->
                        try {
                            val review = publication?.getOrThrow()?.copy(keepExisting = retained)
                            check(publicationError == null && (!requireRetention || retained))
                            startAutoMovies(preview.copy(items = includedItems().map { item ->
                                val picker = artworkPickers[item.source.fid]
                                item.copy(selectedPosterUrl = picker?.selectedPosterUrl(),
                                    selectedBackdropUrl = picker?.selectedBackdropUrl(),
                                    gallery = picker?.candidateGallery ?: item.gallery)
                            }, publication = review))
                        } catch (e: Exception) {
                            android.util.Log.e("RexMeeOrganize",
                                "M6-87 confirmed review action failed", e)
                            RexMeeAlertBuilder(activity).setTitle("整理未执行")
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
                        confirmButton?.apply {
                            val ink = if (android.graphics.Color.luminance(colors.accent) > 0.35f)
                                colors.background else colors.buttonText
                            setTextColor(ink)
                            setTypeface(typeface, android.graphics.Typeface.BOLD)
                            stateListAnimator = null
                            elevation = 0f
                            backgroundTintList = null
                            background = RippleDrawable(
                                ColorStateList.valueOf((ink and 0x00ffffff) or 0x22000000),
                                roundedFill(activity, colors.accent, 10f), null
                            )
                            minHeight = dp(44)
                            minimumHeight = dp(44)
                            setPadding(dp(14), 0, dp(14), 0)
                        }
                        refreshReview()
                    }
                } catch (e: Exception) {
                    android.util.Log.e("RexMeeOrganize",
                        "M6-87 scrape review render failed", e)
                    RexMeeAlertBuilder(activity).setTitle("预览审核异常")
                        .setMessage("审核界面未能显示；没有由该界面发起网盘写入。" +
                            "\n错误：" + e.javaClass.simpleName + " · " +
                            (e.message ?: "无法生成审核内容"))
                        .show()
                }
            }
        }.start()
    }

    private fun showPublicationResult(outcome: MediaAutoOutcome) {
        val pending = hasPending()
        val title = when {
            pending -> "上架结果未决"
            !outcome.stopped && outcome.finished == 1 -> "上架全部完成"
            outcome.writes > 0 -> "上架部分完成 · 已核实"
            else -> "上架未写入"
        }
        val lines = outcome.reportLines.toMutableList()
        if (outcome.stopped && lines.none { it.contains(outcome.message) }) lines.add(outcome.message)
        when {
            pending -> lines.add("请先使用「核实未决操作（只读）」，不要重复上架。")
            outcome.finished == 1 && outcome.stopped ->
                lines.add("正片已在 Media，请在作品页补全缺失资料，不要再次上架。")
            outcome.stopped && outcome.writes > 0 ->
                lines.add("请刷新并核对已完成的步骤。")
        }
        RexMeeAlertBuilder(activity).setTitle(title)
            .setMessage(lines.joinToString("\n"))
            .setOnDismissListener {
                if (!disposed && !atHome && operation == Operation.NONE) scanner.openCurrentFolder()
            }.show()
    }

    private fun startAutoMovies(preview: MediaAutoPreview) {
        val review = preview.publication
        val area = if (review == null) "Media" else "Library"
        if (review != null && (selected != review.source || preview.items.singleOrNull()?.source != selected)) return
        if (!guardIdle() || atHome || activeArea != area ||
            preview.items.isEmpty()) return
        if (hasPending()) {
            RexMeeDiagnostics.record("organize", "blocked-by-pending")
            RexMeeAlertBuilder(activity).setTitle("整理未执行")
                .setMessage("有未决云端操作，需先核实")
                .show()
            return
        }
        batchCancel = false
        batchBusy = true
        RexMeeDiagnostics.record("organize", "confirmed-execution",
            "approved-items=" + preview.items.size)
        showBatchProgress(BatchPhase.EXECUTE)
        // Same scan invalidation as manual writes. No previous snapshot can
        // authorize another cloud write.
        if (review == null) invalidateAfterCloudAction()
        val ctx = activity.applicationContext
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        Thread {
            val token = try { DiscoverySettingsStore(ctx).token() } catch (_: Exception) { null }
            val outcome = if (review != null) mediaOrganizer.publishMovie(ctx, review,
                preview.items.single(), cookie, agent, token, onCheckConflicts,
                { batchCancel || disposed },
                { message -> activity.runOnUiThread { updateExecutionMessage(message) } })
            else MediaAutoOrganize.run(ctx, preview, cookie, agent,
                { batchCancel || disposed },
                { event -> activity.runOnUiThread { updateObjectProgress(event) } },
                { message -> activity.runOnUiThread { updateExecutionMessage(message) } }, token)
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                if (review == null) {
                    if (!outcome.stopped) {
                        batchProgress.isIndeterminate = false
                        batchProgress.setProgress(1000, false)
                    }
                }
                batchBusy = false
                hideBatchProgress()
                if (review != null) {
                    if (outcome.needsReview) {
                        RexMeeAlertBuilder(activity).setTitle("上架未写入 · 审核已失效")
                            .setMessage(outcome.message)
                            .setNegativeButton("取消", null)
                            .setPositiveButton("重新审核") { _, _ ->
                                previewMovies(listOf(review.source), publishing = true)
                            }.show()
                        return@runOnUiThread
                    }
                    invalidateAfterCloudAction()
                    showPublicationResult(outcome)
                    return@runOnUiThread
                }
                val details = MediaResultFormatter.compact(outcome.reportLines)
                val report = buildString {
                    append(if (details.isEmpty()) "暂无可核实的结果"
                        else details.take(80).joinToString("\n"))
                    if (details.size > 80)
                        append("\n另有 " + (details.size - 80) + " 项未显示")
                    if (outcome.stopped) append("\n\n原因：" + outcome.message)
                    else append("\n\n" +
                        MediaResultFormatter.summary(preview.items.size, details))
                }
                RexMeeAlertBuilder(activity)
                    .setTitle(when {
                        outcome.stopped -> "整理未完成"
                        MediaResultFormatter.hasIssue(details) -> "整理完成 · 部分待补全"
                        else -> "整理完成"
                    })
                    .setMessage(report).setOnDismissListener {
                        if (!disposed && !atHome && operation == Operation.NONE)
                            scanner.openCurrentFolder()
                    }.show()
            }
        }.start()
    }

    private fun showOptions(title: String, options: List<Pair<String, () -> Unit>>) {
        if (options.isEmpty()) return
        RexMeeDialogs.options(activity, title,
            options.map { it.first }.toTypedArray()) { index ->
            options[index].second.invoke()
        }
    }

    private fun showResourceInfo(file: ScannedCloudItem) {
        RexMeeAlertBuilder(activity).setTitle(file.name)
            .setMessage((if (file.folder) "文件夹" else "文件") +
                "\n路径：" + file.path + "\nFID：" + file.fid)
            .show()
    }

    private fun selectAndOpen(file: ScannedCloudItem, next: Operation) {
        selectFile(file) // Existing complete-scan, identity and in-flight guards.
        val actual = selected
        if (actual != null && actual.fid == file.fid && actual.path == file.path &&
            actual.name == file.name && actual.area == file.area) openOperation(next)
    }

    private fun openOperation(next: Operation) {
        if (!guardIdle()) return
        val file = selected
        if (next != Operation.NONE && next != Operation.ROOTS &&
            next != Operation.RECOVERY && file == null) return
        if (next == Operation.PUBLISH) {
            val blocker = mediaOrganizer.unavailableReason()
            if (blocker != null) {
                RexMeeAlertBuilder(activity).setTitle("暂时无法上架")
                    .setMessage(blocker)
                    .show()
                return
            }
            if (file != null && com.rexmee.app.core.MediaNaming.episodeIdentity(file.name) == null) {
                previewMovies(listOf(file), publishing = true)
                return
            }
        }
        if (next == Operation.PUBLISH && operation != Operation.PUBLISH &&
            file?.let { publisher.selectSource(it) } != true) {
            RexMeeAlertBuilder(activity).setTitle("需要刷新文件")
                .setMessage("请刷新 Library 当前目录，再重新选择这个文件。")
                .show()
            return
        }
        val enteringPublish = next == Operation.PUBLISH && operation != Operation.PUBLISH
        operation = next
        when (next) {
            Operation.CARE -> file?.let { care.selectSource(it) }
            Operation.ORGANIZE -> file?.let { maintenance.selectSource(it) }
            Operation.RETURN -> file?.let { returner.selectSource(it) }
            else -> {}
        }
        status.text = when (next) {
            Operation.PUBLISH -> ""
            Operation.CARE -> "保全／限制：修改前将重新核实真实资源。"
            Operation.ORGANIZE -> "整理：先确认 TMDB，再按顺序执行单文件操作。"
            Operation.RETURN -> "下架：选择回库目录，核对来源和目标。"
            else -> status.text.toString()
        }
        showActivePanel(revealPublication = next == Operation.PUBLISH)
        if (next == Operation.PUBLISH) publisher.review {
            if (enteringPublish && operation == Operation.PUBLISH && selected == file)
                returnToResources()
        }
    }

    private fun openRoots() {
        if (!guardIdle() || activeArea != "Media") return
        operation = Operation.ROOTS
        selected = null
        status.text = "仅在确认后创建缺少的标准分类目录；不会自动移动资源。"
        showActivePanel()
    }

    private fun hasPending(): Boolean =
        QuarkMediaMaintainer.hasPending(activity.applicationContext) ||
            QuarkMediaEmptyFolderCleaner.hasPending(activity.applicationContext) ||
            QuarkScrapeAssetUploader.hasPending(activity.applicationContext) ||
            QuarkSidecarReplacement.hasPending(activity.applicationContext) ||
            QuarkMovieOrganizer.hasPending(activity.applicationContext) ||
            QuarkLibraryPublisher.hasPending(activity.applicationContext) ||
            QuarkMediaReturner.hasPending(activity.applicationContext)

    private fun openRecovery() {
        if (!guardIdle() || !hasPending()) return
        if (QuarkMediaEmptyFolderCleaner.hasPending(activity.applicationContext)) {
            recoverEmptyFolderCleanup()
            return
        }
        if (QuarkScrapeAssetUploader.hasPending(activity.applicationContext)) {
            recoverScrapeUpload()
            return
        }
        if (QuarkSidecarReplacement.hasPending(activity.applicationContext)) {
            recoverSidecarReplacement()
            return
        }
        operation = Operation.RECOVERY
        selected = null
        status.text = "仅执行旧操作的只读核实。未核实前禁止重复提交。"
        showActivePanel()
    }

    /** GET-only wash recovery; resume requires explicit user confirmation. */
    private fun recoverSidecarReplacement() {
        if (!guardIdle()) return
        batchBusy = true
        showBatchProgress(BatchPhase.PREVIEW)
        val ctx = activity.applicationContext
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        Thread {
            val result = QuarkSidecarReplacement.reconcile(ctx, cookie, agent)
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                val dialog = RexMeeAlertBuilder(activity).setTitle(
                    if (result.verified) "图片洗版已核实" else "图片洗版待核实")
                    .setMessage(result.message)
                if (!result.verified) {
                    dialog.setPositiveButton("确认继续洗版") { _, _ ->
                        continueSidecarReplacement()
                    }
                    dialog.setNeutralButton("放弃尚未写入的洗版") { _, _ ->
                        abandonUnstartedSidecarReplacement()
                    }
                }
                dialog.show()
            }
        }.start()
    }

    private fun continueSidecarReplacement() {
        RexMeeAlertBuilder(activity).setTitle("确认继续同名替换")
            .setMessage("只继续此前授权且经 GET 核对的同名图片洗版。可能删除旧图片并将新图片重命名为原文件名，不保留副本。未决 POST 不会重复发送。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认继续") { _, _ ->
                performSidecarRecovery(false)
            }.show()
    }

    private fun abandonUnstartedSidecarReplacement() {
        RexMeeAlertBuilder(activity).setTitle("确认放弃尚未写入的洗版")
            .setMessage("仅当两次完整 GET 均确认原图片完好且没有暂存新图时，才放弃本机未决记录。不会删除或修改云端文件。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认核实") { _, _ ->
                performSidecarRecovery(true)
            }.show()
    }

    private fun performSidecarRecovery(abandon: Boolean) {
        if (!guardIdle()) return
        batchBusy = true
        showBatchProgress(BatchPhase.EXECUTE)
        val ctx = activity.applicationContext
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        Thread {
            val outcome = if (abandon)
                QuarkSidecarReplacement.abandonBeforeDelete(ctx, cookie, agent)
            else QuarkSidecarReplacement.resume(ctx, cookie, agent)
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                if (outcome.verified) invalidateAfterCloudAction()
                RexMeeAlertBuilder(activity).setTitle(
                    if (outcome.verified) "图片洗版记录已核实" else "图片洗版仍待核实")
                    .setMessage(outcome.message).show()
            }
        }.start()
    }

    /** GET-only recovery of a partially completed NFO or artwork upload. */
    private fun recoverScrapeUpload() {
        batchBusy = true
        showBatchProgress(BatchPhase.EXECUTE)
        val ctx = activity.applicationContext
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        Thread {
            val result = QuarkScrapeAssetUploader.reconcile(ctx, cookie, agent)
            RexMeeDiagnostics.record("scrape-upload", "manual-reconcile",
                "verified=" + result.verified)
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                val dialog = RexMeeAlertBuilder(activity).setTitle(
                    if (result.verified) "刮削文件已核实" else "刮削上传仍待核实")
                    .setMessage(result.message)
                if (!result.verified &&
                    QuarkScrapeAssetUploader.hasManuallyReviewable(ctx)) {
                    dialog.setNeutralButton("人工审核记录") { _, _ ->
                        inspectAbandonLegacyUpload()
                    }
                }
                if (!result.verified) {
                    dialog.setPositiveButton("再次只读核实") { _, _ -> recoverScrapeUpload() }
                }
                dialog.show()
            }
        }.start()
    }

    /** Two independent full GETs before exposing any abandon confirmation. */
    private fun inspectAbandonLegacyUpload() {
        if (!guardIdle()) return
        // Use the same eligibility rule as the button: M6-92 also permits
        // cooled pre_accepted uploads, not only stage-less legacy records.
        if (!QuarkScrapeAssetUploader.hasManuallyReviewable(activity.applicationContext)) {
            RexMeeAlertBuilder(activity).setTitle("审核条件未满足")
                .setMessage("未决记录状态已变化或尚未达到人工审核条件。请重新只读核实。")
                .show()
            return
        }
        batchBusy = true
        batchCancel = false
        showBatchProgress(BatchPhase.PREVIEW)
        val ctx = activity.applicationContext
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        Thread {
            val review = QuarkScrapeAssetUploader.inspectLegacyRelease(ctx, cookie, agent)
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                if (batchCancel) return@runOnUiThread
                val dialog = RexMeeAlertBuilder(activity)
                    .setTitle(if (review.eligible) "放弃未决上传记录？" else "暂不能解除未决记录")
                    .setMessage(review.message)
                if (review.eligible) {
                    dialog.setNegativeButton("取消", null)
                    dialog.setPositiveButton("确认放弃记录") { _, _ ->
                        approveAbandonLegacyUpload(review.fingerprint)
                    }
                }
                dialog.show()
            }
        }.start()
    }

    /** Confirmed on device; repeat independent cloud scans before atomic audit+unlock. */
    private fun approveAbandonLegacyUpload(fingerprint: String) {
        if (!guardIdle() || fingerprint.isBlank()) return
        batchBusy = true
        batchCancel = false
        showBatchProgress(BatchPhase.EXECUTE)
        val ctx = activity.applicationContext
        val cookie = CookieManager.getInstance().getCookie(
            QuarkWebSessionReader.COOKIE_ORIGIN)
        val agent = DriveWebLoginPolicy.desktopBrowserUserAgent(
            WebSettings.getDefaultUserAgent(activity))
        Thread {
            val result = QuarkScrapeAssetUploader.abandonLegacyAfterReview(
                ctx, fingerprint, cookie, agent)
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                if (result.verified) invalidateAfterCloudAction()
                RexMeeAlertBuilder(activity).setTitle(
                    if (result.verified) "旧记录已审核解除" else "旧记录继续保留")
                    .setMessage(result.message)
                    .show()
            }
        }.start()
    }

    private fun showActivePanel(revealPublication: Boolean = false) {
        val publishing = !atHome && operation == Operation.PUBLISH
        val selectedVisible = selected != null && operation != Operation.RECOVERY &&
            operation != Operation.ROOTS && !publishing
        val inDetail = publishing || selected != null ||
            operation == Operation.ROOTS || operation == Operation.RECOVERY
        homeList.visibility = if (atHome) View.VISIBLE else View.GONE
        if (atHome) batchBar.visibility = View.GONE
        browserCard.visibility = if (!atHome && !inDetail) View.VISIBLE else View.GONE
        selectionCard.visibility = if (!atHome && selectedVisible) View.VISIBLE else View.GONE
        currentAction.visibility = if (atHome || operation == Operation.NONE) View.GONE else View.VISIBLE
        val maintenancePending = QuarkMediaMaintainer.hasPending(activity.applicationContext)
        val publisherPending = QuarkMovieOrganizer.hasPending(activity.applicationContext) ||
            QuarkLibraryPublisher.hasPending(activity.applicationContext)
        val returnPending = QuarkMediaReturner.hasPending(activity.applicationContext)
        maintenance.view.visibility = if (operation == Operation.ORGANIZE ||
            operation == Operation.ROOTS ||
            (operation == Operation.RECOVERY && maintenancePending)) View.VISIBLE else View.GONE
        publisher.view.visibility = if (operation == Operation.PUBLISH ||
            (operation == Operation.RECOVERY && publisherPending)) View.VISIBLE else View.GONE
        returner.view.visibility = if (operation == Operation.RETURN ||
            (operation == Operation.RECOVERY && returnPending)) View.VISIBLE else View.GONE
        care.view.visibility = if (operation == Operation.CARE) View.VISIBLE else View.GONE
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
