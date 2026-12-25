#!/usr/bin/env python3
"""M6-22: isolated one-shot Create Folder / Rename test and read-only movie plan."""
from pathlib import Path
from retired_source import historical
r = Path(__file__).resolve().parents[1]
base = r / "app/src/main/java/com/rexmee/app"
probe = (base / "core/QuarkOrganizeProbe.kt").read_text()
panel = (base / "ui/QuarkOrganizeProbePanel.kt").read_text()
naming = historical("core/MediaOrganizePlan.kt")
publish = historical("ui/LibraryPublishPanel.kt")
pubcore = historical("core/QuarkLibraryPublisher.kt")
returner = historical("core/QuarkMediaReturner.kt")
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
    'MAX_SIZE = 1_048_576L',
    '/1/clouddrive/file?pr=ucpro&fr=pc',
    '/1/clouddrive/file/rename?pr=ucpro&fr=pc',
    'requestMethod = "POST"', 'sendOnce(url, body, cookie, ua)',
    'synchronized(QuarkMoveGate.monitor)',
    'fun inspect(', 'verify(ctx, json, cookie, ua)',
    'file.sizeBytes', 'it.fid == fid', 'env.items.none { it.name == old }',
    'QuarkMoveGate.active = true', 'QuarkMoveGate.active = false',
]:
    assert token in probe, token
for token in ['"确认创建测试目录"', '"确认测试 Rename"',
              'QuarkOrganizeProbe.createTestFolder', 'QuarkOrganizeProbe.renameTestFile',
              'if (disposed || busy) return']:
    assert token in panel, token
for text in (probe, panel, naming):
    for forbidden in ['/file/delete', '/file/copy', '/file/move',
                      'requestMethod = "DELETE"', 'saveBatch(']:
        assert forbidden not in text, forbidden
assert 'QuarkMovieOrganizer.prepare(' in publish
assert 'LibraryMovieBindingStore(activity.applicationContext).read(file)' in publish
assert 'prep.plan.suggestedFolder' in publish
assert 'MediaScrapeNaming.propose(' in naming
assert 'tmdbId: Int' in naming
assert 'MediaOrganizePlan.englishTitle(it, file)' in publish
assert 'source.name != finalName' in naming
assert 'parentFid == existing.fid' in naming
for old in (pubcore, returner, moveprobe, policy):
    assert 'QuarkOrganizeProbe.hasPending(ctx)' not in old
assert 'QuarkOrganizeProbe.hasPending(activity.applicationContext)' not in publish
assert 'workbench = OrganizeWorkbenchPanel(this, palette,' in main
assert "QuarkOrganizeProbePanel(this, ui, palette)" not in main
assert 'fun showOrganize()' in main
import re
m = re.search(r'versionCode\s*=\s*(\d+)', gradle)
assert m and int(m.group(1)) >= 85
assert 'versionName = "' in gradle
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'python3 tests/check-organize-probe.py' in wf
print("PASS M6-22: test allowlist, one-shot writes, recovery, Move interlocks, read-only plan")
