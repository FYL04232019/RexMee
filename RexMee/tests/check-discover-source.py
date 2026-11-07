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
assert 'siteItems.forEach { item ->' in main
assert 'openBrowser(url, siteSearch = true)' in main
assert 'activeSearchPluginId = plugin.id' in main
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
assert '"TMDB 数据源"' in main
assert 'fun token()' in store and 'fun clear()' in store
assert 'action("测试连接")' in tmdb_settings
assert 'action("清除令牌")' in tmdb_settings
assert 'fun dispose()' in panel
# M6-14D: poster-only metadata overlays and theme-safe rounded frame.
assert 'clipToOutline = true' in panel
assert 'private fun overlayBadge(label: String, fill: Int, goldOutline: Boolean = false): TextView' in panel
assert 'ui.text(label, 9f, true)' in panel
assert 'includeFontPadding = false' in panel
assert 'background = roundedFill(activity, fill, 4f)' in panel
assert 'setPadding(dp(3), 0, dp(3), 0)' in panel
assert panel.count('FrameLayout.LayoutParams(-2, dp(16), Gravity.') == 1  # rating only; year now shares footer row
assert 'FrameLayout.LayoutParams(dp(9), dp(9), Gravity.TOP or Gravity.START)' in panel
assert 'setColor(if (isSeries) seriesDotColor else movieDotColor)' in panel
assert 'GradientDrawable.OVAL' in panel
assert 'private fun styleCategoryChip(chip: TextView, category: DiscoveryCategory, selected: Boolean)' in panel
assert 'DiscoveryCategory.MOVIES, DiscoveryCategory.TOP_RATED -> movieDotColor' in panel
assert 'DiscoveryCategory.SERIES -> seriesDotColor' in panel
assert 'Color.rgb(255, 241, 224)' in panel
assert 'Color.rgb(255, 247, 225)' in panel
assert 'ui.caption("影视发现 · 点击海报可搜索对应资源站资源")' not in panel
assert 'background = roundedFill(activity, colors.subtle, 6f)' in panel
assert 'typeBadge' not in panel
assert 'leftMargin = dp(6)' in panel and 'topMargin = dp(6)' in panel  # film/series dot
assert 'rightMargin = dp(5)' in panel and 'setPadding(dp(6), 0, dp(5), dp(5))' in panel  # rating / footer insets
assert 'FrameLayout.LayoutParams(-2, dp(16), Gravity.TOP or Gravity.END)' in panel
assert 'LinearLayout.LayoutParams(-2, dp(16))' in panel
assert 'FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)' in panel
assert 'String.format(Locale.US, "%.1f", score)' in panel
assert 'val ratingBadge = overlayBadge(' in panel
assert 'val yearBadge = overlayBadge(movie.year,' in panel
assert 'android.R.drawable.btn_star_big_on' not in panel
assert 'val star = ImageView' not in panel
assert 'LayoutParams(dp(13), dp(13))' not in panel
assert 'ui.text(movie.title, 11f, true)' in panel
assert 'maxLines = 1' in panel
assert 'isSingleLine = true' in panel
assert 'ellipsize = TextUtils.TruncateAt.END' in panel
assert 'LinearLayout.LayoutParams(0, dp(18), 1f)' in panel
assert 'col.addView(ui.text(movie.title' not in panel
assert 'GradientDrawable.Orientation.BOTTOM_TOP' in panel
assert 'FrameLayout.LayoutParams(-1, dp(48), Gravity.BOTTOM)' in panel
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
assert 'TMDB %.1f' not in panel and ' · TMDB · ' not in panel
assert 'https://movie.douban.com' not in panel
assert 'removed_tmdb_discover' not in main
assert 'discoveryHost' not in main
assert 'private fun enterMovieName' not in panel
assert 'Discover is the main destination' in main
assert 'python3 tests/check-discover-source.py' in workflow
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
# Version identity is validated centrally in the signed Release workflow.
print('PASS M6-14I Discover under shared primary toolbar, poster metadata and source search intact')
