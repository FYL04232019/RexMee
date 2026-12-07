#!/usr/bin/env python3
"""M6-13C: Source cards own their operations; no redundant Source detail navigation."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
ui=(root/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
workflow=(root.parent/'.github/workflows/build.yml').read_text()
home=ui.split('private fun showSourceHome()')[1].split('private fun showAddSourceMenu()')[0]
menu=ui.split('private fun showSourceActions(item: SourceHomeItem)')[1].split('private fun showSourcePluginManagement()')[0]
assert 'val items = sourceHomeItems()' in home
assert 'setOnClickListener { showSourceActions(item) }' in home
assert 'ms_more_horiz' not in home
assert home.count('showSourceActions(item)') == 1
assert 'ms_chevron_right' not in home
assert 'showSourceDetail(' not in ui
assert 'activeSourceDetail' not in ui
assert 'add("登录 / 授权", com.rexmee.app.R.drawable.ms_open_in_new) { showSourceAuthentication(item.name, item.website) }' in menu
assert 'add("前往搜索", com.rexmee.app.R.drawable.ms_search)' in menu
assert 'SitePluginAction.SEARCH in sitePluginRuntime.supported(plugin.id)' in menu
assert 'sitePluginStore.registry().isEnabled(plugin.id)' in menu
assert 'chooseSearchProvider(plugin.id)' in menu
assert 'showTab(RexMeeDestinations.SEARCH)' in menu
assert 'add("查看来源信息", com.rexmee.app.R.drawable.ms_info)' in menu
assert 'plugin.version' in menu and 'plugin.capabilities' in menu
assert 'add("恢复内置规则", com.rexmee.app.R.drawable.ms_rule_folder)' in menu
assert '"停用插件" else "启用插件"' in menu
assert 'add("卸载插件", com.rexmee.app.R.drawable.ms_highlight_off)' in menu and 'add("回退插件 · v$previous", com.rexmee.app.R.drawable.ms_arrow_back)' in menu
assert 'add("移除网页收藏", com.rexmee.app.R.drawable.ms_close)' in menu
assert 'confirmDelete(it)' in menu and 'showSourceAuthentication(' in menu
assert 'RexMeeDialogs.actions(this, item.name, actions)' in menu
assert 'python3 tests/check-source-card-overflow.py' in workflow
assert 'REXMEE_CERT_SHA256' in workflow and 'apksigner' in workflow
print("PASS source card opens its action menu; prior operations retained")
