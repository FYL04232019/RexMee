#!/usr/bin/env python3
"""M6-92: safely report OSS HTTP error; no blind POST retry; supervised stage-1 recovery."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
p=r/"app/src/main/java/com/rexmee/app"
src=(p/"core/QuarkScrapeAssetUploader.kt").read_text()
src += (p/"core/DriveUploadHost.kt").read_text()
ui=(p/"ui/OrganizeWorkbenchPanel.kt").read_text()
gradle=(r/"app/build.gradle.kts").read_text()
tests=(r/"app/src/test/java/com/rexmee/app/core/MediaM692Test.kt").read_text()
assert "internal fun safeOssErrorCode(raw: String): String" in src
assert "raw.take(4096)" in src
assert "val text = conn.errorStream?.use" in src
assert "safeOssErrorCode(text)" in src
assert "throw OssRejected(response, code)" in src
assert 'record.put("lastFailureKind", "oss_http_rejected")' in src
assert '.put("lastHttpStatus", e.httpStatus)' in src
assert '.put("lastOssCode", e.ossCode)' in src
assert 'RexMeeDiagnostics.record("scrape-upload", "oss-http-rejected"' in src
assert 'prefs(ctx).edit().putString(PENDING, record.toString()).commit()' not in src
assert "private fun trustedOssHost(host: String, bucket: String)" in src
assert '(values["host"] ?: "") as String' in src
assert 'if (supplied.isNotEmpty())' in src
assert 'values["destination"] = storageHost(values, values.getValue("bucket") as String)' in src
assert 'RexMeeDiagnostics.record("scrape-upload", "oss-endpoint"' in src
assert 'private fun manuallyReviewable(record: JSONObject): Boolean' not in src
assert 'if (legacySafe(record)) return true' not in src
assert 'stage != "pre_accepted"' not in src
assert 'elapsed < 10L * 60 * 1000' not in src
assert "fun hasManuallyReviewable(ctx: Context): Boolean" not in src
assert 'QuarkScrapeAssetUploader.hasManuallyReviewable(ctx)' not in ui
assert 'setNeutralButton("人工审核记录")' not in ui
assert 'setPositiveButton("确认放弃记录")' not in ui
assert 'QuarkScrapeAssetUploader.abandonLegacyAfterReview(' not in ui
assert 'val first = legacyMissingInCompleteGet(record, cookie, agent)' not in src
assert 'val second = legacyMissingInCompleteGet(record, cookie, agent)' not in src
assert 'check(names.isEmpty())' not in src
assert '.putString(auditKey, audit.toString())' not in src
assert '.remove(PENDING).commit()' not in src
body=src.split("private fun verify(",1)[1].split("fun uploadApproved(",1)[0]
assert all(x not in body for x in ['quark("upload/pre"', 'quark("upload/finish"', 'oss(', 'QuarkScrapeAssetUploader.uploadApproved('])
assert 'SignatureDoesNotMatch' in tests and 'InvalidDigest' in tests and 'unreported' in tests
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert "variant.enable = false" in gradle
print("PASS M6-92: sanitized OSS status/error, bounded host trust, manual cooled-pending review")
