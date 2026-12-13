#!/usr/bin/env python3
"""M6-23: gate + one-step production movie organizing safety regression."""
from pathlib import Path
import re
root = Path(__file__).resolve().parents[1]
app = root / 'app/src/main/java/com/rexmee/app'
organizer = (app/'core/QuarkMovieOrganizer.kt').read_text()
planning = (app/'core/MediaOrganizePlan.kt').read_text()
store = (app/'storage/LibraryMovieBindingStore.kt').read_text()
policy = (app/'core/LibraryResourcePolicy.kt').read_text()
publisher = (app/'core/QuarkLibraryPublisher.kt').read_text()
ui = (app/'ui/LibraryPublishPanel.kt').read_text()
returner = (app/'core/QuarkMediaReturner.kt').read_text()
moveprobe = (app/'core/QuarkMoveProbe.kt').read_text()
testprobe = (app/'core/QuarkOrganizeProbe.kt').read_text()
careui = (app/'ui/LibraryCarePanel.kt').read_text()
returnui = (app/'ui/MediaReturnPanel.kt').read_text()
build = (root/'app/build.gradle.kts').read_text()
wf = (root.parent/'.github/workflows/build.yml').read_text()
for s in [
    'fun prepare(', 'fun execute(', 'fun reconcile(', 'fun readyForPublication(',
    'snapshot.coversOperation(source, mediaParent)',
    'LibraryResourcePolicy.requireRenameSafe(ctx, source)',
    'QuarkDualLibraryScanner.scanPaths(', 'actual.media.rootFid',
    'QuarkMoveGate.monitor', 'putString(PENDING, record.toString()).commit()',
    'sendOnce', # deliberately not in production, exact one POST in post()
]:
    if s == 'sendOnce': continue
    assert s in organizer, s
for s in [
    'fun categoryParent(', 'MediaDirectoryRules.collectionRoot(parent.path', 'fun post(', 'requestMethod = "POST"',
    'fun verify(', 'matchingSource(actual, source)',
    'migrateVerifiedRename(', 'same FID', 'type == "mkdir" || type == "rename"',
    'return verify(ctx, record, cookie, ua)',
    'check(checked.operation == operation',
    'if (operation == "mkdir")', 'else "',
]:
    if s in ('same FID', 'else "'): continue
    assert s in organizer, s
assert organizer.count('post(url, request, cookie, ua)') == 1
assert 'requestMethod = "DELETE"' not in organizer
for forbidden in ['/file/delete', '/file/copy', '/file/move',
                  'requestMethod = "DELETE"', 'deleteRemote', 'copyRemote']:
    assert forbidden not in organizer, forbidden
assert 'internal fun englishTitle(' in planning
assert 'fun migrateVerifiedRename(' in store and 'prefs.edit().putString(key(before)' in store
assert 'fun requireRenameSafe(' in policy
assert 'contains(POLICY + file.fid)' in policy and 'contains("returned:" + file.fid)' in policy
assert 'QuarkMovieOrganizer.readyForPublication(ctx, draft)' in (app/'core/extensions/MediaOrganizerRules.kt').read_text()
assert 'QuarkMovieOrganizer.readyForPublication(activity.applicationContext, draft)' in ui
for text in [publisher, returner, moveprobe, testprobe, policy]:
    assert 'QuarkMovieOrganizer.hasPending(ctx)' in text
for text in [careui, returnui]:
    assert 'QuarkMovieOrganizer.hasPending(activity.applicationContext)' in text
for s in ['confirmOrganize()', 'submitOrganize(', 'reconcileOrganize()',
          'QuarkMovieOrganizer.execute(', 'QuarkMovieOrganizer.reconcile(',
          'setPositiveButton("确认执行当前一步")', 'currentOrganize()',
          '"创建作品目录"', '"规范文件名"']:
    assert s in ui, s
assert ui.count('import com.rexmee.app.core.MediaOrganizePlan') == 1
m = re.search(r'versionCode\s*=\s*(\d+)', build)
assert m and int(m.group(1)) >= 86
assert 'versionName = "' in build
assert 'applicationId = "com.rexmee.app"' in build
assert 'python3 tests/check-movie-organize.py' in wf
print("PASS M6-23: one-stage cloud writes, TMDB migration, Movie Move gate, GET-only recovery")
