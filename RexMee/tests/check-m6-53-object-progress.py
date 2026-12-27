#!/usr/bin/env python3
"""M6-53: post-review per-object verified work, inline operation, rounded 4dp track."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
core = (r / "app/src/main/java/com/rexmee/app/core/MediaAutoOrganize.kt").read_text()
ui = (r / "app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt").read_text()
wf = (r.parent / ".github/workflows/build.yml").read_text()
gradle = (r / "app/build.gradle.kts").read_text()
for part in (
    'internal data class MediaAutoObjectProgress(',
    'val verifiedWrites: Int,',
    'val plannedWrites: Int?',
): assert part in core, part
session = (r / "app/src/main/java/com/rexmee/app/core/extensions/WorkSession.kt").read_text()
batch = (r / "app/src/main/java/com/rexmee/app/core/extensions/WorkBatchTransfer.kt").read_text()
transfer = (r / "app/src/main/java/com/rexmee/app/core/extensions/WorkTransfer.kt").read_text()
assert 'if (verified) counts[index]++' in session
assert 'progress(MediaAutoObjectProgress(index+1,approvals.size,operation,counts[index],' in session
assert 'approvals[index].plan.steps.size + approvals[index].artwork.size' in session
assert '{ progress(index,it,false) }, { progress(index,it,true) }, cancelled)' in batch
assert transfer.index('verifiedStep(step)') > transfer.index('check(expected == actual)')
surface = (r / "app/src/main/java/com/rexmee/app/ui/ExecutionProgress.kt").read_text()
stage = (r / "app/src/main/java/com/rexmee/app/core/ExecutionStage.kt").read_text()
assert 'beforeStep = ::report, verifiedStep = { verified++; report(it) }' in session
assert 'MediaAutoObjectProgress(1, 1, operation(step), verified, approval.plan.steps.size)' in session
assert 'completed.coerceAtLeast(0) * 1000L / it' in stage and 'coerceAtMost(990)' in stage
for part in ('ScaleDrawable(track(ink), Gravity.LEFT, 1f, -1f)',
             'indeterminateDrawable = MovingTrack(ink,rail)', 'canvas.drawRoundRect(',
             'roundedProgress(host,colors.flowInk()', 'setPadding(0,0,0,0)',
             'cornerRadius = dp(2).toFloat()', 'setId(1, android.R.id.progress)',
             'card.addView(bar, LinearLayout.LayoutParams(-1, dp(4))',
             'bar.isIndeterminate = value == null', 'bar.setProgress(value, false)',
             '停止中', 'card.updateSummary('):
    assert part in surface, part
for part in (
    'private fun ExecutionProgress.updateObjectProgress(event: MediaAutoObjectProgress)',
    'ObjectPosition(event.current, event.total)',
    'event.verifiedWrites, planned?.plus(1)',
    'if (event.completed)',
    'task.updateObjectProgress(event)',
    '"mkdir_root" -> "创建分类目录中…"',
    '"mkdir_work" -> "创建对象目录中…"',
    '"move" -> "文件移动中…"',
    '"rename" -> "对象重命名中…"',
    'else -> "核验中…"',
): assert part in ui, part
assert 'updateBatchProgress(BatchPhase.EXECUTE, message)' not in ui
assert 'batchCard' not in ui and 'batchStatus' not in ui
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'python3 tests/check-m6-53-object-progress.py' in wf
print('PASS M6-53: rounded current-object bar and verified operation phase telemetry')
