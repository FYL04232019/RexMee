#!/usr/bin/env python3
"""M6-59: one common Library-style search bar; search behavior stays owned per section."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
ui = root / "app/src/main/java/com/rexmee/app/ui"
shared = (ui / "RexMeeSearchBar.kt").read_text()
discover = (ui / "MainActivity.kt").read_text()
drive = (ui / "QuarkNativeBrowserPanel.kt").read_text()
organize = (ui / "LibraryMediaScanPanel.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

for token in (
    "internal object RexMeeSearchBar", "fun create(",
    "field: EditText", "onSearch: () -> Unit", "RexMeeActionRow(context)",
    "LinearLayout.LayoutParams(0, dp(48), 1f)",
    "rightMargin = dp(8)", "FrameLayout(context).apply",
    "background = roundedFill(context, colors.selected, 12f)",
    "com.rexmee.app.R.drawable.ms_search, colors.accent",
    "FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)",
    "LinearLayout.LayoutParams(dp(48), dp(48))",
    "setOnClickListener { onSearch() }",
):
    assert token in shared, token

# Three entry points consume ONE visual component.
assert 'RexMeeSearchBar.create(this, palette, query,' in discover
assert 'RexMeeSearchBar.create(activity, colors, searchField,' in drive
assert 'RexMeeSearchBar.create(activity, colors, searchField,' in organize
assert 'ui.action("搜索", true)' not in discover
assert 'val searchHost = FrameLayout(activity).apply {' not in drive

# Existing domain-specific actions and subordinate controls remain.
assert 'activeSearchRefresh = { searchNow() }' in discover
assert 'sitePluginRuntime.begin(plugin.id, SitePluginAction.SEARCH)' in discover
assert 'form.addView(sourceSelector,' in discover
assert 'searchField.addTextChangedListener' in organize
assert 'displayRows()' in organize
assert 'view.addView(browserPath.apply {' in organize
assert 'searchHandler.postDelayed(next, 400L)' in drive
assert 'private fun submitSearch()' in drive
assert 'else QuarkCloudSearch.search(query, page, cookie, ua)' in drive
assert 'breadcrumbCard.addView(breadcrumb,' in drive
assert 'setPadding(dp(16), dp(12), dp(16), dp(12))' in drive
assert 'requestMethod = "POST"' not in shared

assert 'versionCode = 126' in gradle
assert 'versionName = "0.6.89-m6-62-unified-floating-chrome"' in gradle
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
assert 'python3 tests/check-m6-59-unified-search.py' in workflow
print("PASS M6-59: shared Library-style search row with preserved section behavior")
