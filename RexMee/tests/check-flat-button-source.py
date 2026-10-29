#!/usr/bin/env python3
"""UI-04 source gate: no app-owned Material button can retain a raised bottom layer."""
from pathlib import Path
import re

ui = Path(__file__).resolve().parents[1] / 'app/src/main/java/com/rexmee/app/ui'
factory = (ui / 'RexMeeUi.kt').read_text()
for required in (
    'stateListAnimator = null', 'elevation = 0f', 'translationZ = 0f',
    'backgroundTintList = null', 'background = RippleDrawable(',
    'roundedFill(context, fill, 12f)',
):
    assert required in factory, f'Flat button factory missing {required}'

# Exactly one native Button constructor; all other app-owned buttons use the factory.
constructors = []
for path in ui.glob('*.kt'):
    code = path.read_text()
    if path.name != 'RexMeeUi.kt':
        assert re.search(r'\bflatActionButton\(', code) or 'Button' not in code, path.name
    for match in re.finditer(r'\bButton\((?:this|context)\)', code):
        constructors.append((path.name, code.count('\n', 0, match.start()) + 1))
assert len(constructors) == 1 and constructors[0][0] == 'RexMeeUi.kt', constructors
activity = (ui / 'MainActivity.kt').read_text()
assert 'palette.subtle, 12f, palette.outline' not in activity, 'App buttons must have no stroke'
for name in ('MainActivity.kt','HubWidgets.kt','SearchWidgets.kt'):
    assert 'flatActionButton(' in (ui/name).read_text(), name
for label in ('+ 新建 API 配置', '编辑配置 / 更换密钥', '删除配置'):
    assert label in activity, f'Action lost: {label}'
print('PASS: one borderless flat button factory, no state animator or shadow, all UI call sites routed')
