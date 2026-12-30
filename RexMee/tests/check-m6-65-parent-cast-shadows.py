#!/usr/bin/env python3
"""M6-65: no clipped edge; existing round-rect fill and palette stay intact."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
ui=(r/'app/src/main/java/com/rexmee/app/ui/RexMeeUi.kt').read_text()
main=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
hub=(r/'app/src/main/java/com/rexmee/app/ui/HubWidgets.kt').read_text()
search=(r/'app/src/main/java/com/rexmee/app/ui/SearchWidgets.kt').read_text()
gradle=(r/'app/build.gradle.kts').read_text()
workflow=(r.parent/'.github/workflows/build.yml').read_text()
host=ui.split('internal class RexMeeShadowHost(',1)[1].split('internal fun View.cleanSurfaceShadow(',1)[0]
helper=ui.split('internal fun View.cleanSurfaceShadow(',1)[1].split('/** All app-owned EditText',1)[0]

# v2.23: parent stays transparent, children alone paint inside their paths.
for text in ['clipChildren = false','clipToPadding = false','stateListAnimator = null','translationZ = 0f','elevation = 0f']:
    assert text in host
for text in ['override fun onDraw(', 'setShadowLayer(', 'drawShadowsOf(', 'rexmeeShadowSpecs', 'GradientDrawable(']:
    assert text not in host
assert 'background =' not in helper and 'clipToOutline = false' in helper
assert 'SurfaceInk.ordinary(this,"panel",colors,16f)' in hub and 'SurfaceInk.ordinary(this,"panel",colors,16f)' in search
assert 'RexMeeLayeredShadowDrawable' not in ui
assert main.count('RexMeeShadowHost(this).apply') == 2 and main.count('RexMeeShadowHost(this, equalChromeHeight = true).apply') == 1 and main.count('RexMeeShadowHost(this, equalChromeHeight = true, squareChromePeers = true).apply') == 1
assert 'chatDock = RexMeeShadowHost(this).apply' in main
assert 'if (parent !is RexMeeChromeLayer) ExteriorDepth.children(canvas,this)' in host
assert 'ExteriorDepth.bind(this,role,colors,capsule = capsule)' in helper
assert 'ExteriorDepth.bind(row, SurfaceDepth.CARD, palette, index)' in (r/'app/src/main/java/com/rexmee/app/ui/FlowViews.kt').read_text()
assert 'val header = RexMeeShadowHost(this, equalChromeHeight = true).apply' in main
assert 'content = RexMeeShadowHost(this).apply' in main
assert 'tabs = RexMeeShadowHost(this, equalChromeHeight = true, squareChromePeers = true).apply' in main
assert 'cleanSurfaceShadow(palette, SurfaceDepth.CARD)' in main
assert 'cleanSurfaceShadow(colors, SurfaceDepth.CARD)' in hub
assert 'cleanSurfaceShadow(colors, SurfaceDepth.CARD)' in search
assert 'Color.rgb(246, 247, 249), Color.WHITE, Color.rgb(239, 244, 250)' in ui
assert 'Color.rgb(9, 19, 35), Color.rgb(17, 31, 49), Color.rgb(25, 43, 64)' in ui
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
print('PASS M6-65: one exterior group shadow, no boxed edge, unchanged geometry/colors')
