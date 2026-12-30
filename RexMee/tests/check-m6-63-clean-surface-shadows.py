#!/usr/bin/env python3
"""M6-63: clean exterior rounded shadows, exactly the existing RexMee colors/geometry."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
src = root / 'app/src/main/java/com/rexmee/app/ui'
ui = (src / 'RexMeeUi.kt').read_text()
main = (src / 'MainActivity.kt').read_text()
hub = (src / 'HubWidgets.kt').read_text()
search = (src / 'SearchWidgets.kt').read_text()
build = (root / 'app/build.gradle.kts').read_text()

# The fixed light/dark theme palette remains byte-for-byte identical.
assert 'Color.rgb(246, 247, 249), Color.WHITE, Color.rgb(239, 244, 250)' in ui
assert 'Color.rgb(9, 19, 35), Color.rgb(17, 31, 49), Color.rgb(25, 43, 64)' in ui
assert 'Color.rgb(22, 34, 52), Color.rgb(103, 117, 134), Color.rgb(22, 105, 242)' in ui

# v2.23 permits only exterior depth, with native Z held at zero.
helper = ui.split('internal fun View.removeSurfaceShadow()',1)[1].split('/** All app-owned EditText',1)[0]
for code in ('stateListAnimator = null','translationZ = 0f','elevation = 0f','clipToOutline = false'):
    assert code in helper
assert 'setShadowLayer(' not in ui and 'background =' not in helper
assert 'elevation = context.rexDp(heightDp)' not in helper
assert 'RexMeeLayeredShadowDrawable' not in ui

shell = main.split('private fun buildShell() {', 1)[1].split('/** One shared top bar', 1)[0]
top = main.split('private fun setToolbar(', 1)[1].split('/**', 1)[0]
nav = main.split('private fun drawNavigation() {', 1)[1].split('private fun showSettings()', 1)[0]

# Three independent top pills and bottom primary-pill / AI circle only.
assert shell.count('cleanSurfaceShadow(palette, SurfaceDepth.FLOATING)') == 2
assert shell.count('cleanSurfaceShadow(palette, SurfaceDepth.FLOATING, capsule = false)') == 1
assert top.count('cleanSurfaceShadow(palette, SurfaceDepth.FLOATING)') == 1
assert nav.count('cleanSurfaceShadow(palette, SurfaceDepth.FLOATING)') == 2
assert 'clipChildren = false' in shell and 'clipToPadding = false' in shell
assert 'setBackgroundColor(Color.TRANSPARENT)' in shell
assert 'palette.panel(this@MainActivity, Diffusion.Panel.NAVIGATION, ChromeMetrics.RADIUS_DP)' in nav
assert 'background = if (selected) NavigationIndicator(palette) else null' in nav and 'DiffuseDrawable(Diffusion.single' not in nav
assert 'palette.panel(this@MainActivity, Diffusion.Panel.ASSISTANT, ChromeMetrics.RADIUS_DP)' in nav
assert 'tabs.addView(ai, LinearLayout.LayoutParams(chrome.bar, chrome.bar)' in nav

# Reused card factories: no shadows on icons, chip labels or the selected segment.
assert 'cleanSurfaceShadow(palette, SurfaceDepth.CARD)' in main
assert 'cleanSurfaceShadow(colors, SurfaceDepth.CARD)' in hub
assert 'cleanSurfaceShadow(colors, SurfaceDepth.CARD)' in search
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", build).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', build)
assert 'beforeVariants(selector().withBuildType("debug"))' in build
print('PASS M6-63: unchanged rounded fills, geometry and global navigation')
