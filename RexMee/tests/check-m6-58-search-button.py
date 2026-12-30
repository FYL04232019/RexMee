#!/usr/bin/env python3
"""M6-58 search execution survives relocation above the independent AI circle."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
screen = (root / "app/src/main/java/com/rexmee/app/ui/QuarkNativeBrowserPanel.kt").read_text()
main = (root / "app/src/main/java/com/rexmee/app/ui/MainActivity.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

# M6-67: the sole visible page-level search circle executes the existing cloud GET.
floating = (root / "app/src/main/java/com/rexmee/app/ui/RexMeeFloatingSearch.kt").read_text()
assert 'com.rexmee.app.R.drawable.ms_search' in floating
assert 'FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)' in floating
assert 'spec.submit(value)' in floating
assert 'floatingSearch.configure(RexMeeFloatingSearch.Spec(' in main
assert 'activeQuarkBrowser?.searchFromFloating(keyword)' in main
assert 'fun searchFromFloating(keyword: String)' in screen
assert 'searchField.setText(query)' in screen
assert 'submitSearch()' in screen
assert 'searchCard.visibility = View.GONE' in screen
assert 'private fun submitSearch() {' in screen
assert 'activeQuery = query' in screen and 'if (query == null) readFolder(fid, page, cookie, ua) else searchDrive(query, page, cookie, ua)' in screen
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow
assert 'python3 tests/check-m6-58-search-button.py' in workflow
print("PASS M6-58: AI-aligned search button retains verified cloud search")
