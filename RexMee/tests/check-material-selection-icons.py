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
    "info", "publish", "policy", "auto_mode", "rule_folder",
    "move_to_inbox", "radio_button_unchecked", "check_circle_filled",
    "close", "description",
]:
    vector=(draw/("ms_"+name+".xml")).read_text()
    assert "<vector " in vector and 'android:pathData="' in vector, name
for icon,label in [
    ("ms_info","资源信息"),("ms_description","查看详情"),
    ("ms_publish","上架至 Media"),("ms_policy","保全／限制"),
    ("ms_auto_mode","自动整理"),("ms_rule_folder","规范整理"),
    ("ms_move_to_inbox","下架回 Library"),
]:
    assert "R.drawable."+icon in wb and label in wb,(icon,label)
for text in [
    'R.drawable.ms_radio_button_unchecked',
    'R.drawable.ms_check_circle_filled',
    'setOnClickListener { toggleSelected(item) }',
]:
    assert text in scan,text
for text in [
    'R.drawable.ms_radio_button_unchecked','R.drawable.ms_check_circle_filled',
    'R.drawable.ms_close','cell.addView(materialSymbolView(this, action.iconRes, palette.accent)',
]:
    assert text in main,text
assert 'setText("✓")' not in scan+main
assert 'text = "✓"' not in scan+main
assert 'row.setOnLongClickListener' not in scan
assert 'ms_more_horiz' not in scan
assert 'setOnClickListener { action.run() }' in main
assert 'fun selectedActions(): List<SelectionAction>' in wb
assert 'if (picked.size == 1)' in wb
assert 'if (returner.canReturn(item))' in wb
assert 'picked.any { it.folder || MediaDirectoryRules.video(it.name) }' in wb
assert 'onCloudMutation = { invalidateAfterCloudAction() }' in wb
print("PASS M6-39: official vector resources map to the existing guarded resource operations")
