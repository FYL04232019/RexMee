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

renderer = ui.split('private class RexMeeLayeredShadowDrawable(', 1)[1].split('internal fun View.cleanSurfaceShadow(', 1)[0]
helper = ui.split('internal fun View.cleanSurfaceShadow(', 1)[1].split('/** All app-owned EditText', 1)[0]
for expected in [
    'paint.setShadowLayer(farBlur, 0f, farY, farTint)',
    'paint.setShadowLayer(nearBlur, 0f, nearY, nearTint)',
    'paint.clearShadowLayer()',
    'canvas.drawRoundRect(rect, radiusPx, radiusPx, paint)',
    'Build.VERSION.SDK_INT >= 28 || !canvas.isHardwareAccelerated',
    'paint.style = Paint.Style.STROKE',
    'paint.style = Paint.Style.FILL'
]:
    assert expected in renderer, expected
assert 'Color.argb(if (floating) 13 else 7, 2, 6, 23)' in renderer
assert 'Color.argb(if (floating) 22 else 12, 2, 6, 23)' in renderer
for forbidden in ['setStroke(', 'BlurMaskFilter', 'drawColor(', 'RenderEffect', '0 0 0 5px']:
    assert forbidden not in renderer
assert 'background = RexMeeLayeredShadowDrawable(' in helper
assert 'old.color?.defaultColor' in helper and 'old.cornerRadius' in helper
for expected in ['elevation = 0f', 'outlineProvider = ViewOutlineProvider.BACKGROUND',
                 'clipToOutline = false', 'stateListAnimator = null']:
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
assert 'versionCode = 128' in gradle
assert 'versionName = "0.6.91-m6-64-layered-shadows"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow
print('PASS M6-64: script-style double shadows, no native elevation, unchanged palette and geometry')
