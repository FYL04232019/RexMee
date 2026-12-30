#!/usr/bin/env python3
"""M6-71 regression: a non-empty floating search must submit on circle tap."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
ui=root/"app/src/main/java/com/rexmee/app/ui"
floating=(ui/"RexMeeFloatingSearch.kt").read_text()
main=(ui/"MainActivity.kt").read_text()
gradle=(root/"app/build.gradle.kts").read_text()
workflow=(root.parent/".github/workflows/build.yml").read_text()

circle=floating.split('private fun render() {',1)[1].split(
    'val button = FrameLayout(activity).apply {',1)[1].split(
    'stack.addView(button, LinearLayout.LayoutParams(chrome.bar, chrome.bar))',1)[0]
assert 'setOnClickListener {' in circle
button=circle.split('setOnClickListener {',1)[1]
assert button.index('if (!expanded) {') < button.index(
    '} else if (currentQuery().isNotBlank()) {') < button.index('execute()')
assert 'expanded = true' in button and 'render()' in button
assert button.index('execute()') < button.index('collapse()') # blank input only
assert 'showKeyboard()' not in button

# Both tapping the blue search circle and the keyboard Search action submit
# through the SAME existing page-specific callback.
assert 'setOnEditorActionListener { _, _, _ ->' in floating
assert 'execute()' in floating.split('setOnEditorActionListener { _, _, _ ->',1)[1].split('}',1)[0]
execute=floating.split('private fun execute() {',1)[1]
assert 'val value = currentQuery().trim()' in execute
assert 'collapse()' in execute and 'spec.submit(value)' in execute
assert 'openBrowser(url, siteSearch = true)' in main
assert 'activeQuarkBrowser?.searchFromFloating(keyword)' in main
assert 'workbench.filterCurrentResources(keyword)' in main

# Preserve selected-source behavior, keyboard spacing, and release identity.
assert 'selected = spec.id == activeSearchPluginId' in main
assert 'floatingSearch.reopenWithoutKeyboard()' in main
assert 'private val keyboardGap = chrome.gap' in floating
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
assert 'python3 tests/check-m6-71-search-button-submit.py' in workflow
print('PASS M6-71: circle submits entered keyword, blank closes, IME Search retained')
