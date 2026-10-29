#!/usr/bin/env python3
"""No chrome/zoom UI; the only attached background WebView belongs to site adapters."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
s=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
assert 'home.visibility = View.VISIBLE' in s
assert 'shell.addView(browser, FrameLayout.LayoutParams(-1, -1))' in s
assert s.index('shell.addView(browser, FrameLayout.LayoutParams(-1, -1))') < s.index('shell.addView(root, FrameLayout.LayoutParams(-1, -1))')
assert 'importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS' in s
assert 'toolbar.addView' not in s
assert 'builtInZoomControls' not in s
assert 'view.setOnTouchListener' not in s
assert '"缩小"' not in s and '"放大"' not in s
assert 'DriveWebLoginPolicy' not in s
print('PASS: native shell hides site adapter and removes website chrome')
