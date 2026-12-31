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
surface = (ui / "ExecutionProgress.kt").read_text()
for obsolete in ('batchBar', 'batchTitle', 'batchSubtitle', 'batchProgress', 'batchStop',
                 'showExecution(', 'batchFraction'):
    assert obsolete not in wb, obsolete
for marker in (
    'ExecutionProgress(activity, title, initial)',
    'if (batchBusy && !disposed) batchCancel = true',
    'private fun hideBatchProgress()', 'execution?.close()', 'execution = null',
    'val task = showBatchProgress()', 'showBatchProgress("整理中",',
    'showBatchProgress(verb + "中",', 'showBatchProgress("清理中",',
    'showBatchProgress("刮削中",', 'task.update(stage)',
):
    assert marker in wb, marker
assert wb.count('showBatchProgress("整理中",') == 1
assert wb.count('showBatchProgress(approval.plan.review.action.label() + "中",') == 1
for marker in ('FlowTone.ACTIVE', 'RexMeeDialogs.showBottomReview', 'android.R.attr.progressBarStyleHorizontal',
               'card.addView(bar', 'card.addView(flowActions(colors, button to ActionRole.STOP)', 'button?.isEnabled = !stopping',
               'if (closed || stopping || dialog !== sheet || !sheet.isShowing)', 'stopping = true',
               'request()', 'host.application.unregisterActivityLifecycleCallbacks(this)',
               'dialog?.dismiss()', 'state.position?.let', 'card.updateTitle(title + count)'):
    assert marker in surface, marker
assert 'performClick()' not in surface and 'TextWatcher' not in surface
for name in ('AppUpdates', 'MainActivity', 'LibraryCarePanel', 'MediaMaintenancePanel',
             'QuarkDirectTransfer', 'QuarkTransferDialog'):
    assert 'ExecutionProgress(' in (ui / (name + '.kt')).read_text(), name
# Number labels reflect the engine's real work item counts, not fabricated estimates.
recipe=(root/"app/src/main/java/com/rexmee/app/core/extensions/OrganizePreviewRules.kt").read_text()
transfer=(root/"app/src/main/java/com/rexmee/app/core/extensions/TransferMovieRecognitionRules.kt").read_text()
assert 'ObjectPosition(index + 1, files.size)' in recipe
assert 'ObjectPosition(1, 1)' in transfer
session=(root/"app/src/main/java/com/rexmee/app/core/extensions/WorkSession.kt").read_text()
assert "progress(ExecutionStage(message,positions[index],verifiedCount" in session
assert 'progress: (ExecutionStage) -> Unit' in recipe and 'progress: (ExecutionStage) -> Unit' in transfer
preview = wb.split('private fun previewAutoMovies(', 1)[1].split(
    'private fun showAutoPosterConfirmation(', 1)[0]
execution = wb.split('private fun startAutoMovies(', 1)[1].split(
    'private fun showResourceInfo(', 1)[0]
assert preview.count('hideBatchProgress()') == 2  # failure and normal/cancel exit
assert preview.index('hideBatchProgress()') < preview.index('reviewHierarchy(hierarchy,token)')
assert 'if (batchCancel) {' in preview
assert '.setTitle("预览已取消")' in preview
assert '.setTitle("预览失败")' in preview
assert 'execution?.close()' in wb
assert execution.count('hideBatchProgress()') == 1
assert execution.index('hideBatchProgress()') < execution.index('OrganizeResultSheet.show(activity, outcome, preview.items.size)')
assert 'if (hasPending())' not in execution
assert 'it.executeBatch(ctx,approved,{ batchCancel || disposed },' in execution
assert 'invalidateAfterCloudAction()' in execution
assert 'OrganizeResultSheet.show(activity, outcome, preview.items.size)' in execution
assert 'RexMeeAlertBuilder(activity, if (conflict) FlowTone.WARNING else FlowTone.ERROR,\n                            actions = AlertActions(positive = ActionRole.PRIMARY, negative = ActionRole.SECONDARY))' in wb
assert 'if (reReview) setNegativeButton("取消",null)' in wb
assert 'mediaOrganizer.previewOrganize(ctx, ::scan, selectedTargets, token,' in preview
assert 'requestMethod = "POST"' not in wb
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
assert "python3 tests/check-m6-52-compact-progress.py" in workflow
print("PASS M6-52: task-only phase/counter/bottom progress, guarded stop, no idle card")
