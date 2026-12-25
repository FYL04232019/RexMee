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
    'addCenteredSelection(checkedIndicator)',
    'setOnClickListener { toggleSelected(item) }',
]:
    assert text in scan,text
for text in [
    'selectionIndicator(this, palette, allCurrentFolder, multiple = true)','LinearLayout.LayoutParams(allIndicator.selectionSlotWidth(),',
    'R.drawable.ms_close','cell.addView(materialSymbolView(this, action.iconRes, palette.accent)',
]:
    assert text in main,text
assert 'setText("✓")' not in scan+main
assert 'text = "✓"' not in scan+main
assert scan.count("row.setOnLongClickListener") == 1
assert "if (workbenchMode && (presentation.reason != null || item.fid in presentation.videos))" in scan
assert 'RexMeeDialogs.Action("上架") { onLibraryPublish(item) }' in scan
assert 'ms_more_horiz' not in scan
assert 'setOnClickListener { action.run() }' in main
assert 'fun selectedActions(): List<SelectionAction>' in wb
assert 'if (picked.size == 1)' in wb
assert 'if (classified == null || item.name in classified)' in wb
assert "returner.canReturn(item)" not in wb and "Operation.RETURN" in wb
assert 'picked.any { it.folder || classified == null || it.name in classified }' in wb
assert 'onCloudMutation = { invalidateAfterCloudAction() }' in wb
selector=(ui/"RexMeeSelection.kt").read_text()
assert "native.intrinsicWidth" in selector and "InsetDrawable(native, left, top, right, bottom)" in selector
assert "nativeChoiceInk(native)" in selector and "glyph.width - glyph.right" in selector
assert "context.rexDp(48f)" in selector and "compoundDrawables[2]?.intrinsicHeight" in selector
assert "addCenteredSelection(indicator" in selector
assert "visualHeight" in selector and "glyph.height - glyph.bottom" in selector
assert "checkedIndicator.selectionSlotHeight()" in scan
assert "allIndicator.selectionSlotHeight()" in main
assert "selectionIndicator(this, palette, id in draft.visible, multiple = true)" in main
assert "selectionIndicator(activity, colors, selectedHere, multiple = false)" in (ui/"QuarkTransferDialog.kt").read_text()
top_selection = main.split("val selectAll = LinearLayout",1)[1].split("organizeSelectionActionRow.removeAllViews()",1)[0]
assert "LinearLayout.LayoutParams(dp(24), dp(24))" not in top_selection
for source in (scan,selector):
    assert "FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)" not in source
print("PASS M6-39: official vector resources map to the existing guarded resource operations")
