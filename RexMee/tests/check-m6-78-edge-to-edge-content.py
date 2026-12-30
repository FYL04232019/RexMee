#!/usr/bin/env python3
"""M6-78: full-window page rendering with scrollable first/last clearance."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
ui = root/'app/src/main/java/com/rexmee/app/ui'
main = (ui/'MainActivity.kt').read_text()
floating = (ui/'RexMeeFloatingSearch.kt').read_text()
gradle = (root/'app/build.gradle.kts').read_text()
wf = (root.parent/'.github/workflows/build.yml').read_text()
shell = main.split('private fun buildShell() {',1)[1].split(
    'private fun setSearchBackgroundBlur(',1)[0]
insets = shell.split('shell.setOnApplyWindowInsetsListener { view, insets ->',1)[1].split(
    '\n        }\n    }',1)[0]

# Actual root cause: before M6-78 the whole shell AND homeScroll had fixed
# vertical padding, so page content could never scroll beneath floating chrome.
assert 'window.setDecorFitsSystemWindows(false)' in main
assert 'window.statusBarColor = Color.TRANSPARENT' in main
assert 'window.navigationBarColor = Color.TRANSPARENT' in main
assert 'view.setPadding(0, 0, 0, 0)' in insets
assert 'view.setPadding(bars.left, bars.top, bars.right, bars.bottom)' not in main
assert 'setPadding(0, 0, 0, 0)' in shell
assert 'setPadding(0, dp(82), 0, dp(152))' not in shell

# Scrollable start gap leaves initial labels below toolbar, then disappears
# with scrolling. End gap belongs AFTER all dynamic content, not to viewport.
idx_start = shell.index('addView(scrollStartSpacer, LinearLayout.LayoutParams(-1, chrome.start))')
idx_body = shell.index('addView(content, LinearLayout.LayoutParams(-1, -2))')
idx_end = shell.index('addView(scrollEndSpacer, LinearLayout.LayoutParams(-1, chrome.tail))')
assert idx_start < idx_body < idx_end
assert 'addView(scrollBody, FrameLayout.LayoutParams(-1, -2))' in shell
assert 'isFillViewport = false' in shell
assert 'clipToPadding = false' in shell
assert 'clipChildren = false' in shell
assert 'val startHeight = chrome.start + bars.top' in insets
assert 'val endHeight = resting + chrome.bar + chrome.gap + navigationInset' in shell and 'alignBottom()' in insets
assert 'scrollStartSpacer.layoutParams = startParams' in insets
assert 'scrollEndSpacer.layoutParams = endParams' in shell and 'navigationInset = bars.bottom' in insets
assert 'content.removeAllViews()' in main
assert 'content.addView(nativeBrowser.view, LinearLayout.LayoutParams(-1, -2))' in main

# Floating controls move by real system-bar insets; page content does not.
assert 'val topMargin = dp(10) + bars.top' in insets
assert 'topParams.topMargin = topMargin' in insets
assert 'bottomParams.bottomMargin = bars.bottom' in insets
assert 'floatingSearch.onSystemNavigationInset(bars.bottom)' in insets
assert 'private var navigationInsetBottom = 0' in floating
assert 'else restingBottom + navigationInsetBottom' in floating
assert 'val baseMargin = if (keyboardShown) keyboardGap' in floating

# Preserve live search, modal click-blocker, native blur, transparent search host.
assert 'contentHost.addView(floatingSearch.view, FrameLayout.LayoutParams(-1, -1))' in shell
assert 'searchBackdropLayer.addView(homeScroll, FrameLayout.LayoutParams(-1, -1))' in shell
assert shell.index('searchBackdropLayer.addView(homeScroll') < shell.index(
    'searchBackdropLayer.addView(header') < shell.index('searchBackdropLayer.addView(tabs')
assert 'searchTouchBlocker.visibility = if (expanded) View.VISIBLE else View.GONE' in main
assert 'RenderEffect.createBlurEffect(' in main
assert 'launchDiscoveryResourceSearch(title)' in main

assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'python3 tests/check-m6-78-edge-to-edge-content.py' in wf
print('PASS M6-78: page fills screen; chrome floats; first and last clearance scroll')
