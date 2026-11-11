#!/usr/bin/env python3
"""M6-96 image candidate selection remains optional and never a business veto."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
core = r / "app/src/main/java/com/rexmee/app/core"
ui = r / "app/src/main/java/com/rexmee/app/ui"
gallery = (core / "TmdbArtworkGallery.kt").read_text()
picker = (ui / "TmdbArtworkPicker.kt").read_text()
auto = (core / "MediaAutoOrganize.kt").read_text()
execution = (core / "MediaScrapeExecution.kt").read_text()
recovery = (core / "MediaScrapeRecovery.kt").read_text()
replace = (core / "QuarkSidecarReplacement.kt").read_text()
upload = (core / "QuarkScrapeAssetUploader.kt").read_text()
panel = (ui / "OrganizeWorkbenchPanel.kt").read_text()
gradle = (r / "app/build.gradle.kts").read_text()
assert '"/images"' in gallery and 'take(20)' in gallery
assert '?language=' not in gallery and 'include_image_language=' not in gallery
assert 'selectedLocale' in gallery and 'originalLanguage' in gallery
assert 'selectedPosterUrl()' in picker and 'selectedBackdropUrl()' in picker
assert 'class TmdbArtworkPicker' in picker and 'gallery?.visible(' in picker
assert 'val chosenUrl = if (allowed) selectedUrl else null' in execution
assert 'if (chosenUrl == null) {' in execution
assert 'QuarkSidecarReplacement.replace(' in execution
assert 'gallery = try { MetadataCapabilityHost.movieImages' in recovery
assert 'titleChoices: List<MovieTitleChoice>' in recovery
assert 'item.copy(selectedPosterUrl = picker?.selectedPosterUrl()' in panel
assert 'review.item.copy(' in panel and 'selectedPosterUrl = picker.selectedPosterUrl()' in panel
assert 'QuarkSidecarReplacement.hasPending(' in panel
assert 'hasPending(ctx)' in replace and 'fun reconcile(' in replace
assert 'fun resume(' in replace and 'fun abandonBeforeDelete(' in replace
assert 'save(ctx, record, "deleting_old")' in replace
assert 'save(ctx, record, "renaming_new")' in replace
assert 'it.fid == record.getString("newFid")' in replace
assert '.put("fid", record.getString("newFid"))' in replace
assert 'fun matchesStagedIntent(' in replace
assert 'staged: Boolean = false' in upload
assert 'QuarkSidecarReplacement.matchesStagedIntent(' in upload
assert 'validSidecarPayload(' not in upload
assert 'versionCode = 172' in gradle
assert 'versionName = "0.7.35-m6-103a-metadata-capability-host"' in gradle
print("PASS M6-96: locale-ranked 20+20 candidates; optional choice and explicit same-name wash")
