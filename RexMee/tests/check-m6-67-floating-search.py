#!/usr/bin/env python3
"""M6-67: one context-aware floating search entry above AI, no duplicate rows."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
ui=root/'app/src/main/java/com/rexmee/app/ui'
get=lambda n:(ui/n).read_text()
main=get('MainActivity.kt')
floating=get('RexMeeFloatingSearch.kt')
quark=get('QuarkNativeBrowserPanel.kt')
scanner=get('LibraryMediaScanPanel.kt')
work=get('OrganizeWorkbenchPanel.kt')
gradle=(root/'app/build.gradle.kts').read_text()
wf=(root.parent/'.github/workflows/build.yml').read_text()

assert 'internal class RexMeeFloatingSearch(' in floating
assert 'internal data class Spec(' in floating
assert 'internal data class Choice(' in floating
assert 'rightMargin = chrome.side' in floating and 'private var restingBottom = chrome.rest' in floating
assert 'LinearLayout.LayoutParams(chrome.bar, chrome.bar)' in floating
assert 'com.rexmee.app.R.drawable.ms_search' in floating
assert floating.count('cleanSurfaceShadow(colors, SurfaceDepth.FLOATING)') == 4
assert 'group.addView(row, ui.groupRow(' in floating
assert 'SurfaceInk.ordinary(this,"search",colors,ChromeMetrics.RADIUS_DP)' in floating and '(background as? DiffuseDrawable)?.cornerRadius = activity.rexDp(ChromeMetrics.RADIUS_DP)' in floating
assert 'private val stack = RexMeeShadowHost(activity)' in floating
assert 'setBackgroundColor(Color.TRANSPARENT)' in floating
assert 'if (expanded) {' in floating
assert 'collapse()' in floating
assert 'if (expanded) execute() else {' not in floating
assert 'choicesOpen = !choicesOpen' in floating
assert 'spec.submit(value)' in floating
assert 'fun collapse(): Boolean' in floating
assert 'fun configure(spec: Spec?, keepExpanded: Boolean = false)' in floating
assert 'hideSoftInputFromWindow' in floating

# One overlay in the same contentHost as the floating AI nav.
assert main.count('floatingSearch = RexMeeFloatingSearch(this, palette,') == 1
assert 'contentHost.addView(floatingSearch.view, FrameLayout.LayoutParams(-1, -1))' in main
assert 'searchBackdropLayer.addView(tabs, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))' in main
assert 'tabs.addView(ai, LinearLayout.LayoutParams(chrome.bar, chrome.bar)' in main
assert 'setPadding(chrome.side, 0, chrome.side, chrome.gap)' in main
assert 'floatingSearch.configure(null)' in main
assert 'floatingSearch.dismissOneLayer()' in main
assert 'RexMeeDestinations.SEARCH -> setToolbar("发现")' in main
assert 'actionLabel = "搜索资源"' not in main

# Resource search: existing plugin boundaries and site chooser are retained.
search=main.split('private fun showSearch() {',1)[1].split('private fun configureOrganizeFloatingSearch(',1)[0]
assert 'choices = availablePlugins.map { spec ->' in search
assert 'selected = spec.id == activeSearchPluginId' in search
assert 'chooseSearchProvider(spec.id)' in search
assert 'siteQuery = keyword' in search
assert 'beginAuthorizedSiteAction(plugin.id, SitePluginAction.SEARCH)' in search
assert 'openBrowser(url, siteSearch = true)' in search
assert 'RexMeeSearchBar.create(' not in search
assert 'sourceSelector' not in search
assert 'form.addView(' not in search

# Quark: no top/inline duplicated icon and no unintended folder-only search.
toolbar=main.split('private fun updateDriveFolderToolbar(',1)[1].split('private fun showDriveDetail(',1)[0]
assert 'val searchAction = FrameLayout(this).apply' not in toolbar
assert 'activeQuarkBrowser?.searchFromFloating(keyword)' in toolbar
assert 'placeholder = "搜索整个网盘"' in toolbar
assert 'searchCard.visibility = View.GONE' in quark
assert 'fun searchFromFloating(keyword: String)' in quark
assert 'if (query == null) readFolder(fid, page, cookie, ua) else searchDrive(query, page, cookie, ua)' in quark

# Library/Media: local filter on existing scan; not a cloud request or a new writer.
assert 'val toolbar = RexMeeSearchBar.create(' not in scanner
assert 'fun filterFromFloating(query: String)' in scanner
assert 'searchField.setText(query)' in scanner
assert 'searchField.addTextChangedListener' in scanner
assert 'entries.filter { it.path.contains(q, ignoreCase = true) }' in scanner
assert 'fun filterCurrentResources(keyword: String)' in work
assert 'scanner.filterFromFloating(keyword)' in work
assert 'onSearchContextChanged(searchContext())' in work
assert 'if (active) floatingSearch.configure(null)' in main
assert 'val task = showBatchProgress("整理中",' in work

# Existing package, palette, write protections and fixed release-only signature.
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'python3 tests/check-m6-67-floating-search.py' in wf
for x in (floating,quark,scanner,work):
    assert 'requestMethod = "POST"' not in x
print('PASS M6-67: AI-aligned floating search, contextual actions and unchanged search semantics')
