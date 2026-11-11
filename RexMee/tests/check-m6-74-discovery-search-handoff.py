#!/usr/bin/env python3
"""M6-74: Discover's search and poster action both launch a real resource query once."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
ui = root / "app/src/main/java/com/rexmee/app/ui"
main = (ui / "MainActivity.kt").read_text()
poster = (ui / "DiscoveryPanel.kt").read_text()
floating = (ui / "RexMeeFloatingSearch.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

handoff = main.split("private fun launchDiscoveryResourceSearch(keyword: String) {", 1)[1].split(
    "/** Discover is the main destination", 1)[0]
for token in ("val query = keyword.trim()", "siteQuery = query",
              "pendingDiscoveryResourceSearch = query.takeIf { it.isNotEmpty() }",
              "discoveryMode = false", "showTab(RexMeeDestinations.SEARCH)"):
    assert token in handoff, token

screen = main.split("private fun showSearch() {", 1)[1].split(
    "private fun configureOrganizeFloatingSearch(", 1)[0]
discover = screen.split("if (discoveryMode) {", 1)[1].split("siteDetailId = null", 1)[0]
assert "submit = { keyword -> launchDiscoveryResourceSearch(keyword) }" in discover
assert "searchResource = { title -> launchDiscoveryResourceSearch(title) }" in discover
assert ".setPositiveButton(\"搜索\") { _, _ -> searchResource(movie.title) }" in poster
assert ".setPositiveButton(\"搜索资源\")" not in poster

assert "fun searchNow(keyword: String)" in screen
assert "openBrowser(url, siteSearch = true)" in screen
assert "activeSearchRefresh = { searchNow(siteQuery) }" in screen
assert "submit = { keyword -> searchNow(keyword) }" in screen
assert "choices = availablePlugins.map { spec ->" in screen
assert 'val pendingQuery = pendingDiscoveryResourceSearch' in screen
assert 'pendingDiscoveryResourceSearch = null' in screen
assert "if (!pendingQuery.isNullOrBlank()) searchNow(pendingQuery)" in screen
assert screen.index("val pendingQuery = pendingDiscoveryResourceSearch") > screen.index(
    "submit = { keyword -> searchNow(keyword) }")
assert "siteBrowserBusySink = loadingSink().also { it(true) }" in main

assert "spec.submit(value)" in floating
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
assert "python3 tests/check-m6-74-discovery-search-handoff.py" in workflow
print("PASS M6-74: both Discover actions begin native resource search exactly once")
