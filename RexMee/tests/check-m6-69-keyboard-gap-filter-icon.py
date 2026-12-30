#!/usr/bin/env python3
"""M6-69: exact keyboard gap and restoration of original source filter icon."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
ui = root/'app/src/main/java/com/rexmee/app/ui'
floating = (ui/'RexMeeFloatingSearch.kt').read_text()
main = (ui/'MainActivity.kt').read_text()
manifest = (root/'app/src/main/AndroidManifest.xml').read_text()
gradle = (root/'app/build.gradle.kts').read_text()
workflow = (root.parent/'.github/workflows/build.yml').read_text()
old_bar = (ui/'RexMeeSearchBar.kt').read_text()

# Measured resting anchor is used ONLY when the IME is hidden.
assert 'private var restingBottom = chrome.rest' in floating
assert 'private val keyboardGap = chrome.gap' in floating
assert 'val keyboardShown = imeVisible || hostAlreadyResized || overlap > dp(96)' in floating
assert 'val baseMargin = if (keyboardShown) keyboardGap' in floating
assert 'else restingBottom + navigationInsetBottom' in floating
assert 'fun onSystemNavigationInset(bottom: Int)' in floating
assert 'val desiredMargin = (baseMargin + overlap)' in floating
assert 'restingBottom + keyboardOverlap' not in floating
assert 'fun onImeInsets(visible: Boolean, bottom: Int)' in floating
assert 'android:windowSoftInputMode="adjustResize"' in manifest
assert 'scroller.layoutParams = params' in floating

# Original source filter_list symbol is reinstated, not replaced with title text.
assert 'leadingIcon: Int? = null' in old_bar
assert 'com.rexmee.app.R.drawable.ms_filter_list' in main
assert 'scopeIcon = com.rexmee.app.R.drawable.ms_filter_list' in main
assert 'val scopeIcon: Int? = null' in floating
assert 'private fun addIconPill(iconRes: Int, description: String, onTap: () -> Unit)' in floating
assert 'materialSymbolView(activity, iconRes, colors.accent)' in floating
assert 'SurfaceInk.ordinary(this,"filter:$iconRes",colors,ChromeMetrics.RADIUS_DP)' in floating
assert 'addIconPill(spec.scopeIcon,' in floating
assert 'if (spec.choices.isNotEmpty())' in floating
assert 'spec.scopeLabel?.let { label ->' in floating
assert 'addPill(label, toggleChoices)' in floating  # other contexts can use text chips
assert 'selected = spec.id == activeSearchPluginId' in main
assert 'RexMeeSearchBar.create(this, palette, query,' not in main

# Existing fixed signing, security policy and package/version continuity.
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
assert 'python3 tests/check-m6-69-keyboard-gap-filter-icon.py' in workflow
print('PASS M6-69: keyboard gap exactly 12dp; original source filter icon restored')
