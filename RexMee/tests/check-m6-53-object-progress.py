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
for part in (
    'private val batchSubtitle = ui.caption("")',
    'ellipsize = TextUtils.TruncateAt.END',
    'ScaleDrawable(filledTrack, Gravity.LEFT, 1f, -1f)',
    'cornerRadius = dp(2).toFloat()',
    'setId(1, android.R.id.progress)',
    'batchRow.addView(batchSubtitle, LinearLayout.LayoutParams(0, dp(48), 1f)',
    'private fun updateObjectProgress(event: MediaAutoObjectProgress)',
    'batchTitle.text = "整理中 · ${event.current}/${event.total}"',
    '"mkdir_root" -> "创建分类目录中…"',
    '"mkdir_work" -> "创建对象目录中…"',
    '"move" -> "文件移动中…"',
    '"rename" -> "对象重命名中…"',
    'else -> "核验中…"',
    'val scaled = (verified * 1000L / (planned + 1)).toInt().coerceIn(0, 990)',
    'batchProgress.isIndeterminate = true',
    'if (event.completed)',
    '{ event -> activity.runOnUiThread { updateObjectProgress(event) } }',
    'batchTitle.text = "停止中"',
    'if (disposed || !batchBusy || batchCancel ||',
): assert part in ui, part
assert 'updateBatchProgress(BatchPhase.EXECUTE, message)' not in ui
assert 'batchCard' not in ui and 'batchStatus' not in ui
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'python3 tests/check-m6-53-object-progress.py' in wf
print('PASS M6-53: rounded current-object bar and verified operation phase telemetry')
