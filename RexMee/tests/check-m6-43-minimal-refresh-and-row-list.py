#!/usr/bin/env python3
"""M6-43 — spinner-only refresh indicator; no divider lines between file/folder rows."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
ui=r/"app/src/main/java/com/rexmee/app/ui"
main=(ui/"MainActivity.kt").read_text()
scanner=(ui/"LibraryMediaScanPanel.kt").read_text()
wb=(ui/"OrganizeWorkbenchPanel.kt").read_text()
gradle=(r/"app/build.gradle.kts").read_text()
workflow=(r.parent/".github/workflows/build.yml").read_text()

assert 'private fun loadingSink(): (Boolean) -> Unit {' in main
assert 'centeredLoadingLayer(this, palette)' in main
assert 'home.addView(contentHost, LinearLayout.LayoutParams(-1, 0, 1f))' in main
assert 'pullRefreshHint' not in main
assert 'pullRefreshHint.postDelayed(' not in main

browser=scanner.split('private fun addBrowserItem(',1)[1].split('private fun addItem(',1)[0]
legacy=scanner.split('private fun addItem(',1)[1].split('private fun addPreview(',1)[0]
assert 'ui.appendGroupRow(host, row, checked)' in browser
assert 'ui.appendGroupRow(host, line)' in legacy
assert 'host.addView(ui.divider()' not in browser+legacy
assert 'row.addView(circleControl, LinearLayout.LayoutParams(checkedIndicator.selectionSlotWidth(),' in browser
assert 'row.setOnClickListener' in browser
assert 'fun toggleSelectAllCurrent()' in scanner
assert 'browserPath.showPath(browsingFolder.trim(' in scanner

assert 'fun refreshFromPull(): Boolean' in wb
assert 'scanner.scanActiveArea()' in wb
assert 'fun refreshCurrentScreen(): Boolean' in main
assert 'fun filterFromFloating(query: String)' in scanner
assert 'val toolbar = RexMeeSearchBar.create' not in scanner
assert 'fun configureOrganizeFloatingSearch(' in main
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
assert 'python3 tests/check-m6-43-minimal-refresh-and-row-list.py' in workflow
for source in (main,scanner,wb):
    assert 'requestMethod = "POST"' not in source
print("PASS M6-43: spinner-only pull indicator and separator-free file/folder lists")
