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
assert 'addView(scrollStartSpacer, LinearLayout.LayoutParams(-1, chrome.start))' in shell
assert 'addView(scrollEndSpacer, LinearLayout.LayoutParams(-1, chrome.tail))' in shell
assert shell.index('addView(scrollStartSpacer') < shell.index('addView(content') < shell.index('addView(scrollEndSpacer')
assert 'clipToPadding = false' in shell
assert 'clipChildren = false' in shell
assert 'homeScroll.clipToPadding = !immersiveDiscovery' not in main
assert 'homeScroll.clipChildren = !immersiveDiscovery' not in main
assert 'homeScroll.isVerticalFadingEdgeEnabled' not in main
assert 'updateMainContentScrollSafety' not in main
assert 'val scrollViewport = FrameLayout(this)' not in shell
assert 'searchBackdropLayer.addView(homeScroll, FrameLayout.LayoutParams(-1, -1))' in shell
assert 'private var restingBottom = chrome.rest' in floating
assert 'stack.addView(button, LinearLayout.LayoutParams(chrome.bar, chrome.bar))' in floating
# At scroll end, clear measured navigation, search and the outer gap.
metrics = (r/'app/src/main/java/com/rexmee/app/ui/FloatingChrome.kt').read_text()
assert 'val rest = bar + gap * 2' in metrics and 'val tail = rest + bar + gap' in metrics
assert 'floatingSearch.onNavigationHeight(resting)' in shell and 'maxOf(tabs.height,chrome.bar + chrome.gap)' in shell
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'REXMEE_CERT_SHA256' in wf
print('PASS M6-76 corrective: content paints behind chrome, scroll tail remains reachable')
