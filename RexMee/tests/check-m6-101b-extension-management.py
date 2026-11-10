#!/usr/bin/env python3
"""M6-101B signed declarative extension storage + UI, without mutating legacy flows."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
code = root / "app/src/main/java/com/rexmee/app"
store = (code / "storage/ExtensionPackageStore.kt").read_text()
inspector = (code / "core/extensions/ExtensionPackageInspector.kt").read_text()
ui = (code / "ui/MainActivity.kt").read_text()
panel = (code / "ui/ExtensionPluginManagementPanel.kt").read_text()
unit = (root / "app/src/test/java/com/rexmee/app/core/extensions/ExtensionPlatformM6101BTest.kt").read_text()
assert "class ExtensionPackageStore(private val root: File)" in store
assert "StandardCopyOption.ATOMIC_MOVE" in store
assert 'ExtensionPackageInspector.inspect' in store
assert "publisherSignatureVerified" in store
assert "approvePublisher" in store
assert "fun rollback(" in store and "fun uninstall(" in store
assert "fun capabilityIndex()" in store
assert 'Signature.getInstance("SHA256withECDSA")' in inspector
assert '"signatures/package.ecdsa"' in inspector
assert "manifest.publisherKeyId == fingerprint" in inspector
assert "extensionPluginImportRequestCode = 3504" in ui
assert "requestExtensionPluginImport()" in ui and "handleExtensionPluginImport(data)" in ui
assert "ExtensionPluginManagementPanel(this, extensionPackageStore).show(" in ui
assert "运行状态：仅注册能力，尚未开放执行" in panel
assert "installsDisablesByDefaultEnablesUpgradesRollsBackAndRemoves" in unit
assert "updatesRequireSameSigningKeyAndVersionMonotonicity" in unit
assert "interruptedStagingDoesNotPromoteUncommittedPlugin" in unit
legacy = (code / "storage/SitePluginStore.kt").read_text()
drive = (code / "storage/DrivePluginStore.kt").read_text()
assert "class SitePluginStore" in legacy and "class DrivePluginStore" in drive
build = (root / "app/build.gradle.kts").read_text()
assert 'applicationId = "com.rexmee.app"' in build
print("PASS M6-101B signed extension lifecycle, explicit user import, legacy isolated")
