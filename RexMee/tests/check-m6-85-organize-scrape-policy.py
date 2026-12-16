#!/usr/bin/env python3
"""M6-85 policy: matching and naming cannot be vetoed by sidecars or missing metadata."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
p=r/"app/src/main/java/com/rexmee/app"
read=lambda x:(p/x).read_text()
auto=read("core/MediaAutoOrganize.kt")
name=read("core/extensions/MovieNamingRuleEngine.kt")
q=read("core/MediaAutoMovieQuery.kt")
work=read("core/QuarkMediaMaintainer.kt")
ui=read("ui/OrganizeWorkbenchPanel.kt")
sidecars=read("core/MediaSidecarPlanner.kt")
scrape=read("core/TmdbMovieScraper.kt")
runner=read("core/MediaScrapeExecution.kt")
upload=read("core/QuarkScrapeAssetUploader.kt")
assert "MediaAutoMovieQuery.rank(byId.values, hints)" in auto
assert "reviews.add(MediaAutoReview(file, hints," in auto
assert "filenameAnalysis(file.name)?.let(MediaAutoMovieQuery::fromPlugin)" in auto
assert "MediaOrganizeFallback" not in auto
assert "private const val MAX_MOVIES" not in auto
assert "if (!companions.safeForSingleVideoWrite)" not in auto
assert "MediaCompanionInspector.inspect(media, file)" not in auto
assert "bindings.replaceAfterReview" in auto
assert "if (hints == null)" not in auto
assert "name in" not in auto.split("fun preview(",1)[1].split("fun run(",1)[0]
assert 'require(policy.has("orderedFields"))' in name
assert 'preserveTokens' not in name and 'yearToken.find' not in name
assert 'mapOf("title" to title, "year" to year.toString(), "id" to tmdbId.toString())' in name
assert "require(!parts.containsMatchIn" not in name
assert "require(!editions.containsMatchIn" not in name
assert "require(ids.all" not in name
assert "MediaMovieBindingStore(ctx).read(file)" in work
assert "need(!conflictAtWork && !newNameConflict" in work
assert "if (hasPending(ctx) || otherPending(ctx))" not in work
assert "fun executeCompanion(" in work
assert "fun prepareCompanion(" in work
assert "fun addCompanionChoices" in ui
assert "showScrapeReview(preview.copy(items = approvedItems), token," in ui
assert "MetadataCapabilityHost.movieDetail(" in ui
assert "fun candidates(" in sidecars
assert "fun movieNfo(" in scrape and "uniqueid type=" in scrape
assert "QuarkScrapeAssetUploader.upload(" in runner
assert "QuarkScrapeAssetUploader.reconcile(" not in ui
assert "putString(PENDING, record.toString()).commit()" not in upload
assert "val result = verify(ctx, record, cookie, agent)" in upload
assert "applicationId = \"com.rexmee.app\"" in (r/"app/build.gradle.kts").read_text()
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", (r/"app/build.gradle.kts").read_text()).group(1)) >= 173
print("PASS M6-85: matching intact, no business sidecar veto, plugin search hints, reviewed groups and scrape recovery")
