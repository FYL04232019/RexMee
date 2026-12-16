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
assert "class ExtensionPackageStore(" in store and "private val root: File" in store
assert "StandardCopyOption.ATOMIC_MOVE" in store
assert 'ExtensionPackageInspector.inspect' in store
assert "publisherSignatureVerified" in store
assert "approvePublisher" in store
assert "fun rollback(" not in store and "fun uninstall(" in store
assert "fun capabilityIndex()" in store
assert 'Signature.getInstance("SHA256withECDSA")' in inspector
assert '"signatures/package.ecdsa"' in inspector
assert "manifest.publisherKeyId == fingerprint" in inspector
assert "requestUnifiedPluginImport()" in ui and "handleUnifiedPluginImport(data)" in ui
assert "is UnifiedInstallPreview.Extension" in ui and "approvedPublisherChange" in ui
assert "ExtensionPluginManagementPanel(this, extensionPackageStore, pluginManager()," in ui
assert "ui.pluginCard(" in panel and "RexMeeDialogs.actions(activity, manifest.name," in panel
assert "lifecycle.setEnabled(PluginFamily.EXTENSION, manifest.id, !item.enabled)" in panel and "lifecycle.uninstall(PluginFamily.EXTENSION, manifest.id)" in panel
assert "installsDisablesByDefaultEnablesUpgradesRejectsDowngradesAndRemoves" in unit
assert "updatesRequireSameSigningKeyAndVersionMonotonicity" in unit
assert "interruptedStagingDoesNotPromoteUncommittedPlugin" in unit
legacy = (code / "storage/SitePluginStore.kt").read_text()
drive = (code / "storage/DrivePluginStore.kt").read_text()
assert "class SitePluginStore" in legacy and "class DrivePluginStore" in drive
build = (root / "app/build.gradle.kts").read_text()
assert 'applicationId = "com.rexmee.app"' in build

# Real signed archive samples for the private import -> upgrade -> rollback smoke test.
import hashlib
import json
from zipfile import ZipFile
samples = [
    (root / "tests/fixtures/plugins/MediaIntelligenceDemo/1.0.0/MediaIntelligenceDemo.rxp", "1.0.0", 1),
    (root / "app/src/test/resources/extensions/MediaIntelligenceDemo-1.1.0.rxp", "1.1.0", 2),
]
for path, version, capacity in samples:
    assert path.is_file()
    with ZipFile(path) as z:
        names = set(z.namelist())
        assert names == {"manifest.json", "rules/filename.json", "checksums.json",
                         "signatures/publisher.spki", "signatures/package.ecdsa"}
        manifest = json.loads(z.read("manifest.json"))
        assert manifest["id"] == "org.rexmee.demo-media"
        assert manifest["version"] == version
        assert len(manifest["capabilities"]) == capacity
        assert manifest["publisherKeyId"] == hashlib.sha256(
            z.read("signatures/publisher.spki")).hexdigest()
        checksums = json.loads(z.read("checksums.json"))
        for filename, checksum in checksums.items():
            assert hashlib.sha256(z.read(filename)).hexdigest() == checksum
        assert len(z.read("signatures/package.ecdsa")) > 32

print("PASS M6-101B signed extension lifecycle, explicit user import, legacy isolated")

assert "private val dispatcher: HostCapabilityDispatcher" in panel
