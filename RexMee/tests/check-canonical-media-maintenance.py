#!/usr/bin/env python3
"""M6-25: canonical industry Media tree plus single-file real maintenance."""
from pathlib import Path
from retired_source import historical
root=Path(__file__).resolve().parents[1]
app=root/"app/src/main/java/com/rexmee/app"
read=lambda p:(app/p).read_text()
rules=read("core/extensions/DirectoryPolicy.kt")
inventory=read("core/MediaInventoryAuditor.kt")
engine=read("core/QuarkMediaMaintainer.kt")
ui=read("ui/MediaMaintenancePanel.kt")
auditor=historical("ui/MediaInventoryAuditPanel.kt")
main=read("ui/MainActivity.kt")
publisher=read("core/QuarkLibraryPublisher.kt")
other=[publisher,historical("core/QuarkMediaReturner.kt"),read("core/QuarkMovieOrganizer.kt"),
       read("core/QuarkMoveProbe.kt"),read("core/QuarkOrganizeProbe.kt"),
       read("core/LibraryResourcePolicy.kt")]
gradle=(root/"app/build.gradle.kts").read_text()
wf=(root.parent/".github/workflows/build.yml").read_text()
for token in ['val movieRoot = requireNotNull(work.destinationPath','val seriesRoot = requireNotNull(work.destinationPath',
              'path == canonicalRoot(type)', 'fun legacyCollectionRoot(',
              'fun movieWorkFolder(', 'fun season(']:
    assert token in rules,token
for token in ['LEGACY_MOVIE','LEGACY_SERIES','MISSING_STANDARD_MOVIES',
              'MISSING_STANDARD_SHOWS']:
    assert token in inventory,token
assert 'acceptsDestination(type, target.path)' in historical("core/extensions/MediaOrganizerRules.kt")
assert 'targetMatches(type: PublishMediaType, path: String)' in historical("core/QuarkLibraryPublisher.kt")
# The retained root check is used by WorkSession; it must never write.
for token in ['fun rootStep(',
              'QuarkDriveBrowser.validFolderId', 'it.name.equals(name, ignoreCase = true)',
              'same.single().folder && same.single().path == target']:
    assert token in engine,token
for forbidden in ['fun prepare(', 'fun executeMovie(', 'fun executeCompanion(',
                  'fun executeStep(', 'fun postOnce(', 'requestMethod', 'java.net.URL']:
    assert forbidden not in engine,forbidden
for token in ['mediaOrganizer.executeCategory(', 'mediaOrganizer.previewCategory(',
              'setPositiveButton("确认创建")', 'MediaCollectionType.MOVIE',
              'MediaCollectionType.SERIES']:
    assert token in ui,token
# All production sources: no old method references or old action state.
for path in app.rglob("*.kt"):
    text = path.read_text()
    for obsolete in ('QuarkMediaMaintainer.prepare(', 'QuarkMediaMaintainer.executeMovie(',
                     'QuarkMediaMaintainer.executeCompanion(', 'MediaAutoOrganize.run(',
                     'Operation.ORGANIZE || operation == Operation.ROOTS',
                     '确认单部电影下一步整理', 'fun confirmMovie(', 'fun startMovie('):
        assert obsolete not in text, (path, obsolete)
auto=read("core/MediaAutoOrganize.kt")
assert 'fun run(' not in auto and 'QuarkMediaMaintainer' not in auto
assert 'QuarkMediaMaintainer.rootStep(scan.media,path)' in read("core/extensions/WorkSession.kt")
assert 'fun selectSource(' not in ui and 'fun restoreSelection(' not in ui
assert 'fun executeRoot(' not in engine
assert 'QuarkMediaMaintainer.rootStep(' not in ui
assert 'QuarkMediaMaintainer.executeRoot(' not in ui
assert 'rules.plan(approved.plan.type,fresh) == approved.plan' in read("core/plugins/MediaOrganizerProvider.kt")
assert 'drive.create(approved.plan)' in read("core/plugins/MediaOrganizerProvider.kt")
assert 'cleanupListing(' in read("core/QuarkCategoryDrive.kt")
assert 'onAreaScanned(snapshot.media)' in auditor
workbench=read("ui/OrganizeWorkbenchPanel.kt")
assert 'MediaMaintenancePanel(activity, ui,' in workbench
assert 'maintenance.acceptScan(newResult.media)' in workbench
assert 'maintenance.dispose()' in workbench
assert 'maintenance.view.visibility = if (operation == Operation.ROOTS)' in workbench
assert 'Operation.ORGANIZE' not in workbench
assert 'option("创建标准分类目录") { openRoots() }' in workbench
assert 'workbench = OrganizeWorkbenchPanel(this, palette,' in main
for text in other:
    assert 'QuarkMediaMaintainer.hasPending(ctx)' not in text
for name in ('LibraryCarePanel','MediaReturnPanel','LibraryPublishPanel'):
    source = read("ui/"+name+".kt") if name == "LibraryCarePanel" else historical("ui/"+name+".kt")
    assert 'QuarkMediaMaintainer.hasPending(' not in source
import re
version = re.search(r'versionCode\s*=\s*(\d+)', gradle)
assert version and int(version.group(1)) >= 88
assert 'versionName = "' in gradle
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'python3 tests/check-canonical-media-maintenance.py' in wf
print("PASS M6-25: canonical Media destinations, signed category creation; legacy organizer absent")
