#!/usr/bin/env python3
"""M6-22: isolated one-shot Create Folder / Rename test and read-only movie plan."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
base = r / "app/src/main/java/com/rexmee/app"
probe = (base / "core/QuarkOrganizeProbe.kt").read_text()
panel = (base / "ui/QuarkOrganizeProbePanel.kt").read_text()
naming = (base / "core/MediaOrganizePlan.kt").read_text()
publish = (base / "ui/LibraryPublishPanel.kt").read_text()
pubcore = (base / "core/QuarkLibraryPublisher.kt").read_text()
returner = (base / "core/QuarkMediaReturner.kt").read_text()
moveprobe = (base / "core/QuarkMoveProbe.kt").read_text()
policy = (base / "core/LibraryResourcePolicy.kt").read_text()
main = (base / "ui/MainActivity.kt").read_text()
gradle = (r / "app/build.gradle.kts").read_text()
wf = (r.parent / ".github/workflows/build.yml").read_text()
for token in [
    'const val TEST_PARENT = "RexMee-Organize-Test"',
    'const val TEST_CHILD = "RexMee-Organize-Probe"',
    'const val ORIGINAL = "RexMee-organize-test-original.txt"',
    'const val RENAMED = "RexMee-organize-test-renamed.txt"',
    'MAX_SIZE = 1_048_576L', '"pending"', 'hasPending(ctx)',
    '/1/clouddrive/file?pr=ucpro&fr=pc',
    '/1/clouddrive/file/rename?pr=ucpro&fr=pc',
    'requestMethod = "POST"', 'sendOnce(url, body, cookie, ua)',
    'synchronized(QuarkMoveGate.monitor)',
    'putString(PENDING, json).commit()', 'fun reconcile(', 'fun inspect(',
    'file.sizeBytes', 'it.fid == fid', 'env.items.none { it.name == old }',
    'QuarkMoveGate.active = true', 'QuarkMoveGate.active = false',
]:
    assert token in probe, token
for token in ['"确认创建测试目录"', '"确认测试 Rename"',
              'QuarkOrganizeProbe.createTestFolder', 'QuarkOrganizeProbe.renameTestFile',
              'QuarkOrganizeProbe.reconcile']:
    assert token in panel, token
for text in (probe, panel, naming):
    for forbidden in ['/file/delete', '/file/copy', '/file/move',
                      'requestMethod = "DELETE"', 'saveBatch(']:
        assert forbidden not in text, forbidden
assert 'MediaOrganizePlan.preview(' in publish
assert 'LibraryMovieBindingStore(activity.applicationContext).read(it)' in publish
assert 'moviePlan.suggestedFolder' in publish
assert 'MediaScrapeNaming.propose(' in naming
assert 'tmdbId: Int' in naming
assert 'MediaOrganizePlan.englishTitle(match, s)' in publish
assert 'source.name != finalName' in naming
assert 'parentFid == existing.fid' in naming
for old in (pubcore, returner, moveprobe, policy):
    assert 'QuarkOrganizeProbe.hasPending(ctx)' in old
assert 'QuarkOrganizeProbe.hasPending(activity.applicationContext)' in publish
assert 'workbench = OrganizeWorkbenchPanel(this, palette, onPageChanged = { area ->' in main
assert "QuarkOrganizeProbePanel(this, ui, palette)" not in main
assert 'fun showOrganize()' in main
import re
m = re.search(r'versionCode\s*=\s*(\d+)', gradle)
assert m and int(m.group(1)) >= 85
assert 'versionName = "0.6.' in gradle
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'python3 tests/check-organize-probe.py' in wf
print("PASS M6-22: test allowlist, one-shot writes, recovery, Move interlocks, read-only plan")
