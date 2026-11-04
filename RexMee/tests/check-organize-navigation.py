#!/usr/bin/env python3
"""M6-29: real four-page Organize navigation, collapsed details and no cloud-write regressions."""
from pathlib import Path
import re
root=Path(__file__).resolve().parents[1]
a=root/"app/src/main/java/com/rexmee/app/ui"
read=lambda x:(a/x).read_text()
main=read("MainActivity.kt")
widgets=read("HubWidgets.kt")
scanner=read("LibraryMediaScanPanel.kt")
audit=read("MediaInventoryAuditPanel.kt")
maintenance=read("MediaMaintenancePanel.kt")
publisher=read("LibraryPublishPanel.kt")
returner=read("MediaReturnPanel.kt")
care=read("LibraryCarePanel.kt")
gradle=(root/"app/build.gradle.kts").read_text()
wf=(root.parent/".github/workflows/build.yml").read_text()

for token in [
    "private enum class OrganizePage { HOME, MEDIA, PUBLISH, RETURN, LIBRARY }",
    "private fun showOrganizeHome()",
    "private fun showOrganizeMedia()",
    "private fun showOrganizePublish()",
    "private fun showOrganizeReturn()",
    "private fun showOrganizeLibrary()",
    'entry("Media 整理"',
    'entry("资源上架"',
    'entry("资源下架"',
    'entry("Library 管理"',
    "private fun navigateOrganize(destination: OrganizePage)",
    'setToolbar(title, back = { navigateOrganize(OrganizePage.HOME) })',
    "activeTab == RexMeeDestinations.ORGANIZE && organizePage != OrganizePage.HOME",
    "if (organizeRunning())",
    "private fun disposeOrganizePanels()",
    "private fun invalidateOrganizeSnapshots()",
    "organizeDualSnapshot = null",
    "organizeMediaSnapshot = null",
    "onCloudMutation = { invalidateOrganizeSnapshots() }",
    "organizeSelectedLibraryFid",
    "organizeSelectedMediaFid",
    "scanner.acceptScan(existing)",
    "maintenance.restoreSelection(fid)",
    "maintenance.acceptScan(it)",
    "publisher.acceptScan(it)",
    "returner.acceptScan(it)",
    "care.acceptScan(it)",
    "organizeDualSnapshot?.let",
    "organizeMediaSnapshot?.let",
]:
    assert token in main,token
start=main.index("    private fun showOrganize() {")
stop=main.index("    private fun showAi() {",start)
organize=main[start:stop]
# No probe screen, fake rename preview or unfinished feature cards in any Organize subpage.
for bad in ["QuarkMoveProbePanel(", "QuarkOrganizeProbePanel(",
            'ui.subheading("更多整理功能")', "文件命名预览；不会修改任何网盘文件。"]:
    assert bad not in organize,bad
assert "private fun showOrganizePublish()" in organize
assert 'primaryArea = "Library"' in organize
assert 'primaryArea = "None"' in organize
assert 'fun collapsible(title: String, body: View, initiallyExpanded: Boolean = false)' in widgets
assert "body.visibility = if (expanded) View.VISIBLE else View.GONE" in widgets
for src in [scanner,audit,care]:
    assert "ui.collapsible(" in src
assert 'fun acceptScan(snapshot: DualScanResult)' in scanner
assert 'scope == ScanScope.BOTH &&' in scanner
assert 'onScan(snapshot)' in scanner
assert 'selectedDetails.visibility = if (selected != null) View.VISIBLE else View.GONE' in maintenance
assert 'fun restoreSelection(fid: String)' in maintenance
assert "workflowBody.visibility = if (s == null) View.GONE else View.VISIBLE" in publisher
assert "selectedControls.visibility = if (selected == null) View.GONE else View.VISIBLE" in returner
assert all('fun isRunning()' in p for p in (scanner,audit,maintenance,publisher,care,returner))
for p in [publisher,maintenance,returner]:
    assert 'onCloudMutation()' in p
forbidden=["requestMethod = \"POST\"","/file/move","/file/delete","/file/rename"]
assert all(x not in main for x in forbidden)
assert 'versionCode = 92' in gradle
assert 'versionName = "0.6.55-m6-29-organize-navigation"' in gradle
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'python3 tests/check-organize-navigation.py' in wf
print("PASS M6-29: independent Organize pages, collapsed details, shared scan snapshots and safe navigation")
