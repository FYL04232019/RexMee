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

# Parent paints before children: unlike background drawing, shadow is not
# restricted to the component's exact rect.
for text in ['setWillNotDraw(false)','clipChildren = false','clipToPadding = false',
             'override fun onDraw(canvas: Canvas)','super.onDraw(canvas)',
             'drawShadowsOf(canvas, getChildAt(i))','offsetDescendantRectToMyCoords(child, bounds)',
             'canvas.drawRoundRect(shadowRect, spec.radius, spec.radius, shadowPaint)',
             'shadowPaint.clearShadowLayer()']:
    assert text in host, text
assert host.index('shadowPaint.setShadowLayer(farBlur') < host.index('shadowPaint.setShadowLayer(nearBlur')
assert 'if (child is android.view.ViewGroup)' in host

# No replacement of the actual surface background and no native elevation.
for text in ['val original = background as? GradientDrawable',
             'val fill = original.color?.defaultColor',
             'radius = original.cornerRadius','rexmeeShadowSpecs[this]',
             'elevation = 0f','clipToOutline = false']:
    assert text in helper, text
assert 'background =' not in helper
assert 'RexMeeLayeredShadowDrawable' not in ui
assert main.count('RexMeeShadowHost(this).apply') == 3
assert 'val header = RexMeeShadowHost(this).apply' in main
assert 'content = RexMeeShadowHost(this).apply' in main
assert 'tabs = RexMeeShadowHost(this).apply' in main
assert 'cleanSurfaceShadow(this@MainActivity, 1.5f)' in main
assert 'cleanSurfaceShadow(context, 1.5f)' in hub
assert 'cleanSurfaceShadow(context, 1.5f)' in search
assert 'Color.rgb(246, 247, 249), Color.WHITE, Color.rgb(239, 244, 250)' in ui
assert 'Color.rgb(9, 19, 35), Color.rgb(17, 31, 49), Color.rgb(25, 43, 64)' in ui
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
print('PASS M6-65: shadow cast behind components, no boxed edge, unchanged geometry/colors')
