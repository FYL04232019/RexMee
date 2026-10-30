#!/usr/bin/env python3
"""M6-14A Discover is the official Douban website, without an API key or scraping."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
src=root/'app/src/main/java/com/rexmee/app'
panel=(src/'ui/DiscoveryPanel.kt').read_text()
main=(src/'ui/MainActivity.kt').read_text()
nav=(src/'core/NavigationConfig.kt').read_text()
icons=(src/'ui/RexMeeUi.kt').read_text()
workflow=(root.parent/'.github/workflows/build.yml').read_text()
assert 'const val SEARCH = 2' in nav and 'SEARCH -> "发现"' in nav
assert 'RexMeeDestinations.SEARCH -> com.rexmee.app.R.drawable.ms_explore' in icons
assert 'private var discoveryMode = true' in main
assert 'DiscoveryPanel(this, palette) { title ->' in main
assert 'homeScroll.visibility = View.GONE' in main
assert 'discoveryHost.visibility = View.VISIBLE' in main
assert 'panel.attach(discoveryHost)' in main
assert 'pageArea.addView(homeScroll' in main and 'pageArea.addView(discoveryHost' in main
assert 'activeDiscoveryPanel?.goBack() == true' in main
assert 'siteQuery = title' in main and 'discoveryMode = false' in main
assert 'private fun showResourceDetail(' in main
assert 'siteItems.forEach { item ->' in main
assert 'openBrowser(url, siteSearch = true)' in main
assert 'activeSearchPluginId = plugin.id' in main
assert 'https://movie.douban.com/explore' in panel
assert 'https://movie.douban.com/chart' in panel
assert 'https://movie.douban.com/top250' in panel
assert 'fun goBack(): Boolean' in panel and 'web.goBack()' not in panel # view handles its own history
assert 'javaScriptEnabled = true' in panel and 'domStorageEnabled = true' in panel
assert 'allowFileAccess = false' in panel and 'allowContentAccess = false' in panel
assert 'instanceFollowRedirects' not in panel # no URLConnection scraping
assert 'uri.scheme.equals("https", true)' in panel and 'host.endsWith(".douban.com")' in panel
assert 'request.isForMainFrame' in panel
assert 'handler.cancel()' in panel
assert 'CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)' in panel
assert 'shouldOverrideUrlLoading' in panel
assert 'Intent.ACTION_VIEW' in panel
assert '搜索资源' in panel and '按片名搜索资源' in panel
assert 'board.primaryClip' in panel and 'searchResource(name)' in panel
assert 'fun dispose()' in panel and 'web.destroy()' in panel
assert 'rexmee.discovery.v1' in main and 'removed_tmdb_discover' in main
assert 'TMDB' not in panel and 'TMDB' not in (root/'app/build.gradle.kts').read_text()
assert not (src/'core/DiscoveryCatalog.kt').exists()
assert not (src/'storage/DiscoverySettingsStore.kt').exists()
assert 'python3 tests/check-discover-source.py' in workflow
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
assert 'versionCode = 63' in (root/'app/build.gradle.kts').read_text()
print('PASS M6-14A Douban official WebView Discover, browser fallback and original resource search')
