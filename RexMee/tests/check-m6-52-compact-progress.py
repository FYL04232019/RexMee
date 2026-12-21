#!/usr/bin/env python3
"""M6-52: no idle progress card, dynamic task phases and count, safe stop and cleanup."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
ui = root / "app/src/main/java/com/rexmee/app/ui"
wb = (ui / "OrganizeWorkbenchPanel.kt").read_text()
engine = (root / "app/src/main/java/com/rexmee/app/core/MediaAutoOrganize.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()
for obsolete in ('batchCard', 'batchStatus', 'ui.subheading("电影自动整理")',
                 'ui.action("停止自动整理（完成当前核验后）")',
                 '"准备整理计划 " + (index + 1)'):
    if obsolete == '"准备整理计划 " + (index + 1)':
        assert obsolete not in wb
    else:
        assert obsolete not in wb, obsolete
for marker in (
    'private enum class BatchPhase { IDLE, PREVIEW, EXECUTE, STOPPING }',
    'private val batchBar = LinearLayout(activity).apply',
    'visibility = View.GONE',
    'orientation = LinearLayout.VERTICAL',
    'private val batchTitle = ui.text("", 14f, true)',
    'private val batchProgress = ProgressBar(',
    'android.R.attr.progressBarStyleHorizontal',
    'private val batchStop = ui.text("停止", 14f, true)',
    'batchBar.addView(batchProgress, LinearLayout.LayoutParams(-1, dp(4)))',
    'view.addView(batchBar, LinearLayout.LayoutParams(-1, -2)',
    'batchTitle.text = "$label · $index/$total"',
    'private fun updateObjectProgress(event: MediaAutoObjectProgress)',
    'batchProgress.setProgress(scaled, true)',
    'showBatchProgress(BatchPhase.PREVIEW)',
    'showBatchProgress(BatchPhase.EXECUTE)',
    'updateBatchProgress(BatchPhase.PREVIEW, message)',
    'batchPhase = BatchPhase.STOPPING',
    'batchTitle.text = "停止中"',
    'batchCancel = true',
    'batchStop.isEnabled = true',
    'isEnabled = false',
    'if (disposed || !batchBusy || batchCancel || batchPhase != phase) return',
    'private fun hideBatchProgress()',
    'batchBar.visibility = View.GONE',
    'if (atHome) batchBar.visibility = View.GONE',
):
    assert marker in wb, marker
# Number labels reflect the engine's real work item counts, not fabricated estimates.
recipe=(root/"app/src/main/java/com/rexmee/app/core/extensions/OrganizePreviewRules.kt").read_text()
transfer=(root/"app/src/main/java/com/rexmee/app/core/extensions/TransferMovieRecognitionRules.kt").read_text()
assert 'progress("准备整理计划 ${index + 1}/${files.size}' in recipe
assert 'progress("准备整理计划 1/1："' in transfer
session=(root/"app/src/main/java/com/rexmee/app/core/extensions/WorkSession.kt").read_text()
assert "progress(MediaAutoObjectProgress(index+1,approvals.size,operation,counts[index]," in session
assert r'Regex("""\b(\d{1,3})/(\d{1,3})\b""")' in wb
preview = wb.split('private fun previewAutoMovies(', 1)[1].split(
    'private fun showAutoPosterConfirmation(', 1)[0]
execution = wb.split('private fun startAutoMovies(', 1)[1].split(
    'private fun showResourceInfo(', 1)[0]
assert preview.count('hideBatchProgress()') == 2  # failure and normal/cancel exit
assert preview.index('hideBatchProgress()') < preview.index('showAutoPosterConfirmation(preview,')
assert 'if (batchCancel) {' in preview
assert '.setTitle("预览已取消")' in preview
assert '.setTitle("预览失败")' in preview
assert 'batchStop.visibility = View.GONE' in wb
assert execution.count('hideBatchProgress()') == 1
assert execution.index('hideBatchProgress()') < execution.index('OrganizeResultSheet.show(activity, outcome, preview.items.size)')
assert 'if (hasPending())' not in execution
assert 'it.executeBatch(ctx,approved,{ batchCancel || disposed },' in execution
assert 'invalidateAfterCloudAction()' in execution
assert 'OrganizeResultSheet.show(activity, outcome, preview.items.size)' in execution
assert 'RexMeeAlertBuilder(activity, if (conflict) FlowTone.WARNING else FlowTone.ERROR)' in wb
assert 'if (reReview) setNegativeButton("取消",null)' in wb
assert 'mediaOrganizer.previewOrganize(ctx, ::scan, selectedTargets, token,' in preview
assert 'requestMethod = "POST"' not in wb
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
assert "python3 tests/check-m6-52-compact-progress.py" in workflow
print("PASS M6-52: task-only phase/counter/progress strip, guarded stop, no idle card")
