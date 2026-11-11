#!/usr/bin/env python3
"""M6-51: one Back per native detail, one global pull refresh, divider-free Quark rows."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
ui = root / "app/src/main/java/com/rexmee/app/ui"
main = (ui / "MainActivity.kt").read_text()
wb = (ui / "OrganizeWorkbenchPanel.kt").read_text()
quark = (ui / "QuarkNativeBrowserPanel.kt").read_text()
scan = (ui / "LibraryMediaScanPanel.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

# Media detail keeps only the global toolbar Back.
assert 'backToResources' not in wb
assert 'ui.backAction("资源列表")' not in wb
assert 'fun navigateBack(): Boolean {' in wb
assert 'returnToResources()' in wb
assert 'back = { workbench.navigateBack() }' in main
assert 'activeOrganizeWorkbench?.navigateBack() == true' in main
assert 'if (scanner.navigateUp()) return true' in wb
assert 'fun navigateUp(): Boolean {' in scan

# The same dispatcher is called from both the native Quark toolbar
# and Android Back; the current folder is popped before leaving the drive.
assert 'private fun navigateDriveBack() {' in main
assert 'activeDriveDetail != null -> navigateDriveBack()' in main
detail = main.split('private fun showDriveDetail(', 1)[1].split(
    'private fun showDriveActions(', 1)[0]
assert 'back = { navigateDriveBack() }' in detail
drive_back = main.split('private fun navigateDriveBack() {', 1)[1].split(
    'private fun showDriveDetail(', 1)[0]
assert 'if (activeDriveDetail == null) return' in drive_back
assert 'if (activeQuarkBrowser?.back() != true) showTab(RexMeeDestinations.DRIVES)' in drive_back
assert 'fun back(): Boolean {' in quark
assert 'if (disposed) return false' in quark
assert 'if (activeQuery != null)' in quark
assert 'if (stack.size <= 1) return false' in quark
assert 'stack.removeAt(stack.lastIndex)' in quark
assert 'reload()' in quark

# No old in-page Back/Refresh buttons, and no Quark row separators.
assert 'backButton' not in quark
assert 'refreshButton' not in quark
assert 'ui.action("‹ 上一级")' not in quark
assert 'ui.action("刷新")' not in quark
assert 'view.addView(toolbar)' not in quark
assert 'items.addView(ui.divider()' not in quark
assert 'items.addView(row, LinearLayout.LayoutParams(-1, -2))' in quark
assert 'breadcrumbCard.addView(breadcrumb, LinearLayout.LayoutParams(-1, dp(44)))' in quark
assert 'private fun navigateTo(index: Int)' in quark
assert 'updateFolderChrome()' in quark

# Pull refresh still reads only the current folder, never changes the folder
# stack or sends a cloud write. The old top-right overflow remains available.
assert 'fun refreshCurrentFolder(): Boolean {' in quark
assert 'if (disposed || loading) return false' in quark
assert 'reload() // Keep current folder stack/FID; existing GET-only cloud reader.' in quark
assert 'browser.refreshCurrentFolder()' in main
assert 'activeOrganizeWorkbench?.refreshFromPull()' in main
assert 'centeredLoadingLayer(this, palette)' in main
assert 'pullRefreshHint' not in main
assert 'actionIcon = com.rexmee.app.R.drawable.ms_more_horiz' in detail
for source in (main, wb, quark):
    assert 'requestMethod = "POST"' not in source

assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
assert "python3 tests/check-m6-51-navigation-cleanup.py" in workflow
print("PASS M6-51: unified native back, removed duplicate controls, pull refresh and divider-free Quark")
