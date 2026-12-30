#!/usr/bin/env python3
"""M6-39: card/browse hierarchy, guarded manual cloud operations and dynamic selection."""
from pathlib import Path
from retired_source import historical
r=Path(__file__).resolve().parents[1]
ui=r/"app/src/main/java/com/rexmee/app/ui"
main=(ui/"MainActivity.kt").read_text()
wb=(ui/"OrganizeWorkbenchPanel.kt").read_text()
scanner=(ui/"LibraryMediaScanPanel.kt").read_text()
maint=(ui/"MediaMaintenancePanel.kt").read_text()
pub=historical("ui/LibraryPublishPanel.kt")
care=(ui/"LibraryCarePanel.kt").read_text()
ret=historical("ui/MediaReturnPanel.kt")
gradle=(r/"app/build.gradle.kts").read_text()
wf=(r.parent/".github/workflows/build.yml").read_text()
for item in [
    'workbench = OrganizeWorkbenchPanel(this, palette,',
    'onPageChanged = { area ->',
    'onSelectionChanged = { active, count, all, area ->',
    'activeOrganizeWorkbench?.navigateBack() == true',
    'activeOrganizeWorkbench?.dispose()',
    'activeOrganizeWorkbench?.isRunning() == true',
    'setToolbar("整理")',
]:
    assert item in main,item
for item in [
    'private val scanner = LibraryMediaScanPanel(activity, ui, colors,',
    'private fun openArea(area: String)',
    'private fun selectFile(file: ScannedCloudItem)',
    'private fun openOperation(next: Operation)',
    'option("批量整理") { previewAutoMovies() }',
    'dispatchSelection(listOf(file),WorkTransfer.Action.PUBLISH)', 'care.selectSource(it)',
    'previewMovies(selectedTargets, publishing = false)', 'dispatchSelection(listOf(file),WorkTransfer.Action.RETURN)',
    'maintenance.acceptScan(newResult.media)', 'mediaOrganizer.work(file,action',
    'care.acceptScan(newResult)', 'session.review(file,action,item)',
    'scanner.scanActiveArea()', 'scanner.invalidateSnapshot()',
    'if (isRunning())', 'private fun guardIdle()',
    'onCloudMutation = { invalidateAfterCloudAction() }',
    'fun selectedActions(): List<SelectionAction>',
    'picked.any { file -> !area.readable(file) }',
    'if (classified == null || item.name in classified)', 'dispatchSelection(listOf(file),WorkTransfer.Action.RETURN)',
    'fun organizeSelectedResources()',
    'onAutoSelected = { picked -> previewAutoMovies(picked) }',
    'row.addView(ui.pill(if (area == "Library") "资源库" else "媒体库"))',
]:
    assert item in wb,item
for item in [
    'fun setActiveArea(area: String)', 'fun scanActiveArea()', 'fun scanBothAreas()',
    'fun invalidateSnapshot()', 'private fun filtered(entries: List<ScannedCloudItem>)',
    'private fun rowStatus(item: ScannedCloudItem)', 'LibraryResourcePolicy.inspect(',
    'presentation.states[item.fid]', 'scope == ScanScope.BOTH &&',
    'onScan(snapshot)', 'scanSelected(scope, cookie, ua',
    'fun selectedItems(): List<ScannedCloudItem>', 'fun toggleSelectAllCurrent()',
    'result?.library?.readable(item) == true', 'result?.media?.readable(item) == true',
    'private fun addBrowserItem(host: LinearLayout, item: ScannedCloudItem)',
    'row.addView(circleControl, LinearLayout.LayoutParams(checkedIndicator.selectionSlotWidth(),',
    'browsingFolder = item.path', 'onWholePath = if (selecting) ::showFolderNavigator else null',
]:
    assert item in scanner,item
for src in (scanner,wb):
    for forbidden in ('requestMethod = "POST"', 'requestMethod = "DELETE"',
                      '/file/move', '/file/delete', '/file/rename'):
        assert forbidden not in src,forbidden
assert 'fun selectSource(' not in maint
assert 'maintenance.view.visibility = if (operation == Operation.ROOTS)' in wb
assert 'fun canReturn(file: ScannedCloudItem)' in ret
assert 'fresh.coversOperation(file, candidate)' in ret
assert 'if (!embedded) view.addView(list)' in ret
for src in (maint,pub,ret):
    assert 'onCloudMutation()' in src
assert 'mediaOrganizer.executeCategory(' in maint
assert 'QuarkMediaMaintainer.executeMovie(' not in maint
assert 'QuarkMovieOrganizer.execute(' in pub
assert 'mediaOrganizer.execute(' in pub
# Both single-file publication entries share an immediate plugin prerequisite check.
assert 'selectAndOpen(item, Operation.PUBLISH)' in wb
assert 'option("上架至 Media") { openOperation(Operation.PUBLISH) }' in wb
open_operation = wb.split('private fun openOperation(', 1)[1].split('private fun openRoots(', 1)[0]
assert open_operation.index('mediaOrganizer.unavailableReason()') < open_operation.index('operation = next')
assert 'setTitle("暂时无法上架")' in open_operation and 'setMessage(blocker)' in open_operation
assert 'val publicationProblem = s?.let' in pub
assert "dispatchSelection(listOf(file),WorkTransfer.Action.PUBLISH)" in open_operation
assert "dispatchSelection(listOf(file),WorkTransfer.Action.RETURN)" in open_operation
assert 'operation != Operation.ROOTS && !publishing' in wb
assert 'val inDetail = publishing || selected != null' in wb
assert 'toolbarTitle.text = if (publishing) "上架至 Media" else areaTitle("Library")' in main
assert 'if (publishing) homeScroll.scrollTo(0, 0)' in main
assert 'sourceText.text = s?.name.orEmpty()' in pub
assert 'organizeRecovery.visibility = if (pending) View.VISIBLE else View.GONE' not in pub
assert 'recoveryButton.visibility = if (publicationPending) View.VISIBLE else View.GONE' not in pub
assert 'QuarkMediaReturner.execute(' in ret
assert 'organizer.mark(' in care
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'python3 tests/check-organize-navigation.py' in wf
print("PASS M6-39: nested library browser, true selection actions, unchanged guarded writers")
