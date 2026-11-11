#!/usr/bin/env python3
"""M6-104B: drive plugins have real controls, not only a summary count."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
activity = (root / "app/src/main/java/com/rexmee/app/ui/MainActivity.kt").read_text()
store = (root / "app/src/main/java/com/rexmee/app/storage/DrivePluginStore.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

manager = activity.split("private fun showSourcePluginManagement()", 1)[1].split(
    "private fun showUnifiedPluginOverview", 1)[0]
assert manager.index("showSitePluginManager(ui)") < manager.index("showDrivePluginManager(ui)") < manager.index(
    "ExtensionPluginManagementPanel(this, extensionPackageStore, pluginManager()).show(")
assert activity.count("private fun showDrivePluginManager(ui: HubWidgets)") == 1
panel = activity.split("private fun showDrivePluginManager(ui: HubWidgets)", 1)[1].split(
    "private fun showSitePluginManager(ui: HubWidgets)", 1)[0]
for token in [
    'ui.subheading("网盘插件")',
    'drivePluginStore.all().forEach { spec ->',
    'drivePluginStore.isEnabled(spec.id)',
    'drivePluginStore.addedIds()',
    'ui.pluginCard(spec.name, spec.version, enabled,',
    'showDrivePluginActions(spec.id)',
    'com.rexmee.app.R.drawable.ms_cloud',
]:
    assert token in panel, token
menu = activity.split("private fun showDrivePluginActions(id: String)", 1)[1].split(
    "private fun showSitePluginManager(ui: HubWidgets)", 1)[0]
for token in [
    'manager.setEnabled(PluginFamily.DRIVE, id, !enabled)',
    'manager.setDriveHomeAdded(id, !added)',
    'showSourcePluginManagement()',
    'RexMeeDialogs.options(this, spec.name, labels.toTypedArray())',
]:
    assert token in menu, token
assert 'requestUnifiedPluginImport()' in activity
assert 'driveImportFromPluginManager = fromPluginManager' in activity
assert 'if (fromPluginManager) showSourcePluginManagement()' in activity
assert 'else driveImportFromPluginManager = false' in activity
for token in ['fun all(): List<DrivePluginSpec>', 'fun isEnabled(id: String)',
              'fun setEnabled(id: String, enabled: Boolean)', 'fun setAdded(id: String, added: Boolean)']:
    assert token in store
assert "CookieManager.getInstance().removeAllCookies" not in panel
assert "QuarkNativeBrowserPanel" in activity
assert "quarkDesktopOnly = quarkDesktopOnly" in activity
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 175
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert "REXMEE_CERT_SHA256" in workflow
assert "python3 tests/check-m6-104b-drive-plugin-management.py" in workflow
print("PASS M6-104B: drive plugin cards and controls, import return, legacy flows unchanged")
