#!/usr/bin/env python3
"""M6-75: floating chrome shadows must not be clipped by outer page containers."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
main = (r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
floating = (r/'app/src/main/java/com/rexmee/app/ui/RexMeeFloatingSearch.kt').read_text()
ui = (r/'app/src/main/java/com/rexmee/app/ui/RexMeeUi.kt').read_text()
gradle = (r/'app/build.gradle.kts').read_text()
wf = (r.parent/'.github/workflows/build.yml').read_text()
shell = main.split("private fun buildShell() {", 1)[1].split(
    "private fun setSearchBackgroundBlur(", 1)[0]

# Shared ancestors must not clip shadows on Discover OR any nested page.
for initializer in ("val root = column().apply {",
                    "home = column().apply {",
                    "val shell = FrameLayout(this).apply {",
                    "val contentHost = FrameLayout(this).apply {",
                    "searchBackdropLayer = FrameLayout(this).apply {"):
    group = shell.split(initializer, 1)[1].split("}", 1)[0]
    assert "clipChildren = false" in group, initializer
    assert "clipToPadding = false" in group, initializer

# Page rows remain confined to a separate viewport; the header and
# navigation are siblings outside that viewport, not scrolling children.
viewport = shell.split("val scrollViewport = FrameLayout(this).apply {", 1)[1].split("}", 1)[0]
assert "clipChildren = true" in viewport
assert "clipToPadding = true" in viewport
page = "scrollViewport.addView(homeScroll, FrameLayout.LayoutParams(-1, -1))"
layer = "searchBackdropLayer.addView(scrollViewport, FrameLayout.LayoutParams(-1, -1))"
toolbar = "searchBackdropLayer.addView(header, FrameLayout.LayoutParams(-1, dp(56), Gravity.TOP)"
bottom = "searchBackdropLayer.addView(tabs, FrameLayout.LayoutParams(-1, dp(72), Gravity.BOTTOM))"
blocker = "contentHost.addView(searchTouchBlocker, FrameLayout.LayoutParams(-1, -1))"
floating_layer = "contentHost.addView(floatingSearch.view, FrameLayout.LayoutParams(-1, -1))"
assert shell.index(page) < shell.index(layer) < shell.index(toolbar) < shell.index(bottom)
assert shell.index(bottom) < shell.index(blocker) < shell.index(floating_layer)
assert 'searchBackdropLayer.addView(homeScroll,' not in shell
assert 'homeScroll = ScrollView(this).apply {' in shell
assert 'setPadding(0, dp(82), 0, dp(88))' in shell
assert 'searchBackdropLayer.addView(loadingOverlay, FrameLayout.LayoutParams(-1, -1))' in shell

# No changed dimensions, clipToOutline tricks, extra scrims or altered UI.
assert 'setPadding(dp(18), 0, dp(18), 0)' in shell
assert 'setPadding(dp(18), dp(4), dp(18), dp(12))' in shell
assert 'rightMargin = dp(18)' in floating
assert 'cleanSurfaceShadow(this@MainActivity, 3f)' in shell
assert 'internal class RexMeeShadowHost' in ui
assert 'clipChildren = false' in ui and 'clipToPadding = false' in ui
assert 'setRenderEffect(RenderEffect.createBlurEffect(' in main
assert 'searchTouchBlocker.visibility = if (expanded) View.VISIBLE else View.GONE' in main
assert 'versionCode = 140' in gradle
assert 'versionName = "0.7.3-m6-76-chrome-safe-scroll"' in gradle
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'python3 tests/check-m6-75-global-chrome-overflow.py' in wf
print("PASS M6-75: floating chrome overflows without allowing page-content bleed")
