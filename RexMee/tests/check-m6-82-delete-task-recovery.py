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
assert 'protocol.parseTask(JSONObject(raw),metadata.successCode)' in (r/"app/src/main/java/com/rexmee/app/core/DriveMutationHost.kt").read_text()
assert 'private fun awaitDeleteTask(taskId: String, cookie: String?, agent: String?,' in src
assert 'QuarkShareTransfer.task(taskId, cookie, agent).state' in src
assert 'for (attempt in 0 until 18)' in src
assert 'state == QuarkTransferState.DONE' in src
assert 'state == QuarkTransferState.FAILED' in src
assert 'val taskId = sendOnce(folder.fid, cookie, agent)' in src
assert 'getSharedPreferences' not in src
assert 'awaitDeleteTask(taskId, cookie, agent) { cancelled() || !current() }' in src
assert 'for (attempt in 0..5)' in src
assert 'list(parent).none { it.fid == folder.fid' in src
assert src.count('sendOnce(folder.fid, cookie, agent)') == 1
assert 'requestMethod = "POST"' not in src and (r/"app/src/main/java/com/rexmee/app/core/DriveMutationHost.kt").read_text().count('requestMethod = "POST"') == 1
from zipfile import ZipFile
import json
with ZipFile(r.parent/'plugins/drives/Quark.rxp') as z:
    states=json.loads(z.read("manifest.json"))["shareTransfer"]["taskStates"]
assert states["2"]=="DONE" and states["3"]=="FAILED" and "protocol.taskStates" in tasks
assert "DriveMutationHost.session { !cancelled() && current() }.trash" in src
proc=ui.split('private fun cleanArea(',1)[1].split('private fun previewAutoMovies(',1)[0]
assert proc.count('invalidateAfterCloudAction()') == 1
assert proc.index('val outcome = provider.clean(') < proc.index('invalidateAfterCloudAction()') < proc.index('scanner.scanActiveArea()')
assert 'batchBusy = true' in proc and 'batchBusy = false' in proc
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'python3 tests/check-m6-82-delete-task-recovery.py' in wf
print('PASS M6-82: delete task tracking, safe recovery, automatic Media refresh')
