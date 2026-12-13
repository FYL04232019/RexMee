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
    'ImageView(activity)', 'LinearLayout.LayoutParams(dp(62), dp(92))',
    'ui.text(movie.title, 14f, true)', 'ui.caption("原名："',
    'movie.year', 'movie.id', 'movie.posterPath',
    'DiscoveryCatalog.posterUrl(movie.posterPath)',
    'loadPoster(movie, poster, valid, posterToken)',
    'posterExecutor.shutdownNow()', 'requestMethod = "GET"',
    'lookupPosterById(', 'json.optInt("id") != id',
]:
    assert token in rows, token
for token in ['private fun showCandidates(', 'posterRows.addRow(',
              'private fun confirmCandidate(', 'movieBindings.save(file, movie)',
              'setNeutralButton("修改搜索")']:
    assert token in manual, token
for token in [
    'candidatePosterRows.addRow(body, movie, item.year,',
    'showAutoPosterConfirmation(preview, selectedTargets != null, token,',
    'setTitle("预览审核")',
    'sourcePath = item.source.path', 'posterToken = token',
    'dialog.setButton(AlertDialog.BUTTON_POSITIVE, "确认")',
    'showScrapeReview(preview.copy(items = approvedItems), token,',
    'val approved = preview.copy(items = includedItems().map { item ->',
    'if (review == null) startAutoMovies(approved)',
    'else executeReviewedMovies(approved, review)',
    'private fun previewAutoMovies(selectedTargets: List<ScannedCloudItem>? = null)',
    'MediaAutoOrganize.run(ctx, preview, cookie, agent,',
]:
    assert token in auto, token
assert 'val candidate: DiscoveryTitle?' in engine
assert 'QuarkMediaMaintainer.executeMovie(ctx, area, file,' in engine
assert 'if (!outcome.verified) return' in engine
assert 'private fun executeStep(' in writer
assert 'requestMethod = "POST"' not in rows + auto + engine
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'python3 tests/check-auto-poster-confirmation.py' in workflow
print("PASS M6-36: shared poster identity rows, once-per-batch confirmation, unchanged guarded writer")
