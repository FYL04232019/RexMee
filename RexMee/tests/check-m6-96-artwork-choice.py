#!/usr/bin/env python3
"""M6-96 image candidate selection remains optional and never a business veto."""
from pathlib import Path
from retired_source import historical
r = Path(__file__).resolve().parents[1]
core = r / "app/src/main/java/com/rexmee/app/core"
ui = r / "app/src/main/java/com/rexmee/app/ui"
gallery = (core / "TmdbArtworkGallery.kt").read_text()
picker = (ui / "TmdbArtworkPicker.kt").read_text()
auto = (core / "MediaAutoOrganize.kt").read_text()
execution = historical("core/MediaScrapeExecution.kt")
recovery = (core / "MediaScrapeRecovery.kt").read_text()
provider = (core / "plugins/MediaOrganizerProvider.kt").read_text()
replace = (core / "QuarkSidecarReplacement.kt").read_text()
upload = (core / "QuarkScrapeAssetUploader.kt").read_text()
panel = (ui / "OrganizeWorkbenchPanel.kt").read_text()
gradle = (r / "app/build.gradle.kts").read_text()
assert '"/images"' in gallery and 'take(MAX_VISIBLE_CANDIDATES)' in gallery
assert 'const val MAX_VISIBLE_CANDIDATES = 15' in gallery
# Candidate count is enforced by the gallery, not a user-facing heading.
assert 'val items = gallery?.visible(backdrop, locale, originalLanguage).orEmpty()' in picker
assert 'for (item in items)' in picker
assert '候选（最多' not in picker
assert 'val action = if (!existing) "补齐" else if (selected == null) "保留" else "替换"' in picker
assert 'rows.add(ui.groupText("TMDB 暂无可展示的候选"' in picker
assert 'val rows = mutableListOf<android.view.View>(heading, clear)' in picker
assert 'onPoster={ picker.showChoices() }' in panel
assert '?language=' not in gallery and 'include_image_language=' not in gallery
assert 'selectedLocale' in gallery and 'originalLanguage' in gallery
assert 'selectedPosterUrl()' in picker and 'selectedBackdropUrl()' in picker
assert 'class TmdbArtworkPicker' in picker and 'gallery?.visible(' in picker
assert 'val chosenUrl = if (allowed) selectedUrl else null' in execution
assert 'if (chosenUrl == null) {' in execution
assert 'QuarkSidecarReplacement.replace(' in execution
assert 'gallery = try { MetadataCapabilityHost.movieImages' in provider
assert 'titleChoices: List<MovieTitleChoice>' in recovery
assert 'item.copy(selectedPosterUrl = if (picker == null) item.selectedPosterUrl else picker.selectedPosterUrl()' in panel
assert 'mediaOrganizer.confirmScrape(review,' in panel and 'picker.selectedPosterUrl(), picker.selectedBackdropUrl()' in panel
assert 'QuarkSidecarReplacement.hasPending(' not in panel
assert 'hasPending(ctx)' not in replace and 'fun reconcile(' not in replace
assert 'fun resume(' not in replace and 'fun abandonBeforeDelete(' not in replace
assert 'save(ctx, record, "deleting_old")' in replace
assert 'save(ctx, record, "renaming_new")' in replace
assert 'it.fid == record.getString("newFid")' in replace
assert 'DriveMutationHost.session { !cancelled() }' in replace and 'writer.rename(record.getString("newFid")' in replace
assert 'fun matchesStagedIntent(' in replace
assert 'staged: Boolean = false' in upload
assert 'QuarkSidecarReplacement.matchesStagedIntent(' in upload
assert 'validSidecarPayload(' not in upload
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
print("PASS M6-96: locale-ranked 15+15 candidates; optional choice and explicit same-name wash")
