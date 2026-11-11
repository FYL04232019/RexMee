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

assert 'setPadding(0, 0, 0, 0)' in shell
assert 'addView(scrollStartSpacer, LinearLayout.LayoutParams(-1, dp(82)))' in shell
assert 'addView(scrollEndSpacer, LinearLayout.LayoutParams(-1, dp(152)))' in shell
assert shell.index('addView(scrollStartSpacer') < shell.index('addView(content') < shell.index('addView(scrollEndSpacer')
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
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'REXMEE_CERT_SHA256' in wf
print('PASS M6-76 corrective: content paints behind chrome, scroll tail remains reachable')
