#!/usr/bin/env python3
"""M6-70: one global floating-search interaction contract across all contexts."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
ui=r/'app/src/main/java/com/rexmee/app/ui'
main=(ui/'MainActivity.kt').read_text()
floating=(ui/'RexMeeFloatingSearch.kt').read_text()
gradle=(r/'app/build.gradle.kts').read_text()
wf=(r.parent/'.github/workflows/build.yml').read_text()

# Search circle opens when collapsed, submits nonblank input, closes when blank.
circle=floating.split('private fun render() {',1)[1].split('val button = FrameLayout(activity).apply {',1)[1].split('stack.addView(button',1)[0]
assert 'contentDescription = if (expanded) "收起当前页面搜索" else "展开当前页面搜索"' in circle
assert 'if (!expanded) {' in circle and 'expanded = true' in circle and 'render()' in circle
assert '} else if (currentQuery().isNotBlank()) {' in circle
assert 'execute()' in circle and 'collapse()' in circle
assert 'showKeyboard()' not in circle

# The input alone focuses and uses the IME search action.
assert 'imeOptions = EditorInfo.IME_ACTION_SEARCH' in floating
assert 'setOnEditorActionListener { _, _, _ ->' in floating
assert 'execute()' in floating.split('setOnEditorActionListener { _, _, _ ->',1)[1].split('}',1)[0]
assert 'stack.requestFocus()' in floating
assert 'spec.submit(value)' in floating
assert 'val value = currentQuery().trim()' in floating

# Only one selected source, highlighted with original theme accent and check.
assert 'val selected: Boolean = false' in floating
assert 'if (selected) "✓  $text" else text' in floating
assert 'if (selected) colors.accent else colors.text' in floating
assert 'if (selected) colors.selected else colors.subtle' in floating
assert 'spec.choices.sortedByDescending { it.selected }.take(3)' in floating
assert 'selected = spec.id == activeSearchPluginId' in main
assert 'floatingSearch.reopenWithoutKeyboard()' in main
assert 'siteQuery = keyword' in main and 'activeSearchPluginId = spec.id' in main

# Touch on blank dismisses IME -> source list -> input; actual actions survive.
dismiss=floating.split('fun dismissOneLayer(): Boolean {',1)[1].split('fun reopenWithoutKeyboard()',1)[0]
assert dismiss.index('if (imeVisible)') < dismiss.index('if (choicesOpen)')
assert dismiss.index('if (choicesOpen)') < dismiss.index('return collapse()')
assert 'hideKeyboard()' in dismiss
assert 'choicesOpen = false' in dismiss
assert 'typed = currentQuery()' in dismiss
assert 'fun containsControlAt(rawX: Float, rawY: Float): Boolean' in floating
assert 'private fun interactiveAt(v: View, x: Int, y: Int): Boolean' in main
assert 'private fun blankOutsideFloatingSearch(ev: MotionEvent): Boolean' in main
assert '!floatingSearch.containsControlAt(ev.rawX, ev.rawY)' in main
assert '!interactiveAt(window.decorView, ev.rawX.toInt(), ev.rawY.toInt())' in main
assert 'outsideSearchTouch && kotlin.math.abs(dx) < dp(12)' in main
assert 'floatingSearch.dismissOneLayer()' in main
assert 'super.dispatchTouchEvent(cancel)' in main

# Other page search scopes are still separate and the existing release-only
# identity/security contract is not modified.
assert 'activeQuarkBrowser?.searchFromFloating(keyword)' in main
assert 'workbench.filterCurrentResources(keyword)' in main
assert 'sitePluginRuntime.begin(plugin.id, SitePluginAction.SEARCH)' in main
assert 'versionCode = 135' in gradle
assert 'versionName = "0.6.98-m6-71-search-button-submit"' in gradle
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in wf and 'apksigner' in wf
assert 'python3 tests/check-m6-70-global-search-interactions.py' in wf
print("PASS M6-70: one search circle, IME-only submit, selected source and blank-tap layers")
