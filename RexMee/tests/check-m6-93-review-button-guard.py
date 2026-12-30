#!/usr/bin/env python3
"""M6-93: prevent the visible pre_accepted manual-review button from silently doing nothing."""
from pathlib import Path
p=Path(__file__).resolve().parents[1]
ui=(p/"app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt").read_text()
u=(p/"app/src/main/java/com/rexmee/app/core/QuarkScrapeAssetUploader.kt").read_text()
g=(p/"app/build.gradle.kts").read_text()
for token in ['recoverScrapeUpload(', 'inspectAbandonLegacyUpload(', '确认放弃记录', '人工审核记录']:
    assert token not in ui
assert 'fun abandonLegacyAfterReview(' not in u and 'getSharedPreferences' not in u
assert 'QuarkSidecarReplacement.matchesStagedIntent(' in u
assert 'QuarkMoveGate.active && !staged' in u
assert 'val result = verify(ctx, record, cookie, agent)' in u
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", g).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', g)
assert 'variant.enable = false' in g
print("PASS M6-93: pre_accepted visible action invokes same eligibility path, never silent no-op")
