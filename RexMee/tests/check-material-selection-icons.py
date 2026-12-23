#!/usr/bin/env python3
"""M6-39: Google Material Symbols vectors are real resources, not drawn glyphs."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
ui=r/"app/src/main/java/com/rexmee/app/ui"
draw=r/"app/src/main/res/drawable"
scan=(ui/"LibraryMediaScanPanel.kt").read_text()
wb=(ui/"OrganizeWorkbenchPanel.kt").read_text()
main=(ui/"MainActivity.kt").read_text()
for name in [
    "info", "publish", "tune", "auto_mode", "drive_file_move", "rule_folder",
    "move_to_inbox", "radio_button_unchecked", "check_circle_filled",
    "close", "description",
]:
    vector=(draw/("ms_"+name+".xml")).read_text()
    assert "<vector " in vector and 'android:pathData="' in vector, name
selected = wb.split("fun selectedActions(): List<SelectionAction> {", 1)[1].split("return choices", 1)[0]
for icon,label in [
    ("ms_info","详情"),
    ("ms_publish","上架"),("ms_tune","状态"),
    ("ms_drive_file_move","整理"),
    ("ms_auto_mode","刮削"),
    ("ms_move_to_inbox","下架"),
]:
    assert f'add("{label}", com.rexmee.app.R.drawable.{icon})' in selected, (icon, label)
for text in [
    'selectionIndicator(activity, colors, checked, multiple = true)',
    'FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)',
    'setOnClickListener { toggleSelected(item) }',
]:
    assert text in scan,text
for text in [
    'selectionIndicator(this, palette, allCurrentFolder, multiple = true)','LinearLayout.LayoutParams(dp(24), dp(24))',
    'R.drawable.ms_close','cell.addView(materialSymbolView(this, action.iconRes, palette.accent)',
]:
    assert text in main,text
assert 'setText("✓")' not in scan+main
assert 'text = "✓"' not in scan+main
assert scan.count("row.setOnLongClickListener") == 1
assert "if (workbenchMode && MediaDirectoryRules.video(item.name))" in scan
assert 'RexMeeDialogs.Action("上架") { onLibraryPublish(item) }' in scan
assert 'ms_more_horiz' not in scan
assert 'setOnClickListener { action.run() }' in main
assert 'fun selectedActions(): List<SelectionAction>' in wb
assert 'if (picked.size == 1)' in wb
assert 'if (MediaDirectoryRules.video(item.name))' in wb
assert "returner.canReturn(item)" not in wb and "Operation.RETURN" in wb
assert 'picked.any { it.folder || MediaDirectoryRules.video(it.name) }' in wb
assert 'onCloudMutation = { invalidateAfterCloudAction() }' in wb
print("PASS M6-39: official vector resources map to the existing guarded resource operations")
