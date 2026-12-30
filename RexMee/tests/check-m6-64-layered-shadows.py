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

# The mesh remains opaque. Only the exterior renderer may blur a mask.
host = ui.split('internal class RexMeeShadowHost(',1)[1].split('/** All app-owned EditText',1)[0]
mesh = (ui_dir/'Diffusion.kt').read_text()
for forbidden in ('setShadowLayer','drawRoundRect','BlurMaskFilter','RenderEffect','setStroke(', 'rexmeeShadowSpecs'):
    assert forbidden not in host + mesh
depth = (ui_dir/'SurfaceDepth.kt').read_text()
for token in ('layer(4f, 6f, .04f)', 'layer(1f, 1f, .06f)', 'layer(10f, 15f, .10f)',
              'layer(3f, 5f, .14f)', 'BlurMaskFilter((sigma - .5f) / .57735f',
              'canvas.clipOutPath(', 'surface.outerRadius(child.width,child.height)'):
    assert token in depth
chrome = (ui_dir/'FloatingChrome.kt').read_text()
for token in ('Color.argb(23,148,163,184)', 'Color.argb(97,255,255,255)', 'const val BAR_DP = 64', 'val bar = px(BAR_DP)',
              'val side = px(16)', 'val gap = px(12)', 'const val RING_DP = 4', 'val inset = context.rexDp(ChromeMetrics.RING_DP.toFloat())',
              'rect.inset(inset,inset)', 'val segmentPad = inset + px(3)'):
    assert token in chrome
assert 'inset(-' not in depth and 'face?.draw(canvas)' in mesh
assert 'GradientDrawable' not in depth and 'setShadowLayer(' not in depth
for expected in ('BitmapShader(', 'Path.Direction.CW','canvas.drawPath(path,paint)','Shader.TileMode.CLAMP'):
    assert expected in mesh
# v2.32 moves the unchanged opaque interpolation to a pure shared mesh so
# allocation checks and Android rendering sample the same implementation.
tone = (ui_dir/'PerceptualTone.kt').read_text()
assert 'val weights by lazy' in tone and 'ColorMesh.pixels(stops)' in mesh
for expected in ('elevation = 0f','translationZ = 0f','clipToOutline = false','stateListAnimator = null'):
    assert expected in host
helper = host.split("internal fun View.removeSurfaceShadow()",1)[1] if "internal fun View.removeSurfaceShadow()" in host else host
assert 'elevation = context.rexDp(heightDp)' not in helper
assert 'Color.rgb(246, 247, 249), Color.WHITE, Color.rgb(239, 244, 250)' in ui
assert 'Color.rgb(9, 19, 35), Color.rgb(17, 31, 49), Color.rgb(25, 43, 64)' in ui

shell = main.split('private fun buildShell() {', 1)[1].split('/** One shared top bar', 1)[0]
top = main.split('private fun setToolbar(', 1)[1].split('/**', 1)[0]
nav = main.split('private fun drawNavigation() {', 1)[1].split('private fun showSettings()', 1)[0]
assert shell.count('cleanSurfaceShadow(palette, SurfaceDepth.FLOATING)') == 2
assert shell.count('cleanSurfaceShadow(palette, SurfaceDepth.FLOATING, capsule = false)') == 1
assert top.count('cleanSurfaceShadow(palette, SurfaceDepth.FLOATING)') == 1
assert nav.count('cleanSurfaceShadow(palette, SurfaceDepth.FLOATING)') == 2
assert 'cleanSurfaceShadow(palette, SurfaceDepth.CARD)' in main
assert 'cleanSurfaceShadow(colors, SurfaceDepth.CARD)' in hub
assert 'cleanSurfaceShadow(colors, SurfaceDepth.CARD)' in search
assert 'clipChildren = false' in shell and 'clipToPadding = false' in shell
assert 'setBackgroundColor(Color.TRANSPARENT)' in shell
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow
print('PASS M6-64: opaque mesh without double shadows, unchanged palette and geometry')
