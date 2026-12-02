#!/usr/bin/env python3
"""M6-18: Media -> Library return requires a verified published record and a manual target."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
core=(r/'app/src/main/java/com/rexmee/app/core/QuarkMediaReturner.kt').read_text()
panel=(r/'app/src/main/java/com/rexmee/app/ui/MediaReturnPanel.kt').read_text()
publisher=(r/'app/src/main/java/com/rexmee/app/core/QuarkLibraryPublisher.kt').read_text()
probe=(r/'app/src/main/java/com/rexmee/app/core/QuarkMoveProbe.kt').read_text()
main=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
workflow=(r.parent/'.github/workflows/build.yml').read_text()
build=(r/'app/build.gradle.kts').read_text()
spec=(r.parent/'docs/architecture/LIBRARY_MEDIA_LIFECYCLE.md').read_text()
for s in ['"MEDIA_PUBLISHED_VERIFIED"', 'publishedItems(ctx)', 'snapshot.coversOperation(source, target)',
          'record.mediaFolderPath', 'it == source', 'source.name == record.name',
          'record.sizeBytes == null || source.size == record.sizeBytes',
          'target.path == "/Library"', 'source.path',
          'target.path', 'QuarkLibraryPublisher.targetMatches(record.mediaType',
          'verifyRoute(plan.mediaChain', 'verifyRoute(plan.libraryChain',
          'QuarkDriveBrowser.listFolder(fid, page, cookie, ua)', 'batch.total == null || all.size == batch.total',
          'targetRows.any', 'sourceRows.none', 'put("action_type", 1)',
          'put("to_pdir_fid", destination)', 'put("filelist", JSONArray().put(id))',
          'requestMethod = "POST"', 'instanceFollowRedirects = false',
          '"MEDIA_REVOKED_PENDING_RETURN"', 'putString(PENDING, makePending(plan))',
          'fun reconcile(', '"LIBRARY_RETURNED_VERIFIED"', '.remove("published:" + plan.record.fileId)',
          'QuarkMoveGate.monitor', 'if (!userConfirmed)',
          'QuarkLibraryPublisher.hasPending(ctx)', 'QuarkMoveProbe.hasPending(ctx)']:
    assert s in core, s
for bad in ['/file/delete', '/file/rename', '/file/copy', 'requestMethod = "DELETE"',
            'removeAllCookies', 'removeSessionCookies', 'deleteFile(', 'saveBatch(']:
    assert bad not in core, bad
for s in ['QuarkMediaReturner.publishedItems(', 'QuarkMediaReturner.plan(',
          'QuarkMediaReturner.execute(', 'QuarkMediaReturner.reconcile(',
          'setPositiveButton("确认下架并回库")', 'ScopedOrganizeDestinationPicker(activity, "Library"',
          'fresh.library.rootFid == candidate.fid', 'fresh.coversOperation(file, candidate)',
          'QuarkMediaReturner.hasPending(']:
    assert s in panel, s
picker=(r/'app/src/main/java/com/rexmee/app/ui/ScopedOrganizeDestinationPicker.kt').read_text()
assert 'ScannedCloudItem(area, root, "0", rootPath, area, true, null)' in picker
assert 'QuarkOrganizePager(area)' in picker
workbench=(r/'app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt').read_text()
assert 'MediaReturnPanel(activity, ui, colors,' in workbench
assert 'returner.acceptScan(newResult)' in workbench and 'returner.selectSource(it)' in workbench
assert 'returner.dispose()' in workbench and 'workbench = OrganizeWorkbenchPanel(this, palette,' in main
assert '.put("originalLibraryPath"' in publisher
assert '.put("originalLibraryFolderId"' in publisher
assert '.put("sizeBytes"' in publisher
assert 'QuarkMediaReturner.hasPending(ctx)' in publisher
assert 'QuarkMediaReturner.hasPending(ctx)' in probe
# Version checks must survive subsequent nonbreaking releases.
import re
version_match = re.search(r'versionCode\s*=\s*(\d+)', build)
assert version_match and int(version_match.group(1)) >= 82
assert 'versionName = "' in build
assert 'python3 tests/check-media-return.py' in workflow
assert '## 15. 0.6.44' in spec
print("PASS M6-18: manual-only, one-FID, fail-closed return without deletion")
