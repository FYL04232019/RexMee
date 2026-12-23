#!/usr/bin/env python3
"""M6-02B source-home, drawer and minimal browser chrome safeguards."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
ui=(root/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
core=(root/'app/src/main/java/com/rexmee/app/core/SourceHome.kt').read_text()
icons=(root/'app/src/main/java/com/rexmee/app/ui/RexMeeUi.kt').read_text()
nav=(root/'app/src/main/java/com/rexmee/app/core/NavigationConfig.kt').read_text()
assert 'RexMeeDestinations.SOURCES -> showSourceHome()' in ui
assert 'private fun showSourceHome()' in ui and 'private fun showSourceActions(item: SourceHomeItem)' in ui
assert 'private fun showSourceDetail(' not in ui
assert 'SourceHomeIndex.build(' in ui
assert 'private fun showAddSourceMenu()' in ui
assert 'showSitePluginManager(ui)' in ui and 'private fun showSourcePluginManagement()' in ui
assert 'sitePluginStore.resetBuiltinRules(' not in ui and 'sitePluginStore.rollback(' not in ui
assert 'sitePluginStore.uninstall(' in ui and 'sitePluginStore.setEnabled(' in ui
assert 'SOURCES -> "来源"' in nav
assert '"全部功能"' not in ui
assert 'showAllFeatures' not in ui
assert 'header.addView(button("设置")' not in ui
assert 'RexMeeMenuIcon(' in ui and 'if (back == null) openMainMenu() else back()' in ui
assert all(s not in ui for s in ('drawerScrim','openDrawer','closeDrawer','gestureStartX <','drawerVisible'))
assert 'menuVisible -> mainMenu?.dismiss()' in ui
dialogs = (root/'app/src/main/java/com/rexmee/app/ui/RexMeeDialogs.kt').read_text()
assert 'optionSheet(activity, "RexMee"' in dialogs and 'setOnClickListener { dialog.cancel() }' in dialogs
drawer = ui.split('private fun openMainMenu() {',1)[1].split('private fun touchStartsInHomeScroll',1)[0]
assert 'mainMenu = RexMeeDialogs.mainMenu(this, entries)' in drawer
assert 'navigationConfig.order.filterNot { it in navigationConfig.visible }' in drawer
assert 'entry(RexMeeDestinations.title(id)) { showTab(id) }' in drawer
order = ['entry("插件管理")', 'entry("设置")', 'entry("关于")']
assert all(value in drawer for value in order)
assert [drawer.index(value) for value in order] == sorted(drawer.index(value) for value in order)
assert 'BrowserAction.' not in ui
assert not any('toolbar.addView(button("'+x+'")' in ui for x in ('关闭','后退','前进','刷新','外部'))
assert 'internal class RexMeeMenuIcon' in icons
assert 'plugins.filter { it.id !in linked }' in core and 'singleOrNull()' in core
assert 'com.rexmee.app.core.SourceHomeIndex' in ui
# Version identity is validated centrally in the signed Release workflow.
print('PASS source cards, bottom menu, native-only site operations')
