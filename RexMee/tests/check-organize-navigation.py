#!/usr/bin/env python3
"""M6-32: Drive-style Organize hierarchy and contextual overflow without cloud-writer changes."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
ui=r/"app/src/main/java/com/rexmee/app/ui"
read=lambda p:(ui/p).read_text()
main=read("MainActivity.kt")
wb=read("OrganizeWorkbenchPanel.kt")
scanner=read("LibraryMediaScanPanel.kt")
maint=read("MediaMaintenancePanel.kt")
pub=read("LibraryPublishPanel.kt")
care=read("LibraryCarePanel.kt")
ret=read("MediaReturnPanel.kt")
gradle=(r/"app/build.gradle.kts").read_text()
wf=(r.parent/".github/workflows/build.yml").read_text()
for phrase in [
    'val workbench = OrganizeWorkbenchPanel(this, palette)',
    'activeOrganizeWorkbench?.dispose()',
    'activeOrganizeWorkbench?.isRunning() == true',
]:
    assert phrase in main,phrase
for old in [
    'private enum class OrganizePage', 'private fun showOrganizeMedia()',
    'private fun showOrganizePublish()', 'private fun showOrganizeReturn()',
    'private fun showOrganizeLibrary()', 'MediaInventoryAuditPanel(',
]:
    assert old not in main,old
for phrase in [
    'private var activeArea = "Library"',
    'private var scanResult: DualScanResult? = null',
    'private val scanner = LibraryMediaScanPanel(activity, ui, colors,',
    'onLibraryFileTap = { selectFile(it) }',
    'onMediaFileTap = { selectFile(it) }',
    'workbenchMode = true',
    'private fun switchArea(area: String)',
    'scanner.setActiveArea(area)', 'scanner.scanActiveArea()',
    'scanner.scanBothAreas()',
    'private fun selectFile(file: ScannedCloudItem)',
    'private fun showSelectedActions()',
    'option("上架至 Media") { openOperation(Operation.PUBLISH) }',
    'option("保全／限制状态") { openOperation(Operation.CARE) }',
    'option("规范整理") { openOperation(Operation.ORGANIZE) }',
    'option("下架回 Library") { openOperation(Operation.RETURN) }',
    'returner.canReturn(file)',
    'if (MediaDirectoryRules.video(file.name))',
    'publisher.selectSource(it)', 'care.selectSource(it)',
    'maintenance.selectSource(it)', 'returner.selectSource(it)',
    'maintenance.acceptScan(newResult.media)',
    'publisher.acceptScan(newResult)',
    'care.acceptScan(newResult)', 'returner.acceptScan(newResult)',
    'scanner.invalidateSnapshot()',
    'private fun invalidateAfterCloudAction()',
    'private fun hasPending(): Boolean', 'private fun openRecovery()',
    'if (isRunning())', 'scanResult = null',
    'onCloudMutation = { invalidateAfterCloudAction() }',
]:
    assert phrase in wb,phrase
for phrase in [
    'fun setActiveArea(area: String)',
    'fun scanActiveArea()', 'fun scanBothAreas()',
    'fun invalidateSnapshot()',
    'private fun filtered(entries: List<ScannedCloudItem>)',
    'private fun rowStatus(item: ScannedCloudItem)',
    'LibraryResourcePolicy.inspect(activity.applicationContext, item)',
    'MediaDirectoryRules.movieVideoMatchesFolder',
    'result?.media?.complete == true',
    'line.setOnClickListener { onMediaFileTap(item) }',
    'scope == ScanScope.BOTH &&',
]:
    assert phrase in scanner,phrase
assert 'onScan(snapshot)' in scanner
assert 'scanSelected(scope, cookie, ua' in scanner
assert 'fun selectSource(file: ScannedCloudItem)' in maint
assert 'if (!embedded)' in maint
assert 'fun canReturn(file: ScannedCloudItem)' in ret
assert 'fun selectSource(file: ScannedCloudItem): Boolean' in ret
assert 'snap?.jointlyScanned != true' in ret
assert 'if (!embedded) view.addView(list)' in ret
for src in [wb,scanner]:
    for forbidden in ('requestMethod = "POST"', 'requestMethod = "DELETE"',
                      '/file/move', '/file/delete', '/file/rename'):
        assert forbidden not in src,forbidden
for src in [maint,pub,ret]:
    assert 'onCloudMutation()' in src
assert 'QuarkMediaMaintainer.executeMovie(' in maint
assert 'QuarkMovieOrganizer.execute(' in pub
assert 'QuarkLibraryPublisher.execute(' in pub
assert 'QuarkMediaReturner.execute(' in ret
assert 'LibraryResourcePolicy.change(' in care
assert 'versionCode = 95' in gradle
assert 'versionName = "0.6.58-m6-32-drive-style-organize"' in gradle
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'python3 tests/check-organize-navigation.py' in wf
for token in [
    'onRefreshRequest = { scanCurrent() }',
    'view.post { if (!disposed && !scanner.isRunning()) scanCurrent() }',
    'private val backToResources = ui.backAction("资源列表")',
    'scanner.view.visibility = if (inDetail) View.GONE else View.VISIBLE',
]:
    assert token in wb, token
for token in [
    'val toolbar = ui.row()',
    'com.rexmee.app.R.drawable.ms_refresh',
    'onRefreshRequest()',
    'view.addView(browserRows)',
    'onItemMore(item)',
    'private fun addBrowserItem(host: LinearLayout, item: ScannedCloudItem)',
    'minimumHeight = dp(60)',
    'setPadding(0, dp(11), 0, dp(11))',
    'private fun navigateParent()',
    'fun setActiveArea(area: String)',
    'browsingFolder = item.path',
    'MediaDirectoryRules.parentPath(it.path) == browsingFolder',
    'if (workbenchMode) displayRows()',
]:
    assert token in scanner, token
assert 'top.addView(ui.subheading("资源列表"))' not in scanner
assert 'card.addView(ui.subheading("资源"))' not in scanner
assert 'val card = ui.panel()' not in scanner.split('if (workbenchMode) {', 1)[1].split('} else {', 1)[0]
assert 'view.addView(scanButton' not in wb
assert 'Library · 资源库' in scanner  # legacy-only path retained, never mounted in workbench
for phrase in [
    'actionIcon = com.rexmee.app.R.drawable.ms_more_horiz',
    'actionLabel = "整理更多操作"',
    'workbench.showMoreActions()',
]:
    assert phrase in main, phrase
for phrase in [
    'fun showMoreActions()',
    'private fun showResourceMenu(file: ScannedCloudItem)',
    'onItemMore = { showResourceMenu(it) }',
    'selectAndOpen(file, Operation.PUBLISH)',
    'selectAndOpen(file, Operation.CARE)',
    'selectAndOpen(file, Operation.ORGANIZE)',
    'selectAndOpen(file, Operation.RETURN)',
    'returner.canReturn(file)',
    'areaControls.addView(libraryButton, LinearLayout.LayoutParams(dp(114), dp(40)))',
    'areaControls.visibility = if (inDetail) View.GONE else View.VISIBLE',
    'if (needsRead) view.post {',
    'if (!disposed && activeArea == area && !scanner.isRunning()) scanCurrent()',
]:
    assert phrase in wb, phrase
for phrase in [
    'FrameLayout(activity)',
    'com.rexmee.app.R.drawable.ms_more_horiz',
    'com.rexmee.app.R.drawable.ms_chevron_right',
    'QuarkFileTypeIcons.resourceFor(item.name)',
    'row.setOnClickListener { onMediaFileTap(item) }',
    'row.setOnClickListener { onLibraryFileTap(item) }',
    'if (scanning) return@setOnClickListener',
    'if (!workbenchMode || scanning) return',
]:
    assert phrase in scanner, phrase
for deprecated in ['actionButtons', 'scanBothButton', 'folderButton', 'recoveryButton']:
    assert deprecated not in wb, deprecated
assert 'val location = ui.row()' in scanner
assert 'view.addView(browserRows)' in scanner
assert 'scanner.scanBothAreas()' in wb
assert 'scanResult?.media?.complete == true' in wb
print("PASS M6-32: Drive-style hierarchy, contextual overflow, retained read-only scans and guarded cloud operations")
