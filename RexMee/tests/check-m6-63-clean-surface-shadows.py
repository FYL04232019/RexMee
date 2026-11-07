#!/usr/bin/env python3
"""M6-63: clean native rounded shadows, exactly the existing RexMee colors/geometry."""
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

# Keep the existing UI-01 fill/radius and all original chrome sizes.
# The M6-64 shadow renderer replaces the old native-elevation implementation.
helper = ui.split('internal fun View.cleanSurfaceShadow(', 1)[1].split('/** All app-owned EditText', 1)[0]
for code in ('background as? GradientDrawable', 'old.color?.defaultColor',
             'old.cornerRadius', 'elevation = 0f',
             'outlineProvider = ViewOutlineProvider.BACKGROUND', 'clipToOutline = false'):
    assert code in helper, code
assert 'heightDp >= 3f' in helper
assert 'elevation = context.rexDp(heightDp)' not in helper

shell = main.split('private fun buildShell() {', 1)[1].split('/** One shared top bar', 1)[0]
top = main.split('private fun setToolbar(', 1)[1].split('/**', 1)[0]
nav = main.split('private fun drawNavigation() {', 1)[1].split('private fun showSettings()', 1)[0]

# Three independent top pills and bottom primary-pill / AI circle only.
assert shell.count('cleanSurfaceShadow(this@MainActivity, 3f)') == 2
assert top.count('cleanSurfaceShadow(this@MainActivity, 3f)') == 1
assert nav.count('cleanSurfaceShadow(this@MainActivity, 3f)') == 2
assert 'clipChildren = false' in shell and 'clipToPadding = false' in shell
assert 'setBackgroundColor(Color.TRANSPARENT)' in shell
assert 'roundedFill(this@MainActivity, palette.subtle, 28f)' in nav
assert 'roundedFill(this@MainActivity, palette.surface, 25f)' in nav
assert 'roundedFill(this@MainActivity,' in nav
assert 'tabs.addView(ai, LinearLayout.LayoutParams(dp(56), dp(56))' in nav

# Reused card factories: no shadows on icons, chip labels or the selected segment.
assert 'cleanSurfaceShadow(this@MainActivity, 1.5f)' in main
assert 'cleanSurfaceShadow(context, 1.5f)' in hub
assert 'cleanSurfaceShadow(context, 1.5f)' in search
assert 'versionCode = 128' in build
assert 'versionName = "0.6.91-m6-64-layered-shadows"' in build
assert 'beforeVariants(selector().withBuildType("debug"))' in build
print('PASS M6-63: unchanged rounded fills, geometry and global navigation')
