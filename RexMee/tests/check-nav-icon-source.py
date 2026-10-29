#!/usr/bin/env python3
"""Guard against double-density icon strokes and unrelated app changes."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
src = (root/'app/src/main/java/com/rexmee/app/ui/RexMeeUi.kt').read_text()
activity = (root/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
assert 'strokeWidth = 1.8f' in src, 'Expected uniform normalized 1.8 unit stroke'
assert 'strokeWidth = context.rexDp(' not in src, 'Double density scaling regression'
assert 'canvas.scale(unit, unit)' in src, 'One normalized density scale required'
assert src.count('RexMeeDestinations.') >= 5, 'Five destinations need distinct icons'
assert 'FrameLayout.LayoutParams(dp(24), dp(24), android.view.Gravity.CENTER)' in activity
assert 'item.addView(iconHolder, LinearLayout.LayoutParams(dp(52), dp(32)))' in activity
assert 'if (selected) palette.selected else palette.surface' in activity
print('PASS: five normalized 24dp outline icons, single density stroke scale, capsule active state')
