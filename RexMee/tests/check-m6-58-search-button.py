#!/usr/bin/env python3
"""M6-58: restore the tappable search action inside the Quark search input."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
screen = (root / "app/src/main/java/com/rexmee/app/ui/QuarkNativeBrowserPanel.kt").read_text()
main = (root / "app/src/main/java/com/rexmee/app/ui/MainActivity.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

# M6-59 moves the action into the shared Library-style external button,
# retaining the M6-58 guarantee that a visible icon executes the cloud search.
shared = (root / "app/src/main/java/com/rexmee/app/ui/RexMeeSearchBar.kt").read_text()
assert 'val searchRow = RexMeeSearchBar.create(activity, colors, searchField,' in screen
assert '"执行网盘搜索") { submitSearch() }' in screen
assert 'contentDescription = description' in shared
assert 'com.rexmee.app.R.drawable.ms_search, colors.accent' in shared
assert 'LinearLayout.LayoutParams(dp(48), dp(48))' in shared
assert 'setOnClickListener { onSearch() }' in shared
assert 'searchCard.addView(searchRow, LinearLayout.LayoutParams(-1, dp(48)))' in screen
assert 'private fun submitSearch() {' in screen
assert 'activeQuery = query' in screen and 'QuarkCloudSearch.search(query, page, cookie, ua)' in screen
assert 'fun toggleSearch() {' in screen and 'activeQuarkBrowser?.toggleSearch()' in main
assert 'versionCode = 126' in gradle
assert 'versionName = "0.6.89-m6-62-unified-floating-chrome"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow
assert 'python3 tests/check-m6-58-search-button.py' in workflow
print("PASS M6-58: visible in-field search button and connected cloud search")
