package com.rexmee.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.rexmee.app.core.DualScanResult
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
    private val colors: RexMeeColors
) {
    private val ui = HubWidgets(activity, colors)
    val view = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private var disposed = false
    private var activeArea = "Library"
    private var scanResult: DualScanResult? = null
    private var selected: ScannedCloudItem? = null
    private enum class Operation { NONE, PUBLISH, CARE, ORGANIZE, RETURN, ROOTS, RECOVERY }
    private var operation = Operation.NONE

    private fun dp(n: Int) = activity.rexDp(n.toFloat()).toInt()
    private val status = ui.caption("选择 Library 或 Media，扫描后点击一项资源。")
    private val libraryButton = ui.action("Library", true) { switchArea("Library") }
    private val mediaButton = ui.action("Media") { switchArea("Media") }
    private val areaControls = ui.row().apply { gravity = Gravity.CENTER_VERTICAL }
    private val backToResources = ui.backAction("资源列表") { returnToResources() }
    private val selectionCard = ui.panel()
    private val selectionText = ui.text("", 14f, true)
    private val currentAction = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

    private val maintenance = MediaMaintenancePanel(activity, ui, colors,
        onCloudMutation = { invalidateAfterCloudAction() },
        embedded = true)
    private val publisher = LibraryPublishPanel(activity, ui, colors,
        onCloudMutation = { invalidateAfterCloudAction() })
    private val returner = MediaReturnPanel(activity, ui, colors,
        onCloudMutation = { invalidateAfterCloudAction() }, embedded = true)
    private val care = LibraryCarePanel(activity, ui, colors,
        onStatusChanged = {
            publisher.refreshLibraryPolicy()
            scanResult?.let { scanner.acceptScan(it) } // read-only policy labels refresh
        })

    private val scanner = LibraryMediaScanPanel(activity, ui, colors,
        onScan = { acceptScan(it) },
        onLibraryFileTap = { selectFile(it) },
        primaryArea = "Library",
        onMediaFileTap = { selectFile(it) },
        workbenchMode = true,
        onRefreshRequest = { scanCurrent() },
        onItemMore = { showResourceMenu(it) })

    init {
        // Compact library tabs, rather than the full-width oversized action buttons.
        areaControls.addView(libraryButton, LinearLayout.LayoutParams(dp(114), dp(40)))
        areaControls.addView(mediaButton, LinearLayout.LayoutParams(dp(114), dp(40)))
        view.addView(areaControls)
        // Browse first; no duplicate scan card or oversized scan action.
        view.addView(scanner.view, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(12)
        })
        view.addView(backToResources, LinearLayout.LayoutParams(-1, dp(42)).apply {
            topMargin = dp(12)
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
        updateAreaControls()
        showActivePanel()
        // Read-only initial load when Organize first appears.
        view.post { if (!disposed && !scanner.isRunning()) scanCurrent() }
    }

    fun isRunning(): Boolean = scanner.isRunning() ||
        maintenance.isRunning() || publisher.isRunning() ||
        returner.isRunning() || care.isRunning()

    fun dispose() {
        disposed = true
        scanner.dispose()
        maintenance.dispose()
        publisher.dispose()
        returner.dispose()
        care.dispose()
    }

    private fun guardIdle(): Boolean {
        if (disposed) return false
        if (isRunning()) {
            Toast.makeText(activity, "当前扫描或操作尚未结束", Toast.LENGTH_SHORT).show()
            return false
        }
        return true
    }

    private fun switchArea(area: String) {
        if (!guardIdle() || (area != "Library" && area != "Media")) return
        activeArea = area
        selected = null
        operation = Operation.NONE
        val needsRead = (if (area == "Library") scanResult?.library else scanResult?.media)
            ?.complete != true
        scanner.setActiveArea(area)
        status.text = "当前查看 " + area + "；扫描仅用于选择，写入前另行核验。"
        updateAreaControls()
        showActivePanel()
        // As in the native Drive browser, opening an unread library starts a read only.
        // Reuse a completed snapshot on tab switches instead of rescanning needlessly.
        if (needsRead) view.post {
            if (!disposed && activeArea == area && !scanner.isRunning()) scanCurrent()
        }
    }

    private fun updateAreaControls() {
        val library = activeArea == "Library"
        libraryButton.isSelected = library
        mediaButton.isSelected = !library
        libraryButton.background = roundedFill(activity,
            if (library) colors.accent else colors.selected, 12f)
        libraryButton.setTextColor(if (library) colors.buttonText else colors.accent)
        mediaButton.background = roundedFill(activity,
            if (!library) colors.accent else colors.selected, 12f)
        mediaButton.setTextColor(if (!library) colors.buttonText else colors.accent)
    }

    private fun scanCurrent() {
        if (!guardIdle()) return
        scanner.scanActiveArea()
    }

    private fun scanBoth() {
        if (!guardIdle()) return
        if (selected != null) status.text = "正在核对 Library / Media（只读）…"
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
        selected = if (old != null && area.complete && old.area == activeArea)
            area.entries.singleOrNull { !it.folder && it.fid == old.fid &&
                it.path == old.path && it.name == old.name && it.size == old.size }
        else null
        operation = Operation.NONE
        status.text = if (area.complete)
            activeArea + " 扫描完成 · " + area.files + " 个文件 · " +
                area.folders + " 个目录。" +
                (if (newResult.jointlyScanned) " 双库已同次核对。" else "")
        else activeArea + " 扫描未完成，禁止据此执行操作。"
        if (selected != null) {
            showSelectedActions()
            if (chosenOperation != Operation.RECOVERY && chosenOperation != Operation.ROOTS)
                openOperation(chosenOperation)
        } else showActivePanel()
        updateAreaControls()
    }

    private fun selectFile(file: ScannedCloudItem) {
        if (!guardIdle()) return
        val area = if (file.area == "Library") scanResult?.library else scanResult?.media
        if (file.folder || area?.complete != true || file.area != activeArea ||
            area.entries.count { it.fid == file.fid && it.path == file.path &&
                it.name == file.name && it.size == file.size && !it.folder } != 1) {
            status.text = "文件不在当前完整扫描结果中，请重新扫描。"
            return
        }
        selected = file
        operation = Operation.NONE
        showSelectedActions()
        status.text = "已选择资源；通过右上角 ··· 查看适用操作。"
        showActivePanel()
    }

    private fun returnToResources() {
        if (!guardIdle()) return
        selected = null
        operation = Operation.NONE
        updateAreaControls()
        showActivePanel()
    }

    private fun showSelectedActions() {
        val file = selected ?: return
        selectionText.text = file.name + "\n" + file.path
    }

    /** Same top-right overflow convention as the existing Drive detail screen. */
    fun showMoreActions() {
        if (!guardIdle()) return
        val options = mutableListOf<Pair<String, () -> Unit>>()
        fun option(label: String, action: () -> Unit) { options.add(label to action) }
        val file = selected
        if (file == null) {
            option("刷新当前库（只读）") { scanCurrent() }
            option("扫描全部（跨库操作前）") { scanBoth() }
            if (activeArea == "Media" && scanResult?.media?.complete == true)
                option("标准目录管理") { openRoots() }
        } else {
            option("资源信息") { showResourceInfo(file) }
            if (file.area == "Library") {
                if (MediaDirectoryRules.video(file.name))
                    option("上架至 Media") { openOperation(Operation.PUBLISH) }
                option("保全／限制状态") { openOperation(Operation.CARE) }
            } else {
                if (MediaDirectoryRules.video(file.name))
                    option("规范整理") { openOperation(Operation.ORGANIZE) }
                if (returner.canReturn(file))
                    option("下架回 Library") { openOperation(Operation.RETURN) }
            }
            // Joint scanning is only a read, never permission to skip write-time GET checks.
            if (operation == Operation.PUBLISH || operation == Operation.RETURN ||
                operation == Operation.CARE)
                option("扫描全部（跨库核对）") { scanBoth() }
        }
        if (hasPending()) option("核实未决操作（只读）") { openRecovery() }
        showOptions(if (file == null) "整理 · 更多操作" else file.name, options)
    }

    private fun showOptions(title: String, options: List<Pair<String, () -> Unit>>) {
        if (options.isEmpty()) return
        AlertDialog.Builder(activity).setTitle(title)
            .setItems(options.map { it.first }.toTypedArray()) { _, index ->
                options[index].second.invoke()
            }.setNegativeButton("取消", null).show()
    }

    private fun showResourceInfo(file: ScannedCloudItem) {
        AlertDialog.Builder(activity).setTitle(file.name)
            .setMessage((if (file.folder) "文件夹" else "文件") +
                "\n路径：" + file.path + "\nFID：" + file.fid)
            .setPositiveButton("确定", null).show()
    }

    private fun selectAndOpen(file: ScannedCloudItem, next: Operation) {
        selectFile(file) // Existing complete-scan, identity and in-flight guards.
        val actual = selected
        if (actual != null && actual.fid == file.fid && actual.path == file.path &&
            actual.name == file.name && actual.area == file.area) openOperation(next)
    }

    /** File rows have contextual overflow; folder overflow is information-only. */
    private fun showResourceMenu(file: ScannedCloudItem) {
        if (!guardIdle() || file.area != activeArea) return
        val area = if (activeArea == "Library") scanResult?.library else scanResult?.media
        val completeMatch = area?.complete == true &&
            area.entries.count { it.fid == file.fid && it.path == file.path &&
                it.name == file.name && it.size == file.size &&
                it.folder == file.folder } == 1
        val options = mutableListOf<Pair<String, () -> Unit>>()
        options.add("资源信息" to { showResourceInfo(file) })
        if (!file.folder && completeMatch) {
            options.add("查看详情" to { selectFile(file) })
            if (file.area == "Library") {
                if (MediaDirectoryRules.video(file.name))
                    options.add("上架至 Media" to { selectAndOpen(file, Operation.PUBLISH) })
                options.add("保全／限制状态" to { selectAndOpen(file, Operation.CARE) })
            } else {
                if (MediaDirectoryRules.video(file.name))
                    options.add("规范整理" to { selectAndOpen(file, Operation.ORGANIZE) })
                if (returner.canReturn(file))
                    options.add("下架回 Library" to { selectAndOpen(file, Operation.RETURN) })
            }
        }
        showOptions(file.name, options)
    }

    private fun openOperation(next: Operation) {
        if (!guardIdle()) return
        val file = selected
        if (next != Operation.NONE && next != Operation.ROOTS &&
            next != Operation.RECOVERY && file == null) return
        operation = next
        when (next) {
            Operation.PUBLISH -> file?.let { publisher.selectSource(it) }
            Operation.CARE -> file?.let { care.selectSource(it) }
            Operation.ORGANIZE -> file?.let { maintenance.selectSource(it) }
            Operation.RETURN -> file?.let { returner.selectSource(it) }
            else -> {}
        }
        status.text = when (next) {
            Operation.PUBLISH -> "上架：核对 TMDB、目标及权限。实际移动前需要扫描全部。"
            Operation.CARE -> "保全／限制：修改前将重新核实真实资源。"
            Operation.ORGANIZE -> "整理：先确认 TMDB，再按顺序执行单文件操作。"
            Operation.RETURN -> "下架：仅限 RexMee 已核实上架的资源；需扫描全部。"
            else -> status.text.toString()
        }
        updateAreaControls()
        showActivePanel()
    }

    private fun openRoots() {
        if (!guardIdle() || activeArea != "Media") return
        operation = Operation.ROOTS
        selected = null
        status.text = "仅在确认后创建缺少的标准分类目录；不会自动移动资源。"
        updateAreaControls()
        showActivePanel()
    }

    private fun hasPending(): Boolean =
        QuarkMediaMaintainer.hasPending(activity.applicationContext) ||
            QuarkMovieOrganizer.hasPending(activity.applicationContext) ||
            QuarkLibraryPublisher.hasPending(activity.applicationContext) ||
            QuarkMediaReturner.hasPending(activity.applicationContext)

    private fun openRecovery() {
        if (!guardIdle() || !hasPending()) return
        operation = Operation.RECOVERY
        selected = null
        status.text = "仅执行旧操作的只读核实。未核实前禁止重复提交。"
        updateAreaControls()
        showActivePanel()
    }

    private fun showActivePanel() {
        val selectedVisible = selected != null && operation != Operation.RECOVERY &&
            operation != Operation.ROOTS
        val inDetail = selected != null || operation == Operation.ROOTS ||
            operation == Operation.RECOVERY
        scanner.view.visibility = if (inDetail) View.GONE else View.VISIBLE
        areaControls.visibility = if (inDetail) View.GONE else View.VISIBLE
        backToResources.visibility = if (inDetail) View.VISIBLE else View.GONE
        selectionCard.visibility = if (selectedVisible) View.VISIBLE else View.GONE
        currentAction.visibility = if (operation == Operation.NONE) View.GONE else View.VISIBLE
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
    }

    private fun invalidateAfterCloudAction() {
        // A prior location can never authorize another action after a cloud write.
        scanResult = null
        scanner.invalidateSnapshot()
        selected = null
        status.text = "正在核对云端操作结果。完成后请重新扫描，旧位置已失效。"
        updateAreaControls()
        // Leave the active operation pane visible so its success / pending feedback
        // and GET-only recovery button remain reachable after the worker completes.
        showActivePanel()
    }
}
