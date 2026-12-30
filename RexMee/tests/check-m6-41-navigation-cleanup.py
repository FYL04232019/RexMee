#!/usr/bin/env python3
"""M6-41: one global Back and a path-only row for Library/Media."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
ui=r/"app/src/main/java/com/rexmee/app/ui"
scan=(ui/"LibraryMediaScanPanel.kt").read_text()
wb=(ui/"OrganizeWorkbenchPanel.kt").read_text()
main=(ui/"MainActivity.kt").read_text()
gradle=(r/"app/build.gradle.kts").read_text()
workflow=(r.parent/".github/workflows/build.yml").read_text()

# Duplicate "上一级" button is no longer mounted or referenced.
assert 'private val browserBack' not in scan
assert 'location.addView(browserBack' not in scan
assert 'browserBack.visibility' not in scan
assert 'ui.backAction("上一级")' not in scan
assert 'view.addView(browserPath, LinearLayout.LayoutParams(-1, -2).apply {' in scan
assert 'private val browserPath = RexMeePathBar(activity, colors)' in scan
assert 'browserPath.showPath(browsingFolder.trim(' in scan
assert 'onWholePath = if (selecting) ::showFolderNavigator else null' in scan

# Global toolbar's physical and Android back use the same folder-scoped method.
assert 'back = { workbench.navigateBack() }' in main
assert 'activeOrganizeWorkbench?.navigateBack() == true' in main
back=wb.split('fun navigateBack(): Boolean {',1)[1].split('private fun scanCurrent',1)[0]
assert back.index('if (scanner.selectionActive())') < back.index('if (scanner.navigateUp())')
assert back.index('if (scanner.navigateUp())') < back.index('returnHome()')
assert 'scanner.clearSelection()' in back
up=scan.split('fun navigateUp(): Boolean {',1)[1].split('private fun navigateParent()',1)[0]
assert up.index('if (searchField.text.toString().isNotBlank())') < up.index('if (browsingFolder == "/$activeArea")')
assert 'searchField.setText("")' in up
assert 'navigateParent()' in up
assert 'browsingFolder = browsingFolder.substringBeforeLast(' in scan
assert 'view.addView(browserRows)' in scan

# No change to selection and cloud write safety.
assert 'row.addView(circleControl, LinearLayout.LayoutParams(checkedIndicator.selectionSlotWidth(),' in scan
assert 'onAutoSelected(selectedResources.values.toList())' in scan
assert 'option("批量整理") { previewAutoMovies() }' in wb
for code in (scan, wb):
    assert 'requestMethod = "POST"' not in code
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
assert 'python3 tests/check-m6-41-navigation-cleanup.py' in workflow
print("PASS M6-41: path-only row, global Back search/folder/selection behavior preserved")
