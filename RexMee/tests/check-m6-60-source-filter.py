#!/usr/bin/env python3
"""M6-60: source selection remains intact when inline search moves to floating pills."""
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
assert 'android:viewportWidth="960"' in icon
assert 'leadingIcon: Int? = null' in shared
assert 'onLeading: (() -> Unit)? = null' in shared
assert 'if (leadingIcon != null && onLeading != null)' in shared
assert 'LinearLayout.LayoutParams(dp(48), dp(48)).apply {' in shared
assert 'rightMargin = dp(8)' in shared
assert 'LinearLayout.LayoutParams(0, -2, 1f)' in shared
assert 'LinearLayout.LayoutParams(dp(48), dp(48))' in shared

assert 'choices = availablePlugins.map { spec ->' in search
assert 'selected = spec.id == activeSearchPluginId' in search
assert 'chooseSearchProvider(spec.id)' in search
assert 'siteQuery = keyword' in search
assert 'scopeLabel = if (activeSearchPluginId.isNotBlank())' in search
assert 'floatingSearch.configure(RexMeeFloatingSearch.Spec(' in search
assert 'RexMeeSearchBar.create(this, palette, query,' not in search
assert 'sourceSelector' not in search

assert 'actionIcon = com.rexmee.app.R.drawable.ms_more_horiz' in search
assert 'RexMeeDialogs.options(this, "资源搜索",' in search
assert 'arrayOf("登录", "来源管理")' in search
assert 'showSourceAuthentication(activePluginName(), url, sourcePluginId = activeSearchPluginId)' in search
assert 'showTab(RexMeeDestinations.SOURCES)' in search
assert '"其他收藏站点"' not in search
assert 'content.addView(ui.action("登录")' not in search

assert 'beginAuthorizedSiteAction(plugin.id, SitePluginAction.SEARCH)' in search
assert 'openBrowser(url, siteSearch = true)' in search
assert 'activeSearchRefresh = { searchNow(siteQuery) }' in search
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
assert 'python3 tests/check-m6-60-source-filter.py' in workflow
print("PASS M6-60: independent site source pills and toolbar menu, signed release contract")
