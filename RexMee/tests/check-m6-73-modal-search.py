#!/usr/bin/env python3
"""M6-73: all blurred-background interactions are locked behind expanded search."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
ui = r / "app/src/main/java/com/rexmee/app/ui"
main = (ui/"MainActivity.kt").read_text()
floating = (ui/"RexMeeFloatingSearch.kt").read_text()
gradle = (r/"app/build.gradle.kts").read_text()
workflow = (r.parent/".github/workflows/build.yml").read_text()

shell = main.split("private fun buildShell() {",1)[1].split(
    "private fun setSearchBackgroundBlur(",1)[0]
a = shell.index("contentHost.addView(searchBackdropLayer, FrameLayout.LayoutParams(-1, -1))")
b = shell.index("contentHost.addView(searchTouchBlocker, FrameLayout.LayoutParams(-1, -1))")
c = shell.index("contentHost.addView(floatingSearch.view, FrameLayout.LayoutParams(-1, -1))")
assert a < b < c, "Modal barrier must be above blurred page, below sharp search"

blocker = shell.split("searchTouchBlocker = View(this).apply {",1)[1].split(
    "contentHost.addView(searchTouchBlocker",1)[0]
assert "setBackgroundColor(Color.TRANSPARENT)" in blocker
assert "isClickable = true" in blocker
assert "visibility = View.GONE" in blocker
assert "setOnClickListener {" in blocker
assert "floatingSearch.dismissOneLayer()" in blocker
assert "setOnTouchListener" not in blocker  # Android View consumes swipe, clicks only on taps
assert "colors.selected" not in blocker and "colors.subtle" not in blocker

blur = main.split("private fun setSearchBackgroundBlur(expanded: Boolean) {",1)[1].split(
    "/** One shared top bar",1)[0]
assert "searchTouchBlocker.visibility = if (expanded) View.VISIBLE else View.GONE" in blur
assert blur.index("searchTouchBlocker.visibility") < blur.index(
    "Build.VERSION.SDK_INT < Build.VERSION_CODES.S")
assert "RenderEffect.createBlurEffect(" in blur
assert "val targetRadius = if (expanded) 10f else 0f" in blur
assert "duration = 200L" in blur

gesture = main.split("override fun dispatchTouchEvent(ev: MotionEvent): Boolean {",1)[1].split(
    "private fun showAbout()",1)[0]
assert "if (::floatingSearch.isInitialized && floatingSearch.isExpanded)" in gesture
assert gesture.index("if (::floatingSearch.isInitialized && floatingSearch.isExpanded)") < gesture.index(
    "when (ev.actionMasked)")
modal = gesture.split("if (::floatingSearch.isInitialized && floatingSearch.isExpanded)",1)[1].split(
    "when (ev.actionMasked)",1)[0]
assert "return super.dispatchTouchEvent(ev)" in modal
assert "refreshCurrentScreen()" in gesture and "openMainMenu()" not in gesture and "gestureStartX <" not in gesture
assert "outsideSearchTouch" not in main
assert "blankOutsideFloatingSearch(" not in main
assert "interactiveAt(" not in main

# Layer-by-layer dismissal preserves the existing keyboard -> choices -> panel behavior.
dismiss = floating.split("fun dismissOneLayer(): Boolean {",1)[1].split(
    "fun reopenWithoutKeyboard()",1)[0]
assert dismiss.index("if (imeVisible)") < dismiss.index("if (choicesOpen)")
assert dismiss.index("if (choicesOpen)") < dismiss.index("return collapse()")
assert "hideKeyboard()" in dismiss
assert "choicesOpen = false" in dismiss
assert "return collapse()" in dismiss
assert "val isExpanded: Boolean get() = active != null && expanded" in floating
assert "isClickable = false" in floating # full host passes outside touch to blocker
assert "spec.submit(value)" in floating
assert "if (!expanded)" in floating and "currentQuery().isNotBlank()" in floating

back = main.split("override fun onBackPressed() {",1)[1].split("private fun dp(",1)[0]
assert back.index("floatingSearch.dismissOneLayer()") < back.index("menuVisible -> mainMenu?.dismiss()")
assert back.index("floatingSearch.dismissOneLayer()") < back.index("webView != null ->")

assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'beforeVariants(selector().withBuildType("debug"))' in gradle
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
assert "python3 tests/check-m6-73-modal-search.py" in workflow
print("PASS M6-73: transparent modal search intercepts all blurred-page touch and gestures")
