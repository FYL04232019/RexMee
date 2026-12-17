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
assert 'finishThread("", true)' in app and 'siteChecked.remove(checkedKey(it.hit.id))' in app
assert 'replySubmitted && currentThreadId(url) == requestedThreadId' in app
assert 'quickReplyChoice = null)' in app and '.submitJs(' not in app
assert 'if (!siteFormVisible) finishThread(' in app and '网站操作超时' in app
assert app.index('reply.inspectFormJs(') < app.index('reply.prefillJs(')
assert 'siteChecked[checkedKey(threadId)] = checked' in interactive
assert 'if (state in setOf("REPLY_REQUIRED", "LOGIN_REQUIRED", "UNRECOGNIZED"))' in app
assert 'python3 tests/check-reply-first-source.py' in workflow
print('PASS M6-14J reply-first gate, supplied HMXZ fixture, original-thread GET and fail-closed extraction')

# Execute the actual script bodies against a local DOM fixture. Substitute only
# the host-generated selector literals and the previously tested URL guard.
import subprocess, json
reply = (root/'app/src/main/java/com/rexmee/app/core/SiteReplyRules.kt').read_text()
def js(name):
    src = reply.split('fun '+name+'(',1)[1].split('"""',2)[1]
    form = reply.split('fun formCheck(',1)[1].split('"""',2)[1]
    src = src.replace('${formCheck(threadId)}',form).replace('${guard(base,read,threadId)}','true')
    return re.sub(r'\$\{literal\((.*?)\)\}',lambda m:json.dumps({
        'postPath(threadId)':'/reply-1.htm','optionIndex.toString()':'1',
        'quickReplies[optionIndex-1]':'thanks'}.get(m[1],m[1])),src)
inspect, choose = js('inspectFormJs'), js('prefillJs')
assert 'dispatchEvent' not in inspect and 'requestSubmit' not in choose
subprocess.run(['node','-'],input='const inspect='+json.dumps(inspect)+',choose='+json.dumps(choose)+';'+"""
const assert=require('node:assert/strict');
const location={origin:'https://fixture.invalid',href:'https://fixture.invalid/thread-1.htm'};
for(const captcha of [false,true]) for(const automatic of [false,true]){
 let changes=0, posts=0, login=false, listener, valid=false;
 const message={value:''}, code={value:''};
 function siteSubmit(){listener(); if(!captcha||code.value==='human')posts++;}
 const select={options:[{value:'1',textContent:'thanks'}],dispatchEvent(e){
   assert.equal(e.type,'change'); changes++; message.value='thanks'; if(automatic)siteSubmit();
 }};
 const fields={optionSelector:select,messageSelector:message,captchaInputSelector:captcha?code:null,submitButtonSelector:{}};
 const form={method:'post',action:'/reply-1.htm',isConnected:true,querySelector:k=>fields[k],
   addEventListener:(k,f)=>listener=f,scrollIntoView(){}};
 const document={readyState:'loading',querySelector:k=>k==='formSelector'?form:login};
 const state=s=>JSON.parse(eval(s)).state;
 assert.equal(state(inspect),'LOADING');document.readyState='complete';
 login=true;assert.equal(state(inspect),'LOGIN');login=false;
 form.isConnected=false;assert.equal(state(inspect),'FORM_MISSING');form.isConnected=true;
 form.action='/changed';assert.equal(state(inspect),'FORM_CHANGED');form.action='/reply-1.htm';
 assert.equal(state(inspect),captcha?'CAPTCHA':'PLAIN');assert.equal(changes,0);assert.equal(posts,0);
 assert.equal(state(choose),automatic?'SITE':'FILLED');assert.equal(changes,1);
 assert.equal(posts,automatic&&!captcha?1:0);
 if(captcha)code.value='human';
 if(!automatic||captcha)siteSubmit();
 assert.equal(posts,1);assert.equal(changes,1);
}
""",text=True,check=True)
