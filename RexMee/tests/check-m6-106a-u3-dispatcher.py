#!/usr/bin/env python3
"""U3a: host capability route wiring. Runtime behavior is asserted by JVM tests."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
base = root / "app/src/main/java/com/rexmee/app"
dispatcher = (base / "core/plugins/HostCapabilityDispatcher.kt").read_text()
metadata = (base / "core/MetadataCapabilityHost.kt").read_text()
activity = (base / "ui/MainActivity.kt").read_text()
panel = (base / "ui/ExtensionPluginManagementPanel.kt").read_text()
build = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

for token in (
    "class HostCapabilityDispatcher(", "HostCapabilityPolicy.permission",
    "HostDispatchError.AMBIGUOUS_PROVIDER", "HostDispatchError.PERMISSION_DENIED",
    "HostDispatchError.UNVERIFIED", "HostDispatchError.TIMEOUT",
    "HostDispatchError.INVALID_OUTPUT", "HostDispatchError.STALE",
    "private val pending", "fun authorize(", "fun <T> complete(",
    "fun <T> execute(", "val packageEvidence", "val publisherFingerprint",
    "fun invalidate(", "fun cancel(", "userInitiated",
):
    assert token in dispatcher, token
assert '"cloud.file.write"' not in dispatcher
assert "HostPermission.METADATA_HOST_READ" in metadata
assert "hostDispatcher" in metadata and "gate.executeTypedRead(" in metadata
assert "BuiltinTmdbMetadataProvider" in metadata
for token in (
    "HostCapabilityDispatcher(", "verifiedEvidence = { entry ->",
    "extensionPackageStore.find(entry.legacyId)?.packageHash",
    "MetadataCapabilityHost.bind(extensionPackageStore, capabilityDispatcher)",
    "beginAuthorizedSiteAction(", 'capabilityDispatcher.invalidate("sites:" + id)',
    "HostPermission.SITE_REPLY", "HostPermission.SITE_BROWSE",
    "HostPermission.DRIVE_WEB_LOGIN",
    "ExtensionPluginManagementPanel(this, extensionPackageStore, pluginManager(),",
):
    assert token in activity, token
assert activity.count("sitePluginRuntime.begin(") == 1
assert '"media.stream.inspect" to HostPermission' not in dispatcher
assert "HostPermission.SELECTED_MEDIA_READ" not in activity
for token in (
    "private val dispatcher: HostCapabilityDispatcher",
    "HostPermission.LOCAL_FILENAME_RULES", "HostPermission.ISOLATED_WASM",
    "dispatcher.beginTyped(", "dispatcher.completeTyped(ticket,",
    "dispatcher.cancelTyped(ticket)", "HostCapabilityOutput.I32Result(",
):
    assert token in panel, token
assert "class HostCapabilityDispatcherU3Test" in (
    root / "app/src/test/java/com/rexmee/app/core/plugins/HostCapabilityDispatcherU3Test.kt").read_text()
assert "class HostCapabilityIntegrationU3Test" in (
    root / "app/src/test/java/com/rexmee/app/core/plugins/HostCapabilityIntegrationU3Test.kt").read_text()
assert int(next(line.split("=",1)[1].strip() for line in build.splitlines() if line.strip().startswith("versionCode ="))) >= 180
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', build)
assert "python3 tests/check-m6-106a-u3-dispatcher.py" in workflow
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
print("PASS U3a: route table, explicit provider, permissions, tickets, real adapters, release identity")
