#!/usr/bin/env python3
"""M6-62 original 56dp geometry survives later shadow renderer changes."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
main = (root / "app/src/main/java/com/rexmee/app/ui/MainActivity.kt").read_text()
ui = (root / "app/src/main/java/com/rexmee/app/ui/RexMeeUi.kt").read_text()
build = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()
shell = main.split("private fun buildShell() {",1)[1].split("/** One shared top bar",1)[0]
top = main.split("private fun setToolbar(",1)[1].split("/**",1)[0]
nav = main.split("private fun drawNavigation() {",1)[1].split("private fun showSettings()",1)[0]
header = shell.split("val header = RexMeeShadowHost(this).apply",1)[1].split("content = RexMeeShadowHost(this).apply",1)[0]
bottom = shell.split("tabs = RexMeeShadowHost(this).apply",1)[1].split("root.addView(home",1)[0]

# The title, menu/back and action are visually independent 56dp containers.
assert 'header.addView(toolbarLeading, LinearLayout.LayoutParams(dp(56), dp(56)).apply' in header
assert 'toolbarTitle = label("", 21f, true).apply' in header
assert 'gravity = Gravity.CENTER' in header
assert 'background = palette.panel(this@MainActivity, Diffusion.Panel.LEADING, 28f)' in header
assert 'header.addView(toolbarTitle, LinearLayout.LayoutParams(0, dp(56), 1f).apply {' in header
assert 'header.addView(toolbarActions, LinearLayout.LayoutParams(-2, dp(56)))' in header
assert 'toolbarActions.addView(control, LinearLayout.LayoutParams(dp(56), dp(56)))' in top
assert 'background = palette.panel(this@MainActivity, Diffusion.Panel.ACTION, 28f)' in top
assert header.count('cleanSurfaceShadow(palette, SurfaceDepth.FLOATING)') == 2
assert 'cleanSurfaceShadow(palette, SurfaceDepth.FLOATING)' in top

# Floating overlays do not reserve a second white toolbar or nav strip.
assert 'searchBackdropLayer.addView(header, FrameLayout.LayoutParams(-1, dp(56), Gravity.TOP)' in shell
assert 'searchBackdropLayer.addView(tabs, FrameLayout.LayoutParams(-1, dp(72), Gravity.BOTTOM))' in shell
assert 'setPadding(0, 0, 0, 0)' in shell  # no viewport reservation
assert 'addView(scrollStartSpacer, LinearLayout.LayoutParams(-1, dp(82)))' in shell
assert 'addView(scrollEndSpacer, LinearLayout.LayoutParams(-1, dp(152)))' in shell
assert 'setBackgroundColor(Color.TRANSPARENT)' in bottom
assert 'home.addView(header' not in shell and 'home.addView(tabs' not in shell
assert 'window.navigationBarColor = palette.background' in main

# One four-segment capsule plus one separate circular AI control, both 56dp.
assert 'navigationConfig.visibleOrder.filter { it != RexMeeDestinations.AI }' in nav
assert 'tabs.addView(segments, LinearLayout.LayoutParams(0, dp(56), 1f))' in nav
assert 'tabs.addView(ai, LinearLayout.LayoutParams(dp(56), dp(56)).apply' in nav
assert 'DiffuseDrawable(Diffusion.single(palette.groupFill' in nav and 'this@MainActivity.rexDp(25f)' in nav
assert nav.count('cleanSurfaceShadow(palette, SurfaceDepth.FLOATING)') == 2
assert 'addView(iconHolder, LinearLayout.LayoutParams(dp(28), dp(24)))' in nav
assert 'RexMeeTabIcon(this@MainActivity, id,' in nav
assert 'showTab(id)' in nav
for glyph in ('ms_explore','ms_language','ms_cloud','ms_folder','ms_auto_awesome'):
    assert glyph in ui
assert 'tabs.visibility = if (active) View.GONE else View.VISIBLE' in main
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", build).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', build)
assert 'beforeVariants(selector().withBuildType("debug"))' in build
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
assert 'python3 tests/check-m6-62-unified-floating-chrome.py' in workflow
print('PASS M6-62: original 56dp geometry and independent buttons remain intact')
