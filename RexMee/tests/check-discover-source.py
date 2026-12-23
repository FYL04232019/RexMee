#!/usr/bin/env python3
"""M6-14: Discover is the first stable destination and real TMDB poster wall."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
core=(root/'app/src/main/java/com/rexmee/app/core/DiscoveryCatalog.kt').read_text()
panel=(root/'app/src/main/java/com/rexmee/app/ui/DiscoveryPanel.kt').read_text()
tmdb_settings=(root/'app/src/main/java/com/rexmee/app/ui/TmdbSettingsDialog.kt').read_text()
store=(root/'app/src/main/java/com/rexmee/app/storage/DiscoverySettingsStore.kt').read_text()
main=(root/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
navigation=(root/'app/src/main/java/com/rexmee/app/core/NavigationConfig.kt').read_text()
icons=(root/'app/src/main/java/com/rexmee/app/ui/RexMeeUi.kt').read_text()
workflow=(root.parent/'.github/workflows/build.yml').read_text()
assert 'const val SEARCH = 2' in navigation
assert 'SEARCH -> "发现"' in navigation
assert 'const val SOURCES = 0' in navigation and 'const val DRIVES = 1' in navigation
assert 'RexMeeDestinations.SEARCH -> com.rexmee.app.R.drawable.ms_explore' in icons
assert (root/'app/src/main/res/drawable/ms_explore.xml').exists()
assert 'private var discoveryMode = true' in main
assert 'private fun showSearch()' in main
assert 'if (discoveryMode)' in main
assert 'DiscoveryPanel(this, palette, discoverySettings,' in main
assert 'launchDiscoveryResourceSearch(title)' in main
assert 'discoveryMode = false' in main
assert 'private fun showResourceDetail(' in main
assert 'siteItems.forEachIndexed { index, item ->' in main
assert 'groupRow(panel, index, siteItems.size)' in main
assert 'openBrowser(url, siteSearch = true)' in main
assert 'chooseSearchProvider(plugin.id)' in main
assert 'CredentialVault()' in store
assert 'vault.encrypt(value)' in store and 'vault.decrypt(encrypted)' in store
assert 'rexmee.discovery.v1' in store
assert 'https://$API_HOST/3/' in core and 'Authorization", "Bearer $token"' in core
assert 'requestMethod = "GET"' in core and 'instanceFollowRedirects = false' in core
assert 'image.tmdb.org/t/p/w342' in core
assert 'DiscoveryCategory.TRENDING' in panel
assert 'searchResource(movie.title)' in panel and 'searchResource("")' not in panel
assert 'This product uses the TMDB API but is not endorsed or certified by TMDB.' in tmdb_settings
assert 'TMDB 评分，不是豆瓣评分' not in tmdb_settings  # M6-46 prohibits explanatory copy
assert 'This product uses the TMDB API but is not endorsed or certified by TMDB.' not in panel
assert 'TMDB 数据源设置' not in panel and '设置 TMDB 令牌' not in panel
assert 'private fun showTmdbSettings()' in main
assert 'TmdbSettingsDialog(this, palette, discoverySettings)' in main
assert '"配置", arrayOf("TMDB")) { showTmdbSettings() }' in main and '"TMDB 数据源"' in tmdb_settings
assert 'fun token()' in store and 'fun clear()' in store
assert 'action("测试连接")' in tmdb_settings
assert 'action("清除令牌")' in tmdb_settings
assert 'fun dispose()' in panel
# Discovery layout keeps the artwork clear and puts its metadata below it.
artwork=(root/'app/src/main/java/com/rexmee/app/ui/RexMeeArtwork.kt').read_text()
assert 'ArtworkGeometry.frame(activity, colors.subtle)' in panel and 'RexMeeArtworkView(activity)' in panel
assert 'clipToOutline = true' in artwork and 'RADIUS_DP = 8f' in artwork
assert 'GradientDrawable.Orientation' not in panel and 'DiffuseDrawable(field)' in panel
assert 'floatArrayOf(small, small, large, large, small, small, large, large)' in panel
assert 'Color.WHITE' in panel
assert 'if (selected) View.VISIBLE else View.INVISIBLE' in panel
assert 'chip.isSelected = selected' in panel
assert 'chip.paint.isFakeBoldText = selected' in panel
assert 'Color.rgb(255, 241, 224)' not in panel
assert 'GradientDrawable.OVAL' not in panel and 'mediaDot' not in panel
assert 'BOTTOM_TOP' not in panel and 'Gravity.BOTTOM' not in panel
assert 'FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END)' in panel
rating_badge = panel.split('val ratingBadge = ', 1)[1].split('posterFrame.addView(ratingBadge', 1)[0]
assert 'ui.text(String.format(Locale.US, "%.1f", score), 9f, true)' in rating_badge
assert 'badgeSurface(DiscoveryPalette.ratingBadge(), 5, 10)' in rating_badge
assert 'Typeface.create("sans-serif", Typeface.BOLD)' in rating_badge
assert 'setLineSpacing(0f, 1f)' in rating_badge
assert all(name not in rating_badge for name in ('minHeight', 'minimumHeight', 'setMinHeight', 'setMinimumHeight', 'setLineHeight'))
assert 'setPadding(dp(6), dp(1), dp(6), dp(1))' in rating_badge
assert 'ui.text(movie.title, 11f, true)' in panel
assert 'isSingleLine = true' in panel and 'ellipsize = TextUtils.TruncateAt.END' in panel
assert 'footer.addView(posterTitle, LinearLayout.LayoutParams(0, -2, 1f))' in panel
assert 'val year = ui.text(movie.year, 10f, secondary = true)' in panel
assert 'colors.pageSecondaryText()' in panel
assert panel.index('col.addView(posterFrame') < panel.index('col.addView(footer')
assert 'posterFrame.addView(footer' not in panel
assert 'if (series) "剧集" else "电影"' in panel
assert 'android.R.drawable.btn_star_big_on' not in panel
assert 'ui.caption("影视发现 · 点击海报可搜索对应资源站资源")' not in panel
assert 'val searchButton = FrameLayout(activity)' not in panel
assert 'ui.heading("发现")' not in panel
floating=(root/'app/src/main/java/com/rexmee/app/ui/RexMeeFloatingSearch.kt').read_text()
assert 'com.rexmee.app.R.drawable.ms_search' in floating
assert 'contentHost.addView(floatingSearch.view, FrameLayout.LayoutParams(-1, -1))' in main
assert 'setMainToolbar(index)' in main
assert 'RexMeeDestinations.SEARCH -> setToolbar("发现")' in main
assert 'actionLabel = "搜索资源"' not in main
assert 'siteQuery = ""' in main
assert 'panel.addView(strip, LinearLayout.LayoutParams(-1, -2).apply {' in panel
assert 'bottomMargin = dp(10)' in panel
assert 'col.addView(ui.caption(' not in panel
grid, detail = panel.split("private fun detail(", 1)
assert "TMDB %.1f" not in grid and " · TMDB · " not in panel
assert detail.count('String.format(Locale.US, "TMDB %.1f", it)') == 1
assert 'https://movie.douban.com' not in panel
assert 'removed_tmdb_discover' not in main
assert 'discoveryHost' not in main
assert 'private fun enterMovieName' not in panel
assert 'Discover is the main destination' in main
assert 'python3 tests/check-discover-source.py' in workflow
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
# Version identity is validated centrally in the signed Release workflow.
print('PASS M6-14I Discover under shared primary toolbar, clear poster artwork, metadata row, and source search intact')
