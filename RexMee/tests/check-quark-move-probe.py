#!/usr/bin/env python3
"""M6-16: Quark file move is fenced to explicitly named tiny test files."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
src=(root/'app/src/main/java/com/rexmee/app/core/QuarkMoveProbe.kt').read_text()
ui=(root/'app/src/main/java/com/rexmee/app/ui/QuarkMoveProbePanel.kt').read_text()
main=(root/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
build=(root/'app/build.gradle.kts').read_text()
wf=(root.parent/'.github/workflows/build.yml').read_text()
for must in ('RexMee-Move-Test', 'RexMee-move-test-', 'MAX_FILE_BYTES',
             'item.name.endsWith(".txt")', '!item.isDirectory',
             'it.isDirectory && it.name == name',
             'QuarkDriveBrowser.listFolder(fid, page, cookie, ua)',
             'requestMethod = "POST"', '/1/clouddrive/file/move?',
             '"action_type", 1', '"to_pdir_fid", targetId',
             '"filelist", JSONArray().put(fid)', '"exclude_fids", JSONArray()',
             'instanceFollowRedirects = false',
             'target.none { it.fid == id || it.name == name }',
             'target.count { it.fid == id && it.name == name } == 1',
             'source.none { it.fid == id || it.name == name }',
             'putString(PENDING', '.commit()', 'hasPending(ctx)',
             'if (posting || hasPending(ctx) || QuarkMoveGate.active', 'fun reconcile(',
             'if (checked.confirmed) record(ctx).edit().remove(PENDING).commit()'):
    assert must in src, must
for forbidden in ('/file/delete', '/file/rename', '/file/copy',
                  'requestMethod = "DELETE"', 'removeAllCookies',
                  'removeSessionCookies', 'getCookie("https://pan.quark.cn")'):
    assert forbidden not in src and forbidden not in ui, forbidden
assert 'QuarkMoveProbe.inspect(cookie, ua)' in ui
assert 'QuarkMoveProbe.execute(activity.applicationContext' in ui
assert 'QuarkMoveProbe.reconcile(activity.applicationContext' in ui
assert 'setPositiveButton("确认移动测试")' in ui
assert 'QuarkMoveProbe.hasPending(activity.applicationContext)' in (root/'app/src/main/java/com/rexmee/app/ui/LibraryPublishPanel.kt').read_text()
assert 'workbench = OrganizeWorkbenchPanel(this, palette, onPageChanged = { area ->' in main
assert 'QuarkMoveProbePanel(this, ui, palette)' not in main
assert 'fun showOrganize()' in main
# Version checks must survive subsequent nonbreaking releases.
import re
version_match = re.search(r'versionCode\s*=\s*(\d+)', build)
assert version_match and int(version_match.group(1)) >= 82
assert 'versionName = "0.6.' in build
assert 'python3 tests/check-quark-move-probe.py' in wf
print("PASS M6-16: isolated test-only Move, exact FID readback, persistent no-retry guard")
