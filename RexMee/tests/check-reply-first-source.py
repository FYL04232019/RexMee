#!/usr/bin/env python3
"""M6-14J: HMXZ reply gate precedes ALL share readers and explicit reply flow."""
from pathlib import Path
import re

root = Path(__file__).resolve().parents[1]
rules = (root/'app/src/main/java/com/rexmee/app/core/SiteReadRules.kt').read_text()
app = (root/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
fixture = (root/'tests/fixtures/hmxz-mixed-reply.html').read_text()
workflow = (root.parent/'.github/workflows/build.yml').read_text()

# Genuine excerpt: one public share, two independently reply-locked regions.
assert 'class="message break-all" isfirst="1"' in fixture
assert 'https://pan.quark.cn/s/019913cb6aa4' in fixture
assert len(re.findall('class="alert alert-warning"', fixture)) == 2
assert fixture.count('您好，本帖含有特定内容，请回复后再查看。') == 2

gate = rules.split('fun replyGateScript(base: String): String {')[1].split(
    'fun threadScript(base: String): String {')[0]
thread = rules.split('fun threadScript(base: String): String {')[1]
assert 'const body = document.querySelector(${js(firstPostSelector)})' in gate
assert 'body.querySelectorAll(${js(warningSelector)})' in gate
assert 'warning.includes(${js(replyWarning)})' in gate
assert "state:'REPLY_REQUIRED'" in gate and "state:'CLEAR'" in gate
assert 'querySelectorAll(${js(linkSelector)})' not in gate
assert 'querySelectorAll(${js(commandSelector)})' not in gate
assert 'matchAll(' not in gate
assert thread.index('if (warning.includes(${js(replyWarning)}))') < thread.index(
    'const anchors = Array.from(body.querySelectorAll(${js(linkSelector)}))')
assert "state:'REPLY_REQUIRED',links:[],shareTexts:[]" in thread

# Both the native foreground reader and silent detail scanner use one precheck.
interactive = app.split('private fun inspectSiteThread(')[1].split(
    'private fun parseSiteThreadState(')[0]
detail = app.split('private fun startSiteDetailCheck(')[1].split(
    'private fun finishSiteDetailCheck(')[0]
assert 'checkSiteReplyGate(view, plugin, rules, threadId' in interactive
assert 'checkSiteReplyGate(view, plugin, rules, id' in detail
for flow in (interactive, detail):
    assert flow.index('checkSiteReplyGate(') < flow.index('inspectAllSitePlatforms(')
    assert flow.index('checkSiteReplyGate(') < flow.index('rules.threadScript(')
    assert 'if (gate != "CLEAR")' in flow
    assert 'blockedThreadState(gate)' in flow
assert 'onChecked?.invoke(checked)' in interactive
assert 'if (checked.state == "REPLY_REQUIRED")' in app
assert 'view.loadUrl(threadReadRules.threadUrl(threadBase, requestedThreadId))' in app
assert '(!replySubmitted || reloadCount > 0)' in app
assert 'if (replySubmitted && reloadCount == 0) return' in app
assert 'view.loadUrl(threadReadRules.threadUrl(threadBase, requestedThreadId))' in app
assert 'siteChecked[checkedKey(threadId)] = checked' in interactive
assert 'if (state in setOf("REPLY_REQUIRED", "LOGIN_REQUIRED", "UNRECOGNIZED"))' in app
assert 'python3 tests/check-reply-first-source.py' in workflow
print('PASS M6-14J reply-first gate, supplied HMXZ fixture, original-thread GET and fail-closed extraction')
