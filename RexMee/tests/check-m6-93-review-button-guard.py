#!/usr/bin/env python3
"""M6-93: prevent the visible pre_accepted manual-review button from silently doing nothing."""
from pathlib import Path
p=Path(__file__).resolve().parents[1]
ui=(p/"app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt").read_text()
u=(p/"app/src/main/java/com/rexmee/app/core/QuarkScrapeAssetUploader.kt").read_text()
g=(p/"app/build.gradle.kts").read_text()
dialog=ui.split("private fun recoverScrapeUpload()",1)[1].split("private fun inspectAbandonLegacyUpload()",1)[0]
inspect=ui.split("private fun inspectAbandonLegacyUpload()",1)[1].split("private fun approveAbandonLegacyUpload(",1)[0]
assert 'QuarkScrapeAssetUploader.hasManuallyReviewable(ctx)' in dialog
assert 'setNeutralButton("人工审核记录")' in dialog
assert 'QuarkScrapeAssetUploader.hasManuallyReviewable(activity.applicationContext)' in inspect
assert 'QuarkScrapeAssetUploader.hasLegacyStageUnknown' not in inspect
assert 'setTitle("审核条件未满足")' in inspect
assert "QuarkScrapeAssetUploader.inspectLegacyRelease(ctx, cookie, agent)" in inspect
assert 'setPositiveButton("确认放弃记录")' in inspect
assert 'if (!manuallyReviewable(record)) return LegacyReleaseReview(false' in u
assert 'stage != "pre_accepted"' in u
assert 'elapsed < 10L * 60 * 1000' in u
assert 'fun abandonLegacyAfterReview(' in u
assert 'if (!manuallyReviewable(record) || pendingFingerprint(raw) != fingerprint)' in u
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", g).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', g)
assert 'variant.enable = false' in g
print("PASS M6-93: pre_accepted visible action invokes same eligibility path, never silent no-op")
