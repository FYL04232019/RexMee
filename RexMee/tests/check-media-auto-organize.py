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
    'if (cancelled())',
    'if (cancelled())',
    'item.candidate.id != item.tmdbId',
    'MediaAutoOutcome(',
]:
    assert token in core, token
for token in [
    'option("批量整理") { previewAutoMovies() }',
    'private fun previewAutoMovies(selectedTargets: List<ScannedCloudItem>? = null)',
    'private fun startAutoMovies(preview: MediaAutoPreview, approved: List<WorkApproval>)',
    'dialog.setButton(AlertDialog.BUTTON_POSITIVE, "下一步")',
    'MediaAutoOrganize.preview(',
    'it.executeBatch(ctx,approved,',
    'if (!guardIdle() || atHome || activeArea != "Media") return',
    'batchBusy || scanner.isRunning()',
    'batchCancel = true',
    'invalidateAfterCloudAction()',
    'batchStop.visibility = View.GONE',
]:
    assert token in wb, token
execution = wb.split('private fun startAutoMovies(',1)[1].split('private fun showResourceInfo(',1)[0]
assert 'MediaAutoOrganize.run(' not in execution
assert 'require(approved.map { it.item } == preview.items)' in execution
assert 'it.reviewBatch(items)' in wb
session = (r/"app/src/main/java/com/rexmee/app/core/extensions/WorkSession.kt").read_text()
batch = (r/"app/src/main/java/com/rexmee/app/core/extensions/WorkBatchTransfer.kt").read_text()
assert 'WorkBatchTransfer.execute(batch,' in session
assert 'WorkTransfer.execute(plan.copy(before=expected)' in batch
assert 'check(drive.read() == expected)' in (r/"app/src/main/java/com/rexmee/app/core/extensions/WorkTransfer.kt").read_text()
assert 'if (!companions.safeForSingleVideoWrite)' not in core
assert 'MediaCompanionInspector.inspect(media, file)' not in core
assert 'requestMethod = "POST"' not in core
assert '/file/move' not in core and '/file/rename' not in core
assert 'private fun executeStep(' in writer and 'private fun verify(' in writer
assert 'if (hasPending(ctx) || otherPending(ctx))' not in writer
assert 'fun reconcile(' not in writer
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'python3 tests/check-media-auto-organize.py' in wf
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'private const val MAX_MOVIES' not in core
print("PASS M6-34: reviewed movie-only batch preview, explicit approval, per-step GET verification, no direct writes")
