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

# v2.5 replaces layered shadow volume with one opaque mesh.
host = ui.split('internal class RexMeeShadowHost(',1)[1].split('/** All app-owned EditText',1)[0]
mesh = (ui_dir/'Diffusion.kt').read_text()
for forbidden in ('setShadowLayer','drawRoundRect','BlurMaskFilter','RenderEffect','setStroke(', 'rexmeeShadowSpecs'):
    assert forbidden not in host + mesh
for expected in ('BitmapShader(', 'Path.Direction.CW','canvas.drawPath(path,paint)','Shader.TileMode.CLAMP','val weights by lazy'):
    assert expected in mesh
for expected in ('elevation = 0f','translationZ = 0f','clipToOutline = false','stateListAnimator = null'):
    assert expected in host
helper = host.split("internal fun View.removeSurfaceShadow()",1)[1] if "internal fun View.removeSurfaceShadow()" in host else host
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
print('PASS M6-64: opaque mesh without double shadows, unchanged palette and geometry')
