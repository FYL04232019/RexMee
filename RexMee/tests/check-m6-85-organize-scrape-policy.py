#!/usr/bin/env python3
"""M6-85 policy: matching and naming cannot be vetoed by sidecars or missing metadata."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
p=r/"app/src/main/java/com/rexmee/app"
read=lambda x:(p/x).read_text()
auto=read("core/MediaAutoOrganize.kt")
recipe=read("core/extensions/TransferMovieRecognitionRules.kt")
assert "requests.review(" in recipe
recipe += read("core/extensions/WorkRecognition.kt")
name=read("core/extensions/MovieNamingRuleEngine.kt")
q=read("core/MediaAutoMovieQuery.kt")
work=read("core/QuarkMediaMaintainer.kt")
ui=read("ui/OrganizeWorkbenchPanel.kt")
sidecars=read("core/MediaSidecarPlanner.kt")
scrape=read("core/TmdbMovieScraper.kt")
runner=read("core/MediaScrapeExecution.kt")
upload=read("core/QuarkScrapeAssetUploader.kt")
assert "ranking.ordered(byId.values,evidence)" in recipe
assert "reviews=listOf(review)" in recipe
assert "analyze(file.name,analysis)?.let(ranking::fromPlugin)" in recipe
assert "MediaOrganizeFallback" not in auto
assert "private const val MAX_MOVIES" not in auto
assert "if (!companions.safeForSingleVideoWrite)" not in auto
assert "MediaCompanionInspector.inspect(media, file)" not in auto
assert "MovieBindingStore" not in auto
assert "if (hints == null)" not in auto
assert "previewLegacy(" not in auto
assert "name in" not in recipe
params=read("core/extensions/FilenameParameters.kt")
assert 'FilenameParameters.load(rules)' in name
assert 'policy.getJSONArray("orderedFields")' in params and 'profile.optInt("schemaVersion") == 2' in params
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
assert "QuarkScrapeAssetUploader.uploadApproved(" in runner
assert "QuarkScrapeAssetUploader.reconcile(" not in ui
assert "putString(PENDING, record.toString()).commit()" not in upload
assert "val result = verify(ctx, record, cookie, agent)" in upload
assert "applicationId = \"com.rexmee.app\"" in (r/"app/build.gradle.kts").read_text()
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", (r/"app/build.gradle.kts").read_text()).group(1)) >= 173
print("PASS M6-85: matching intact, no business sidecar veto, plugin search hints, reviewed groups and scrape recovery")

# 0.7.157: production must not contain retired single-file publisher/returner.
for retired in ("ui/LibraryPublishPanel.kt","ui/MediaReturnPanel.kt",
                "core/QuarkMediaReturner.kt","core/MediaOrganizePlan.kt","core/extensions/ReviewedPublication.kt"):
    assert not (p/retired).exists(), retired
provider=read("core/plugins/MediaOrganizerProvider.kt")
store=read("storage/ExtensionPackageStore.kt")
business=read("core/extensions/WorkBusinessPolicy.kt")
ownership=read("core/extensions/MovieOwnership.kt")
assets=read("core/extensions/ScrapePlanRules.kt")
assert "store.workBusinessRules(" in provider and "businessQuery" in provider
assert "verifiedDeclarativeRules(MediaOrganizerRules.PLUGIN_ID" in store and "WorkBusinessPolicy.parse(json, hash" in store
assert "internal class MovieOwnership" in ownership and "rules.subtitle.matches" in ownership
assert "internal class MediaSidecarPlanner" in sidecars and "rules.templates.getValue" in sidecars
assert "MediaSidecarPlanner.candidates(" not in ui and "mediaOrganizer.companionCandidates(" in ui
assert "assetRules.missingWorkStep(" in session and "assetRules.approvedReplacements(" in session
assert "approval.supplies.single" in session and "MediaScrapeExecution.runApproved(" in session
assert "MetadataCapabilityHost.movieDetail(" not in runner and "item.selectedPosterUrl" not in runner
assert "downloadImage(requireNotNull(step.url))" in runner and "rules.matches(step.key" in runner
assert "business.assetRules.mode(action)" in assets and "matrix.getValue(condition)" in assets
assert "fun reviewMovie(" not in provider and "fun publishMovie(" not in provider
assert "fun readyForPublication(" not in read("core/QuarkMovieOrganizer.kt")
assert "fun plan(" not in read("core/extensions/MediaOrganizerRules.kt")
assert "fun execute(" not in read("core/extensions/MediaOrganizerRules.kt")
print("PASS: signed shared work business rules and approved execution; obsolete runtime routes absent")

# 0.7.158: one signed directory operation; no App-side duplicate classification.
directory=read("core/extensions/DirectoryPolicy.kt")
generic_paths=read("core/MediaDirectoryRules.kt")
scan_ui=read("ui/LibraryMediaScanPanel.kt")
scanner=read("core/QuarkDualLibraryScanner.kt")
swap=read("core/QuarkSidecarReplacement.kt")
for retired in ("ui/LibraryMovieMatchPanel.kt","ui/MediaInventoryAuditPanel.kt",
                "storage/LibraryMovieBindingStore.kt","storage/MediaMovieBindingStore.kt","core/MediaCompanionInspector.kt"):
    assert not (p/retired).exists(), retired
for name in ("movieFolderName","movieWorkFolder","legacyCollectionRoot","episode(","canonicalRoot","season("):
    assert name not in generic_paths, name
assert 'const val OPERATION = "directoryPolicy"' in directory and "DirectoryPolicy.OPERATION" in store
assert "directoryPackage.packageSha256 == hash" in store and "directoryJson" in business
assert "organizer.directoryPresentation(snapshot)" in scan_ui and "presentation.states[item.fid]" in scan_ui
assert "mediaOrganizer.videoNames(" in ui and "MediaDirectoryRules.video(" not in ui
assert "MediaInventoryAuditor" not in scanner and "MediaInventoryAuditor(directory).audit" in provider
assert "currentBusiness(ticket)" in provider and "1.16.0" in provider
assert "VerifiedDirectoryScope.run(business.directory)" in session and "VerifiedDirectoryScope.run(rules.directory)" in provider
assert "directory.canWriteName(name)" in upload and "VerifiedDirectoryScope.current().replacementName" in swap
assert "TmdbMovieScraper.downloadImage(" not in swap
print("PASS: signed directory/audit/write policy, independent presentation, no production legacy implementation")
