#!/usr/bin/env python3
"""M6-37: touch hierarchy and long-press selection, without a manual Select button."""
from pathlib import Path

r = Path(__file__).resolve().parents[1]
ui = r/"app/src/main/java/com/rexmee/app/ui"
scanner = (ui/"LibraryMediaScanPanel.kt").read_text()
wb = (ui/"OrganizeWorkbenchPanel.kt").read_text()
auto = (r/"app/src/main/java/com/rexmee/app/core/MediaAutoOrganize.kt").read_text()
build = (r/"app/build.gradle.kts").read_text()
workflow = (r.parent/".github/workflows/build.yml").read_text()

for token in [
    'row.setOnLongClickListener {',
    'if (item.area == "Media" && result?.media?.complete == true)',
    'else if (startSelection()) {',
    'toggleSelected(item)',
    'else if (selecting) true',
    'fun startSelection(): Boolean',
    'private fun updateSelectionBar()',
    'if (activeArea == "Media" && selecting) View.VISIBLE else View.GONE',
    'private val selectedResources = LinkedHashMap<String, ScannedCloudItem>()',
    'fun clearSelection()',
    'selectedResources.clear()',
    'private val autoSelected = ui.action("自动整理所选", true)',
    'onAutoSelected(selectedResources.values.toList())',
    'contentDescription = "选择资源：" + item.name',
    'CheckBox(activity)',
    'if (!selecting)',
    'row.addView(overflow, LinearLayout.LayoutParams(dp(40), dp(44)))',
    'if (selecting && item.area == "Media") toggleSelected(item)',
    'browsingFolder = item.path',
    'searchField.setText("")',
    'browserPath.setOnClickListener { showFolderNavigator() }',
    'private fun showFolderNavigator()',
    'MediaDirectoryRules.parentPath(it.path) == browsingFolder',
    'choices.add(folder.name to folder.path)',
    'setTitle("目录导航 · " + browsingFolder)',
    'setItems(choices.map { it.first }.toTypedArray())',
]:
    assert token in scanner, token

assert 'private val beginSelect =' not in scanner
assert 'ui.action("选择")' not in scanner
assert 'R.drawable.ms_chevron_right' not in scanner
assert 'beginSelect.visibility' not in scanner
assert 'option("选择资源自动整理")' not in wb
assert 'options.add("选择资源自动整理"' not in wb
assert 'option("自动整理电影（全库预览）") { previewAutoMovies() }' in wb
assert 'onAutoSelected = { selected -> previewAutoMovies(selected) }' in wb
assert 'if (scanner.selectionActive())' in wb
assert 'scanner.clearSelection()' in wb
assert 'selectedResources == null || selectedResources.any' in auto
assert 'file.path.startsWith(picked.path + "/")' in auto
for src in (scanner, wb):
    for forbidden in ('requestMethod = "POST"', '/file/move', '/file/delete'):
        assert forbidden not in src, forbidden
assert 'versionCode = 100' in build
assert 'versionName = "0.6.63-m6-37-long-press-selection"' in build
assert 'applicationId = "com.rexmee.app"' in build
assert 'python3 tests/check-long-press-organize.py' in workflow
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
print("PASS M6-37: long press selects, folder tap navigates, checkbox scope and full-library automation intact")
