#!/usr/bin/env python3
"""M6-74: Discover defaults to TMDB and hands a selected source to resource search once."""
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
assert "configureDiscoverySearch(panel)" in discover
picker = main.split("private fun configureDiscoverySearch(", 1)[1].split(
    "/** Discover is the main destination", 1)[0]
assert 'Choice("TMDB", selected = source == null, key = "plugin:extension:" + com.rexmee.app.core.extensions.MetadataPluginPolicy.PLUGIN_ID)' in picker
assert "choices = listOf(tmdb) + alternatives" in picker
assert "panel.searchTitles(query)" in picker and "launchDiscoveryResourceSearch(query)" in picker
assert "onCollapse = source?.let" in picker and "active?.onCollapse?.invoke()" in floating
assert "configureDiscoverySearch(panel, keyword = floatingSearch.currentQuery())" in picker
assert "providerPreferences.select" not in picker
assert "restoreDiscoveryResourceSelection()" in main
assert "MetadataCapabilityHost.searchTitles(query, p, token)" in poster
assert "append(uniqueTitles)" in poster and "fun clearTitleSearch(): Boolean" in poster
assert "searchResource = { title -> launchDiscoveryResourceSearch(title) }" in discover
detail = poster.split("private fun detail(", 1)[1].split("private class BadgeRows", 1)[0]
assert detail.count("setOnClickListener") == 1 and "titleLink.setOnClickListener" in detail
assert detail.count("searchResource(movie.title)") == 1 and ".setPositiveButton(" not in detail
assert poster.count("MetadataCapabilityHost.discoveryDetail(") == detail.count("MetadataCapabilityHost.discoveryDetail(") == 1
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
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
assert "python3 tests/check-m6-74-discovery-search-handoff.py" in workflow
print("PASS M6-74: Discover searches TMDB by default, or the temporarily selected source")
