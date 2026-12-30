#!/usr/bin/env python3
"""M6-39 replaces long-press prerequisite with a permanent single-tap circle."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
scan=(r/"app/src/main/java/com/rexmee/app/ui/LibraryMediaScanPanel.kt").read_text()
wb=(r/"app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt").read_text()
auto=(r/"app/src/main/java/com/rexmee/app/core/MediaAutoOrganize.kt").read_text()
build=(r/"app/build.gradle.kts").read_text()
workflow=(r.parent/".github/workflows/build.yml").read_text()
for token in [
    'private fun readableCurrentArea(): Boolean',
    'private fun completeCurrentFolder(): Boolean',
    'currentArea()?.readable(item) != true',
    'private fun toggleSelected(item: ScannedCloudItem)',
    'selectedResources[item.fid] = item',
    'selecting = selectedResources.isNotEmpty()',
    'fun clearSelection()', 'selectedResources.clear()',
    'fun selectedItems(): List<ScannedCloudItem>',
    'fun autoOrganizeSelected()',
    'onAutoSelected(selectedResources.values.toList())',
    'selectionIndicator(activity, colors, checked, multiple = true)',
    'addCenteredSelection(checkedIndicator)',
    'row.addView(circleControl, LinearLayout.LayoutParams(checkedIndicator.selectionSlotWidth(),',
    'setOnClickListener { toggleSelected(item) }',
    'browsingFolder = item.path',
    'onWholePath = if (selecting) ::showFolderNavigator else null',
    'private fun showFolderNavigator()',
    'MediaDirectoryRules.parentPath(it.path) == browsingFolder',
]:
    assert token in scan, token
assert scan.count('row.setOnLongClickListener') == 1
library_row = scan.split('} else if (item.area == "Library" && result?.library?.readable(item) == true) {')[1].split('} else if (item.area == "Media"')[0]
assert 'if (workbenchMode && (presentation.reason != null || item.fid in presentation.videos))' in library_row
assert 'row.setOnLongClickListener' in library_row and 'onLibraryPublish(item)' in library_row
assert 'RexMeeDialogs.Action("上架")' in library_row
assert 'onLibraryPublish = { selectAndOpen(it, Operation.PUBLISH) }' in wb
assert 'ui.action("选择")' not in scan
assert 'R.drawable.ms_chevron_right' not in scan
assert 'onItemMore(item)' not in scan
assert 'option("批量整理") { previewAutoMovies() }' in wb
assert 'onAutoSelected = { picked -> previewAutoMovies(picked) }' in wb
assert 'if (scanner.selectionActive())' in wb
assert 'scanner.clearSelection()' in wb
assert 'fun selectedVideoFiles(' in auto
assert 'selectedVideoFiles(media,selectedResources,::video)' in (r/'app/src/main/java/com/rexmee/app/core/extensions/OrganizePreviewRules.kt').read_text()
assert 'MediaDirectoryRules.parentPath(child.path) == item.path' in auto
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", build).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', build)
assert 'python3 tests/check-long-press-organize.py' in workflow
print("PASS M6-39: always-visible selection circles, folder tap intact, selected-only auto guarded")
