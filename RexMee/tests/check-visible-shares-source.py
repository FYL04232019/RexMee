#!/usr/bin/env python3
from pathlib import Path
r = Path(__file__).resolve().parents[1]
p = (r / 'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
core = (r / 'app/src/main/java/com/rexmee/app/core/SearchPresentation.kt').read_text()
version = (r / 'app/build.gradle.kts').read_text()
assert 'versionCode = 43' in version and '0.6.6-m6-03-native-only-shell' in version
search = p[p.index('private fun showSearch()'):p.index('private fun showOrganize()')]
detail = p[p.index('private fun showResourceDetail'):p.index('private fun showSearch()')]
card = search[search.index('siteItems.forEachIndexed { index, item ->'):search.index('if (siteItems.isEmpty()')]
for forbidden in ('statusLabel', 'statusRow', 'siteUiStatus(', 'resourceStatus(', 'displayShares(', '"查看详情', '"复制"', '"回复"', 'copySiteShare(', 'showSiteQuickReplies('):
    assert forbidden not in card, f'Found extra card content: {forbidden}'
assert 'panel.setOnClickListener { showResourceDetail(item) }' in card
assert 'panel.addView(ui.resultTitle(item.hit.title))' in card
assert 'val metadata = "${activePluginName()} · #${item.hit.id}" +' in card
assert 'item.author?.let { " · $it" }' in card
assert 'panel.addView(ui.caption(metadata)' in card
assert 'panel.addView(ui.chips(item.tags)' in card
assert 'panel.contentDescription' in card and '打开资源详情' in card
assert 'if (checkedKey(item.hit.id, item.hit.sourceId) !in siteChecked) startSiteDetailCheck(item.hit.id)' in detail
assert 'SearchPresentation.shareEntries(state.links, state.shareTexts)' in detail
assert 'setOnClickListener { copyDetailShare(copiedValue, entry.isAppCommand) }' in detail
assert 'ui.text(copiedValue, 14f)' in detail
assert 'showSiteQuickReplies(item)' in detail
assert 'ui.action("复制分享链接")' in detail and 'openExternal(url)' not in detail
assert 'return (visibleLinks + visibleCommands).joinToString("\\n\\n")' in core
assert 'if (urlCount + commandCount > 0) return "复制"' in core
assert '"REPLY_REQUIRED" -> "回复"' in core
print('PASS: result cards only title/source/tags, tap opens Detail with full share and actions')
