#!/usr/bin/env python3
"""M6-17 audited single-file Library -> Media Move with fail-closed recovery."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
core=(r/'app/src/main/java/com/rexmee/app/core/QuarkLibraryPublisher.kt').read_text()
transport=(r/'app/src/main/java/com/rexmee/app/core/QuarkFileMove.kt').read_text()
panel=(r/'app/src/main/java/com/rexmee/app/ui/LibraryPublishPanel.kt').read_text()
scanner=(r/'app/src/main/java/com/rexmee/app/ui/LibraryMediaScanPanel.kt').read_text()
main=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
probe=(r/'app/src/main/java/com/rexmee/app/core/QuarkMoveProbe.kt').read_text()
build=(r/'app/build.gradle.kts').read_text()
workflow=(r.parent/'.github/workflows/build.yml').read_text()
for s in ['snapshot.coversOperation(source, target)',
          'source.area == "Library" && !source.folder',
          'target.area == "Media" && target.folder',
          'source.path == pathOf(from)', 'target.path == pathOf(to)',
          'targetForNewPublication(type, target.path)',
          'QuarkDriveBrowser.listFolder(fid, page, cookie, ua)',
          'verifyChain(draft.from', 'verifyChain(draft.to',
          'chunk.total == null || found.size == chunk.total',
          'origin.any { it.name == name && it.fid != id }',
          'destination.any { it.name == name && it.fid != id }',
          '!atOrigin && atTarget && !conflict',
          'QuarkFileMove.submit(draft.source.fid, draft.target.fid, cookie, ua)',
          'putString(PENDING',
          'fun reconcile(', 'if (!approvedByUser)',
          '"state", "MEDIA_PUBLISHED_VERIFIED"',
          '.remove(PENDING).commit()', 'QuarkMoveGate.monitor',
          'QuarkMoveProbe.hasPending(ctx)']:
    assert s in core, s
for s in ['.put("action_type", 1)', '.put("filelist", JSONArray().put(fid))',
          'requestMethod = "POST"', '/file/move?', 'instanceFollowRedirects = false']:
    assert s in transport, s
assert 'requestMethod = "POST"' not in core and 'QuarkFileMove.submit(' not in core.split('fun reconcile(', 1)[1]
assert core.index('putString(PENDING') < core.index('QuarkFileMove.submit(')
for s in ['/file/delete', '/file/rename', '/file/copy',
          'requestMethod = "DELETE"', 'removeSessionCookies', 'removeAllCookies', 'saveBatch(']:
    assert s not in core and s not in transport, s
for s in ['approved.isChecked', 'setPositiveButton("确认真实上架")',
          'QuarkLibraryPublisher.execute(activity.applicationContext',
          'QuarkLibraryPublisher.reconcile(activity.applicationContext',
          'targetForNewPublication(kind, item.path)', 'if (currentDraft() != draft)',
          'draft, approvedByUser = true, cookie = cookie, ua = ua)']:
    assert s in panel, s
assert 'onScan: (DualScanResult) -> Unit' in scanner
assert 'onLibraryFileTap: (ScannedCloudItem) -> Unit' in scanner
assert 'onScan(snapshot)' in scanner and 'onLibraryFileTap(item)' in scanner
workbench=(r/'app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt').read_text()
assert 'LibraryPublishPanel(activity, ui, colors,' in workbench
assert 'publisher.acceptScan(newResult)' in workbench and 'publisher.selectSource(it)' in workbench
assert 'publisher.dispose()' in workbench and 'workbench = OrganizeWorkbenchPanel(this, palette,' in main
assert 'QuarkLibraryPublisher.hasPending(ctx)' in probe and 'QuarkMoveGate.monitor' in probe
# Version checks must survive subsequent nonbreaking releases.
import re
version_match = re.search(r'versionCode\s*=\s*(\d+)', build)
assert version_match and int(version_match.group(1)) >= 82
assert 'versionName = "' in build
assert 'python3 tests/check-library-publish.py' in workflow
print('PASS M6-17: audited single-file Library publication; no delete/rename/copy')
