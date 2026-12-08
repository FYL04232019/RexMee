#!/usr/bin/env python3
from pathlib import Path
import zipfile,json
r=Path(__file__).resolve().parents[1]
core=(r/'app/src/main/java/com/rexmee/app/core/SiteReplyRules.kt').read_text()
spec=(r/'app/src/main/java/com/rexmee/app/core/SitePlugins.kt').read_text()
store=(r/'app/src/main/java/com/rexmee/app/storage/SitePluginStore.kt').read_text()
ui=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
for path in (r/'app/src/main/assets/plugins/hmxz.rexplugin',r/'examples/hmxz-v3.rexplugin'):
    with zipfile.ZipFile(path) as z:
        assert z.namelist()==['manifest.json']
        m=json.loads(z.read('manifest.json'))
        assert m['schemaVersion']==3 and m['version']=='1.2.0'
        assert m['replyRules']['postPathTemplate']=='/post-create-{id}-1.htm'
        assert len(m['replyRules']['quickReplies'])==9
        assert m['replyRules']['captchaImagePath']=='/plugin/GG_vcode/model/vcode.php'
        assert 'QUICK_REPLY' in m['capabilities']
assert 'val replyRules: SiteReplyRules? = null' in spec
assert 'SitePluginCapability.QUICK_REPLY' in spec
assert 'version in 1..7' in store
assert 'val reply = if (version >= 3' in store
assert 'fun replyRules(id: String)' in store
assert 'read.threadId(base, view.url)' in ui
assert 'reply.submitJs(base, read, threadId, selectedOption, answer)' in ui
assert 'reply.captchaSnapshotJs(base, read, threadId)' in ui
assert 'reply.captchaRefreshJs(base, read, threadId)' in ui
assert 'reply.quickReplies.toTypedArray()' in ui
assert 'state == "SUBMIT_REQUESTED"' in ui
assert 'HmxzSource.quickReplyPrefillJs(' not in ui
assert 'HmxzSource.CAPTCHA_SNAPSHOT_JS' not in ui
assert 'HmxzSource.submitReplyJs(' not in ui
assert 'currentThreadId(url) == requestedThreadId' in ui
assert 'if (state?.state == "REPLY_REQUIRED" && replyPluginRules(item.hit.sourceId) != null)' in ui
# No plugin can submit in the read-only detail WebView, and no background POST.
scanner=ui[ui.index('private fun startSiteDetailCheck('):ui.index('private fun chooseSiteShare(')]
assert 'submitJs(' not in scanner and 'requestSubmit(' not in scanner
assert 'setTimeout(function()' in core and 'requestSubmit(button)' in core
assert 'form.method.toLowerCase()' in core and 'action.origin !== location.origin' in core
assert 'action.pathname !==' in core and 'option.textContent.trim() !==' in core
assert 'captchaAnswer.isNotBlank()' in core
print('PASS: declarative v3 reply-only-on-user-tap flow, site-bound checks, old UI/search intact')
