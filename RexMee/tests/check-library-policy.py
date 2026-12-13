#!/usr/bin/env python3
"""M6-19: persistent care/restriction policy + business-level fail-closed Move gate."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
core=(r/'app/src/main/java/com/rexmee/app/core/LibraryResourcePolicy.kt').read_text()
panel=(r/'app/src/main/java/com/rexmee/app/ui/LibraryCarePanel.kt').read_text()
pub=(r/'app/src/main/java/com/rexmee/app/core/QuarkLibraryPublisher.kt').read_text()
pubui=(r/'app/src/main/java/com/rexmee/app/ui/LibraryPublishPanel.kt').read_text()
main=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
build=(r/'app/build.gradle.kts').read_text()
workflow=(r.parent/'.github/workflows/build.yml').read_text()
spec=(r.parent/'docs/architecture/LIBRARY_MEDIA_LIFECYCLE.md').read_text()
for s in ['enum class LibraryCareState { NORMAL, PROTECTED, RESTRICTED }',
          'PREF = "rexmee_library_resource_policy_v1"',
          'val returned = returnHistory(ctx, fid, name)',
          '"LIBRARY_RETURNED_VERIFIED"', '"rexmee_quark_publication_v1"',
          'LibraryCareState.RESTRICTED', 'LibraryCareState.PROTECTED',
          'fun requirePublishable(', 'fun canPublish(', 'fun change(',
          'QuarkDualLibraryScanner.scanPaths(',
          'fresh.complete && fresh.rootFid == snapshot.library.rootFid',
          'it.fid == file.fid && it.name == file.name',
          'it.path == file.path && !it.folder',
          'synchronized(QuarkMoveGate.monitor)',
          '!QuarkMoveGate.active', '!QuarkLibraryPublisher.hasPending(ctx)',
          '!QuarkMediaReturner.hasPending(ctx)', '!QuarkMoveProbe.hasPending(ctx)',
          'explicitlyClearRestriction', 'val next = JSONArray()',
          'MAX_HISTORY = 120', 'putString(POLICY + file.fid',
          'putString(HISTORY, next.toString())', '.commit()',
          'j.optString("fid") != fid', 'j.optString("name") != name']:
    assert s in core, s
recipe=(r/'app/src/main/java/com/rexmee/app/core/extensions/MediaOrganizerRules.kt').read_text()
assert 'LibraryResourcePolicy.requirePublishable(ctx, draft.source)' in recipe
assert recipe.count('checkPublication(ctx, draft)') == 2
assert recipe.index('checkPublication(ctx, draft)') < recipe.index('QuarkLibraryPublisher.inspect(')
assert 'QuarkLibraryPublisher.reserveMove(ctx, draft, authorizationIsCurrent) {\n            checkPublication(ctx, draft)' in recipe
assert pub.index('checkPublication()') < pub.index('putString(PENDING')
assert 'LibraryResourcePolicy.canPublish(activity.applicationContext, a)' in pubui
assert 'fun refreshLibraryPolicy()' in pubui
workbench=(r/'app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt').read_text()
assert 'LibraryCarePanel(activity, ui, colors,' in workbench
assert 'care.acceptScan(newResult)' in workbench and 'care.selectSource(it)' in workbench
assert 'care.dispose()' in workbench and 'workbench = OrganizeWorkbenchPanel(this, palette,' in main
assert 'LibraryResourcePolicy.publicationBlockReason(activity.applicationContext, file)' in pubui
assert 'fun publicationBlockReason(' in core
assert 'catch (error: LibraryCareBlocked)' in core and 'error.detail' in core
assert 'setPositiveButton("确认解除限制")' in panel
assert 'LibraryResourcePolicy.change(activity.applicationContext' in panel
for forbidden in ['/file/delete', '/file/rename', '/file/copy',
                  'requestMethod = "POST"', 'requestMethod = "DELETE"',
                  'saveBatch(', 'removeAllCookies', 'removeSessionCookies']:
    assert forbidden not in core and forbidden not in panel, forbidden
# Version checks must survive subsequent nonbreaking releases.
import re
version_match = re.search(r'versionCode\s*=\s*(\d+)', build)
assert version_match and int(version_match.group(1)) >= 82
assert 'versionName = "' in build
assert 'python3 tests/check-library-policy.py' in workflow
assert '## 16. 0.6.45' in spec
print('PASS M6-19: persistent policies, dual-boundary publication gate, audit, no deletes')
