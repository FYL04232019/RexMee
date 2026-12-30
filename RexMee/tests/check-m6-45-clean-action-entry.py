#!/usr/bin/env python3
"""M6-45: hide legacy manual organizer and remove duplicate sheet cancellation."""
import re
from pathlib import Path
r=Path(__file__).resolve().parents[1]
ui=r/"app/src/main/java/com/rexmee/app/ui"
wb=(ui/"OrganizeWorkbenchPanel.kt").read_text()
sheets=(ui/"RexMeeDialogs.kt").read_text()
main=(ui/"MainActivity.kt").read_text()
scanner=(ui/"LibraryMediaScanPanel.kt").read_text()
auto=(r/"app/src/main/java/com/rexmee/app/core/MediaAutoOrganize.kt").read_text()
manual=(ui/"MediaMaintenancePanel.kt").read_text()
gradle=(r/"app/build.gradle.kts").read_text()
wf=(r.parent/".github/workflows/build.yml").read_text()
selected=wb.split("fun selectedActions(): List<SelectionAction> {",1)[1].split("return choices",1)[0]
more=wb.split("fun showMoreActions() {",1)[1].split("private fun previewAutoMovies(",1)[0]
assert '"规范整理"' not in selected
assert '"规范整理"' not in more
assert 'ms_rule_folder' not in selected
assert 'add("整理", com.rexmee.app.R.drawable.ms_drive_file_move)' in selected
assert 'organizeSelectedResources()' in selected
assert 'scanner.autoOrganizeSelected()' in wb
assert 'onAutoSelected = { picked -> previewAutoMovies(picked) }' in wb
assert 'option("批量整理") { previewAutoMovies() }' in more
assert 'option("刷新") { scanCurrent() }' in more
assert '扫描全部' not in wb and 'showHomeAreaMenu' not in wb
assert 'RexMeeDialogs.actions(activity, "更多操作", actions, values)' in more
assert selected.index('add("详情", com.rexmee.app.R.drawable.ms_info)') > selected.index('add("整理", com.rexmee.app.R.drawable.ms_drive_file_move)')
assert 'if (classified == null || item.name in classified)' in selected
assert "returner.canReturn(item)" not in selected and "Operation.RETURN" in selected
# The old manual UI and obsolete execution path are removed.
assert "private val maintenance = MediaMaintenancePanel(activity, ui," in wb
assert 'Operation.RECOVERY && maintenancePending' not in wb
assert 'previewMovies(selectedTargets, publishing = false)' in wb
assert 'QuarkMediaMaintainer.prepare(' not in manual
assert 'QuarkMediaMaintainer.executeMovie(' not in manual
assert 'fun run(' not in auto
assert 'it.executeBatch(ctx,approved,' in wb
assert 'fun selectedVideoFiles(' in auto
assert 'selectedVideoFiles(media,selectedResources,::video)' in (r/'app/src/main/java/com/rexmee/app/core/extensions/OrganizePreviewRules.kt').read_text()
sheet=sheets.split('fun options(activity: Activity, title: String, choices: Array<String>,',1)[1]
assert 'sheet.addView(scroll, LinearLayout.LayoutParams(-1, -2))' in sheet
assert 'text = "取消"' not in sheet
assert 'contentDescription = "取消并关闭"' not in sheet
assert 'setOnClickListener { dialog.cancel() }' in sheet
assert 'val handle = View(activity)' in sheet
assert 'dialog::cancel' in sheet
assert 'addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))' in sheet
text_actions=sheets.split("fun actions(",1)[1].split("fun options(",1)[0]
assert "selectedIndex = null" in text_actions
assert "iconFor(" not in sheets
action_rows = sheet.split("val rows = LinearLayout(activity)", 1)[1].split("showBottomMenu(activity, dialog, colors, title, rows)", 1)[0]
assert action_rows.count("addSelectionIndicator(") == 1
assert "if (selectedIndex != null)" in action_rows
assert "row.addSelectionIndicator(colors, selectedIndex == i)" in action_rows
assert "gravity = Gravity.START or Gravity.CENTER_VERTICAL" in sheet
assert "minimumHeight = dp(activity, 48)" in sheet
assert "minimumHeight = dp(activity, 52)" not in sheet and "minimumHeight = dp(activity, 66)" not in sheet
assert 'onSelected(i)' in sheet
assert 'R.drawable.ms_close' not in sheet
assert "AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS" in sheet
dismiss_button = re.compile(
    r'\.set(?:Positive|Negative|Neutral)Button\("(?:关闭|确定|知道了|完成|返回)", null\)')
for source in ui.glob("*.kt"):
    assert not dismiss_button.search(source.read_text()), source.name
assert '.setOnDismissListener { RexMeeDiagnostics.markCrashSeen() }' in main
result_sheet = (ui / "OrganizeResultSheet.kt").read_text()
assert "OrganizeResultSheet.show(activity, outcome, preview.items.size)" in wb
assert "dialog.setOnDismissListener { posters.dispose(); if (!rechecking) onDismiss() }" in result_sheet
assert "outcome.stopped && !outcome.uncertain && outcome.writes == 0" in result_sheet
assert "scanner.openCurrentFolder()" in wb.split("OrganizeResultSheet.show(activity",1)[1].split("private fun showResourceInfo(",1)[0]
assert "RexMeeDialogs.showBottomResult(activity, dialog, body)" in result_sheet
assert "setPositiveButton(" not in result_sheet and "setNegativeButton(" not in result_sheet
assert 'setPositiveButton("再次只读核实")' not in wb
assert 'RexMeeDialogs.options(this,' in main
assert 'fun toggleSelectAllCurrent()' in scanner
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert "REXMEE_CERT_SHA256" in wf and "apksigner" in wf
assert 'python3 tests/check-m6-45-clean-action-entry.py' in wf
for code in (wb,sheets):
    assert 'requestMethod = "POST"' not in code
print("PASS M6-45: single visible organize route, no redundant sheet cancel, legacy recovery safe")
