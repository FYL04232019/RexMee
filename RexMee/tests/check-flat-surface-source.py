#!/usr/bin/env python3
"""UI-05 source invariant: no app-owned double-layer outlines or themed EditText underline."""
from pathlib import Path
import re
root = Path(__file__).resolve().parents[1]
ui = root / 'app/src/main/java/com/rexmee/app/ui'
files = {p.name: p.read_text() for p in ui.glob('*.kt')}
factory = files['RexMeeUi.kt']
assert 'border: Int?' not in factory
assert 'setStroke(' not in factory
assert 'internal fun flatTextInput(' in factory
assert 'background = StateListDrawable()' in factory
assert 'android.R.attr.state_focused' in factory
assert 'backgroundTintList = null' in factory
assert 'roundedFill(context, colors.subtle, 12f)' in factory
assert 'roundedFill(context, colors.selected, 12f)' in factory
assert factory.count('EditText(context)') == 1
for name, data in files.items():
    if name != 'RexMeeUi.kt':
        assert not re.search(r'\bEditText\s*\(', data), name
        assert 'flatTextInput(' in data if name in ('MainActivity.kt','HubWidgets.kt','SearchWidgets.kt') else True
    assert 'setStroke(' not in data, name
    assert not re.search(r'\b(?:elevation|translationZ)\s*=\s*[1-9]', data), name
    for match in re.finditer(r'roundedFill\s*\((.*?)\)', data, re.S):
        params = match.group(1)
        assert 'outline' not in params, (name, params[:100])
assert files['MainActivity.kt'].count('flatTextInput(this, palette).apply') == 7
assert 'if (mine) null else palette.outline' not in files['MainActivity.kt']
assert 'roundedFill(context, colors.surface, 16f, colors.outline)' not in files['HubWidgets.kt']
assert 'roundedFill(context, colors.surface, 16f, colors.outline)' not in files['SearchWidgets.kt']
assert 'stateListAnimator = null' in factory and 'flatActionButton(' in factory
print('PASS: app-owned flat cards, borderless focus-aware inputs, accepted UI-04 buttons preserved')
