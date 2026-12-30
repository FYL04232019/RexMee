#!/usr/bin/env python3
"""M6-72: blur page background as one layer, never the floating search or IME."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
ui = r / 'app/src/main/java/com/rexmee/app/ui'
main = (ui / 'MainActivity.kt').read_text()
floating = (ui / 'RexMeeFloatingSearch.kt').read_text()
gradle = (r / 'app/build.gradle.kts').read_text()
workflow = (r.parent / '.github/workflows/build.yml').read_text()

shell = main.split('private fun buildShell() {',1)[1].split('private fun setSearchBackgroundBlur(',1)[0]
blur = main.split('private fun setSearchBackgroundBlur(expanded: Boolean) {',1)[1].split('/** One shared top bar',1)[0]
render = floating.split('private fun render() {',1)[1].split('val button = FrameLayout(activity).apply {',1)[0]
assert 'searchBackdropLayer = RexMeeChromeLayer(this).apply {' in shell
assert 'contentHost.addView(searchBackdropLayer, FrameLayout.LayoutParams(-1, -1))' in shell
assert 'searchBackdropLayer.addView(homeScroll, FrameLayout.LayoutParams(-1, -1))' in shell
assert 'searchBackdropLayer.addView(header, FrameLayout.LayoutParams(-1, -2, Gravity.TOP)' in shell
assert 'searchBackdropLayer.addView(tabs, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))' in shell
assert 'searchBackdropLayer.addView(loadingOverlay, FrameLayout.LayoutParams(-1, -1))' in shell
assert 'contentHost.addView(floatingSearch.view, FrameLayout.LayoutParams(-1, -1))' in shell
assert 'searchBackdropLayer.addView(floatingSearch.view' not in main
assert 'floatingSearch = RexMeeFloatingSearch(this, palette,' in shell
assert 'onExpansionChanged = { expanded -> setSearchBackgroundBlur(expanded) }' in shell
# No decorative grey scrim or new color layer behind the search.
assert 'searchBlurScrim' not in main
assert 'searchBackdropLayer.setBackgroundColor' not in main
assert 'setRenderEffect(' not in floating

# Android 12+ native blur and smooth transition, with clean fallback.
assert 'Build.VERSION.SDK_INT < Build.VERSION_CODES.S' in blur
assert 'RenderEffect.createBlurEffect(' in blur
assert 'Shader.TileMode.CLAMP' in blur
assert 'val targetRadius = if (expanded) 10f else 0f' in blur
assert 'ValueAnimator.ofFloat(searchBlurRadiusDp, targetRadius)' in blur
assert 'duration = 200L' in blur
assert 'interpolator = DecelerateInterpolator()' in blur
assert 'searchBackdropLayer.setRenderEffect(null)' in blur
assert 'searchBlurAnimator?.cancel()' in main

# Lifecycle state: newly expanded and fully collapsed only; source selection
# and showing/hiding the keyboard do not switch off the background effect.
assert 'private val onExpansionChanged: (Boolean) -> Unit = {}' in floating
assert 'private var lastReportedExpanded = false' in floating
assert 'val visibleExpanded = spec != null && expanded' in render
assert 'if (lastReportedExpanded != visibleExpanded)' in render
assert 'onExpansionChanged(visibleExpanded)' in render
assert 'fun onImeInsets(visible: Boolean, bottom: Int)' in floating
assert 'fun dismissOneLayer(): Boolean' in floating
assert 'fun reopenWithoutKeyboard()' in floating
assert 'spec.submit(value)' in floating
assert 'selected = spec.id == activeSearchPluginId' in main

assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
assert 'python3 tests/check-m6-72-native-search-blur.py' in workflow
print('PASS M6-72: native background blur with sharp search controls and fixed release')
