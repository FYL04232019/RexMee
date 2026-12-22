#!/usr/bin/env python3
"""M4-04: exact one selected detail is fetched; search is read-free."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
p = (r / 'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
version = (r / 'app/build.gradle.kts').read_text()
assert 'versionCode = 43' in version and '0.6.6-m6-03-native-only-shell' in version
nav = p[p.index('private fun showTab('):p.index('private fun drawNavigation(')]
search = p[p.index('private fun showSearch()'):p.index('private fun showOrganize()')]
detail = p[p.index('private fun showResourceDetail('):p.index('private fun showSearch()')]
scanner = p[p.index('private fun startSiteDetailCheck('):p.index('private fun chooseSiteShare(')]
assert 'RexMeeDestinations.SEARCH -> showSearch()' in nav
assert 'startSiteDetailCheck' not in nav and 'nextHmxzAutoItem' not in p
assert 'startSiteDetailCheck' not in search and 'loadUrl(' not in search.split('siteItems.forEachIndexed { index, item ->')[1].split('if (siteItems.isEmpty()')[0]
assert 'panel.setOnClickListener { showResourceDetail(item) }' in search
assert 'if (checkedKey(item.hit.id, item.hit.sourceId) !in siteChecked) startSiteDetailCheck(item.hit.id)' in detail
assert 'private fun startSiteDetailCheck(id: String)' in scanner
assert 'siteDetailId != id' in scanner
assert 'siteItems.none { it.hit.id == id }' in scanner
assert 'webView != null || isFinishing || isDestroyed' in scanner
assert 'CookieManager.getInstance().setAcceptThirdPartyCookies(scanner, false)' in scanner
assert 'val target = rules.threadUrl(plugin.baseUrl, id)' in scanner
assert 'scanner.loadUrl(target)' in scanner
assert scanner.count('loadUrl(') == 1
assert 'view.evaluateJavascript(rules.threadScript(plugin.baseUrl))' in scanner
assert 'parseSiteThreadState(encoded)' in scanner
assert '12000L' in scanner
assert 'if (siteDetailId == id && activeTab == RexMeeDestinations.SEARCH' in scanner
assert 'stopSiteDetailCheck()' in nav
assert 'stopSiteDetailCheck()' in p[p.index('override fun onDestroy()'):p.index('override fun onBackPressed()')]
assert 'stopSiteDetailCheck()' in p[p.index('private fun openBrowser('):p.index('private fun closeBrowser(')]
assert 'showSiteQuickReplies(item)' in detail
assert 'retrySiteDetailCheck(item.hit.id)' in detail
for forbidden in ('hmxzAutoQueue', 'hmxzAttempted', 'hmxzResultRows', 'nextHmxzAutoItem', 'startHmxzAutoCheck', 'updateHmxzResultRow'):
    assert forbidden not in p
for forbidden in ('submitReplyJs(', 'requestSubmit(', 'post-create-', 'quickReplyPrefillJs(', 'evaluateJavascript(HmxzSource.submitReplyJs'):
    assert forbidden not in scanner, f'read-only detail inspector must not POST: {forbidden}'
print('PASS: search cards no thread GET; only selected Resource Detail GET; cancellable, bounded, cached, read-only')
