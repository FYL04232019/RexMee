#!/usr/bin/env python3
"""M6-89: stage-less legacy journal recovery and no-reorganize scrape resume."""
from pathlib import Path
p=Path(__file__).resolve().parents[1]
src=p/"app/src/main/java/com/rexmee/app"
u=(src/"core/QuarkScrapeAssetUploader.kt").read_text()
r=(src/"core/MediaScrapeRecovery.kt").read_text()
provider=(src/"core/plugins/MediaOrganizerProvider.kt").read_text()
recipe=(src/"core/extensions/ScrapePlanRules.kt").read_text()
ui=(src/"ui/OrganizeWorkbenchPanel.kt").read_text()
scrape=(src/"core/MediaScrapeExecution.kt").read_text()
build=(p/"app/build.gradle.kts").read_text()
assert 'fun inspectLegacyRelease(' not in u
assert 'fun abandonLegacyAfterReview(' not in u
assert 'getSharedPreferences' not in u
assert 'verify(ctx, record, cookie, agent)' in u
assert "media.rootFid == record.getString(\"root\")" in u
assert 'folder.path + "/" + name' in u
assert 'fresh.listedFolder(folder.path) != folder' in u
assert 'if (!staged) synchronized(QuarkMoveGate.monitor)' in u
assert "QuarkMoveGate.active = true" in u
body=u.split("private fun verify(",1)[1].split("fun uploadApproved(",1)[0]
assert all(x not in body for x in ['quark("upload/pre"', 'quark("upload/finish"', 'oss(', 'QuarkScrapeAssetUploader.uploadApproved('])
assert 'if (!f.delete()) return' in (src/"core/RexMeeDiagnostics.kt").read_text()
assert "mediaOrganizer.previewScrape(ctx, file," in ui
assert "mediaOrganizer.executeScrape(ctx, review," in ui
assert "QuarkScrapeAssetUploader.inspectLegacyRelease(ctx, cookie, agent)" not in ui
assert "QuarkScrapeAssetUploader.abandonLegacyAfterReview(" not in ui
assert "setPositiveButton(\"确认放弃记录\")" not in ui
assert "setPositiveButton(\"确认补全/洗版\")" in ui
assert 'MediaScrapeRecovery.execute(approved' in provider
assert "QuarkScrapeAssetUploader.hasPending(ctx)" not in r
assert "rules.identify(area,file)" in provider
assert "folder.path.substringBeforeLast('/') == root" in recipe
assert "business.ownership.movieVideoMatchesFolder(movie.name, folder.name)" in recipe
assert "details.id == subject.tmdbId" in provider
assert "MovieBinding" not in r or "MediaMovieBindingStore(ctx).read(movie)" in r
assert "MediaScrapeExecution.complete(" not in r and "checkSnapshot(area, expected)" in r
assert "QuarkMediaMaintainer.executeMovie" not in r
assert "QuarkMediaMaintainer.executeCompanion" not in r
assert "QuarkScrapeAssetUploader.uploadApproved(ctx,area,folder,target" in scrape
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", build).group(1)) >= 173 and __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', build)
assert "variant.enable = false" in build and "Intentionally NO signingConfig" in build
print("PASS M6-89: legacy GET-only release review, atomic audit, sidecar-only manual resume, fixed release")
