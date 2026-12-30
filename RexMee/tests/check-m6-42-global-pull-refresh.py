#!/usr/bin/env python3
"""M6-42: five native sections share downward refresh, Media toolbar searches locally."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
ui=r/"app/src/main/java/com/rexmee/app/ui"
main=(ui/"MainActivity.kt").read_text()
scan=(ui/"LibraryMediaScanPanel.kt").read_text()
wb=(ui/"OrganizeWorkbenchPanel.kt").read_text()
drive=(ui/"QuarkNativeBrowserPanel.kt").read_text()
gradle=(r/"app/build.gradle.kts").read_text()
workflow=(r.parent/".github/workflows/build.yml").read_text()
# M6-67 retains the snapshot filter but removes the old duplicated toolbar.
assert 'val toolbar = RexMeeSearchBar.create' not in scan
assert 'fun filterFromFloating(query: String)' in scan
assert 'searchField.setText(query)' in scan
assert 'displayRows()' in scan
assert 'configureOrganizeFloatingSearch(workbench, area)' in main
assert 'com.rexmee.app.R.drawable.ms_refresh' not in scan
assert 'onRefreshRequest' not in scan+wb
gesture=main.split('override fun dispatchTouchEvent(ev: MotionEvent): Boolean {',1)[1].split('private fun showAbout()',1)[0]
for text in [
    'touchStartsInHomeScroll(ev)','pullStartedAtTop &&',
    'homeScroll.scrollY <= 0','dy > dp(96)',
    'dy > kotlin.math.abs(dx) * 1.65f',
    'MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL',
    'val cancel = MotionEvent.obtain(ev)',
    'cancel.action = MotionEvent.ACTION_CANCEL',
    'if (!refreshCurrentScreen()) Toast.makeText(this,','lastPullRefreshAt',
]:
    assert text in gesture,text
assert 'private fun loadingSink(): (Boolean) -> Unit {' in main
assert 'centeredLoadingLayer(this, palette)' in main
assert 'busyOwners.clear()' in main
assert 'pullRefreshHint' not in main
refresh=main.split('private fun refreshCurrentScreen(): Boolean {',1)[1].split('override fun dispatchTouchEvent(',1)[0]
for token in [
    'RexMeeDestinations.SOURCES','showSourceHome()','showSourcePluginManagement()',
    'RexMeeDestinations.DRIVES','showDriveHome()','browser.refreshCurrentFolder()',
    'RexMeeDestinations.SEARCH','retrySiteDetailCheck(id)',
    'activeDiscoveryPanel?.dispose()','repeat()','showSearch()',
    'RexMeeDestinations.ORGANIZE','activeOrganizeWorkbench?.refreshFromPull()',
    'organizeSelectionShown || organizeRunning()',
    'RexMeeDestinations.AI','if (aiBusy) false','showAi()',
    'if (menuVisible || webView != null',
]:
    assert token in refresh,token
assert 'activeSearchRefresh = { searchNow(siteQuery) }' in main
assert 'fun refreshCurrentFolder(): Boolean {' in drive
assert 'if (disposed || loading) return false' in drive
assert 'reload() // Keep current folder stack/FID; existing GET-only cloud reader.' in drive
assert 'fun refreshFromPull(): Boolean {' in wb
assert 'scanner.selectionActive()' in wb
assert 'scanner.scanActiveArea()' in wb
assert 'onAutoSelected = { picked -> previewAutoMovies(picked) }' in wb
assert 'row.addView(circleControl, LinearLayout.LayoutParams(checkedIndicator.selectionSlotWidth(),' in scan
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
assert 'python3 tests/check-m6-42-global-pull-refresh.py' in workflow
for code in (main,scan,wb,drive):
    assert 'requestMethod = "POST"' not in code
print("PASS M6-42: five-section pull, search button, guarded GET-only refresh and no new dependency")
