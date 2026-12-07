#!/usr/bin/env python3
"""M6-34: bounded user-approved movie-only automation over the guarded writer."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
core = (r/"app/src/main/java/com/rexmee/app/core/MediaAutoOrganize.kt").read_text()
wb = (r/"app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt").read_text()
writer = (r/"app/src/main/java/com/rexmee/app/core/QuarkMediaMaintainer.kt").read_text()
wf = (r.parent/".github/workflows/build.yml").read_text()
gradle = (r/"app/build.gradle.kts").read_text()
for token in [
    'private const val MAX_STEPS_PER_MOVIE = 4',
    'val items: List<MediaAutoItem>',
    'val skipped: List<String>',
    'fun preview(', 'fun run(',
    'filenameAnalysis(file.name)?.let(MediaAutoMovieQuery::fromPlugin)',
    'MediaAutoMovieQuery.rank(byId.values, hints)',
    'reviews.add(MediaAutoReview(file, hints,',
    'MediaNaming.episodeIdentity(file.name) == null',
    'QuarkMediaMaintainer.movieArea(',
    'file != item.source',
    'QuarkMediaMaintainer.prepare(ctx, area, file, item.title, item.year, naming)',
    'QuarkMediaMaintainer.executeMovie(ctx, area, file,',
    'if (!outcome.verified) return',
    'if (QuarkMediaMaintainer.hasPending(ctx))',
    'if (cancelled())',
    'bindings.save(file, item.candidate,',
    'MediaAutoOutcome(',
]:
    assert token in core, token
for token in [
    'option("自动整理电影（全库预览）", com.rexmee.app.R.drawable.ms_auto_mode) { previewAutoMovies() }',
    'private fun previewAutoMovies(selectedTargets: List<ScannedCloudItem>? = null)',
    'private fun startAutoMovies(preview: MediaAutoPreview)',
    'dialog.setButton(AlertDialog.BUTTON_POSITIVE, "确认")',
    'MediaAutoOrganize.preview(',
    'MediaAutoOrganize.run(',
    'if (!guardIdle() || atHome || activeArea != "Media") return',
    'batchBusy || scanner.isRunning()',
    'batchCancel = true',
    'invalidateAfterCloudAction()',
    'batchStop.visibility = View.GONE',
]:
    assert token in wb, token
assert 'if (!companions.safeForSingleVideoWrite)' not in core
assert 'MediaCompanionInspector.inspect(media, file)' not in core
assert 'requestMethod = "POST"' not in core
assert '/file/move' not in core and '/file/rename' not in core
assert 'private fun executeStep(' in writer and 'private fun verify(' in writer
assert 'if (hasPending(ctx) || otherPending(ctx))' in writer
assert 'fun reconcile(' in writer
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'python3 tests/check-media-auto-organize.py' in wf
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'private const val MAX_MOVIES' not in core
print("PASS M6-34: reviewed movie-only batch preview, explicit approval, per-step GET verification, no direct writes")
