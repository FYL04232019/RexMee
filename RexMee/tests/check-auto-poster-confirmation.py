#!/usr/bin/env python3
"""M6-36: manual and automatic TMDB identity approval show the same real poster rows."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
app = r/"app/src/main/java/com/rexmee/app"
manual = (app/"ui/MediaMaintenancePanel.kt").read_text()
auto = (app/"ui/OrganizeWorkbenchPanel.kt").read_text()
rows = (app/"ui/MovieCandidatePosterRows.kt").read_text()
writer = (app/"core/QuarkMediaMaintainer.kt").read_text()
engine = (app/"core/MediaAutoOrganize.kt").read_text()
gradle = (r/"app/build.gradle.kts").read_text()
workflow = (r.parent/".github/workflows/build.yml").read_text()
for token in [
    'class MovieCandidatePosterRows(', 'fun addRow(',
    'RexMeeArtworkView(activity)', 'LinearLayout.LayoutParams(dp(84), dp(126))',
    'ui.text(movie.title, 14f, true)', 'ui.caption("片名："',
    'movie.year', 'movie.id', 'movie.posterPath',
    'DiscoveryCatalog.posterUrl(movie.posterPath)',
    'loadPoster(movie, poster, valid)',
    'posterExecutor.shutdownNow()', 'requestMethod = "GET"',
]:
    assert token in rows, token
assert "lookupPosterById" not in rows and "api.themoviedb.org/3/movie/" not in rows
assert "item.cardTitle()" in auto and "selectedPosterUrl ?: scrape?.posterUrl" in rows
# The category-only panel no longer owns movie/poster approval.
assert 'MovieCandidatePosterRows' not in manual
assert 'confirmMovie(' not in manual
for token in [
    'candidatePosterRows.addRow(parent,entry,item.year,active,',
    'reviewHierarchy(hierarchy,token)',
    'flowHeading(activity,summary)',
    'controls = controls', 'posterToken = token',
    'dialog.setButton(AlertDialog.BUTTON_POSITIVE, "下一步")',
    'showScrapeReview(preview.copy(items = approvedItems), token,',
    'startAutoMovies(preview.copy(items = items), approved)',
    'private fun previewAutoMovies(selectedTargets: List<ScannedCloudItem>? = null)',
    'it.executeBatch(ctx,approved,{ batchCancel || disposed },',
]:
    assert token in auto, token
assert 'val candidate: DiscoveryTitle?' in engine
assert 'QuarkMediaMaintainer' not in engine
assert 'fun executeMovie(' not in writer
session = (app/'core/extensions/WorkSession.kt').read_text()
assert 'WorkBatchTransfer.execute(batch,' in session
assert 'requestMethod = "POST"' not in rows + auto + engine
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'python3 tests/check-auto-poster-confirmation.py' in workflow
print("PASS M6-36: shared poster identity rows, once-per-batch confirmation, current WorkSession writer")
