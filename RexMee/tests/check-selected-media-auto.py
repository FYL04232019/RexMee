#!/usr/bin/env python3
"""M6-39: exact user-selected Media scope preserved, no automatic whole-library expansion."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
base=r/"app/src/main/java/com/rexmee/app"
scanner=(base/"ui/LibraryMediaScanPanel.kt").read_text()
wb=(base/"ui/OrganizeWorkbenchPanel.kt").read_text()
auto=(base/"core/MediaAutoOrganize.kt").read_text()
gradle=(r/"app/build.gradle.kts").read_text()
wf=(r.parent/".github/workflows/build.yml").read_text()
for token in [
    'private val onAutoSelected: (List<ScannedCloudItem>) -> Unit = {}',
    'private val selectedResources = LinkedHashMap<String, ScannedCloudItem>()',
    'fun autoOrganizeSelected()', 'onAutoSelected(selectedResources.values.toList())',
    'private fun toggleSelected(item: ScannedCloudItem)',
    'selectedResources[item.fid] = item', 'selectedResources.clear()',
    'fun selectionActive(): Boolean = selecting',
    'val current = filtered(entries)',
]:
    assert token in scanner,token
for token in [
    'onAutoSelected = { picked -> previewAutoMovies(picked) }',
    'private fun previewAutoMovies(selectedTargets: List<ScannedCloudItem>? = null)',
    'showAutoPosterConfirmation(preview, selectedTargets != null, token,',
    'option("自动整理电影（全库预览）", com.rexmee.app.R.drawable.ms_auto_mode) { previewAutoMovies() }',
    'scanner.autoOrganizeSelected()',
    'dialog.setButton(AlertDialog.BUTTON_POSITIVE, "确认")',
    'MediaAutoOrganize.run(ctx, preview, cookie, agent,',
]:
    assert token in wb,token
for token in [
    'selectedResources: List<ScannedCloudItem>? = null',
    'require(selectedResources.isNotEmpty())',
    'media.entries.count { it == picked } == 1',
    'selectedResources.map { it.fid }.distinct().size ==',
    'if (picked.folder)', 'file.path.startsWith(picked.path + "/")',
    'else file == picked', 'selectedResources == null || selectedResources.any',
    'QuarkMediaMaintainer.executeMovie(ctx, area, file,',
    'if (!outcome.verified) return',
]:
    assert token in auto,token
assert 'private const val MAX_MOVIES' not in auto
assert 'option("标准目录管理")' not in wb
assert 'requestMethod = "POST"' not in auto+wb+scanner
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'python3 tests/check-selected-media-auto.py' in wf
print("PASS M6-39: selected-only preview, auto poster approval and full-library option retained")
