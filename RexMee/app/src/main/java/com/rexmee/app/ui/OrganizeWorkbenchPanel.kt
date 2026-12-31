package com.rexmee.app.ui

import com.rexmee.app.core.ExecutionStage
import com.rexmee.app.core.workPositions
import com.rexmee.app.core.ObjectPosition
import com.rexmee.app.core.MetadataCapabilityHost
import com.rexmee.app.core.extensions.HierarchyReview
import com.rexmee.app.core.extensions.HierarchyApproval
import com.rexmee.app.core.extensions.FilenameAnalysis
import com.rexmee.app.core.extensions.OrganizeConflictStatus
import com.rexmee.app.core.extensions.OrganizeConflictTarget
import com.rexmee.app.core.ScannedArea
import com.rexmee.app.core.plugins.filenameAnalysisFailure

import android.app.Activity
import android.app.AlertDialog
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
import android.widget.CheckBox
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
import com.rexmee.app.core.extensions.scraped
import com.rexmee.app.core.extensions.WorkApproval
import com.rexmee.app.core.MediaAutoItem
import com.rexmee.app.core.MediaSidecarCandidate
import com.rexmee.app.core.MediaResultFormatter
import com.rexmee.app.core.MediaAutoOrganize
import com.rexmee.app.core.MediaAutoPreview
import com.rexmee.app.core.MediaAutoOutcome
import com.rexmee.app.core.ScanScope
import com.rexmee.app.core.QuarkDualLibraryScanner
import com.rexmee.app.core.RexMeeDiagnostics
import com.rexmee.app.core.MediaScrapeNaming
import com.rexmee.app.core.QuarkScrapeAssetUploader
import com.rexmee.app.core.QuarkSidecarReplacement
import com.rexmee.app.core.TmdbArtworkGallery
import com.rexmee.app.core.MediaCompanionSelection
import com.rexmee.app.core.MovieTitleChoice
import com.rexmee.app.storage.DiscoverySettingsStore
import com.rexmee.app.core.MediaDirectoryRules
import com.rexmee.app.core.QuarkLibraryPublisher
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
    private val onParseFilename: (String) -> FilenameAnalysis,
    private val onCheckConflicts: (List<OrganizeConflictTarget>, ScannedArea) ->
        List<OrganizeConflictStatus>?,
    private val mediaOrganizer: com.rexmee.app.core.plugins.MediaOrganizerProvider,
    private val onRootAvailable: (Boolean) -> Unit = {},
    private val onBusyChanged: (Boolean) -> Unit = {},
    private val cleanup: com.rexmee.app.core.plugins.MediaCleanupProvider? = null,
    private val cleanupSession: () -> String? = {
        DriveWebCredentials.capture(activity).cookie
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
    private val selectionCard = ui.column()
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

    private val scanner = LibraryMediaScanPanel(activity, ui, colors, readFolder, mediaOrganizer,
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
    private val browserCard = ui.column()
    private var execution: ExecutionProgress? = null

    private fun showBatchProgress(title: String = "预览中",
                                  initial: ExecutionStage = ExecutionStage("正在处理，请稍候")): ExecutionProgress {
        check(execution == null)
        return ExecutionProgress(activity, title, initial) {
            if (batchBusy && !disposed) batchCancel = true
        }.also { execution = it }
    }

    private fun hideBatchProgress() {
        execution?.close()
        execution = null
    }

    init {
        // The organizing home uses the exact card grammar of Sources and Drives.
        listOf("Library", "Media").forEachIndexed { index, area ->
            val panel = ui.listRow().apply {
                contentDescription = "$area，进入资源库"
                isClickable = true
                isFocusable = true
                setOnClickListener { openArea(area) }
            }
            val row = ui.row().apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(ui.objectIcon(
                if (area == "Library") com.rexmee.app.R.drawable.ms_folder
                else com.rexmee.app.R.drawable.ms_video_file), ui.objectIconParams())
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
            panel.colorKey("area:$area")
            homeList.addView(panel, ui.groupRow(panel, index, 2, role = GroupRole.LIST))
        }
        view.addView(homeList)
        // Like Quark Drive detail: browse files inside one native surface.
        // Entering a library is a separate screen, not a tab shown above the cards.
        browserCard.addView(scanner.view)
        view.addView(browserCard, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(4)
        })
        selectionText.setPadding(dp(12), dp(8), dp(12), dp(8))
        selectionCard.addView(selectionText, ui.groupRow(selectionText, 0, 1, role = GroupRole.ORIGINAL))
        ui.addSection(selectionCard, details)
        markRow.setPadding(dp(12), dp(8), dp(12), dp(8))
        selectionCard.addView(markRow, ui.groupRow(markRow, 0, 1, role = GroupRole.ACTION).apply { topMargin = dp(12) })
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
     * Actions operate on the captured selection. The provider classifies its full listing.
     */
    fun selectedActions(): List<SelectionAction> {
        if (disposed || atHome || isRunning() || !scanner.selectionActive()) return emptyList()
        val picked = scanner.selectedItems()
        if (picked.isEmpty() || picked.any { it.area != activeArea }) return emptyList()
        val area = if (activeArea == "Library") scanResult?.library else scanResult?.media
        if (area == null || picked.any { file -> !area.readable(file) }) return emptyList()
        val classified = try { mediaOrganizer.videoNames(picked.filterNot { it.folder }.map { it.name }) }
            catch (_: Exception) { null }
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
                    if (classified == null || item.name in classified)
                        add("上架", com.rexmee.app.R.drawable.ms_publish) {
                            if (guardIdle()) selectAndOpen(item, Operation.PUBLISH)
                        }
                } else {
                    if (classified == null || item.name in classified) {
                        add("整理", com.rexmee.app.R.drawable.ms_drive_file_move) {
                            organizeSelectedResources()
                        }
                        add("刮削", com.rexmee.app.R.drawable.ms_auto_mode) {
                            previewMissingScrape(item)
                        }
                    }
                    if (classified == null || item.name in classified)
                        add("下架", com.rexmee.app.R.drawable.ms_move_to_inbox) {
                            if (guardIdle()) selectAndOpen(item, Operation.RETURN)
                        }
                }
            } else if (activeArea == "Library") {
                add("上架", com.rexmee.app.R.drawable.ms_publish) {
                    if (guardIdle()) selectAndOpen(item, Operation.PUBLISH)
                }
            }
            if (item.folder && activeArea == "Media") {
                add("整理", com.rexmee.app.R.drawable.ms_drive_file_move) { organizeSelectedResources() }
                add("刮削", com.rexmee.app.R.drawable.ms_auto_mode) { dispatchSelection(picked,WorkTransfer.Action.SCRAPE) }
                add("下架", com.rexmee.app.R.drawable.ms_move_to_inbox) { dispatchSelection(picked,WorkTransfer.Action.RETURN) }
            }
            add("详情", com.rexmee.app.R.drawable.ms_info) {
                if (guardIdle()) showResourceInfo(item)
            }
        } else if (picked.any { it.folder || classified == null || it.name in classified }) {
            if (activeArea == "Media") {
                add("整理", com.rexmee.app.R.drawable.ms_drive_file_move) { organizeSelectedResources() }
                add("刮削", com.rexmee.app.R.drawable.ms_auto_mode) { dispatchSelection(picked,WorkTransfer.Action.SCRAPE) }
                add("下架", com.rexmee.app.R.drawable.ms_move_to_inbox) { dispatchSelection(picked,WorkTransfer.Action.RETURN) }
            } else add("上架", com.rexmee.app.R.drawable.ms_publish) {
                dispatchSelection(picked,WorkTransfer.Action.PUBLISH)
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
        details.addView(ui.collapsible("文件详情", ui.caption(file.name + "\n" + file.path + extra), compact = true, role = GroupRole.ORIGINAL))
        markRow.text = "状态     " + (if (origin != null) "上级" else "") +
            (info?.state?.label ?: "待核对")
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
                    keys.indexOf(preference.key()), keys = keys) { index ->
                    preference.set(keys[index])
                }
            }
        } else {
            option("详情") { showResourceInfo(file) }
            option("状态") { if (guardIdle()) care.selectSource(file) }
            val classified = try { mediaOrganizer.videoNames(listOf(file.name)) }
                catch (_: Exception) { null }
            if (file.area == "Library") {
                if (classified == null || file.name in classified)
                    option("上架至 Media") { openOperation(Operation.PUBLISH) }
            } else {
                if (classified == null || file.name in classified)
                    option("补全刮削资料／图片洗版（审核）") { previewMissingScrape(file) }
                if (classified == null || file.name in classified)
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
        val task = showBatchProgress("清理中", ExecutionStage("/$area"))
        val cookie = cleanupSession()
        val agent = DriveWebCredentials.capture(activity).agent
        Thread {
            val outcome = provider.clean(area, cookie, agent, { cleanupSession() == cookie },
                { batchCancel || disposed }) { stage ->
                activity.runOnUiThread { task.update(stage) }
            }
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                if (outcome.cleared > 0 || outcome.message.startsWith("云端")) {
                    invalidateAfterCloudAction()
                    scanner.scanActiveArea()
                }
                val details = ui.column()
                ui.businessDirectory(details,"/$area",null,"清理范围")
                val tone = if (outcome.message == "清理完成" && outcome.skipped == 0) FlowTone.DONE else FlowTone.WARNING
                RexMeeAlertBuilder(activity,tone).setCustomTitle(flowHeading(activity,outcome.message,tone,
                    "已核实清理 ${outcome.cleared} 个目录 · 跳过 ${outcome.skipped} 个"))
                    .setView(details).show()
            }
        }.start()
    }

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
        val task = showBatchProgress()
        val ctx = activity.applicationContext
        val (cookie, agent) = DriveWebCredentials.capture(activity)
        Thread {
            var reviewedArea: com.rexmee.app.core.ScannedArea? = null
            val filenameAnalyses = mutableMapOf<String, Result<FilenameAnalysis>>()
            fun analyzeFilename(name: String): FilenameAnalysis? {
                if (batchCancel || disposed) return null
                return filenameAnalyses.getOrPut(name) {
                    runCatching { onParseFilename(name) }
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
                fun progress(stage: ExecutionStage) {
                    activity.runOnUiThread { task.update(stage) }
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
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                if (batchCancel) {
                    RexMeeAlertBuilder(activity).setTitle("预览已取消")
                        .show()
                    return@runOnUiThread
                }
                val hierarchy = requireNotNull(preview.hierarchy) { "统一作品审核计划缺失" }
                reviewHierarchy(hierarchy,token)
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
                                           filenameAnalyses: Map<String, Result<FilenameAnalysis>>) {
        if (disposed || atHome || activeArea != mediaSnapshot.name) return
        candidatePosterRows.beginReview()
        val publishing = mediaSnapshot.name == "Library"
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(8))
        }
        val summary = FlowStatusCard(activity,colors,"预览审核",FlowTone.PREVIEW)
        val scroll = ScrollView(activity).apply { addView(body) }
        val dialog = RexMeeAlertBuilder(activity, FlowTone.PREVIEW,
            actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY))
            .setCustomTitle(flowHeading(activity,summary))
            .setView(scroll)
            .setNegativeButton("取消", null)
            .create()
        var dialogActive = true
        val titleChoices = mutableMapOf<String, MovieTitleChoice>()
        val pendingTitles = mutableSetOf<String>()
        val defaultLocale = com.rexmee.app.storage.DefaultMovieTitle(activity).key()
        val companionSelections = mutableMapOf<String, MutableSet<String>>()
        fun addRecognitionWarning(owner: ScannedCloudItem, manualSearch: Boolean = false) {
            val result = filenameAnalyses[owner.name] ?: return
            result.exceptionOrNull()?.let { error ->
                body.addView(ui.caption(filenameAnalysisFailure(error)))
                return
            }
            if (manualSearch) body.addView(ui.caption("Media Intelligence 未识别出片名，请手动搜索"))
        }
        val verifiedSelected = preview.items.mapTo(mutableSetOf()) { it.source.fid }
        fun addCompanionChoices(owner: ScannedCloudItem, target: LinearLayout = body) {
            if (publishing) return
            val candidates = mediaOrganizer.companionCandidates(mediaSnapshot, owner)
            if (candidates.isEmpty()) return
            val picked = mutableSetOf<String>()
            companionSelections[owner.fid] = picked
            val (assets,files) = candidates.partition { it.kind.scraped }
            fun choices(rows: List<MediaSidecarCandidate>) = rows.map { candidate ->
                CheckBox(activity).trailingChoice(colors).apply {
                    minimumHeight = dp(48)
                    text = companionReviewLabel(candidate)
                    textSize = 12f
                    isEnabled = candidate.selectable
                    isChecked = candidate.selectable && candidate.suggested
                    if (isChecked) picked.add(candidate.source.fid)
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) picked.add(candidate.source.fid)
                        else picked.remove(candidate.source.fid)
                    }
                }
            }
            if (files.isNotEmpty()) {
                target.addView(ui.subheading("配套文件"))
                ui.group(target,choices(files),GroupRole.CHOICE)
            }
            if (assets.isNotEmpty()) {
                target.addView(ui.subheading("刮削资料"))
                ui.group(target,choices(assets.sortedBy { businessAssetDisplayRank(it.kind.label) }),GroupRole.CHOICE)
            }
        }
        val pickers = mutableListOf<Pair<com.rexmee.app.core.MediaAutoReview, TmdbCandidateReview>>()
        fun refreshRecognition() {
            // Already verified identities still need the original final review.
            // Only candidate-selection flows need an identity-status breakdown.
            val ready = pickers.size == preview.reviews.size && pendingTitles.isEmpty() &&
                pickers.all { !it.second.namingPending } &&
                (verifiedSelected.isNotEmpty() || pickers.any { it.second.selected != null })
            if (dialog.isShowing) dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = ready
            if (preview.reviews.isEmpty()) {
                summary.updateSummary("待审核 ${verifiedSelected.size} 项 · 跳过 ${preview.skipped.size + preview.items.size - verifiedSelected.size} 项")
                return
            }
            val preselected = pickers.count { it.second.preselected }
            val confirmed = verifiedSelected.size + pickers.count { it.second.selected != null && !it.second.preselected }
            val skipped = preview.skipped.size + preview.items.size - verifiedSelected.size
            val unresolved = pickers.count { it.second.selected == null }
            summary.updateSummary("待确认 $unresolved 项 · 已确认 $confirmed 项" +
                (if (preselected > 0) " · 已预选 $preselected 项" else "") + " · 跳过 $skipped 项")
        }
        dialog.setOnDismissListener {
            dialogActive = false
            pickers.forEach { it.second.close() }
        }
        val valid = { dialogActive && !disposed && !atHome &&
            activeArea == mediaSnapshot.name && !activity.isFinishing && !activity.isDestroyed }

        // Use the identity just resolved from the cloud listing.
        val verifiedNames = mutableMapOf<Int,String>()
        for (versions in preview.items.groupBy { it.tmdbId }.values) {
            val item = versions.first()
            verifiedNames[item.tmdbId] = item.source.fid
            val keys = versions.mapTo(linkedSetOf()) { it.source.fid }
            val movie = item.cardTitle()
            val decision = WorkSelection(movie.id)
            val controller = WorkCandidateGroup(activity,ui,decision,listOf(movie),movie.title,
                DiscoveryTitle::id,valid,lookup={ input ->
                    requireRecognitionCurrent(preview)
                    val identity = if (input == null) com.rexmee.app.core.MovieIdentity(movie.title,0) else
                        requireNotNull(mediaOrganizer.manualSearchPolicy().query(input)) { "请输入有效片名" }
                    MetadataCapabilityHost.searchMovie(identity,
                        requireNotNull(token?.takeIf { it.isNotBlank() }) { "TMDB 未配置" }).also {
                            requireRecognitionCurrent(preview)
                        }
                },bind={ parent,entry,checked,controls,active ->
                    val current = entry.id == item.tmdbId
                    if (current) pendingTitles.remove(item.source.fid)
                    val choice = titleChoices[item.source.fid]
                    candidatePosterRows.addRow(parent,entry,item.year,active,
                        posterToken = token.takeIf { current },
                        initialNamingTitle=if (current) choice?.title ?: item.title else null,
                        initialNamingLocale=choice?.key ?: item.selectedLocale,
                        selectionChecked=checked,controls = controls,
                        autoSelectNamingLocale=defaultLocale.takeIf { checked && choice == null && item.selectedLocale == "original" },
                        onNamingLoading={ pending ->
                            if (pending) pendingTitles.add(item.source.fid) else pendingTitles.remove(item.source.fid)
                            refreshRecognition()
                        },
                        onNamingSelected = { choice -> if (current) titleChoices[item.source.fid] = choice })
                },changed={
                    if (decision.id == null) verifiedSelected.removeAll(keys) else verifiedSelected.addAll(keys)
                    refreshRecognition()
                },lockedId=movie.id)
            versions.forEach { addCompanionChoices(it.source,controller.companionDetails) }
            ui.addSection(body,controller.view)
        }

        // New IDs are only suggestions until this same dialog's Confirm action.
        // An empty search result remains actionable using the inline TMDB search.
        val shared = mutableMapOf<Int,TmdbCandidateReview>()
        for (review in preview.reviews) {
            val recommended = review.candidatePolicy.initial(review.candidates,review.hints)?.id
            val existing = shared[recommended]
            if (existing != null) {
                pickers.add(review to existing)
                addRecognitionWarning(review.source)
                addCompanionChoices(review.source,existing.companionDetails)
                continue
            }
            val picker = TmdbCandidateReview(activity, ui, candidatePosterRows,
                review.hints, review.candidates, token, valid,
                candidatePolicy = review.candidatePolicy,
                requireCurrent = { requireRecognitionCurrent(preview) },
                manualPolicy = review.manualPolicy,
                initialFailure = review.searchFailure,
                onSelectionChanged = ::refreshRecognition)
            if (recommended != null) shared[recommended] = picker
            pickers.add(review to picker)
            refreshRecognition()
            ui.addSection(body, picker.view)
            addRecognitionWarning(review.source, manualSearch = review.hints == null)
            addCompanionChoices(review.source,picker.companionDetails)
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
                refreshRecognition()
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                    if (!valid() || !it.isEnabled || !dialog.isShowing) return@setOnClickListener
                    if (pendingTitles.isNotEmpty() || pickers.any { it.second.namingPending }) {
                        Toast.makeText(activity, "正在读取片名，请稍候", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    try { requireRecognitionCurrent(preview) }
                    catch (e: Exception) {
                        Toast.makeText(activity, e.message ?: "Media Organizer 不可用，请重新预览", Toast.LENGTH_LONG).show()
                        return@setOnClickListener
                    }
                    val approvedItems = preview.items.filter { it.source.fid in verifiedSelected }.map { item ->
                        val selectedName = titleChoices[verifiedNames.getValue(item.tmdbId)]
                        if (selectedName == null) item else item.copy(
                            title = MediaScrapeNaming.safeTitle(selectedName.title),
                            selectedLocale = selectedName.key)
                    }.toMutableList()
                    for ((review, picker) in pickers) {
                        val movie = picker.selected ?: continue
                        if (movie.id <= 0 ||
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
                    if (approvedItems.isEmpty()) {
                        Toast.makeText(activity, "没有选定的作品，文件保持原样", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    if (approvedItems.groupBy { it.tmdbId }.values.any { group ->
                            group.map { it.title to it.selectedLocale }.distinct().size > 1
                        }) {
                        Toast.makeText(activity,"同一作品的片名选择不一致，请重新核对",Toast.LENGTH_LONG).show()
                        return@setOnClickListener
                    }
                    val selectedCompanions = companionSelections.mapValues { it.value.toSet() }
                    dialog.dismiss()
                    val matches = pickers.associate { (review,picker) ->
                        review.source.fid to picker.selectedMatch
                    }
                    showScrapeReview(preview.copy(items = approvedItems), token,
                        mediaSnapshot, selectedCompanions, matches)
                }
            }
        }
        refreshRecognition()
        dialog.show()
    }


    /**
     * Already-organized movie sidecar recovery, not a new organizer entry.
     * Fresh Media GET + exact file/FID before exposing the manual write approval.
     */
    private fun previewMissingScrape(file: ScannedCloudItem) =
        dispatchSelection(listOf(file),WorkTransfer.Action.SCRAPE)

    private fun previewMovieScrape(file: ScannedCloudItem) {
        if (!guardIdle() || atHome || activeArea != "Media" || file.folder) return
        batchBusy = true
        batchCancel = false
        showBatchProgress()
        val ctx = activity.applicationContext
        val (cookie, agent) = DriveWebCredentials.capture(activity)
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
                    val body = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(12), dp(6), dp(12), dp(8))
                    }
                    val information = ui.column()
                    lateinit var picker: TmdbArtworkPicker
                    var included = true
                    lateinit var dialog: AlertDialog
                    lateinit var controls: ReviewCardControls
                    val fileChoice = CheckBox(activity).trailingChoice(colors).apply {
                        isChecked = true
                        contentDescription = "选择正片 " + review.item.source.name
                    }
                    fun toggleSelection() {
                        included = !included
                        fileChoice.isChecked = included
                        controls.refresh(if (included) ReviewChoice.ALL else ReviewChoice.NONE)
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = included
                    }
                    controls = ReviewCardControls(information,onSelect=::toggleSelection,
                        onPoster={ picker.showChoices() })
                    fileChoice.setOnClickListener { toggleSelection() }
                    candidatePosterRows.confirmed(body,review.item,{ !disposed && !activity.isDestroyed },
                        controls=controls)
                    ui.addSection(body,information)
                    ui.businessDirectory(information,review.folderPath,review.folderPath,"保留")
                    ui.businessFile(information,review.item.source.name,review.item.source.name,"保留",fullPath = review.item.source.path,selection=fileChoice)
                    review.item.approvedNaming?.let { ui.businessParameters(information,it.reviewParameters) }
                    ui.group(information,review.retained.map { ui.field("原位保留",it,GroupRole.ORIGINAL) },GroupRole.ORIGINAL)
                    val summary = ui.column()
                    ui.addSection(information, summary)
                    var approved: ApprovedScrape? = mediaOrganizer.confirmScrape(review,null,null)
                    fun showPlan(plan: ApprovedScrape?) {
                        summary.removeAllViews()
                        if (plan == null) ui.addSection(summary,ui.auditSummary("选图计划不可用，请重新选择",FlowTone.WARNING))
                        else ui.businessAssets(summary,plan.plan.steps.map { step ->
                            val action = when (step.action) {
                                com.rexmee.app.core.extensions.ScrapeAction.RETAIN -> "保留"
                                com.rexmee.app.core.extensions.ScrapeAction.REPLACE -> "同名替换"
                                com.rexmee.app.core.extensions.ScrapeAction.DOWNLOAD -> "补齐"
                                com.rexmee.app.core.extensions.ScrapeAction.GENERATE -> "生成"
                                com.rexmee.app.core.extensions.ScrapeAction.UNAVAILABLE -> "无法补全"
                            }
                            BusinessAssetRow(if (step.label == "封面") "海报" else step.label,
                                step.name.orEmpty(),action,step.reason ?: if (step.url != null) "TMDB" else null)
                        })
                    }
                    showPlan(approved)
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
                        val language = ui.text("图片候选语言（点选）： " +
                            (com.rexmee.app.storage.DefaultMovieTitle.languages[locale] ?: locale), 14f, true).apply {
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
                        ui.group(information, listOf(language), GroupRole.CHOICE)
                        information.addView(ui.caption("仅影响图片候选排序，不修改现有片名或目录"))
                    }
                    dialog = RexMeeAlertBuilder(activity, FlowTone.PREVIEW,
                        actions = AlertActions(positive = ActionRole.DANGER, negative = ActionRole.SECONDARY, darkPositive = ActionRole.PRIMARY))
                        .setTitle("刮削资料补全与洗版审核")
                        .setView(body).setNegativeButton("取消", null)
                        .setPositiveButton("确认补全/洗版") { _, _ ->
                            val frozen = approved
                            if (frozen != null && included) executeMissingScrape(frozen)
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
        val task = showBatchProgress("刮削中",
            ExecutionStage("核验云端目录…", ObjectPosition(1, 1)))
        // No previously cached snapshot authorizes writes.
        invalidateAfterCloudAction()
        val ctx = activity.applicationContext
        val (cookie, agent) = DriveWebCredentials.capture(activity)
        Thread {
            val result = try {
                mediaOrganizer.executeScrape(ctx, review, cookie, agent,
                    { batchCancel || disposed }, { stage -> activity.runOnUiThread { task.update(stage) } })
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
                    .setView(ui.column().apply {
                        val info = ui.column()
                        val state = when {
                            result.stoppedReason != null -> "未完成"
                            result.missing.isNotEmpty() -> "部分待补全"
                            result.records.isEmpty() -> "待核实"
                            else -> "已核实"
                        }
                        candidatePosterRows.result(this,review.item.cardTitle(),info,state,review.item.title)
                        val source = review.item.source
                        val verified = result.stoppedReason == null && result.records.isNotEmpty()
                        val retained = if (verified) "保留" else ""
                        val issue = state.takeUnless { verified }
                        ui.businessDirectory(info,review.plan.subject.folder.path,null,retained,result=verified,issue=issue)
                        ui.businessFile(info,source.name,null,retained,result=verified,fullPath=source.path,issue=issue)
                        ui.businessParameters(info,review.item.approvedNaming?.reviewParameters.orEmpty())
                        ui.businessAssets(info,result.records.map {
                            BusinessAssetRow(if (it.label == "封面") "海报" else it.label,it.name.orEmpty(),
                                it.action,issue=it.issue)
                        })
                        if (result.records.isEmpty() && result.assetResults.isNotEmpty())
                            info.addView(ui.text(result.assetResults.joinToString("\n")))
                        result.missing.distinct().forEach { addView(ui.caption(it)) }
                        result.stoppedReason?.let { ui.addSection(this,ui.auditSummary("原因：" + it,FlowTone.WARNING)) }
                    })
                    .show()
            }
        }.start()
    }

    /** Explicit second-stage GET-only scrape and resource-group preview. */
    private fun showScrapeReview(preview: MediaAutoPreview, token: String?,
                                 mediaSnapshot: com.rexmee.app.core.ScannedArea,
                                 companionSelections: Map<String, Set<String>>,
                                 matches: Map<String,MatchEvidence?>,
                                 excluded: Set<String> = emptySet(),
                                 retainedChoices: Map<String,Set<String>> = emptyMap()) {
        if (!guardIdle() || preview.items.isEmpty()) return
        val returning = mediaSnapshot.name == "Media" && workDirection == WorkTransfer.Action.RETURN
        val publishing = mediaSnapshot.name == "Library"
        val transferring = returning || publishing
        val folderScope = if (publishing) folderPublication else null
        if (transferring && (preview.items.size != 1 || preview.items.single().source != selected)) return
        batchBusy = true
        batchCancel = false
        showBatchProgress()
        val (cookie, agent) = DriveWebCredentials.capture(activity)
        Thread {
            val grouped = try {
                requireRecognitionCurrent(preview)
                val used = mutableSetOf<String>()
                preview.items.map { item ->
                    check(!batchCancel && !disposed) { "预览已取消" }
                    val naming = MediaScrapeNaming.propose(item.source.name, item.title,
                        item.year, item.tmdbId)
                    val chosen = companionSelections[item.source.fid].orEmpty()
                    val action = if (publishing) WorkTransfer.Action.PUBLISH else if (returning)
                        WorkTransfer.Action.RETURN else WorkTransfer.Action.ORGANIZE
                    val retained = retainedChoices[item.source.fid]
                    val associations = when {
                        folderScope != null -> emptyList()
                        publishing && retained != null -> mediaOrganizer.companionCandidates(mediaSnapshot,item.source,item.tmdbId)
                            .filter { it.selectable && it.source.fid in retained }
                            .map { MediaCompanionSelection(it.source,mediaOrganizer.companionTargetName(naming.filename,it),it.kind) }
                            .also { require(it.size == retained.size) { "配套文件已变化，请重新审核" } }
                        else -> mediaOrganizer.selectedCompanions(mediaSnapshot,item.copy(approvedNaming=naming),action,chosen)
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
            val targetsBySource = if (transferring) emptyMap() else try {
                mediaOrganizer.preflightTargets(grouped,WorkTransfer.Action.ORGANIZE)
            } catch (e: Exception) {
                activity.runOnUiThread {
                    if (disposed) return@runOnUiThread
                    batchBusy = false
                    hideBatchProgress()
                    if (!batchCancel) RexMeeAlertBuilder(activity,FlowTone.ERROR).setTitle("执行计划未核实")
                        .setMessage(e.message ?: "Media Organizer 不可用").show()
                }
                return@Thread
            }
            val targetPaths = targetsBySource.values.flatten().map { MediaDirectoryRules.parentPath(it.path) }.toSet()
            // Transfer has its own exact signed work-plan scope.
            val targetInventory = if (transferring) null else QuarkDualLibraryScanner.scanPaths("Media", setOf("/Media"),
                targetPaths, cookie, agent, { batchCancel || disposed }, reader = readFolder)
            fun checkConflicts(items: List<MediaAutoItem>) = runCatching {
                if (transferring) emptyMap()
                else {
                    val targets = items.flatMap { targetsBySource.getValue(it.source.fid) }
                    if (targets.isEmpty()) emptyMap()
                    else onCheckConflicts(targets, requireNotNull(targetInventory))?.let { targets.zip(it).toMap() }
                }
            }
            val initialConflicts = checkConflicts(grouped.filterNot { it.source.fid in excluded })
            val detailsById = mutableMapOf<Int,com.rexmee.app.core.TmdbMovieMetadata>()
            val enriched = grouped.map { item ->
                if (batchCancel || disposed || token.isNullOrBlank()) item
                else {
                    val details = item.scrape ?: try {
                        detailsById.getOrPut(item.tmdbId) { MetadataCapabilityHost.movieDetail(item.tmdbId, token) }
                    }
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
            val initialPlans = if (plannedReview) planItems(enriched.filterNot { it.source.fid in excluded }) else null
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
                lateinit var reviewDialog: AlertDialog
                val skippedIds = excluded.toMutableSet()
                fun includedItems() = enriched.filterNot { it.source.fid in skippedIds }
                val publicationCompanions = enriched.associate { it.source.fid to it.companions.toMutableList() }
                fun withChoices(item: MediaAutoItem): MediaAutoItem {
                    val picker = artworkPickers[item.source.fid]
                    return item.copy(selectedPosterUrl = if (picker == null) item.selectedPosterUrl else picker.selectedPosterUrl(),
                        selectedBackdropUrl = if (picker == null) item.selectedBackdropUrl else picker.selectedBackdropUrl(),
                        gallery = picker?.candidateGallery ?: item.gallery,
                        companions = if (publishing) publicationCompanions.getValue(item.source.fid).toList() else item.companions)
                }
                fun selectedItems() = includedItems().map(::withChoices)
                var plans = initialPlans
                val planLabels = mutableMapOf<String,LinearLayout>()
                val workSections = mutableMapOf<String,WorkReviewInformation>()
                val reviewStatus = ui.auditSummary("").apply { visibility = View.GONE }
                body.addView(reviewStatus)
                val itemUpdates = mutableListOf<() -> Unit>()
                var conflictResults = initialConflicts
                var checkingConflicts = false
                lateinit var changeVersion: (Set<String>) -> Unit
                lateinit var chooseAll: (Boolean) -> Unit
                val allChoice = if (enriched.size > 1) CheckBox(activity).trailingChoice(colors).apply {
                    text = "全选"
                    setOnClickListener { chooseAll(isChecked) }
                } else null
                allChoice?.let { ui.group(body,listOf(it),GroupRole.CHOICE) }
                fun versionChoice(id: String): View = CheckBox(activity).trailingChoice(colors).apply {
                    isChecked = id !in skippedIds
                    isEnabled = !checkingConflicts
                    contentDescription = "选择正片 " + enriched.single { it.source.fid == id }.source.name
                    setOnClickListener { changeVersion(setOf(id)) }
                }


                val blocked = if (!publishing) null else runCatching {
                    markNotice(activity, enriched.single().source)
                }.getOrElse { it.message ?: "无法核实状态" }
                val publicationError = if (!publishing) null else blocked
                val tone = if (publicationError == null) FlowTone.PREVIEW else FlowTone.WARNING
                val titleText = if (returning) "下架审核" else if (publishing) "上架预览" else "整理与刮削审核"
                val reviewHeading = FlowStatusCard(activity,RexMeeDialogs.palette(activity),titleText,tone)
                var confirmButton: Button? = null
                val titleErrors = mutableMapOf<String,String>()
                fun refreshReview() {
                    allChoice?.apply {
                        isChecked = skippedIds.isEmpty()
                        isEnabled = !checkingConflicts
                    }
                    val lines = mutableListOf<String>()
                    lines.addAll(titleErrors.values)
                    blocked?.let {
                        reviewStatus.flowBlock(FlowTone.WARNING, colors)
                        lines.add(it)
                    }
                    reviewHeading.updateSummary(if (skippedIds.isNotEmpty())
                        "将执行 ${enriched.size - skippedIds.size} 项 · 已跳过 ${skippedIds.size} 项" else null)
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
                    if (lines.isNotEmpty()) reviewStatus.flowBlock(if (titleErrors.isNotEmpty() || publicationError != null || conflictResults.isFailure || plans?.isFailure == true) FlowTone.WARNING else FlowTone.PREVIEW, colors)
                    confirmButton?.apply {
                        isEnabled = titleErrors.isEmpty() && publicationError == null &&
                            !checkingConflicts && (!transferring || loadingArtworks.isEmpty()) && skippedIds.size < enriched.size &&
                            (!plannedReview || plans?.getOrNull()?.let { current ->
                                current.map { it.item } == selectedItems() && current.all { ap ->
                                    val naming = requireNotNull(ap.item?.approvedNaming)
                                    ap.action == (if (publishing) WorkTransfer.Action.PUBLISH else if (returning) WorkTransfer.Action.RETURN else WorkTransfer.Action.ORGANIZE) &&
                                        ap.plan.review.folder == naming.folder &&
                                        ap.plan.review.names[ap.source.fid] == naming.filename
                                }
                            } == true)
                    }
                    val groups = workSections.values.distinct()
                    groups.forEach { it.reset() }
                    for ((id,label) in planLabels) {
                        val shared = workSections[id]
                        val plan = plans?.getOrNull()?.singleOrNull { it.source.fid == id }
                        if (plan != null && !checkingConflicts) ui.showReviewedPlan(label,plan,select={ key -> if (key == id) versionChoice(id) else null },shared=shared)
                        else ui.showUnverifiedInformation(label,enriched.single { it.source.fid == id },
                            targetsBySource[id]?.singleOrNull { it.sourceId == id }?.path,versionChoice(id),shared)
                    }
                    groups.forEach { ui.finishReview(it) }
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
                fun setIncluded(ids: Set<String>, include: Boolean) {
                    if (checkingConflicts || !reviewOpen) return
                    if (include) skippedIds.removeAll(ids) else skippedIds.addAll(ids)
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

                fun toggleSkipped(ids: Set<String>) = setIncluded(ids,ids.all { it in skippedIds })
                changeVersion = ::toggleSkipped
                chooseAll = { include -> setIncluded(enriched.mapTo(linkedSetOf()) { it.source.fid },include) }
                for (versions in enriched.groupBy { it.tmdbId }.values) {
                    val card = ui.column()
                    val workDetail = ui.column()
                    val keys = versions.mapTo(linkedSetOf()) { it.source.fid }
                    val artworkActions = linkedMapOf<String,() -> Unit>()
                    val workControl = ReviewCardControls(workDetail,onSelect={ toggleSkipped(keys) },
                        onPoster={
                            if (artworkActions.size == 1) artworkActions.values.single().invoke()
                            else {
                                val choices = versions.filter { it.source.fid in artworkActions }
                                RexMeeDialogs.options(activity,"选择正片版本",choices.map { it.source.name }.toTypedArray()) { i ->
                                    artworkActions[choices[i].source.fid]?.invoke()
                                }
                            }
                        })
                    val representative = versions.first()
                    val sourceId = representative.source.fid
                    ui.addSection(body,card)
                    val score = matches[sourceId]?.label
                    candidatePosterRows.confirmed(card,representative,{ reviewOpen && !disposed },token,score,
                        controls=workControl) { choice ->
                        val item = representative
                        if (!reviewOpen || !reviewDialog.isShowing) return@confirmed
                        titleErrors.remove(sourceId)
                        if (choice.key == item.selectedLocale && choice.title == item.title) {
                            refreshReview()
                            return@confirmed
                        }
                        val safe = runCatching { MediaScrapeNaming.safeTitle(choice.title) }.getOrElse {
                            titleErrors[sourceId] = item.source.name + " · " + (it.message ?: "片名不可用，请重新选择")
                            refreshReview()
                            return@confirmed
                        }
                        val updated = enriched.map(::withChoices).map { old ->
                            if (old.tmdbId != item.tmdbId) old else old.copy(title=safe,
                                selectedLocale=choice.key,approvedNaming=null)
                        }
                        val retained = publicationCompanions.mapValues { (_,files) -> files.map { it.source.fid }.toSet() }
                        reviewOpen = false
                        confirmButton?.isEnabled = false
                        reviewDialog.dismiss()
                        showScrapeReview(preview.copy(items=updated),token,mediaSnapshot,
                            companionSelections,matches,skippedIds.toSet(),retained)
                    }
                    ui.addSection(card,workDetail)
                    val shared = WorkReviewInformation(ui.column(),ui.column(),ui.column())
                    ui.addSection(workDetail,shared.directories)
                    ui.addSection(workDetail,shared.files)
                    ui.addSection(workDetail,shared.materials)
                    itemUpdates.add { workControl.refresh(workChoice(keys,keys - skippedIds)) }
                    for (item in versions) {
                        val sourceId = item.source.fid
                        val name = requireNotNull(item.approvedNaming)
                        MediaScrapeNaming.requireCurrent(name)
                        val planned = plans?.getOrNull()?.singleOrNull { it.source.fid == sourceId }
                        val folder = planned?.plan?.finalPath ?: targetsBySource[sourceId]?.firstOrNull()?.path
                            ?.let(MediaDirectoryRules::parentPath) ?: "未核实"
                        val information = ui.column().apply { colorScope("review:$sourceId") }
                        planLabels[sourceId] = information
                        workSections[sourceId] = shared
                        ui.addSection(shared.files, information)
                        val conflictNotice = ui.caption("").apply { flowBlock(FlowTone.WARNING, colors) }
                        body.addView(conflictNotice)
                        val known = if (transferring) planned?.plan?.review?.names?.values.orEmpty().toList()
                        else snapshot?.entries?.filter {
                            !it.folder && MediaDirectoryRules.parentPath(it.path) == folder
                        }?.map { it.name }.orEmpty() + item.companions.map { it.targetName }
                        val hasPoster = known.any { it.startsWith("poster.", true) }
                        val hasFanart = known.any { it.startsWith("fanart.", true) }
                        fun keptArtwork(slot: String) = if (folderScope != null)
                            plans?.getOrNull()?.singleOrNull { it.source.fid == sourceId }?.plan?.review?.names?.values
                                .orEmpty().any { it.substringBeforeLast('.').equals(slot,true) }
                        else publicationCompanions.getValue(sourceId).any {
                            it.targetName.substringBeforeLast('.').equals(slot,true)
                        }
                        if (publishing) {
                            val candidates = if (folderScope != null) emptyList()
                                else mediaOrganizer.companionCandidates(mediaSnapshot,item.source,item.tmdbId)
                            for (candidate in candidates) {
                                val choice = MediaCompanionSelection(candidate.source,
                                    mediaOrganizer.companionTargetName(name.filename,candidate),candidate.kind)
                                val selections = publicationCompanions.getValue(sourceId)
                                shared.choices[candidate.source.fid] = CompanionReviewChoice(candidate,choice) {
                                    CheckBox(activity).trailingChoice(colors).apply {
                                        colorKey("cloud:" + candidate.source.fid)
                                        minimumHeight = dp(48)
                                        contentDescription = "选择配套文件 · " + candidate.source.name
                                        setTextColor(colors.text)
                                        isEnabled = candidate.selectable
                                        isChecked = choice in selections
                                        setOnCheckedChangeListener { _, checked ->
                                            if (checked) selections.add(choice) else selections.remove(choice)
                                            artworkPickers[sourceId]?.updateExisting(keptArtwork("poster"),keptArtwork("fanart"))
                                            refreshPlans()
                                        }
                                    }
                                }
                            }
                        }
                        if (!publishing && item.scrape == null)
                            card.addView(ui.auditSummary(if (returning) "TMDB 详情读取失败或未配置；必要资料缺失时不能下架。"
                                else "TMDB 详情读取失败或未配置；仅已确认资源继续整理，缺失资料明确报告。",FlowTone.WARNING))
                        // Load image candidates only when this movie's picker is opened.
                        // A collapsed picker has no effect on the verified M6-95 flow.
                        val openChoices: () -> Unit = {
                            val existingPicker = artworkPickers[item.source.fid]
                            if (existingPicker != null) {
                                existingPicker.showChoices()
                            } else if (loadingArtworks.add(item.source.fid)) {
                                if (transferring) refreshReview()

                                Thread {
                                    val gallery = try {
                                        item.gallery ?: token?.takeIf { it.isNotBlank() }?.let {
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
                                        picker.restore(item.selectedPosterUrl,item.selectedBackdropUrl)
                                        artworkPickers[item.source.fid] = picker
                                        refreshPlans()

                                        picker.showChoices()
                                    }
                                }.start()
                            }
                        }
                        artworkActions[sourceId] = openChoices
                        itemUpdates.add {
                            val skipped = sourceId in skippedIds
                            val results = conflictResults.getOrNull().takeUnless { checkingConflicts || skipped }
                            val notices = mutableListOf<String>()
                            if (!transferring && results != null) {
                                for (target in targetsBySource.getValue(sourceId)) {
                                    when (results.getValue(target)) {
                                        OrganizeConflictStatus.BATCH_CONFLICT -> {
                                            notices.add("本批次目标重名：${target.path}")
                                        }
                                        OrganizeConflictStatus.OCCUPIED -> {
                                            notices.add("目标已被占用：${target.path}")
                                        }
                                        OrganizeConflictStatus.INCOMPLETE ->
                                            notices.add("目标未核实：${target.path}")
                                        OrganizeConflictStatus.SAME_FILE, OrganizeConflictStatus.AVAILABLE -> Unit
                                    }
                                }
                            }
                            conflictNotice.text = notices.joinToString("\n")
                            conflictNotice.visibility = if (notices.isEmpty()) View.GONE else View.VISIBLE
                        }
                    }
                }
                val title = flowHeading(activity,reviewHeading)
                val scroll = ScrollView(activity).apply {
                    isFillViewport = false
                    isVerticalScrollBarEnabled = false
                    addView(body, FrameLayout.LayoutParams(-1, -2))
                }
                refreshReview()
                val actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY)
                RexMeeAlertBuilder(activity, tone, actions = actions).setCustomTitle(title)
                    .setView(scroll).setNegativeButton("取消", null)
                    .setPositiveButton("确认执行") { _, _ ->
                        try {
                            check(reviewOpen && confirmButton?.isEnabled == true)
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
                        reviewDialog = dialog
                        dialog.setOnDismissListener {
                            reviewOpen = false
                            artworkPickers.values.forEach { it.close() }
                        }
                        dialog.show()
                        confirmButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                        if (blocked != null) confirmButton?.text = "禁止上架"
                        styleFlowButtons(dialog, colors, actions)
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
        val task = showBatchProgress("整理中",
            ExecutionStage("核验中…", workPositions(approved.map { it.identity }).first()))
        invalidateAfterCloudAction()
        val ctx = activity.applicationContext
        val (cookie, agent) = DriveWebCredentials.capture(activity)
        Thread {
            val outcome = try {
                require(approved.map { it.item } == preview.items)
                mediaOrganizer.requirePreviewCurrent(requireNotNull(preview.organizePreviewHash))
                mediaOrganizer.workItems(preview.items,cookie,agent,{ batchCancel || disposed },onCheckConflicts) {
                    it.executeBatch(ctx,approved,{ batchCancel || disposed },
                        { event -> activity.runOnUiThread { task.update(event) } })
                }
            } catch (e: Exception) {
                MediaAutoOutcome(0,0,0,true,e.message ?: "审核已失效")
            }
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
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
            addView(ui.collapsible("查看完整详情", ui.caption(description), compact = true, role = GroupRole.ORIGINAL))
        }
        val row = ui.text("状态    " + (if (origin != null) "上级" else "") +
            (info?.state?.label ?: "待核对"), 14f, true).apply {
            minimumHeight = dp(48)
            gravity = android.view.Gravity.CENTER_VERTICAL
            setSingleLine(true)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener {
                dialog.dismiss()
                if (guardIdle()) care.selectSource(file)
            }
        }
        ui.groupRow(row, 0, 1, role = GroupRole.ACTION)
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
        showBatchProgress()
        val (cookie, agent) = DriveWebCredentials.capture(activity)
        Thread {
            val result = runCatching {
                mediaOrganizer.folderPublicationCandidates(folder,cookie,agent,
                    { batchCancel || disposed }) { name -> runCatching { onParseFilename(name) }.getOrNull() }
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
                        RexMeeDialogs.Action(if (scope.folder == folder) scope.label else
                            scope.folder.path.removePrefix(folder.path + "/") + " / " + scope.label, { choose(scope) })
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
        val verb = when (action) {
            WorkTransfer.Action.RETURN -> "下架"
            WorkTransfer.Action.PUBLISH -> "上架"
            WorkTransfer.Action.ORGANIZE -> "整理"
            else -> "刮削"
        }
        val task = if (approved == null) showBatchProgress() else showBatchProgress(verb + "中",
            ExecutionStage("复核来源、目标与素材", ObjectPosition(1, 1)))
        val (cookie, agent) = DriveWebCredentials.capture(activity)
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
                        outcome = session.execute(ctx,approved, { event ->
                            activity.runOnUiThread { task.update(event) }
                        }) { batchCancel || disposed }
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
                        RexMeeAlertBuilder(activity, if (conflict) FlowTone.WARNING else FlowTone.ERROR,
                            actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY))
                            .setTitle(if (conflict) "发现冲突" else "流程已停止")
                            .setMessage(reason).apply {
                                if (reReview) setNegativeButton("取消",null)
                                    .setPositiveButton("重新审核") { _, _ -> reopenPublication() }
                            }.show()
                    }
                    done != null -> {
                        val complete = done.issue == null && !done.uncertain && done.missing.isEmpty()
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
                            val information = ui.column()
                            val work = approved?.item?.cardTitle()
                                ?: approved?.verifiedWork ?:
                                DiscoveryTitle(0,file.name,"","","",null,null,"")
                            val state = when {
                                complete -> "已核实"
                                done.uncertain -> "待核实"
                                done.issue != null -> "失败"
                                else -> "部分待补全"
                            }
                            candidatePosterRows.result(this,work,information,state,approved?.item?.title ?: work.title)
                            if (approved != null && done.issue == null && !done.uncertain) {
                                ui.showReviewedPlan(information,approved,done)
                            } else if (done.verified.isNotEmpty()) ui.group(information,done.verified.map {
                                ui.businessActionRow("已核实",it.name,reviewedStepAction(it.kind),GroupRole.LIST)
                            }) else information.addView(ui.caption("暂无已核实步骤"))
                            if (done.missing.isNotEmpty()) ui.addSection(this,
                                ui.auditSummary(done.missing.joinToString("\n"),FlowTone.WARNING))
                        }
                        RexMeeAlertBuilder(activity, tone,
                            actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY))
                            .setCustomTitle(flowHeading(activity,
                                if (complete) verb + "完成" else "操作未全部完成",tone,
                                "已核实 " + done.verified.size + " 步"))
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
                        var included = true
                        lateinit var confirmation: AlertDialog
                        val summary = LinearLayout(activity).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(dp(16), dp(8), dp(16), dp(8))
                            val planRows = ui.column()
                            review.verifiedWork?.let { movie ->
                                lateinit var controls: ReviewCardControls
                                controls = ReviewCardControls(planRows,onSelect={
                                    included = !included
                                    controls.refresh(if (included) ReviewChoice.ALL else ReviewChoice.NONE)
                                    confirmation.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled =
                                        included && review.plan.steps.isNotEmpty()
                                })
                                candidatePosterRows.addRow(this,movie,movie.year.toIntOrNull() ?: 0,
                                    { !disposed },selectionChecked=true,controls=controls)
                            }
                            ui.showReviewedPlan(planRows, review)
                            ui.addSection(this,planRows)
                        }
                        val builder = RexMeeAlertBuilder(activity, FlowTone.PREVIEW,
                            actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY))
                            .setCustomTitle(flowHeading(activity,"作品目录审核",FlowTone.PREVIEW,
                                verb + " · 共 " + review.plan.steps.size + " 步"))
                            .setView(summary).setNegativeButton("取消", null)
                        if (review.plan.steps.isNotEmpty()) builder.setPositiveButton("确认执行") { _, _ ->
                            if (included) reviewFolder(file,action,item,review,recognitionHash)
                        }
                        confirmation = builder.create()
                        confirmation.show()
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
            dispatchSelection(listOf(file),WorkTransfer.Action.RETURN)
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
                dispatchSelection(listOf(file),WorkTransfer.Action.PUBLISH)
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
    private fun dispatchSelection(picked: List<ScannedCloudItem>, action: WorkTransfer.Action) {
        if (!guardIdle() || atHome || picked.any { it.area != activeArea }) return
        val selection = picked.toList()
        val ctx = activity.applicationContext
        val token = runCatching { DiscoverySettingsStore(ctx).token() }.getOrNull()
        val (cookie,agent) = DriveWebCredentials.capture(activity)
        batchCancel = false
        batchBusy = true
        showBatchProgress()
        Thread {
            val result = runCatching {
                mediaOrganizer.previewHierarchy(ctx,selection,action,token,cookie,agent) { disposed || batchCancel }
            }
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                if (batchCancel || atHome || activeArea != selection.first().area) return@runOnUiThread
                val review = result.getOrNull()
                when {
                    review != null -> reviewHierarchy(review,token)
                    else -> RexMeeAlertBuilder(activity,FlowTone.WARNING).setTitle(
                        when (action) {
                            WorkTransfer.Action.PUBLISH -> "上架预览失败"
                            WorkTransfer.Action.SCRAPE -> "无法生成补全计划"
                            else -> "预览失败"
                        })
                        .setMessage(result.exceptionOrNull()?.message ?: "未找到可处理的作品，请核对选择范围。").show()
                }
            }
        }.start()
    }

    private fun reviewHierarchy(review: HierarchyReview, token: String?, excluded: Set<String> = emptySet(),
                                previous: HierarchyReviewSheet? = null) {
        if (previous == null) candidatePosterRows.beginReview()
        val sheet = previous ?: HierarchyReviewSheet(activity,colors,candidatePosterRows,token) { original,source,input ->
            mediaOrganizer.hierarchyCandidates(activity.applicationContext,original,source,input,token) {
                disposed || atHome || activeArea != original.before.name
            }
        }
        sheet.identify(review) { identified,choices ->
            if (!guardIdle() || atHome || activeArea != review.before.name) return@identify
            val (cookie,agent) = DriveWebCredentials.capture(activity)
            fun plan(approvedSeasons: HierarchyReview) {
                if (!guardIdle() || atHome || activeArea != review.before.name) return
                batchCancel = false
                batchBusy = true
                showBatchProgress()
                Thread {
                    val result = runCatching {
                        mediaOrganizer.hierarchyPlan(activity.applicationContext,approvedSeasons,choices,token,cookie,agent) {
                            batchCancel || disposed
                        }
                    }
                    activity.runOnUiThread {
                        if (disposed) return@runOnUiThread
                        batchBusy = false
                        hideBatchProgress()
                        if (batchCancel || atHome || activeArea != review.before.name) return@runOnUiThread
                        result.fold({ sheet.show(it,::executeHierarchy,excluded) { subset,unchecked ->
                            reviewHierarchy(subset,token,unchecked,sheet)
                        } }, {
                            RexMeeAlertBuilder(activity,FlowTone.ERROR).setTitle("审核失败")
                                .setMessage(it.message ?: "请重新核对目录和插件").show()
                        })
                    }
                }.start()
            }
            if (identified.rows.none { it.source.type == "tv" && it.source.branch == com.rexmee.app.core.extensions.UNRESOLVED_SEASON }) {
                plan(identified)
            } else {
                batchCancel = false
                batchBusy = true
                showBatchProgress()
                Thread {
                    val candidates = runCatching {
                        mediaOrganizer.hierarchySeasons(activity.applicationContext,identified,choices,token) {
                            batchCancel || disposed
                        }
                    }
                    activity.runOnUiThread {
                        if (disposed) return@runOnUiThread
                        batchBusy = false
                        hideBatchProgress()
                        if (batchCancel || atHome || activeArea != review.before.name) return@runOnUiThread
                        candidates.fold({ sheet.seasons(identified,it,::plan) }, {
                            RexMeeAlertBuilder(activity,FlowTone.ERROR).setTitle("审核失败")
                                .setMessage(it.message ?: "请重新核对季集资料").show()
                        })
                    }
                }.start()
            }
        }
    }

    private fun executeHierarchy(approval: HierarchyApproval) {
        if (!guardIdle() || atHome || activeArea != approval.plan.review.before.name) return
        val (cookie,agent) = DriveWebCredentials.capture(activity)
        batchCancel = false
        batchBusy = true
        val task = showBatchProgress(approval.plan.review.action.label() + "中",
            ExecutionStage("核验中…", workPositions(approval.items.map { it.source.type to it.option.id }).firstOrNull()))
        invalidateAfterCloudAction()
        Thread {
            val outcome = try {
                mediaOrganizer.executeHierarchy(activity.applicationContext,approval,true,cookie,agent,
                    { batchCancel || disposed }) { stage ->
                    activity.runOnUiThread { task.update(stage) }
                }
            } catch (e: Exception) {
                MediaAutoOutcome(0,0,0,true,e.message ?: "审核已失效")
            }
            activity.runOnUiThread {
                if (disposed) return@runOnUiThread
                batchBusy = false
                hideBatchProgress()
                val review = approval.plan.review
                val retry: (() -> Unit)? = if (!batchCancel && outcome.stopped && !outcome.uncertain && outcome.writes == 0) {
                    val approvedIds = approval.items.mapTo(hashSetOf()) { it.key }
                    val folders = review.before.entries.filter { it.folder && it.fid in review.selectedFolders }
                        .takeIf { approvedIds == review.claimed }.orEmpty()
                    val sources = folders + approval.items.map { it.source.file }.filter { file ->
                        folders.none { file.path.startsWith(it.path + "/") }
                    }
                    val rerun: () -> Unit = { dispatchSelection(sources.distinct(),review.action) }
                    rerun
                } else null
                OrganizeResultSheet.show(activity,outcome,approval.items.size,review.action.label(),onRecheck=retry) {
                    if (!disposed && !atHome && operation == Operation.NONE) scanner.openCurrentFolder()
                }
            }
        }.start()
    }

}
