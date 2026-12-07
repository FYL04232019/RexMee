#!/usr/bin/env python3
"""M6-40: selection sheet corner bleed, circle visual size, action names and order."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
ui=r/"app/src/main/java/com/rexmee/app/ui"
main=(ui/"MainActivity.kt").read_text()
scan=(ui/"LibraryMediaScanPanel.kt").read_text()
wb=(ui/"OrganizeWorkbenchPanel.kt").read_text()
gradle=(r/"app/build.gradle.kts").read_text()
wf=(r.parent/".github/workflows/build.yml").read_text()
dock=main.split('organizeSelectionDock = LinearLayout(this).apply {',1)[1].split('tabs = RexMeeShadowHost(this).apply {',1)[0]
assert 'setPadding(dp(18), dp(12), dp(18), dp(20))' in dock
assert 'setBackgroundColor(Color.TRANSPARENT)' in dock
assert 'setBackgroundColor(palette.background)' not in dock
assert 'elevation = 0f' in dock
assert 'background = roundedFill(this@MainActivity, palette.surface, 20f)' in dock
circle=scan.split('val circleControl = FrameLayout(activity).apply {',1)[1].split('row.addView(circleControl,',1)[0]
assert 'FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)' in circle
assert 'row.addView(circleControl, LinearLayout.LayoutParams(dp(44), dp(44)))' in scan
assert 'LinearLayout.LayoutParams(dp(20), dp(20)))' in main
assert 'ms_radio_button_unchecked' in scan and 'ms_check_circle_filled' in scan
actions=wb.split('fun selectedActions(): List<SelectionAction> {',1)[1].split('return choices',1)[0]
for old in ['add("资源信息"', 'add("查看详情"', 'add("自动整理"', 'add("自动整理所选"']:
    assert old not in actions,old
assert 'add("整理", com.rexmee.app.R.drawable.ms_auto_mode)' in actions
assert 'add("详情", com.rexmee.app.R.drawable.ms_info)' in actions
assert actions.index('add("详情", com.rexmee.app.R.drawable.ms_info)') > actions.index('add("整理", com.rexmee.app.R.drawable.ms_auto_mode)')
assert 'if (guardIdle()) showResourceInfo(item)' in actions
assert 'private fun selectFile(file: ScannedCloudItem)' in wb
assert 'option("自动整理电影（全库预览）", com.rexmee.app.R.drawable.ms_auto_mode) { previewAutoMovies() }' in wb
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'python3 tests/check-m6-40-selection-polish.py' in wf
for code in (main,scan,wb):
    assert 'requestMethod = "POST"' not in code
print("PASS M6-40: clean corners, 20dp selection circle, 44dp touch target, naming and order")
