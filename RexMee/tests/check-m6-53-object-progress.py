#!/usr/bin/env python3
"""M6-53: post-review per-object verified work, inline operation, rounded 4dp track."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
core = (r / "app/src/main/java/com/rexmee/app/core/ExecutionStage.kt").read_text()
ui = (r / "app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt").read_text()
wf = (r.parent / ".github/workflows/build.yml").read_text()
gradle = (r / "app/build.gradle.kts").read_text()
for part in (
    'internal data class OperationStep(',
    'val step: OperationStep? = null',
    'val denominator: Int? = null',
): assert part in core, part
session = (r / "app/src/main/java/com/rexmee/app/core/extensions/WorkSession.kt").read_text()
batch = (r / "app/src/main/java/com/rexmee/app/core/extensions/WorkBatchTransfer.kt").read_text()
transfer = (r / "app/src/main/java/com/rexmee/app/core/extensions/WorkTransfer.kt").read_text()
assert 'if (verified) verifiedCount++ else ordinal++' in session
assert 'progress(ExecutionStage(message,positions[index],verifiedCount' in session
assert 'approvals.sumOf { it.plan.steps.size + it.artwork.size }' in session
assert 'telemetry = { step,path,verified -> progress(index,step,path,verified) }' in batch
assert transfer.index('verifiedStep(step)') > transfer.index('check(expected == actual)')
surface = (r / "app/src/main/java/com/rexmee/app/ui/ExecutionProgress.kt").read_text()
stage = (r / "app/src/main/java/com/rexmee/app/core/ExecutionStage.kt").read_text()
assert 'telemetry = { step,path,done ->' in session
assert 'ExecutionStage(operation(step),ObjectPosition(1,1),verified,total+1,' in session
assert transfer.index('telemetry(step,target,true)') > transfer.index('check(expected == actual)')
assert 'completed.coerceAtLeast(0) * 1000L / it' in stage and 'coerceAtMost(990)' in stage
for part in ('ScaleDrawable(track(ink), Gravity.LEFT, 1f, -1f)',
             'indeterminateDrawable = MovingTrack(ink,rail)', 'canvas.drawRoundRect(',
             'roundedProgress(host,progressInk(colors.flowFill(FlowTone.ACTIVE),rail)', 'setPadding(0,0,0,0)',
             'cornerRadius = dp(2).toFloat()', 'setId(1, android.R.id.progress)',
             'card.addView(bar, LinearLayout.LayoutParams(-1, dp(4))',
             'bar.isIndeterminate = value == null', 'bar.setProgress(value, false)',
             '停止中', 'card.updateSummary('):
    assert part in surface, part
for part in ('task.update(event)', 'workPositions(approved.map { it.identity })'):
    assert part in ui, part
for part in ('"创建分类目录中…"', '"创建对象目录中…"', '"文件移动中…"', '"对象重命名中…"', '"资料补全中…"'):
    assert part in session, part
assert 'state.summary' in surface
assert 'OperationStep(i+1,approval.steps.size,step.target)' in (r / "app/src/main/java/com/rexmee/app/core/extensions/HierarchyExecution.kt").read_text()
assert 'updateBatchProgress(BatchPhase.EXECUTE, message)' not in ui
assert 'batchCard' not in ui and 'batchStatus' not in ui
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'python3 tests/check-m6-53-object-progress.py' in wf
print('PASS M6-53: rounded current-object bar and verified operation phase telemetry')
