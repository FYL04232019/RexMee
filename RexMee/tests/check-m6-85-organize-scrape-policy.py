#!/usr/bin/env python3
"""M6-85 policy: matching and naming cannot be vetoed by sidecars or missing metadata."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
p=r/"app/src/main/java/com/rexmee/app"
read=lambda x:(p/x).read_text()
auto=read("core/MediaAutoOrganize.kt")
recipe=read("core/extensions/TransferMovieRecognitionRules.kt")
name=read("core/extensions/MovieNamingRuleEngine.kt")
q=read("core/MediaAutoMovieQuery.kt")
work=read("core/QuarkMediaMaintainer.kt")
ui=read("ui/OrganizeWorkbenchPanel.kt")
sidecars=read("core/MediaSidecarPlanner.kt")
scrape=read("core/TmdbMovieScraper.kt")
runner=read("core/MediaScrapeExecution.kt")
upload=read("core/QuarkScrapeAssetUploader.kt")
assert "ranking.ordered(byId.values,hints)" in recipe
assert "reviews=listOf(MediaAutoReview(file,hints," in recipe
assert "filenameAnalysis(file.name)?.let(ranking::fromPlugin)" in recipe
assert "MediaOrganizeFallback" not in auto
assert "private const val MAX_MOVIES" not in auto
assert "if (!companions.safeForSingleVideoWrite)" not in auto
assert "MediaCompanionInspector.inspect(media, file)" not in auto
assert "MovieBindingStore" not in auto
assert "if (hints == null)" not in auto
assert "previewLegacy(" not in auto
assert "name in" not in recipe
assert 'require(policy.has("orderedFields"))' in name
assert 'preserveTokens' not in name and 'yearToken.find' not in name
assert 'mapOf("title" to title, "year" to year.toString(), "id" to tmdbId.toString())' in name
assert "require(!parts.containsMatchIn" not in name
assert "require(!editions.containsMatchIn" not in name
assert "require(ids.all" not in name
assert "MediaMovieBindingStore" not in work
transfer=read("core/extensions/WorkTransfer.kt")
session=read("core/extensions/WorkSession.kt")
assert "require(occupied.put(name.lowercase(), file) == null)" in transfer
assert "if (hasPending(ctx) || otherPending(ctx))" not in work
assert "fun executeCompanion(" not in work
assert "fun prepareCompanion(" not in work
assert "item.companions.none { picked -> picked.source == it.source }" in session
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
