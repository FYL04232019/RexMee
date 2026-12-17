#!/usr/bin/env python3
"""HMXZ unlocked-resource grouping must preserve the title/sharing boundaries."""
from pathlib import Path
from html.parser import HTMLParser

root = Path(__file__).resolve().parents[1]
html = (root/'tests/fixtures/hmxz-unlocked-resource-groups.html').read_text()
read = (root/'app/src/main/java/com/rexmee/app/core/SiteReadRules.kt').read_text()
activity = (root/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
presentation = (root/'app/src/main/java/com/rexmee/app/core/SearchPresentation.kt').read_text()
workflow = (root.parent/'.github/workflows/build.yml').read_text()

title_a = '大话西游之月光宝盒[国粤多音轨+粤语配音+中文字幕].1995.1080p.BluRay.Remux.AVC.DTS-HD.MA.6.1.2Audio-SONYHD'
title_b = '大话西游之月光宝盒[国粤多音轨+简繁英字幕].1995.1080p.USA.BluRay.x265.10bit.DTS.2Audio-QuickIO'
url = 'https://pan.quark.cn/s/f1c700000002'
command = '/~Fixture0001~:/'
assert html.index(title_a) < html.index(url) < html.index('提取码：tS03')
assert html.index('提取码：tS03') < html.index(title_b) < html.index(command)
assert html.count(url) == 2  # href and visible text; one underlying URL
assert html.count('提取码：tS03') == 1 and html.count(command) == 1

# A prior read-only gate must precede any share extraction or title binding.
gate = read.split('fun replyGateScript(base: String): String {')[1].split(
    'fun threadScript(base: String): String {')[0]
thread = read.split('fun threadScript(base: String): String {')[1]
assert 'querySelectorAll(${js(linkSelector)})' not in gate
assert thread.index('if (warning.includes(${js(replyWarning)}))') < thread.index('const anchors =')
for marker in ('const blocks = Array.from(body.querySelectorAll',
               'title = visibleText.replace', 'pendingLink.passcode = localCodes[0]',
               'entries:entries.slice(0,10)', 'allowedLinks.has(url)', 'allowedCommands.has(command)'):
    assert marker in thread, marker
assert "pendingLink = null;" in thread and "kind:'app',title:title" in thread
assert "entries = entries" in activity
assert 'candidate.optString("title")' in activity
assert 'raw !in shareTexts else raw !in links' in activity
assert 'val entryCode = if (state.entries.isNotEmpty()) entry.passcode' in activity
assert 'copyTile.addView(ui.text(entry.title, 14f, true)' in activity
assert 'platformLink?.passcode ?: state.passcode.takeIf { state.links.size == 1 }' in activity
assert 'val title: String = "", val passcode: String? = null' in presentation
assert 'python3 tests/check-hmxz-resource-titles-source.py' in workflow
print('PASS HMXZ grouped titles, per-record access codes, bounded fallback, reply-first gate')
