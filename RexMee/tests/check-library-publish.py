#!/usr/bin/env python3
"""M6-17 audited single-file Library -> Media Move with fail-closed recovery."""
from pathlib import Path
from retired_source import historical
r=Path(__file__).resolve().parents[1]
core=historical("core/QuarkLibraryPublisher.kt")
provider=historical("core/plugins/MediaOrganizerProvider.kt")
rules=historical("core/extensions/MediaOrganizerRules.kt")
transport=(r/'app/src/main/java/com/rexmee/app/core/QuarkFileMove.kt').read_text()
panel=historical("ui/LibraryPublishPanel.kt")
scanner=(r/'app/src/main/java/com/rexmee/app/ui/LibraryMediaScanPanel.kt').read_text()
main=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
probe=(r/'app/src/main/java/com/rexmee/app/core/QuarkMoveProbe.kt').read_text()
build=(r/'app/build.gradle.kts').read_text()
workflow=(r.parent/'.github/workflows/build.yml').read_text()
for s in ['snapshot.coversOperation(source, target)',
          'source.area == sourceArea && !source.folder',
          'target.area == targetArea && target.folder',
          'source.path == pathOf(from)', 'target.path == pathOf(to)',
          'acceptsDestination(type, target.path)',
          'QuarkFileMove.moveAndWait(draft.source.fid, draft.target.fid, cookie, ua)']:
    assert s in rules, s
for s in [
          'QuarkDriveBrowser.listFolder(fid, page, cookie, ua)',
          'verifyChain(draft.from', 'verifyChain(draft.to',
          'chunk.total == null || found.size == chunk.total',
          'origin.any { it.name == name && it.fid != id }',
          'destination.any { it.name == name && it.fid != id }',
          '!atOrigin && atTarget && !conflict',
          'QuarkMoveGate.active = true',
          '"state", "MEDIA_PUBLISHED_VERIFIED"',
          'QuarkMoveGate.monitor',
          'QuarkMoveGate.active = false']:
    assert s in core, s
from zipfile import ZipFile
import json
with ZipFile(r.parent/'plugins/drives/Quark.rxp') as z:
    m=json.loads(z.read("manifest.json"))["mutations"]
assert m["moveAction"]==1 and m["fields"]["ids"]=="filelist" and m["endpoints"]["move"].endswith("/file/move")
assert 'val writer = DriveMutationHost.session()' in transport and 'writer.move(fid,destination,cookie,ua)' in transport and 'writer.observe(DrivePollPurpose.MOVE, task, cookie, ua)' in transport
host=(r/'app/src/main/java/com/rexmee/app/core/DriveMutationHost.kt').read_text()
assert 'requestMethod = "POST"' in host and 'instanceFollowRedirects = false' in host
assert 'requestMethod = "POST"' not in core and 'QuarkFileMove.moveAndWait(' not in core
assert 'store.publicationRules(requireNotNull(organizer.packageEvidence))' in provider
assert 'draft.organizerPackageHash == rules.packageHash' in provider
assert 'dispatcher.isCurrent(organizer) && dispatcher.isCurrent(driver)' in provider
assert 'providerKey = "drives:quark"' in provider and 'HostPermission.DRIVE_FILE_MOVE' in provider
assert 'MediaOrganizerRules.OFFICIAL_PUBLISHER' in (r/'app/src/main/java/com/rexmee/app/storage/ExtensionPackageStore.kt').read_text()
assert 'packageHash' in rules and 'organize.library.publish' in rules
assert core.index('if (!authorizationIsCurrent())') < core.index('QuarkMoveGate.active = true')
assert rules.index('QuarkLibraryPublisher.reserveMove(') < rules.index('QuarkFileMove.moveAndWait(')
for s in ['/file/delete', '/file/rename', '/file/copy',
          'requestMethod = "DELETE"', 'removeSessionCookies', 'removeAllCookies', 'saveBatch(']:
    assert s not in core and s not in transport, s
for s in ['approved.isChecked', 'setPositiveButton("确认真实上架")',
          'mediaOrganizer.execute(activity.applicationContext',
          'currentDraft()',
          'mediaOrganizer.targetFilter(kind)', 'if (currentDraft() != draft)',
          'draft, cookie, ua)']:
    assert s in panel, s
assert 'onScan: (DualScanResult) -> Unit' in scanner
assert 'onLibraryFileTap: (ScannedCloudItem) -> Unit' in scanner
assert 'onScan(snapshot)' in scanner and 'onLibraryFileTap(item)' in scanner
workbench=(r/'app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt').read_text()
assert 'LibraryPublishPanel(' not in workbench
assert 'mediaOrganizer.work(file,action' in workbench and 'dispatchSelection(listOf(file),WorkTransfer.Action.PUBLISH)' in workbench
assert 'session.execute(ctx,approved, { event ->' in workbench and 'workbench = OrganizeWorkbenchPanel(this, palette,' in main
assert 'QuarkLibraryPublisher.hasPending(ctx)' not in probe and 'QuarkMoveGate.monitor' in probe
# Version checks must survive subsequent nonbreaking releases.
import re
version_match = re.search(r'versionCode\s*=\s*(\d+)', build)
assert version_match and int(version_match.group(1)) >= 82
assert 'versionName = "' in build
assert 'python3 tests/check-library-publish.py' in workflow
print('PASS M6-17: audited single-file Library publication; no delete/rename/copy')
