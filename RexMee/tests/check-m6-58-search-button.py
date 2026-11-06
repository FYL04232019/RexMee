#!/usr/bin/env python3
"""M6-58: restore the tappable search action inside the Quark search input."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
screen = (root / "app/src/main/java/com/rexmee/app/ui/QuarkNativeBrowserPanel.kt").read_text()
main = (root / "app/src/main/java/com/rexmee/app/ui/MainActivity.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

# Search icon belongs inside the filled field, not outside the white search card.
assert 'val searchHost = FrameLayout(activity).apply {' in screen
assert 'searchField.setPadding(dp(12), dp(10), dp(60), dp(10))' in screen
assert 'addView(searchField, FrameLayout.LayoutParams(-1, -1))' in screen
assert 'contentDescription = "执行网盘搜索"' in screen
assert 'com.rexmee.app.R.drawable.ms_search, colors.secondaryText' in screen
assert 'FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)' in screen
assert 'addView(searchButton, FrameLayout.LayoutParams(dp(48), -1,' in screen
assert 'Gravity.END or Gravity.CENTER_VERTICAL' in screen
assert 'setOnClickListener { submitSearch() }' in screen
assert 'searchRow.addView(searchHost, LinearLayout.LayoutParams(-1, dp(48)))' in screen
assert 'searchCard.addView(searchRow, LinearLayout.LayoutParams(-1, dp(48)))' in screen
assert 'private fun submitSearch() {' in screen
assert 'activeQuery = query' in screen and 'QuarkCloudSearch.search(query, page, cookie, ua)' in screen
assert 'fun toggleSearch() {' in screen and 'activeQuarkBrowser?.toggleSearch()' in main
assert 'versionCode = 122' in gradle
assert 'versionName = "0.6.85-m6-58-search-button"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow
assert 'python3 tests/check-m6-58-search-button.py' in workflow
print("PASS M6-58: visible in-field search button and connected cloud search")
