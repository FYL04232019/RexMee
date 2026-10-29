#!/usr/bin/env python3
"""M6-02A native home UI regression. No unverified file listings or space metrics."""
from pathlib import Path
root=Path(__file__).resolve().parents[1]
ui=(root/'app/src/main/java/com/rexmee/app/ui/MainActivity.kt').read_text()
store=(root/'app/src/main/java/com/rexmee/app/storage/DrivePluginStore.kt').read_text()
core=(root/'app/src/main/java/com/rexmee/app/core/DriveHome.kt').read_text()
assert 'RexMeeDestinations.DRIVES -> showDriveHome()' in ui
assert 'private fun showDriveHome()' in ui
assert 'private fun showAddDriveMenu()' in ui
assert 'private fun showDriveDetail(item: DriveHomeItem)' in ui
assert 'item.recordId?.let { store.remove(it) }' in ui
assert 'item.pluginId?.let { drivePluginStore.setAdded(it, false) }' in ui
assert 'drivePluginStore.addedIds()' in ui
assert 'drivePluginStore.setAdded(spec.id, true)' in ui
assert 'showDrivePluginManager' not in ui
assert 'private fun showDriveActions(item: DriveHomeItem)' in ui
assert 'if (kind == AccountKind.WEB_SOURCE) openBrowser(url)' not in ui
assert '"缩小"' not in ui and '"放大"' not in ui
assert 'builtInZoomControls' not in ui and 'openDriveLogin(' not in ui
assert "尚未接入授权文件接口" in ui
assert '"已连接"' not in ui
assert 'fun addedIds():' in store and 'fun setAdded(' in store
assert 'prefs.edit().putBoolean("added:$id", added).apply()' in store
assert 'it.id in addedIds && it.id !in linked' in core
assert 'versionCode = 43' in (root/'app/build.gradle.kts').read_text()
print('PASS native drive home UI and persistence safeguards')
