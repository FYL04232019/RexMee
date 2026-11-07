#!/usr/bin/env python3
"""M6-60: Material Symbols filter_list site picker, triple search row and top overflow."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
ui = root / "app/src/main/java/com/rexmee/app/ui"
main = (ui / "MainActivity.kt").read_text()
shared = (ui / "RexMeeSearchBar.kt").read_text()
search = main.split('private fun showSearch() {', 1)[1].split('private fun showOrganize() {', 1)[0]
icon = (root / "app/src/main/res/drawable/ms_filter_list.xml").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

assert "Official Google Material Symbols Outlined: filter_list" in icon
assert 'android:viewportWidth="24"' in icon
assert 'leadingIcon: Int? = null' in shared
assert 'onLeading: (() -> Unit)? = null' in shared
assert 'if (leadingIcon != null && onLeading != null)' in shared
assert 'LinearLayout.LayoutParams(dp(48), dp(48)).apply {' in shared
assert 'rightMargin = dp(8)' in shared
assert 'LinearLayout.LayoutParams(0, dp(48), 1f)' in shared
assert 'LinearLayout.LayoutParams(dp(48), dp(48))' in shared

assert 'leadingIcon = com.rexmee.app.R.drawable.ms_filter_list' in search
assert 'leadingDescription = "展开搜索站点列表"' in search
assert 'sourceSelector.visibility = if (siteExpanded) View.VISIBLE else View.GONE' in search
assert 'visibility = View.GONE' in search
assert 'siteQuery = query.text.toString()' in search
assert 'sourceSelector.visibility = View.GONE' in search
assert 'activeSearchPluginId = spec.id' in search
assert 'sourceRow.addView(pill' in search
assert 'form.addView(sourceSelector,' in search
assert '"搜索资源")' not in search  # toolbar searches use an icon
assert 'RexMeeSearchBar.create(this, palette, query,' in search

assert 'actionIcon = com.rexmee.app.R.drawable.ms_more_horiz' in search
assert 'RexMeeDialogs.options(this, "资源搜索",' in search
assert 'arrayOf("登录 / 授权", "来源管理")' in search
assert 'showSourceAuthentication(activePluginName(), url)' in search
assert 'showTab(RexMeeDestinations.SOURCES)' in search
assert '"其他收藏站点"' not in search
assert 'content.addView(ui.action("登录 / 授权")' not in search

assert 'sitePluginRuntime.begin(plugin.id, SitePluginAction.SEARCH)' in search
assert 'openBrowser(url, siteSearch = true)' in search
assert 'activeSearchRefresh = { searchNow() }' in search
assert 'versionCode = 126' in gradle
assert 'versionName = "0.6.89-m6-62-unified-floating-chrome"' in gradle
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
assert 'python3 tests/check-m6-60-source-filter.py' in workflow
print("PASS M6-60: triple search row, collapsible site chooser, toolbar menu, signed release contract")
