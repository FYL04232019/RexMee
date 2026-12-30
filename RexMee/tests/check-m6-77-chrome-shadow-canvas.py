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

# Full-screen parent draws each host once, behind it and above prior siblings.
assert 'clipChildren = false' in shadow and 'clipToPadding = false' in shadow
assert 'FrameLayout(context)' in chrome
for legacy in ('drawOwnShadows','drawShadowsInto','drawShadowsOf','setShadowLayer','topChrome','bottomChrome'):
    assert legacy not in shadow+chrome+shell
assert 'override fun drawChild(' in chrome
assert 'if (parent !is RexMeeChromeLayer)' in shadow
assert 'ExteriorDepth.children(canvas,child,child.alpha)' in chrome
dialogs = (r/'app/src/main/java/com/rexmee/app/ui/RexMeeDialogs.kt').read_text()
assert dialogs.index('ExteriorDepth.sheet(canvas,child)') < dialogs.index('super.drawChild(canvas,child,drawingTime)')
assert 'SurfaceDepth.SHEET' in dialogs and 'clipChildren = false' in dialogs
native = (r/'app/src/test/java/com/rexmee/app/ui/SurfaceDepthTest.kt').read_text()
for token in ('GraphicsMode.Mode.NATIVE','MainActivity::class.java','getPixel(', 'performClick()', 'scrollTo(', 'isPressed', 'ShadowDialog'):
    assert token in native
assert 'private lateinit var tabs: RexMeeShadowHost' in main
for role in ('LEADING','TITLE','ACTION','NAVIGATION','ASSISTANT'):
    assert 'palette.panel(this@MainActivity, Diffusion.Panel.'+role+', ChromeMetrics.RADIUS_DP)' in main
assert 'searchBackdropLayer = RexMeeChromeLayer(this).apply {' in shell
assert 'searchBackdropLayer.addView(homeScroll, FrameLayout.LayoutParams(-1, -1))' in shell
assert shell.index('searchBackdropLayer.addView(homeScroll') < shell.index(
    'searchBackdropLayer.addView(header') < shell.index('searchBackdropLayer.addView(tabs')
assert 'contentHost.addView(floatingSearch.view, FrameLayout.LayoutParams(-1, -1))' in shell
assert 'searchTouchBlocker.visibility = if (expanded) View.VISIBLE else View.GONE' in main
assert 'RenderEffect.createBlurEffect(' in main
assert 'setPadding(chrome.side, 0, chrome.side, chrome.gap)' in shell
assert 'setPadding(chrome.side, 0, chrome.side, 0)' in shell
assert 'private var restingBottom = chrome.rest' in floating

assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'python3 tests/check-m6-77-chrome-shadow-canvas.py' in wf
print('PASS M6-77: opaque chrome and preserved overlay order')
