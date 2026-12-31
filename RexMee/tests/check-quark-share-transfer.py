#!/usr/bin/env python3
"""M6-13B: native Quark transfer is confirmed, bounded and never fakes completion."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
core=(r/'app/src/main/java/com/rexmee/app/core/QuarkShareTransfer.kt').read_text()
dialog=(r/'app/src/main/java/com/rexmee/app/ui/QuarkTransferDialog.kt').read_text()
main=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
workflow=(r.parent/'.github/workflows/build.yml').read_text()
web=(r/'app/src/main/java/com/rexmee/app/core/DriveWebLoginPolicy.kt').read_text()
assert 'SharePayloadValidator.quarkShareUrl(raw.trim())' in web and 'provider.parseLink(link)' in dialog
from zipfile import ZipFile
import json
protocol=(r/'app/src/main/java/com/rexmee/app/core/DriveTransferProtocol.kt').read_text()
with ZipFile(r.parent/'plugins/drives/Quark.rxp') as archive:
    transfer=json.loads(archive.read("manifest.json"))["shareTransfer"]
assert transfer["endpoints"] == {k:"https://drive-pc.quark.cn/1/clouddrive/"+v for k,v in {
    "token":"share/sharepage/token","detail":"share/sharepage/detail","save":"share/sharepage/save","task":"task"}.items()}
assert transfer["queries"]["detail"] == {"pr":"ucpro","fr":"pc","pwd_id":"{share}","stoken":"{token}",
    "pdir_fid":"{parent}","_page":"{page}","_size":"{size}","_fetch_total":"1","force":"0","ver":"2"}
assert transfer["saveFields"]["ids"]=="fid_list" and transfer["saveFields"]["tokens"]=="fid_token_list"
assert transfer["saveFields"]["parent"]=="pdir_fid" and transfer["saveFields"]["target"]=="to_pdir_fid"
assert transfer["saveAll"] is False and transfer["scene"]=="link"
assert 'url.protocol != "https" || url.host != "drive-pc.quark.cn" || url.port != -1' in core
assert 'instanceFollowRedirects = false' in core
assert 'requestMethod = if (payload == null) "GET" else "POST"' in core
assert 'setRequestProperty("Cookie", cookie)' in core
assert 'protocol.tokenBody(ref)' in core and 'protocol.saveBody(ref,stoken,sourceParent,items,target)' in core
assert 'JSONArray(items.map { it.fid })' in protocol and 'JSONArray(items.map { it.token })' in protocol
assert 'fun task(' in core and 'protocol.taskStates' in core
assert 'share/sharepage/' not in core
assert 'checkCurrent()' in core and 'beforeSubmit?.invoke()' in core
assert 'QuarkTransferState.DONE' in dialog
assert 'provider.verify(target.id, entry.name, saved, c, agent)' in dialog
assert 'val verified = current == QuarkTransferState.DONE &&' in dialog
assert 'save = ui.action("转存", ActionRole.PRIMARY) { confirmSave(dialog) }' in dialog
verified_result = dialog.split('if (verified) {', 1)[1].split('saving = false', 1)[0]
assert verified_result.index('preview.dismiss()') < verified_result.index('TransferFeedbackState.SUCCESS')
assert 'return@runOnUiThread' in verified_result
assert 'if (ids.isEmpty()) return false' in core # no filename-only verification
assert 'QuarkTransferState.PENDING, QuarkTransferState.RUNNING -> true' in core
assert 'provider.awaitTask(taskId, c, agent)' in dialog and 'pause(policy.delayMs)' in core
assert 'if (!verified || inFlight || saving)' in dialog
assert '.setPositiveButton("确认转存")' in dialog
assert 'provider.save(ref, t, parent, entry, target.id, c, agent)' in dialog
assert 'if (saving || closed)' in dialog
assert 'DriveWebCredentials.capture(activity)' in dialog and 'cookie = snapshot.cookie' in dialog
assert 'com.rexmee.app.R.drawable.ms_folder' in dialog
assert 'QuarkTransferDialog(this, palette, provider).show(raw)' in main
assert 'option("转存夸克分享链接")' in main
provider = (r/'app/src/main/java/com/rexmee/app/core/QuarkTransferProvider.kt').read_text()
assert 'HostPermission.DRIVE_SHARE_TRANSFER' in provider
assert 'dispatcher.isCurrent(ticket)' in provider
assert 'QuarkTransferProvider.begin(capabilityDispatcher)' in main
assert 'QuarkShareTransfer.save(' not in dialog + main
assert 'QuarkShareTransfer.saveBatch(' not in main
assert 'checkCurrent()\n            onSubmitting()' in provider
# Both resource detail and the drive menu use the same official provider.
assert 'transferChoice(heading, description, copiedValue, ::directQuarkShareTransfer)' in main
assert 'openQuarkShareTransfer(input.text.toString(), provider)' in main
assert 'if (!entry.isAppCommand &&' in main
sheet = (r/'app/src/main/java/com/rexmee/app/ui/RexMeeDialogs.kt').read_text()
preview = sheet.split('fun showBottomReview(', 1)[1].split('private fun bottomSheet(', 1)[0]
assert preview.index('footer.measure(') < preview.index('scroll.measure(')
assert '(available - fixedHeight).coerceAtLeast(0)' in preview
assert 'footer.layout(0, footerTop' in preview
assert 'showBottomReview(activity, dialog, heading, scroll, footer)' in dialog
assert 'shareSpinner = inlineLoadingSpinner(activity, colors)' in dialog
assert 'previewHost' not in dialog and 'shareLoadingLayer' not in dialog
assert 'up.visibility = if (shareFolders.size > 1) View.VISIBLE else View.GONE' in dialog
assert 'if (needsPasscode) passRow.visibility = View.VISIBLE' in dialog
assert 'passRow.visibility = View.GONE' in dialog
assert 'save.text = if (selected == null) "转存" else "转存（1 项）"' in dialog
assert 'python3 tests/check-quark-share-transfer.py' in workflow
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
for forbidden in ['removeAllCookies', 'document.cookie', 'CookieManager.getInstance().remove',
                  'requestMethod = "DELETE"', 'api-album.quark.cn', 'drive-m.quark.cn']:
    assert forbidden not in core and forbidden not in dialog
print('PASS M6-13B validated Quark share preview and confirmed one-item transfer')
