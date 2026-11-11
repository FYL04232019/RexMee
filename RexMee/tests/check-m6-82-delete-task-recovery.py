#!/usr/bin/env python3
"""M6-82: asynchronous deletion task, GET-only recovery, visible Media list."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
src=(r/"app/src/main/java/com/rexmee/app/core/QuarkMediaEmptyFolderCleaner.kt").read_text()
ui=(r/"app/src/main/java/com/rexmee/app/ui/OrganizeWorkbenchPanel.kt").read_text()
tasks=(r/"app/src/main/java/com/rexmee/app/core/QuarkShareTransfer.kt").read_text()
gradle=(r/"app/build.gradle.kts").read_text()
wf=(r.parent/".github/workflows/build.yml").read_text()
assert 'private fun sendOnce(fid: String, cookie: String?, agent: String?): String?' in src
assert 'result.optJSONObject("data")?.optString("task_id")' in src
assert 'private fun awaitDeleteTask(taskId: String, cookie: String?, agent: String?,' in src
assert 'QuarkShareTransfer.task(taskId, cookie, agent).state' in src
assert 'for (attempt in 0 until 18)' in src
assert 'state == QuarkTransferState.DONE' in src
assert 'state == QuarkTransferState.FAILED' in src
assert 'val taskId = sendOnce(folder.fid, cookie, agent)' in src
assert 'JSONObject(record).put("task_id", taskId).toString()' in src
assert 'prefs(ctx).edit().putString(PENDING, update).commit()' in src
assert 'awaitDeleteTask(taskId, cookie, agent, cancelled)' in src
assert 'QuarkTransferState.FAILED ->' in src
assert 'QuarkTransferState.PENDING, QuarkTransferState.RUNNING ->' in src
assert 'QuarkTransferState.UNKNOWN ->' in src
assert 'QuarkTransferState.DONE -> {}' in src
assert 'if (!removed) throw Blocked(' in src
assert 'for (attempt in 0..5)' in src
assert 'checkAncestry(fresh, folder, cookie, agent)' in src
assert src.count('sendOnce(folder.fid, cookie, agent)') == 1
assert src.count('requestMethod = "POST"') == 1
assert 'fun task(taskId: String, cookie: String?, ua: String?): QuarkTransferTask' in tasks
assert '2 -> QuarkTransferState.DONE' in tasks
assert '3 -> QuarkTransferState.FAILED' in tasks
# Old M6-81 records have no task_id. Never repeat POST or clear merely on DONE.
assert 'record.optString("task_id").takeIf' in src
assert 'val taskState = taskId?.let {' in src
assert 'awaitDeleteTask(it, cookie, agent, { false })' in src
assert 'val absent = current.entries.none { it.fid == fid } &&' in src
assert 'readAll(parent, cookie, agent).none { it.fid == fid }' in src
assert 'need(absent, when (taskState)' in src
assert 'prefs(ctx).edit().remove(PENDING).commit()' in src
assert 'QuarkMediaEmptyFolderCleaner.recover(' in ui
# Media screen is not invalidated until the network response; then scan again.
proc=ui.split('private fun executeEmptyFolderCleanup(',1)[1].split(
     'private fun recoverEmptyFolderCleanup()',1)[0]
assert proc.count('invalidateAfterCloudAction()') == 1
assert proc.index('val outcome = QuarkMediaEmptyFolderCleaner.clean(') < proc.index(
       'invalidateAfterCloudAction()') < proc.index('scanner.scanActiveArea()')
assert 'Media 正在重新扫描，请核对实际目录' in proc
assert 'batchBusy = true' in proc and 'batchBusy = false' in proc
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'python3 tests/check-m6-82-delete-task-recovery.py' in wf
print('PASS M6-82: delete task tracking, safe recovery, automatic Media refresh')
