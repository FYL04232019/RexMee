#!/usr/bin/env python3
"""M6-77: top and bottom shadows are cast by the full-screen chrome renderer."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
ui = (r/'app/src/main/java/com/rexmee/app/ui/RexMeeUi.kt').read_text()
main = (r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
floating = (r/'app/src/main/java/com/rexmee/app/ui/RexMeeFloatingSearch.kt').read_text()
gradle = (r/'app/build.gradle.kts').read_text()
wf = (r.parent/'.github/workflows/build.yml').read_text()

shadow = ui.split('internal class RexMeeShadowHost(',1)[1].split(
    'internal class RexMeeChromeLayer(',1)[0]
chrome = ui.split('internal class RexMeeChromeLayer(',1)[1].split(
    'internal fun View.cleanSurfaceShadow(',1)[0]
shell = main.split('private fun buildShell() {',1)[1].split(
    'private fun setSearchBackgroundBlur(',1)[0]

# Root cause: shadow painted in its *own* 56dp/72dp View.onDraw canvas clips
# at its render node bounds. clipChildren=false on ancestors cannot fix it.
assert 'internal var drawOwnShadows: Boolean = true' in shadow
assert 'if (drawOwnShadows)' in shadow
assert 'internal fun drawShadowsInto(canvas: Canvas, coordinateRoot: android.view.ViewGroup)' in shadow
assert 'coordinateRoot.offsetDescendantRectToMyCoords(child, bounds)' in shadow
assert 'drawShadowsOf(canvas, child.getChildAt(i), coordinateRoot)' in shadow
assert 'override fun drawChild(canvas: Canvas, child: View, drawingTime: Long)' in chrome
assert 'child === topChrome || child === bottomChrome' in chrome
assert '(child as RexMeeShadowHost).drawShadowsInto(canvas, this)' in chrome
assert chrome.index('drawShadowsInto(canvas, this)') < chrome.index(
    'return super.drawChild(canvas, child, drawingTime)')
assert 'private lateinit var tabs: RexMeeShadowHost' in main
assert 'topChrome = header' in shell
assert '(searchBackdropLayer as RexMeeChromeLayer).bottomChrome = tabs' in shell
assert shell.count('drawOwnShadows = false') == 2
assert 'searchBackdropLayer = RexMeeChromeLayer(this).apply {' in shell
assert 'searchBackdropLayer.addView(homeScroll, FrameLayout.LayoutParams(-1, -1))' in shell
assert shell.index('searchBackdropLayer.addView(homeScroll') < shell.index(
    'searchBackdropLayer.addView(header') < shell.index('searchBackdropLayer.addView(tabs')
assert 'contentHost.addView(floatingSearch.view, FrameLayout.LayoutParams(-1, -1))' in shell
assert 'searchTouchBlocker.visibility = if (expanded) View.VISIBLE else View.GONE' in main
assert 'RenderEffect.createBlurEffect(' in main
assert 'setPadding(dp(18), dp(4), dp(18), dp(12))' in shell
assert 'setPadding(dp(18), 0, dp(18), 0)' in shell
assert 'private val restingBottom = dp(80)' in floating

assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'python3 tests/check-m6-77-chrome-shadow-canvas.py' in wf
print('PASS M6-77: chrome shadows are drawn on full-screen canvas before controls')
