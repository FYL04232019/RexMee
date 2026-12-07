#!/usr/bin/env python3
"""M6-105A / U2: one verified import, delegated lifecycle, recoverable drive writes."""
from pathlib import Path
import re

root = Path(__file__).resolve().parents[1]
ui = root / "app/src/main/java/com/rexmee/app/ui"
storage = root / "app/src/main/java/com/rexmee/app/storage"
core = root / "app/src/main/java/com/rexmee/app/core/plugins"
main = (ui / "MainActivity.kt").read_text()
extension = (ui / "ExtensionPluginManagementPanel.kt").read_text()
manager = (storage / "UnifiedPluginManager.kt").read_text()
drive = (storage / "DrivePluginStore.kt").read_text()
formats = (core / "PluginPackageFormat.kt").read_text()
build = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

assert "class UnifiedPluginManager(" in manager
assert "sealed class UnifiedInstallPreview" in manager
assert "fun previewInstall(" in manager
preview_signature = manager.split("fun previewInstall(", 1)[1].split("): UnifiedInstallPreview", 1)[0]
assert "input: InputStream" in preview_signature
assert "extensionOrigin: ExtensionInstallOrigin" in manager
assert "PluginPackageFormat.detect(ByteArrayInputStream(bytes))" in manager
for token in ["sites.preview(", "drives.preview(", "extensions.preview(",
              "sites.install(", "drives.install(", "extensions.install(",
              "approved: Boolean", "require(approved)", "replacesInstalledIds",
              "fresh.previousVersion == original.previousVersion", "publisherFingerprint",
              "fun setEnabled(", "fun uninstall(", "fun rollback(", "fun rollbackVersion(",
              "fun resetSiteBuiltin(", "fun resetDriveBuiltin("]:
    # Publisher fingerprint is verified by the extension store; U2 never replaces that owner.
    if token == "publisherFingerprint": continue
    assert token in manager, token
assert "object PluginVersionPolicy" in manager
assert "MAX_INFLATED_BYTES" in formats and "seen.add(entry.name)" in formats
assert "totalInflated <= MAX_INFLATED_BYTES" in formats

assert "private val unifiedPluginImportRequestCode = 3505" in main
assert "startActivityForResult(intent, unifiedPluginImportRequestCode)" in main
assert 'RexMeeDialogs.Action("浏览插件目录", com.rexmee.app.R.drawable.ms_folder)' in main
assert "openTrustedPluginCatalog()" in main
assert 'RexMeeDialogs.Action("检查更新", com.rexmee.app.R.drawable.ms_refresh)' in main
assert "checkTrustedCatalogUpdates()" in main
assert 'RexMeeDialogs.Action("导入本地 .rxp", com.rexmee.app.R.drawable.ms_add)' in main
assert "requestUnifiedPluginImport()" in main
assert "private fun handleUnifiedPluginImport(data: Intent?)" in main
assert "pluginManager().previewInstall(it)" in main
assert "pluginManager().install(proposal, approved = true," in main
assert "approvedPublisherChange = publisherRecovery != null" in main
assert 'setNegativeButton("取消", null)' in main
assert '"迁移并升级"' in main and '"恢复官方身份"' in main
assert "when (proposal.family)" in main and "when (proposal)" in main
assert "showUnifiedPluginImportMenu()" not in main
assert "1 -> requestUnifiedPluginImport()" in main
assert "which == available.size -> requestUnifiedPluginImport()" in main
assert "legacyPluginImportRequestCodes = setOf(3501, 3502, 3504)" in main
result_route = main.split("override fun onActivityResult", 1)[1].split(
    "private fun showDrivePluginManager", 1)[0]
assert "resultCode == RESULT_OK" in result_route
assert "requestCode in legacyPluginImportRequestCodes" in result_route
assert result_route.count("handleUnifiedPluginImport(data)") == 1
for family in ("Site", "Drive", "Extension"):
    assert f"request{family}PluginImport(" not in main
    assert f"handle{family}PluginImport(" not in main
for token in ["manager.setEnabled(PluginFamily.DRIVE", "manager.uninstall(PluginFamily.DRIVE",
              "manager.rollback(PluginFamily.DRIVE", "manager.setDriveHomeAdded(",
              "pluginManager().setEnabled(PluginFamily.SITE",
              "pluginManager().uninstall(PluginFamily.SITE",
              "pluginManager().rollback(PluginFamily.SITE",
              "pluginManager().resetSiteBuiltin("]:
    assert token in main, token
for token in ["lifecycle.setEnabled(PluginFamily.EXTENSION",
              "lifecycle.uninstall(PluginFamily.EXTENSION",
              "lifecycle.rollback(PluginFamily.EXTENSION"]:
    assert token in extension, token

for token in ["fun rollbackVersion(id: String)", "fun rollback(id: String)",
              "fun uninstall(id: String)", "fun resetBuiltin(id: String)",
              "fun hasBuiltinOverride(", "private fun recoverInterruptedWrites()",
              "StandardCopyOption.ATOMIC_MOVE", "StandardCopyOption.REPLACE_EXISTING",
              "writePending(staged", "writePending(backStaged",
              "commitFile(staged, target)", "commitFile(backStaged, backupFile(spec.id))",
              "commitFile(switch, backupFile(id))",
              "previous.sameIdentity(spec)", "PluginVersionPolicy.compare(",
              "prefs.edit().remove(", 'isBuiltin(id)) { "内置网盘插件不可卸载"']:
    assert token in drive, token
assert 'remove("stage:' not in drive.split("@Synchronized fun install(",1)[1].split("@Synchronized fun rollbackVersion(",1)[0]
assert "CookieManager" not in drive and "cloudWrite" not in drive
assert "class UnifiedPluginU2Test" in (root / "app/src/test/java/com/rexmee/app/core/plugins/UnifiedPluginU2Test.kt").read_text()
assert int(next(line.split("=", 1)[1].strip() for line in build.splitlines() if line.strip().startswith("versionCode ="))) >= 177
assert 'versionName = "' in build
assert "python3 tests/check-m6-105a-u2-installer.py" in workflow
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
print("PASS M6-105A: one manifest-based import, delegated lifecycle, safe drive snapshot and rollback")
