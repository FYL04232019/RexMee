#!/usr/bin/env python3
"""M6-61: floating title/action chrome and independent segmented/AI bottom nav."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
main = (root / "app/src/main/java/com/rexmee/app/ui/MainActivity.kt").read_text()
ui = (root / "app/src/main/java/com/rexmee/app/ui/RexMeeUi.kt").read_text()
build = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()
shell = main.split("private fun buildShell() {", 1)[1].split("/** One shared top bar", 1)[0]
top = main.split("private fun setToolbar(", 1)[1].split("/**", 1)[0]
nav = main.split("private fun drawNavigation() {", 1)[1].split("private fun showSettings()", 1)[0]

# Real overlay: no reserved header/bottom bar and no full width white dividers.
assert 'searchBackdropLayer.addView(homeScroll, FrameLayout.LayoutParams(-1, -1))' in shell
assert 'searchBackdropLayer.addView(header, FrameLayout.LayoutParams(-1, -2, Gravity.TOP)' in shell
assert 'searchBackdropLayer.addView(tabs, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))' in shell
assert 'setPadding(0, 0, 0, 0)' in shell  # no viewport reservation
assert 'addView(scrollStartSpacer, LinearLayout.LayoutParams(-1, chrome.start))' in shell
assert 'addView(scrollEndSpacer, LinearLayout.LayoutParams(-1, chrome.tail))' in shell
assert 'clipToPadding = false' in shell
assert 'setBackgroundColor(Color.TRANSPARENT)' in shell
assert 'home.addView(header' not in shell
assert 'home.addView(tabs' not in shell
assert 'home.addView(edge' not in shell
assert 'setBackgroundColor(palette.surface)' not in shell.split("tabs = RexMeeShadowHost(this, equalChromeHeight = true, squareChromePeers = true).apply", 1)[1].split("searchBackdropLayer.addView(tabs", 1)[0]

# Title has no enclosing card; original leading/menu/back and action icons survive.
assert 'toolbarTitle = label("", 21f, true)' in shell
assert 'header.addView(toolbarTitle, LinearLayout.LayoutParams(0, -2, 1f))' in shell
assert 'background = palette.panel(this@MainActivity, Diffusion.Panel.LEADING, ChromeMetrics.RADIUS_DP)' in shell
assert 'background = palette.panel(this@MainActivity, Diffusion.Panel.ACTION, ChromeMetrics.RADIUS_DP)' in top
assert 'com.rexmee.app.R.drawable.ms_arrow_back' in top
assert 'RexMeeMenuIcon(this, palette.text)' in top
assert 'materialSymbolView(this@MainActivity, actionIcon, palette.accent)' in top
assert 'toolbarActions.addView(control, LinearLayout.LayoutParams(chrome.bar, chrome.bar))' in top

# No icon replacement. Four segments preserve enabled order; AI is the ONLY detached circle.
assert 'navigationConfig.visibleOrder.filter { it != RexMeeDestinations.AI }' in nav
assert 'primary.forEach { id ->' in nav
assert 'segments.addView(item, LinearLayout.LayoutParams(0, -1, 1f))' in nav
assert 'palette.panel(this@MainActivity, Diffusion.Panel.NAVIGATION, ChromeMetrics.RADIUS_DP)' in nav
assert 'background = if (selected) NavigationIndicator(palette) else null' in nav and 'DiffuseDrawable(Diffusion.single' not in nav
assert 'tabs.addView(segments, LinearLayout.LayoutParams(0, -2, 1f))' in nav
assert 'if (RexMeeDestinations.AI in navigationConfig.visible)' in nav
assert 'tabs.addView(ai, LinearLayout.LayoutParams(chrome.bar, chrome.bar).apply' in nav
assert 'if (primary.isNotEmpty()) leftMargin = chrome.gap' in nav
assert 'RexMeeTabIcon(this@MainActivity, id,' in nav
assert 'RexMeeDestinations.title(id)' in nav
assert 'showTab(id)' in nav
for name in ["ms_explore", "ms_language", "ms_cloud", "ms_folder", "ms_auto_awesome"]:
    assert name in ui
assert 'organizeSelectionDock.visibility = if (active) View.VISIBLE else View.GONE' in main
assert 'tabs.visibility = if (active) View.GONE else View.VISIBLE' in main
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", build).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', build)
assert 'beforeVariants(selector().withBuildType("debug"))' in build
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
assert 'python3 tests/check-m6-61-floating-navigation.py' in workflow
print("PASS M6-61: global floating header and segmented four + independent AI navigation")
