#!/usr/bin/env python3
"""M6-68: floating search never remains underneath the input method editor."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
ui=root/'app/src/main/java/com/rexmee/app/ui'
search=(ui/'RexMeeFloatingSearch.kt').read_text()
main=(ui/'MainActivity.kt').read_text()
manifest=(root/'app/src/main/AndroidManifest.xml').read_text()
gradle=(root/'app/build.gradle.kts').read_text()
workflow=(root.parent/'.github/workflows/build.yml').read_text()

assert 'android:windowSoftInputMode="adjustResize"' in manifest
assert 'private var restingBottom = chrome.rest' in search
assert 'private val keyboardGap = chrome.gap' in search
assert 'view.viewTreeObserver.addOnGlobalLayoutListener { avoidKeyboardOverlap() }' in search
assert 'getWindowVisibleDisplayFrame(visibleFrame)' in search
assert 'fun onImeInsets(visible: Boolean, bottom: Int)' in search
assert 'imeBottomInset = if (visible) bottom else 0' in search
assert 'val hostAlreadyResized = normalViewportHeight > 0 &&' in search
assert 'imeVisible && !hostAlreadyResized && overlap == 0' in search
assert 'val imeTop = decorPosition[1] + decor.height - imeBottomInset' in search
assert 'floatingSearch.onImeInsets(insets.isVisible(WindowInsets.Type.ime()),' in main
assert 'view.getLocationOnScreen(screenPosition)' in search
assert 'val overlayBottom = screenPosition[1] + view.height' in search
assert 'val frameOverlap = (overlayBottom - visibleFrame.bottom).coerceAtLeast(0)' in search
assert 'if (overlap > dp(96)) overlap + keyboardGap else 0' not in search
assert 'val keyboardShown = imeVisible || hostAlreadyResized || overlap > dp(96)' in search
assert 'val baseMargin = if (keyboardShown) keyboardGap' in search
assert 'else restingBottom + navigationInsetBottom' in search
assert 'fun onSystemNavigationInset(bottom: Int)' in search
assert 'val desiredMargin = (baseMargin + overlap)' in search
assert 'params.bottomMargin = desiredMargin' in search
assert 'params.height = desiredHeight' in search
assert 'stack.measuredHeight > maxHeight' in search
assert 'scroller.fullScroll(View.FOCUS_DOWN)' in search
assert 'hideKeyboard()' in search and 'showKeyboard()' in search
assert 'choicesOpen = !choicesOpen' in search
assert 'spec.choices.sortedByDescending { it.selected }.take(3)' in search
assert 'isVerticalScrollBarEnabled = false' in search
assert 'setBackgroundColor(Color.TRANSPARENT)' in search
assert 'SurfaceInk.ordinary(this,"search",colors,ChromeMetrics.RADIUS_DP)' in search and '(background as? DiffuseDrawable)?.cornerRadius = activity.rexDp(ChromeMetrics.RADIUS_DP)' in search

# No change to the anchor location, original search actions, or drawer system.
assert 'contentHost.addView(floatingSearch.view, FrameLayout.LayoutParams(-1, -1))' in main
assert 'tabs.addView(ai, LinearLayout.LayoutParams(chrome.bar, chrome.bar)' in main
assert 'fun configure(spec: Spec?, keepExpanded: Boolean = false)' in search
assert 'fun collapse(): Boolean' in search
assert 'spec.submit(value)' in search
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
assert 'python3 tests/check-m6-68-ime-avoidance.py' in workflow
print('PASS M6-68: keyboard-safe floating search, scrollable pills, unchanged colors and signing')
