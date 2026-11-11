#!/usr/bin/env python3
"""M6-75 corrective regression: do not reintroduce a scroll clipping viewport."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
main = (r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
ui = (r/'app/src/main/java/com/rexmee/app/ui/RexMeeUi.kt').read_text()
gradle = (r/'app/build.gradle.kts').read_text()
wf = (r.parent/'.github/workflows/build.yml').read_text()
shell = main.split('private fun buildShell() {',1)[1].split(
    'private fun setSearchBackgroundBlur(',1)[0]

assert 'val scrollViewport = FrameLayout(this)' not in shell
assert 'searchBackdropLayer.addView(homeScroll, FrameLayout.LayoutParams(-1, -1))' in shell
assert 'searchBackdropLayer = RexMeeChromeLayer(this).apply {' in shell
assert 'topChrome = header' in shell
assert '(searchBackdropLayer as RexMeeChromeLayer).bottomChrome = tabs' in shell
assert 'clipToPadding = false' in shell
assert 'clipChildren = false' in shell
assert 'internal class RexMeeChromeLayer' in ui
assert 'override fun drawChild(canvas: Canvas, child: View, drawingTime: Long)' in ui
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'REXMEE_CERT_SHA256' in wf
print('PASS M6-75 corrective: no clipped scroll viewport or chrome regression')
