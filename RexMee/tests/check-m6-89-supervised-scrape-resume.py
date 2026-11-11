#!/usr/bin/env python3
"""M6-89: stage-less legacy journal recovery and no-reorganize scrape resume."""
from pathlib import Path
p=Path(__file__).resolve().parents[1]
src=p/"app/src/main/java/com/rexmee/app"
u=(src/"core/QuarkScrapeAssetUploader.kt").read_text()
r=(src/"core/MediaScrapeRecovery.kt").read_text()
ui=(src/"ui/OrganizeWorkbenchPanel.kt").read_text()
scrape=(src/"core/MediaScrapeExecution.kt").read_text()
build=(p/"app/build.gradle.kts").read_text()
assert "fun hasLegacyStageUnknown(ctx: Context)" in u
assert "private fun legacySafe(record: JSONObject)" in u
assert "return stage.isBlank()" in u
assert "fun inspectLegacyRelease(" in u
assert "fun abandonLegacyAfterReview(" in u
assert "val first = legacyMissingInCompleteGet(record, cookie, agent)" in u
assert "val second = legacyMissingInCompleteGet(record, cookie, agent)" in u
assert u.count("Thread.sleep(1000)") >= 2
assert "media.rootFid == record.getString(\"root\")" in u
assert "folder.path + \"/\" + targetName" in u
assert "check(names.isEmpty())" in u
assert "pendingFingerprint(raw) != fingerprint" in u
assert ".putString(auditKey, audit.toString())" in u
assert ".remove(PENDING).commit()" in u
assert "QuarkMoveGate.active = true" in u
body=u.split("fun abandonLegacyAfterReview(",1)[1].split("fun reconcile(",1)[0]
assert all(x not in body for x in ['quark("upload/pre"', 'quark("upload/finish"', 'oss(', 'QuarkScrapeAssetUploader.upload('])
assert 'if (!f.delete()) return' in (src/"core/RexMeeDiagnostics.kt").read_text()
assert "MediaScrapeRecovery.preview(ctx, file," in ui
assert "MediaScrapeRecovery.execute(ctx, review," in ui
assert "QuarkScrapeAssetUploader.inspectLegacyRelease(ctx, cookie, agent)" in ui
assert "QuarkScrapeAssetUploader.abandonLegacyAfterReview(" in ui
assert "setPositiveButton(\"确认放弃记录\")" in ui
assert "setPositiveButton(\"确认补全/洗版\")" in ui
assert "if (result.verified) invalidateAfterCloudAction()" in ui
assert "QuarkScrapeAssetUploader.hasPending(ctx)" in r
assert "val (movie, folder) = currentMovie(area, chosen)" in r
assert "MediaDirectoryRules.movieWorkFolder(folder.path)" in r
assert "MediaDirectoryRules.movieVideoMatchesFolder(movie.name, folder.name)" in r
assert "details.id == id" in r
assert "MovieBinding" not in r or "MediaMovieBindingStore(ctx).read(movie)" in r
assert "MediaScrapeExecution.complete(ctx, approved.item" in r
assert "QuarkMediaMaintainer.executeMovie" not in r
assert "QuarkMediaMaintainer.executeCompanion" not in r
assert "QuarkScrapeAssetUploader.upload(ctx, media, folder, target" in scrape
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", build).group(1)) >= 173 and __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', build)
assert "variant.enable = false" in build and "Intentionally NO signingConfig" in build
print("PASS M6-89: legacy GET-only release review, atomic audit, sidecar-only manual resume, fixed release")
