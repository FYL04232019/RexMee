#!/usr/bin/env python3
"""M6-39: official circular selection, contextual floating footer, current-folder select-all."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
ui=r/"app/src/main/java/com/rexmee/app/ui"
main=(ui/"MainActivity.kt").read_text()
scan=(ui/"LibraryMediaScanPanel.kt").read_text()
wb=(ui/"OrganizeWorkbenchPanel.kt").read_text()
engine=(r/"app/src/main/java/com/rexmee/app/core/MediaAutoOrganize.kt").read_text()
gradle=(r/"app/build.gradle.kts").read_text()
workflow=(r.parent/".github/workflows/build.yml").read_text()
for x in [
    'private lateinit var organizeSelectionDock: LinearLayout',
    'private lateinit var organizeSelectionActionRow: LinearLayout',
    'private fun showOrganizeSelectionChrome(active: Boolean, count: Int,',
    'tabs.visibility = if (active) View.GONE else View.VISIBLE',
    'organizeSelectionDock.visibility = if (active) View.VISIBLE else View.GONE',
    'toolbarTitle.text = "已选择" + count + "项"',
    'toolbarLeading.contentDescription = "退出多选"',
    'R.drawable.ms_close',
    'selectionIndicator(this, palette, allCurrentFolder, multiple = true)',
    'LinearLayout.LayoutParams(allIndicator.selectionSlotWidth(),',
    'activeOrganizeWorkbench?.toggleSelectAllCurrentFolder()',
    'activeOrganizeWorkbench?.leaveMultiSelection()',
    'activeOrganizeWorkbench?.selectedActions().orEmpty()',
    'cell.addView(materialSymbolView(this, action.iconRes, palette.accent)',
    'setOnClickListener { action.run() }',
    'onSelectionChanged = { active, count, all, area ->',
    'showOrganizeSelectionChrome(active, count, all, area)',
]:
    assert x in main,x
for x in [
    'private val onSelectionChanged: (Boolean, Int, Boolean, String) -> Unit',
    'fun toggleSelectAllCurrent()', 'private fun readableCurrentArea(): Boolean', 'private fun completeCurrentFolder(): Boolean',
    'current.all { selectedResources.containsKey(it.fid) }',
    'selectedResources.remove(item.fid)', 'selectedResources[item.fid] = item',
    'onSelectionChanged(selecting, selectedResources.size, allCurrent, activeArea)',
    'addCenteredSelection(checkedIndicator)',
    'selectionIndicator(activity, colors, checked, multiple = true)',
    'setOnClickListener { toggleSelected(item) }',
    'onWholePath = if (selecting) ::showFolderNavigator else null',
]:
    assert x in scan,x
assert 'selectionBar' not in scan
assert scan.count("row.setOnLongClickListener") == 1
assert "if (workbenchMode && (presentation.reason != null || item.fid in presentation.videos))" in scan
assert 'RexMeeDialogs.Action("上架") { onLibraryPublish(item) }' in scan
assert 'ms_more_horiz' not in scan
for x in [
    'fun toggleSelectAllCurrentFolder() = scanner.toggleSelectAllCurrent()',
    'fun selectedActions(): List<SelectionAction>',
    'fun leaveMultiSelection()', 'scanner.clearSelection()',
    'onSelectionChanged = { active, count, all, area ->',
    'onAutoSelected = { picked -> previewAutoMovies(picked) }',
    'option("批量整理") { previewAutoMovies() }',
]:
    assert x in wb,x
assert 'fun run(' not in engine
assert 'it.executeBatch(ctx,approved,' in wb
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'python3 tests/check-quark-selection-chrome.py' in workflow
print("PASS M6-39: Quark-like shell with official circle icons and contextual actions")
