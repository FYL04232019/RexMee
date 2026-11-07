#!/usr/bin/env python3
"""Global UI icons must reuse the official Material Symbols Outlined resources."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
src=(root/'app/src/main/java/com/rexmee/app/ui/RexMeeUi.kt').read_text()
main=(root/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
hub=(root/'app/src/main/java/com/rexmee/app/ui/HubWidgets.kt').read_text()
dialog=(root/'app/src/main/java/com/rexmee/app/ui/SourceAuthDialog.kt').read_text()
assert 'internal class RexMeeTabIcon' in src
assert 'internal class RexMeeMenuIcon' in src
assert 'internal class RexMeeBrowserIcon' in src
assert 'android.widget.ImageView(context)' in src
# Restrict the no-custom-Canvas rule to icons: M6-64 draws only surface shadows.
icons = src.split('internal fun materialSymbolView(', 1)[1].split('/** The only ordinary loading visual', 1)[0]
assert 'onDraw(' not in icons and 'canvas.draw' not in icons
for icon in ('explore','language','cloud','folder','auto_awesome','menu','close','arrow_back',
             'arrow_forward','refresh','open_in_new'):
    assert 'R.drawable.ms_'+icon in src
assert 'ms_add' in main and 'ms_chevron_right' in main
assert 'setToolbar(item.name,' in main and 'setToolbar("资源搜索", back = {' in main
assert 'com.rexmee.app.R.drawable.ms_more_horiz' in main
assert 'com.rexmee.app.R.drawable.ms_arrow_back' in main
assert 'ms_more_horiz' in main
assert 'R.drawable.ms_arrow_back' in dialog
assert 'R.drawable.ms_arrow_forward' in dialog
assert 'R.drawable.ms_refresh' in dialog
assert 'val back = navButton("‹"' not in dialog
assert 'materialSymbolView(' in hub
assert 'iconAction(' in hub and 'backAction(' in hub
assert 'FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)' in main
assert 'addView(iconHolder, LinearLayout.LayoutParams(dp(28), dp(24)))' in main
assert 'RexMeeTabIcon(this@MainActivity, id,' in main
assert 'if (selected) palette.accent else palette.secondaryText' in main
print('PASS official Material Symbols for app-owned navigation and controls')
