#!/usr/bin/env python3
"""M6-15 explicit read-only dual-library scan and filename migration preview."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
scanner=(r/'app/src/main/java/com/rexmee/app/core/QuarkDualLibraryScanner.kt').read_text()
panel=(r/'app/src/main/java/com/rexmee/app/ui/LibraryMediaScanPanel.kt').read_text()
main=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
wf=(r.parent/'.github/workflows/build.yml').read_text()
for needle in ['QuarkDriveBrowser::listFolder', 'reader(fid, page, cookie, ua)',
               'readFolder("0", cookie, ua, cancelled, Budget(), MAX_ITEMS)',
               'it.isDirectory && it.name == name', 'MAX_ITEMS', 'MAX_REQUESTS',
               'MAX_FOLDERS', 'MAX_DEPTH', 'response.total', 'response.hasMore',
               'if (cancelled())', 'MediaInventoryAuditor.audit(root)',
               'ScanSuggestion(issue.path, issue.suggestion']:
    assert needle in scanner, needle
assert 'scanArea("Library"' in scanner and 'scanArea("Media"' in scanner
for blocked in ['requestMethod = "POST"', 'requestMethod = "DELETE"',
                'saveBatch(', '/file/delete', '/file/rename']:
    assert blocked not in scanner and blocked not in panel
assert 'CookieManager.getInstance().getCookie(' in panel
assert 'QuarkWebSessionReader.COOKIE_ORIGIN' in panel
assert 'Thread {' in panel and 'runOnUiThread' in panel
assert 'fun dispose()' in panel and 'ticket != generation' in panel
assert 'onBusyChanged(true)' in panel and 'onBusyChanged(false)' in panel
assert 'status.text = if (folderRead) current.message else if (complete) "" else "扫描未完成"' in panel
assert 'private val pageSize = 40' in panel and 'more("Preview")' in panel
assert 'LibraryMediaScanPanel(activity, ui, colors,' in (r/'app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt').read_text()
assert 'workbench = OrganizeWorkbenchPanel(this, palette,' in main
assert 'scanner.dispose()' in (r/'app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt').read_text()
assert 'python3 tests/check-dual-library-scan.py' in wf
import runpy
runpy.run_path(str(r / 'tests/check-organize-native-pagination.py'))
print('PASS: bounded readonly scan, lifecycle isolation and preview-only standardization')
