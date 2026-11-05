#!/usr/bin/env python3
"""M6-35: user-selected files/folders use M6-34 engine, never expand to unselected content."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
app = r/"app/src/main/java/com/rexmee/app"
scanner = (app/"ui/LibraryMediaScanPanel.kt").read_text()
wb = (app/"ui/OrganizeWorkbenchPanel.kt").read_text()
auto = (app/"core/MediaAutoOrganize.kt").read_text()
gradle = (r/"app/build.gradle.kts").read_text()
wf = (r.parent/".github/workflows/build.yml").read_text()
for token in [
    'private val onAutoSelected: (List<ScannedCloudItem>) -> Unit = {}',
    'private val selectedResources = LinkedHashMap<String, ScannedCloudItem>()',
    'private val autoSelected = ui.action("自动整理所选", true)',
    'onAutoSelected(selectedResources.values.toList())',
    'fun startSelection(): Boolean',
    'private fun toggleSelected(item: ScannedCloudItem)',
    'contentDescription = "选择资源：" + item.name',
    'CheckBox(activity)',
    'selectedResources[item.fid] = item',
    'private fun updateSelectionBar()',
    'selectedResources.clear()',
    'fun selectionActive(): Boolean = selecting',
]:
    assert token in scanner, token
for token in [
    'onAutoSelected = { selected -> previewAutoMovies(selected) }',
    'private fun previewAutoMovies(selectedTargets: List<ScannedCloudItem>? = null)',
    'selectedTargets)',
    'showAutoPosterConfirmation(preview, selectedTargets != null, token)',
    'option("自动整理电影（全库预览）") { previewAutoMovies() }',
    'option("选择资源自动整理") { beginSelectedOrganize() }',
    'private fun beginSelectedOrganize()',
    'selectionAfterMediaScan',
    'scanner.startSelection()',
    'dialog.setButton(AlertDialog.BUTTON_POSITIVE, "确认自动执行")',
    'MediaAutoOrganize.run(ctx, preview, cookie, agent,',
    'row.addView(ui.pill(if (area == "Library") "资源库" else "媒体库"))',
]:
    assert token in wb, token
for token in [
    'selectedResources: List<ScannedCloudItem>? = null',
    'if (selectedResources != null)',
    'require(selectedResources.isNotEmpty())',
    'media.entries.count { it == picked } == 1',
    'selectedResources.map { it.fid }.distinct().size ==',
    'if (picked.folder)',
    'file.path.startsWith(picked.path + "/")',
    'else file == picked',
    'selectedResources == null || selectedResources.any',
    'QuarkMediaMaintainer.executeMovie(ctx, area, file,',
    'if (!outcome.verified) return',
    'private const val MAX_MOVIES = 24',
]:
    assert token in auto, token
assert 'option("标准目录管理")' not in wb
assert 'options.add("标准目录管理"' not in wb
assert 'requestMethod = "POST"' not in auto
assert 'requestMethod = "POST"' not in wb
assert 'versionCode = 99' in gradle
assert 'versionName = "0.6.62-m6-36-poster-auto-confirm"' in gradle
assert 'python3 tests/check-selected-media-auto.py' in wf
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
print("PASS M6-35: select one/many files or folders, scope-only preview, unchanged full-library automation")
