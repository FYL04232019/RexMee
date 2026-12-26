#!/usr/bin/env python3
"""Confirmed transfer saves full observed share root to verified Quark /Library."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
main=(root/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
direct=(root/'app/src/main/java/com/rexmee/app/ui/QuarkDirectTransfer.kt').read_text()
core=(root/'app/src/main/java/com/rexmee/app/core/QuarkShareTransfer.kt').read_text()
dialog=(root/'app/src/main/java/com/rexmee/app/ui/QuarkTransferDialog.kt').read_text()
workflow=(root.parent/'.github/workflows/build.yml').read_text()
assert 'RexMeeDialogs.Action("转存")' in main
assert 'transferChoice(heading, description, copiedValue, ::directQuarkShareTransfer)' in main
assert 'if (transfers.size == 1) transfers.single().run()' in main
assert 'RexMeeDialogs.actions(this, "选择转存资源", transfers)' in main
assert 'busy(true)' in main and 'busy(false)' in main
assert 'copyDetailShare(copiedValue, entry.isAppCommand)' in main
assert 'if (directQuarkTransferBusy) return' in main
assert 'AlertDialog' not in direct
preview = direct.split('private fun showPreview(', 1)[1].split('private fun submit(', 1)[0]
assert '.setPositiveButton("确认转存")' in preview
assert preview.index('.setPositiveButton("确认转存")') < preview.index('submit(preview,')
prepare = direct.split('private fun prepare(', 1)[1].split('private fun showPreview(', 1)[0]
assert 'saveBatch(' not in prepare
assert 'status.setMessage(' not in direct
assert 'TransferResultOverlay.show(activity, colors, feedback, outcome)' in direct
assert 'Toast.makeText(activity, outcome,' not in direct
assert 'saveAttempted = true' in direct
assert 'feedback = if (verified) TransferFeedbackState.SUCCESS' in direct
assert 'TransferFeedbackState.UNCERTAIN' in direct
assert 'if (directQuarkTransferBusy) return' in main
assert 'QuarkDirectTransfer(this, palette, provider)' in main and 'transfer.start(raw, ::release)' in main
assert 'QuarkTransferDialog(this, palette, provider).show(raw)' in main
assert 'provider.token(ref, cookie, ua)' in direct
assert 'provider.list(ref, stoken, "0", page, cookie, ua)' in direct
assert 'provider.folder("0", page, cookie, ua)' in direct
assert 'result.status != QuarkWebReadStatus.VERIFIED_READ' in direct
assert 'it.isDirectory && it.name == "Library"' in direct
assert 'if (!finishedRoot)' in direct
assert 'val target = libraryId ?: throw IllegalStateException' in direct
assert 'provider.saveBatch(ref, stoken, entries, target, cookie, ua)' in direct
assert direct.count('provider.saveBatch(') == 1
assert 'provider.verifyBatch(' in direct and 'target, entries.size, savedIds, cookie, ua)' in direct
assert 'items.isNotEmpty() && items.size<=protocol.maxBatch' in core
assert 'items.map { it.fid }.distinct().size==items.size' in core
assert 'protocol.saveBody(ref,stoken,sourceParent,items,target)' in core
assert '(!batch || target != "0")' in core
assert 'fids.distinct().size != expectedCount' in core
assert 'QuarkTransferState.DONE' in direct and 'QuarkTransferState.FAILED' in direct
assert 'provider.awaitTask(taskId, cookie, ua)' in direct and 'pause(policy.delayMs)' in core
assert 'provider.save(ref, t, parent, entry, target.id, c, agent)' in dialog
assert 'python3 tests/check-quark-direct-transfer.py' in workflow
print("PASS direct-transfer full share -> verified /Library with single POST and fallback")
