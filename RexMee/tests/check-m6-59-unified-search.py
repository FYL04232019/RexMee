#!/usr/bin/env python3
"""M6-59: shared search behavior survives replacement of duplicated inline rows."""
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
    "LinearLayout.LayoutParams(0, -2, 1f)",
    "rightMargin = dp(8)", "FrameLayout(context).apply",
    "SurfaceInk.ordinary(this,description,colors,12f)",
    "com.rexmee.app.R.drawable.ms_search, colors.accent",
    "FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)",
    "LinearLayout.LayoutParams(dp(48), dp(48))",
    "setOnClickListener { onSearch() }",
):
    assert token in shared, token

# Three page-level entry points now consume one floating controller.
floating = (ui / "RexMeeFloatingSearch.kt").read_text()
assert 'internal class RexMeeFloatingSearch(' in floating
assert 'contentHost.addView(floatingSearch.view, FrameLayout.LayoutParams(-1, -1))' in discover
assert 'val searchAction = FrameLayout(this).apply' not in discover
assert 'searchCard.visibility = View.GONE' in drive
assert 'val toolbar = RexMeeSearchBar.create' not in organize
assert 'ui.action("搜索", true)' not in discover

# Existing domain-specific actions and subordinate controls remain.
assert 'activeSearchRefresh = { searchNow(siteQuery) }' in discover
assert 'beginAuthorizedSiteAction(plugin.id, SitePluginAction.SEARCH)' in discover
assert 'choices = availablePlugins.map { spec ->' in discover
assert 'searchField.addTextChangedListener' in organize
assert 'displayRows()' in organize
assert 'view.addView(browserPath, LinearLayout.LayoutParams(-1, -2).apply {' in organize
assert 'searchHandler.postDelayed(next, 400L)' in drive
assert 'private fun submitSearch()' in drive
assert 'if (query == null) readFolder(fid, page, cookie, ua) else searchDrive(query, page, cookie, ua)' in drive
assert 'breadcrumbCard.showPath(stack.mapIndexed' in drive
assert 'setPadding(dp(16), dp(12), dp(16), dp(12))' in drive
assert 'requestMethod = "POST"' not in shared

assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
assert 'python3 tests/check-m6-59-unified-search.py' in workflow
print("PASS M6-59: one floating search entry with preserved search business logic")
