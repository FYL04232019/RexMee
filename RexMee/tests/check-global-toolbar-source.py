#!/usr/bin/env python3
"""M6-14I: five destinations share one fixed native toolbar with preserved actions."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
main=(root/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
discover=(root/'app/src/main/java/com/rexmee/app/ui/DiscoveryPanel.kt').read_text()
workflow=(root.parent/'.github/workflows/build.yml').read_text()
assert all(s in main for s in ('toolbarLeading: FrameLayout','toolbarTitle: TextView','toolbarActions: LinearLayout'))
assert 'private fun setToolbar(' in main
assert 'private fun setMainToolbar(id: Int)' in main
assert 'setMainToolbar(index)' in main
assert 'header.addView(label("RexMee"' not in main
assert 'mainMenu = RexMeeDialogs.mainMenu(this, entries)' in main
assert all('setToolbar("'+name+'"' in main for name in ("发现","来源","网盘","整理","AI"))
assert 'RexMeeMenuIcon(this, palette.text)' in main
assert 'com.rexmee.app.R.drawable.ms_arrow_back' in main
assert all('actionLabel = "'+name+'"' in main for name in ("添加来源","添加网盘","AI 设置","网盘操作"))
assert 'RexMeeFloatingSearch.Spec(' in main
assert 'RexMeeDestinations.SEARCH -> setToolbar("发现")' in main
assert 'showAddSourceMenu()' in main and 'showAddDriveMenu()' in main and 'showAiProfiles()' in main
assert 'setToolbar("资源搜索", back = {' in main
assert 'setToolbar("资源详情", back = {' in main
assert 'setToolbar("插件管理", back = {' in main
assert 'setToolbar(item.name,' in main
assert 'ui.heading("发现")' not in discover
assert 'val searchButton = FrameLayout(activity)' not in discover
assert 'ui.heading("来源")' not in main and 'ui.heading("网盘")' not in main
assert 'content.addView(ui.heading("整理"))' not in main
assert 'ui.heading("AI 助手")' not in main
assert 'navigation.addView(ui.heading("资源搜索"))' not in main
assert 'panel.addView(ui.heading(item.name))' not in main
assert 'python3 tests/check-global-toolbar-source.py' in workflow
print("PASS M6-14I one global toolbar for five main destinations and native subpages")
