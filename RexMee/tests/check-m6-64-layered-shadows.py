#!/usr/bin/env python3
"""M6-64: replace native elevation with controlled shadow layers; do not touch palette."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
ui_dir = root / 'app/src/main/java/com/rexmee/app/ui'
ui = (ui_dir / 'RexMeeUi.kt').read_text()
main = (ui_dir / 'MainActivity.kt').read_text()
hub = (ui_dir / 'HubWidgets.kt').read_text()
search = (ui_dir / 'SearchWidgets.kt').read_text()
gradle = (root / 'app/build.gradle.kts').read_text()
workflow = (root.parent / '.github/workflows/build.yml').read_text()

# M6-64 introduced tunable shadow layers; M6-65 moves them to parent canvas.
host = ui.split('internal class RexMeeShadowHost(', 1)[1].split('internal fun View.cleanSurfaceShadow(', 1)[0]
helper = ui.split('internal fun View.cleanSurfaceShadow(', 1)[1].split('/** All app-owned EditText', 1)[0]
for expected in [
    'shadowPaint.setShadowLayer(farBlur, 0f, farY, farColor)',
    'shadowPaint.setShadowLayer(nearBlur, 0f, nearY, nearColor)',
    'shadowPaint.clearShadowLayer()',
    'canvas.drawRoundRect(shadowRect, spec.radius, spec.radius, shadowPaint)',
    'override fun onDraw(canvas: Canvas)',
    'offsetDescendantRectToMyCoords(child, bounds)'
]:
    assert expected in host, expected
assert 'Color.argb(if (spec.floating) 18 else 10, 2, 6, 23)' in host
assert 'Color.argb(if (spec.floating) 15 else 8, 2, 6, 23)' in host
for forbidden in ['setStroke(', 'BlurMaskFilter', 'drawColor(', 'RenderEffect']:
    assert forbidden not in host
assert 'background as? GradientDrawable' in helper
assert 'rexmeeShadowSpecs[this]' in helper
for expected in ['elevation = 0f', 'clipToOutline = false',
                 'stateListAnimator = null']:
    assert expected in helper, expected
assert 'elevation = context.rexDp(heightDp)' not in helper
assert 'Color.rgb(246, 247, 249), Color.WHITE, Color.rgb(239, 244, 250)' in ui
assert 'Color.rgb(9, 19, 35), Color.rgb(17, 31, 49), Color.rgb(25, 43, 64)' in ui

shell = main.split('private fun buildShell() {', 1)[1].split('/** One shared top bar', 1)[0]
top = main.split('private fun setToolbar(', 1)[1].split('/**', 1)[0]
nav = main.split('private fun drawNavigation() {', 1)[1].split('private fun showSettings()', 1)[0]
assert shell.count('cleanSurfaceShadow(this@MainActivity, 3f)') == 2
assert top.count('cleanSurfaceShadow(this@MainActivity, 3f)') == 1
assert nav.count('cleanSurfaceShadow(this@MainActivity, 3f)') == 2
assert 'cleanSurfaceShadow(this@MainActivity, 1.5f)' in main
assert 'cleanSurfaceShadow(context, 1.5f)' in hub
assert 'cleanSurfaceShadow(context, 1.5f)' in search
assert 'clipChildren = false' in shell and 'clipToPadding = false' in shell
assert 'setBackgroundColor(Color.TRANSPARENT)' in shell
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow
print('PASS M6-64: script-style double shadows hosted by parent, unchanged palette and geometry')
