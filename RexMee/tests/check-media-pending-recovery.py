#!/usr/bin/env python3
"""M6-28: no more bright-blue dead write controls when a prior mkdir is pending."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
app=root/"app/src/main/java/com/rexmee/app"
ui=(app/"ui/MediaMaintenancePanel.kt").read_text()
writer=(app/"core/QuarkMediaMaintainer.kt").read_text()
gradle=(root/"app/build.gradle.kts").read_text()
workflow=(root.parent/".github/workflows/build.yml").read_text()
for text in [
    'fun pendingSummary(ctx: Context): String?',
    'val raw = prefs(ctx).getString(PENDING, null) ?: return null',
    '"mkdir_root" -> "创建电影／剧集分类目录"',
    '"mkdir_work" -> "创建电影作品文件夹"',
    'fun hasPending(ctx: Context)',
    'private fun verify(ctx: Context',
    'outcome = verify(ctx, r, cookie, agent)',
    'if (!outcome.verified && step.operation in setOf("mkdir_root", "mkdir_work"))',
    'if (!hasPending(ctx)) break',
    'Thread.sleep(750)',
    'return verify(ctx, json, cookie, agent)'
]:
    assert text in writer,text
# Re-verification may be repeated by GET, but the single cloud POST is NOT retried.
assert writer.count('postOnce(url, data, cookie, agent)') == 1
assert 'verify(ctx, r, cookie, agent)' in writer
for text in [
    'pendingHint = ui.caption(',
    'writeFeedback = ui.caption(',
    'QuarkMediaMaintainer.pendingSummary(',
    'execute.text = when {',
    'recoveryNeeded -> "上一步未决 · 点此只读核实"',
    'p?.operation == "mkdir_work" -> "确认创建电影作品目录"',
    'p?.operation == "move" -> "确认移动当前视频文件"',
    'execute.isEnabled = !disposed && !busy &&',
    '(recoveryNeeded ||',
    'execute.alpha = if (execute.isEnabled) 1f else 0.42f',
    'recover.isEnabled = !disposed && !busy && recoveryNeeded',
    'pendingHint.visibility = if (recoveryNeeded) View.VISIBLE else View.GONE',
    'setPositiveButton("只读核实") { _, _ -> reconcile() }',
    'private fun showOutcome(result: MediaMaintainResult)',
    'writeFeedback.visibility = View.VISIBLE',
    '"仍有未决操作，禁止重复执行"',
    'actionExplanation = when (p.operation)',
    '"mkdir_work" -> "仅创建该电影的标准作品文件夹；原视频和旧目录完全不动。"',
    '"move" -> "仅移动这一份原视频文件，不移动旧文件夹、不复制。"',
    'private fun reconcile()',
    'QuarkMediaMaintainer.reconcile(',
]:
    assert text in ui,text
assert ui.count('showOutcome(result)') == 3, "all three cloud result paths must surface outcome"
assert 'QuarkMediaMaintainer.executeMovie(' in ui
assert 'requestMethod = "POST"' not in ui
import re
ver = re.search(r'versionCode\s*=\s*(\d+)', gradle)
assert ver and int(ver.group(1)) >= 91
assert 'versionName = "0.6.' in gradle
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'python3 tests/check-media-pending-recovery.py' in workflow
print("PASS M6-28: visible pending-state guidance, GET-only recovery, explicit mkdir/move outcomes")
