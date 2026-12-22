#!/usr/bin/env python3
from pathlib import Path
r=Path(__file__).resolve().parents[1]
activity=(r/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
core=(r/'app/src/main/java/com/rexmee/app/core/SearchPresentation.kt').read_text()
build=(r/'app/build.gradle.kts').read_text()
assert 'versionCode = 43' in build and 'versionName = "0.6.6-m6-03-native-only-shell"' in build
search=activity[activity.index('private fun showSearch()'):activity.index('private fun showOrganize()')]
detail=activity[activity.index('private fun showResourceDetail('):activity.index('private fun showSearch()')]
card=search[search.index('siteItems.forEachIndexed { index, item ->'):search.index('if (siteItems.isEmpty()')]
assert 'SearchPresentation.shareEntries(state.links, state.shareTexts).forEach { entry ->' in detail
assert 'setOnClickListener { copyDetailShare(copiedValue, entry.isAppCommand) }' in detail
assert 'ui.text(copiedValue, 14f)' in detail
assert 'setTextColor(palette.text)' in detail
assert 'setTextColor(palette.accent)' in detail
assert 'roundedFill(this@MainActivity, palette.selected, 12f)' in detail
assert 'RippleDrawable(' in detail
assert 'contentDescription = "${entry.label}，点按复制完整内容"' in detail
assert 'copySiteShare(state)' not in detail
assert 'SearchPresentation.displayShares(state.links, state.shareTexts)' not in detail
assert 'copyDetailShare(' not in card
copy=activity[activity.index('private fun copyDetailShare('):activity.index('private fun copySiteShare(')]
assert 'ClipData.newPlainText(' in copy
assert 'else "RexMee share URL", raw)' in copy
assert 'Toast.makeText(this,' in copy and 'notice(' not in copy
assert 'val isAppCommand: Boolean' in core
assert 'ShareEntry(' in core
print('PASS: detail source values have tinted independent tap-to-copy surfaces; no preview copy or copied labels')
