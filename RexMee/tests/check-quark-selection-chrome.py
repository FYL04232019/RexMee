#!/usr/bin/env python3
"""M6-38: Quark-like native header, circular checkbox, select-all and fixed footer."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
ui = r/"app/src/main/java/com/rexmee/app/ui"
main = (ui/"MainActivity.kt").read_text()
scan = (ui/"LibraryMediaScanPanel.kt").read_text()
wb = (ui/"OrganizeWorkbenchPanel.kt").read_text()
engine = (r/"app/src/main/java/com/rexmee/app/core/MediaAutoOrganize.kt").read_text()
gradle = (r/"app/build.gradle.kts").read_text()
workflow = (r.parent/".github/workflows/build.yml").read_text()

for item in [
    'private lateinit var organizeSelectionDock: LinearLayout',
    'private lateinit var organizeSelectionButton: TextView',
    'private var organizeSelectionShown = false',
    'private fun showOrganizeSelectionChrome(active: Boolean, count: Int,',
    'tabs.visibility = if (active) View.GONE else View.VISIBLE',
    'organizeSelectionDock.visibility = if (active) View.VISIBLE else View.GONE',
    'toolbarTitle.text = "已选择" + count + "项"',
    'toolbarTitle.gravity = Gravity.CENTER',
    'toolbarLeading.contentDescription = "退出多选"',
    'activeOrganizeWorkbench?.leaveMultiSelection()',
    'allControl.addView(label("全选", 15f, true)',
    'activeOrganizeWorkbench?.toggleSelectAllCurrentFolder()',
    'toolbarActions.addView(allControl',
    'organizeSelectionButton.isEnabled = count > 0',
    'activeOrganizeWorkbench?.organizeSelectedResources()',
    'onSelectionChanged = { active, count, all ->',
    'showOrganizeSelectionChrome(active, count, all)',
]:
    assert item in main, item

for item in [
    'private val onSelectionChanged: (Boolean, Int, Boolean) -> Unit',
    'fun toggleSelectAllCurrent()',
    'val current = filtered(result!!.media.entries)',
    'current.all { selectedResources.containsKey(it.fid) }',
    'selectedResources.remove(item.fid)',
    'selectedResources[item.fid] = item',
    'fun autoOrganizeSelected()',
    'onAutoSelected(selectedResources.values.toList())',
    'onSelectionChanged(selecting && activeArea == "Media",',
    'fun startSelection(): Boolean',
    'row.setOnLongClickListener {',
    'row.isSelected = checked',
    'if (checked) row.background = roundedFill(activity, colors.selected, 12f)',
    'GradientDrawable.OVAL',
    'contentDescription = (if (checked) "取消选择：" else "选择资源：") + item.name',
    'if (selecting && item.area == "Media") toggleSelected(item)',
    'browserPath.setOnClickListener { showFolderNavigator() }',
    'private fun showFolderNavigator()',
    'updateSelectionBar()',
    'selectedResources.clear()',
]:
    assert item in scan, item

assert 'selectionBar' not in scan
assert 'ui.action("选择")' not in scan
assert 'R.drawable.ms_chevron_right' not in scan
for item in [
    'fun toggleSelectAllCurrentFolder() = scanner.toggleSelectAllCurrent()',
    'fun organizeSelectedResources()',
    'scanner.autoOrganizeSelected()',
    'fun leaveMultiSelection()',
    'scanner.clearSelection()',
    'onSelectionChanged = { active, count, all ->',
    'onAutoSelected = { selected -> previewAutoMovies(selected) }',
    'option("自动整理电影（全库预览）") { previewAutoMovies() }'
]:
    assert item in wb, item
assert 'selectedResources == null || selectedResources.any' in engine
assert 'QuarkMediaMaintainer.executeMovie(ctx, area, file,' in engine
for code in [main, scan, wb]:
    assert 'requestMethod = "POST"' not in code
assert 'versionCode = 101' in gradle
assert 'versionName = "0.6.64-m6-38-quark-multiselect"' in gradle
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'python3 tests/check-quark-selection-chrome.py' in workflow
assert 'REXMEE_CERT_SHA256' in workflow
assert 'apksigner' in workflow
print("PASS M6-38: Quark-style header, current-folder select all, circles, fixed bottom automation and guarded scope")
