#!/usr/bin/env python3
"""M6-76: all non-Discover pages keep actionable rows outside floating chrome."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
ui = r/'app/src/main/java/com/rexmee/app/ui'
main = (ui/'MainActivity.kt').read_text()
floating = (ui/'RexMeeFloatingSearch.kt').read_text()
quark = (ui/'QuarkNativeBrowserPanel.kt').read_text()
gradle = (r/'app/build.gradle.kts').read_text()
wf = (r.parent/'.github/workflows/build.yml').read_text()

shell = main.split('private fun buildShell() {',1)[1].split(
    'private fun setSearchBackgroundBlur(',1)[0]
safe = main.split('private fun updateMainContentScrollSafety() {',1)[1].split(
    '/** One shared top bar',1)[0]
show_tab = main.split('private fun showTab(index: Int) {',1)[1].split(
    '/** Four original destinations',1)[0]
show_search = main.split('private fun showSearch() {',1)[1].split(
    'private fun configureOrganizeFloatingSearch(',1)[0]

# The original Discover imagery is deliberately visible below floating controls.
assert 'setPadding(0, dp(82), 0, dp(88))' in shell
assert 'clipToPadding = false' in shell
assert 'activeTab == RexMeeDestinations.SEARCH && discoveryMode' in safe
assert 'homeScroll.clipToPadding = !immersiveDiscovery' in safe
assert 'homeScroll.clipChildren = !immersiveDiscovery' in safe
assert 'homeScroll.isVerticalFadingEdgeEnabled = !immersiveDiscovery' in safe
assert 'homeScroll.setFadingEdgeLength(dp(24))' in safe
assert 'if (immersiveDiscovery) dp(88) else dp(152)' in safe

# The scroll safe footer clears the 80dp bottom-offset search, its 56dp
# control, and a 16dp shadow allowance. Navigation stays in an independent
# layer so its shadows remain free and content cannot steal its touch area.
assert 152 >= 80 + 56 + 16
assert 'searchBackdropLayer.addView(scrollViewport, FrameLayout.LayoutParams(-1, -1))' in shell
assert 'searchBackdropLayer.addView(tabs, FrameLayout.LayoutParams(-1, dp(72), Gravity.BOTTOM))' in shell
assert 'contentHost.addView(floatingSearch.view, FrameLayout.LayoutParams(-1, -1))' in shell
assert 'private val restingBottom = dp(80)' in floating
assert 'stack.addView(button, LinearLayout.LayoutParams(dp(56), dp(56)))' in floating

# Every page switch and every Discover/resource-search refresh updates the
# *same* ScrollView. Quark and Organize are content children, not overlays.
assert show_tab.index('activeTab = index') < show_tab.index(
    'updateMainContentScrollSafety()') < show_tab.index('drawNavigation()')
assert 'updateMainContentScrollSafety()' in show_search.split(
    'if (discoveryMode) {',1)[0]
assert 'content.addView(nativeBrowser.view, LinearLayout.LayoutParams(-1, -2))' in main
assert 'content.addView(panel, LinearLayout.LayoutParams(-1, -2)' in main
assert 'filesCard.addView(items)' in quark

# The newly introduced viewport clip stays isolated from the navigation,
# expanded search blocker, and native page blur.
assert 'clipChildren = true' in shell.split(
    'val scrollViewport = FrameLayout(this).apply {',1)[1].split('}',1)[0]
assert 'searchTouchBlocker.visibility = if (expanded) View.VISIBLE else View.GONE' in main
assert 'RenderEffect.createBlurEffect(' in main

assert 'versionCode = 140' in gradle
assert 'versionName = "0.7.3-m6-76-chrome-safe-scroll"' in gradle
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'python3 tests/check-m6-76-chrome-safe-scroll.py' in wf
print('PASS M6-76: protected native scroll with preserved immersive Discover')
