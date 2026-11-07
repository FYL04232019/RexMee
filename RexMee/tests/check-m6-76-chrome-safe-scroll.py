#!/usr/bin/env python3
"""M6-76 corrective regression: retain free scrolling, no fading or hard bottom void."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
main = (r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
floating = (r/'app/src/main/java/com/rexmee/app/ui/RexMeeFloatingSearch.kt').read_text()
gradle = (r/'app/build.gradle.kts').read_text()
wf = (r.parent/'.github/workflows/build.yml').read_text()
shell = main.split('private fun buildShell() {',1)[1].split(
    'private fun setSearchBackgroundBlur(',1)[0]

assert 'setPadding(0, dp(82), 0, dp(152))' in shell
assert 'clipToPadding = false' in shell
assert 'clipChildren = false' in shell
assert 'homeScroll.clipToPadding = !immersiveDiscovery' not in main
assert 'homeScroll.clipChildren = !immersiveDiscovery' not in main
assert 'homeScroll.isVerticalFadingEdgeEnabled' not in main
assert 'updateMainContentScrollSafety' not in main
assert 'val scrollViewport = FrameLayout(this)' not in shell
assert 'searchBackdropLayer.addView(homeScroll, FrameLayout.LayoutParams(-1, -1))' in shell
assert 'private val restingBottom = dp(80)' in floating
assert 'stack.addView(button, LinearLayout.LayoutParams(dp(56), dp(56)))' in floating
# At scroll end, 152dp padding clears 80dp position + 56dp circle + 16dp shadow.
assert 152 == 80 + 56 + 16
assert 'versionCode = 141' in gradle
assert 'versionName = "0.7.4-m6-77-chrome-shadow-canvas"' in gradle
assert 'REXMEE_CERT_SHA256' in wf
print('PASS M6-76 corrective: content paints behind chrome, scroll tail remains reachable')
