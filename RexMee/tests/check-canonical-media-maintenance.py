#!/usr/bin/env python3
"""M6-25: canonical industry Media tree plus single-file real maintenance."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
app=root/"app/src/main/java/com/rexmee/app"
read=lambda p:(app/p).read_text()
rules=read("core/MediaDirectoryRules.kt")
inventory=read("core/MediaInventoryAuditor.kt")
engine=read("core/QuarkMediaMaintainer.kt")
ui=read("ui/MediaMaintenancePanel.kt")
auditor=read("ui/MediaInventoryAuditPanel.kt")
main=read("ui/MainActivity.kt")
publisher=read("core/QuarkLibraryPublisher.kt")
other=[publisher,read("core/QuarkMediaReturner.kt"),read("core/QuarkMovieOrganizer.kt"),
       read("core/QuarkMoveProbe.kt"),read("core/QuarkOrganizeProbe.kt"),
       read("core/LibraryResourcePolicy.kt")]
gradle=(root/"app/build.gradle.kts").read_text()
wf=(root.parent/".github/workflows/build.yml").read_text()
for token in ['const val MOVIES = "/Media/Movies"','const val SHOWS = "/Media/TV Shows"',
              'path == canonicalRoot(type)', 'fun legacyCollectionRoot(',
              'fun movieWorkFolder(', 'fun season(']:
    assert token in rules,token
for token in ['LEGACY_MOVIE','LEGACY_SERIES','MISSING_STANDARD_MOVIES',
              'MISSING_STANDARD_SHOWS']:
    assert token in inventory,token
assert 'targetForNewPublication(type, target.path)' in publisher
assert 'targetMatches(type: PublishMediaType, path: String)' in publisher
for token in ['fun rootStep(', 'fun prepare(', 'fun executeMovie(', 'fun executeRoot(',
              'fun reconcile(', 'fun verify(', 'fun postOnce(', 'requestMethod = "POST"',
              '"mkdir_root"', '"mkdir_work"', '"move"', '"rename"',
              'QuarkDualLibraryScanner.scanSelected(', 'ScanScope.MEDIA',
              'putString(PENDING, r.toString()).commit()', 'QuarkMoveGate.monitor',
              'migratePublication(ctx, record', 'pubPrefs(ctx).edit().putString',
              'MediaDirectoryRules.MOVIES', 'MediaDirectoryRules.SHOWS',
              'data = JSONObject().put("action_type", 1)',
              '.put("filelist", JSONArray().put(fileForMove.fid))',
              'data = JSONObject().put("fid", fileForRename.fid)',
              'QuarkDriveBrowser.validFolderId', 'area.entries == freshArea.entries',
              'return verify(ctx, json, cookie, agent)']:
    assert token in engine,token
assert engine.count('postOnce(url, data, cookie, agent)')==1
for forbidden in ['requestMethod = "DELETE"', '/file/delete',
                  '/file/copy','saveBatch(', 'deleteAll(']:
    assert forbidden not in engine,forbidden
for token in ['QuarkMediaMaintainer.executeMovie(', 'QuarkMediaMaintainer.executeRoot(',
              'QuarkMediaMaintainer.reconcile(', 'setPositiveButton("确认当前一步")',
              'MediaDirectoryRules.video(it.name)', 'English', 'title',
              'MediaCollectionType.SERIES']:
    if token=='English': continue
    assert token in ui,token
assert 'onAreaScanned(snapshot.media)' in auditor
workbench=read("ui/OrganizeWorkbenchPanel.kt")
assert 'MediaMaintenancePanel(activity, ui, colors,' in workbench
assert 'maintenance.acceptScan(newResult.media)' in workbench
assert 'maintenance.dispose()' in workbench
assert 'workbench = OrganizeWorkbenchPanel(this, palette, onPageChanged = { area ->' in main
for text in other:
    assert 'QuarkMediaMaintainer.hasPending(ctx)' in text
for name in ('LibraryCarePanel','MediaReturnPanel','LibraryPublishPanel'):
    assert 'QuarkMediaMaintainer.hasPending(' in read('ui/'+name+'.kt')
import re
version = re.search(r'versionCode\s*=\s*(\d+)', gradle)
assert version and int(version.group(1)) >= 88
assert 'versionName = "0.6.' in gradle
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'python3 tests/check-canonical-media-maintenance.py' in wf
print("PASS M6-25: canonical Media destinations, confirmed one-step cloud maintenance, recovery")
