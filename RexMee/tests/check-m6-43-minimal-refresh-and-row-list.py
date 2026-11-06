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

hint=main.split('pullRefreshHint = LinearLayout(this).apply {',1)[1].split('home.addView(pullRefreshHint',1)[0]
assert 'val progress = ProgressBar(this@MainActivity)' in hint
assert 'isIndeterminate = true' in hint
assert 'addView(progress, LinearLayout.LayoutParams(dp(18), dp(18)))' in hint
assert 'addView(label(' not in hint
assert '正在刷新当前页面' not in hint
assert 'rightMargin = dp(8)' not in hint
assert 'gravity = Gravity.CENTER' in hint
assert 'pullRefreshHint.postDelayed(' in main

browser=scanner.split('private fun addBrowserItem(',1)[1].split('private fun addItem(',1)[0]
legacy=scanner.split('private fun addItem(',1)[1].split('private fun addPreview(',1)[0]
assert 'host.addView(row)' in browser
assert 'host.addView(line)' in legacy
assert 'host.addView(ui.divider()' not in browser+legacy
assert 'row.addView(circleControl, LinearLayout.LayoutParams(dp(44), dp(44)))' in browser
assert 'row.setOnClickListener' in browser
assert 'fun toggleSelectAllCurrent()' in scanner
assert 'browserPath.text = browsingFolder +' in scanner

assert 'fun refreshFromPull(): Boolean' in wb
assert 'scanner.scanActiveArea()' in wb
assert 'fun refreshCurrentScreen(): Boolean' in main
assert 'com.rexmee.app.R.drawable.ms_search, "搜索文件名或路径"' in scanner
assert 'versionCode = 107' in gradle
assert 'versionName = "0.6.70-m6-44-global-dialog-unification"' in gradle
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
assert 'python3 tests/check-m6-43-minimal-refresh-and-row-list.py' in workflow
for source in (main,scanner,wb):
    assert 'requestMethod = "POST"' not in source
print("PASS M6-43: spinner-only pull indicator and separator-free file/folder lists")
