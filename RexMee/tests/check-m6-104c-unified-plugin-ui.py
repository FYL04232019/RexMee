#!/usr/bin/env python3
"""M6-104C: UI-ICON-01 card consistency, card operations, old state paths."""
from pathlib import Path
import re
root = Path(__file__).resolve().parents[1]
code = root / "app/src/main/java/com/rexmee/app/ui"
main = (code / "MainActivity.kt").read_text()
hub = (code / "HubWidgets.kt").read_text()
ext = (code / "ExtensionPluginManagementPanel.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()
standard = (root.parent / "docs/UI-ICON-SYSTEM.md").read_text()
assert "Google Material Symbols Outlined" in standard and "48×48dp" in standard
assert "fun pluginCard(" in hub
card = hub.split("fun pluginCard(", 1)[1].split("fun backAction(", 1)[0]
for token in ["panel()", "setOnClickListener { onActions() }",
              "px(48)", "objectIcon(iconRes)", "objectIconParams()", 'caption("v" + version)',
              '"已启用" else "未启用"', "contentDescription"]:
    assert token in card, token
assert 'LinearLayout.LayoutParams(px(48), px(48))' in hub
assert 'rightMargin = px(12)' in hub
shared = (code / "RexMeeUi.kt").read_text().split("internal class ObjectCardIcon",1)[1]
assert 'context.rexDp(24f)' in shared and 'DiffuseDrawable(field,pairing.circle)' in shared and 'cornerRadius = context.rexDp(24f)' in shared
assert 'materialSymbolView(context, resource' in shared and 'symbol.setColorFilter(pairing.symbol)' in shared
assert 'ObjectIconPool.pair' in shared
manager = main.split("private fun showSourcePluginManagement()", 1)[1].split(
    "private fun driveHomeItems()", 1)[0]
for token in ["showUnifiedPluginOverview(ui)", "showSitePluginManager(ui)",
              "showDrivePluginManager(ui)", "ExtensionPluginManagementPanel(this, extensionPackageStore, pluginManager(),",
              "requestUnifiedPluginImport()", "private fun handleUnifiedPluginImport(data: Intent?)",
              "pluginManager().previewInstall(it)",
              "pluginManager().install(proposal, approved = true,"]:
    assert token in manager, token
assert "ms_more_horiz" not in card
overview = manager.split("private fun showUnifiedPluginOverview", 1)[1].split(
    "private fun ", 1)[0]
assert "ms_more_horiz" not in manager
assert 'setOnClickListener {' in overview
assert 'RexMeeDialogs.actions(this@MainActivity, "插件管理",' in overview
for label, action in [
    ("官方目录", "openTrustedPluginCatalog"),
    ("检查更新", "checkTrustedCatalogUpdates"),
    ("导入插件", "requestUnifiedPluginImport"),
]:
    assert f'RexMeeDialogs.Action("{label}") {{' in overview
    assert f'{action}()' in overview
assert "兼容索引实时读取原有插件" not in manager
assert 'panel.addView(ui.caption(plugin.name + " · v"' not in manager
drive = main.split("private fun showDrivePluginManager(ui: HubWidgets)", 1)[1].split(
    "private fun showSitePluginManager(ui: HubWidgets)", 1)[0]
source = main.split("private fun showSitePluginManager(ui: HubWidgets)", 1)[1].split(
    "private fun addWebsiteDialog(kind: AccountKind)", 1)[0]
for token in ["ui.pluginCard(", "R.drawable.ms_cloud", "showDrivePluginActions",
              "manager.setEnabled(PluginFamily.DRIVE, id, !enabled)", "manager.setDriveHomeAdded(id, !added)",
              "RexMeeDialogs.actions(this, spec.name, actions)"]:
    assert token in drive, token
for token in ["ui.pluginCard(", "R.drawable.ms_language", "showSitePluginActions",
               "pluginManager().setEnabled(",
              "pluginManager().uninstall(",
              "onSitePluginChanged(", "RexMeeDialogs.actions(this, spec.name, actions)"]:
    assert token in source, token
for text in ["能力：WEB_LOGIN", "已添加至网盘首页", "尚未添加至网盘首页",
             'ui.action("卸载")', 'ui.action("导入插件")', 'ui.action("登录")']:
    assert text not in drive + source, text
extui = ext.split("fun show(", 1)[1].split("private fun showMediaTool(", 1)[0]
for token in ["ui.pluginCard(", "R.drawable.ms_image", "R.drawable.ms_code",
              "R.drawable.ms_graphic_eq", "R.drawable.ms_rule_folder",
              "showMediaTool(", "showWasmTool(", "lifecycle.setEnabled(",
              "lifecycle.uninstall(",
              "RexMeeDialogs.actions(activity, manifest.name,"]:
    assert token in extui, token
for forbidden in ["panel.addView(ui.caption(", "声明能力：", "发布者公钥指纹", "运行状态：",
                  'ui.action("卸载")', 'ui.action("回退上一版', "真实媒体识别由 RexMee"]:
    assert forbidden not in extui, forbidden
assert int(next(line.split("=", 1)[1].strip() for line in gradle.splitlines() if line.strip().startswith("versionCode ="))) >= 177
assert 'versionName = "' in gradle
assert "python3 tests/check-m6-104c-unified-plugin-ui.py" in workflow
assert "REXMEE_CERT_SHA256" in workflow
print("PASS M6-104C: compact Material plugin cards, one import, full-card actions, no redundant paragraphs")

assert "capabilityDispatcher).show(" in manager
