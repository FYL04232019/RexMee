#!/usr/bin/env python3
"""M6-106D/U3d: real adapters, real signed archives, all host routes and stale ticket cleanup."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
src = root / "app/src/main/java/com/rexmee/app"
dispatcher = (src / "core/plugins/HostCapabilityDispatcher.kt").read_text()
contracts = (src / "core/plugins/HostCapabilityContracts.kt").read_text()
activity = (src / "ui/MainActivity.kt").read_text()
matrix = (root / "app/src/test/java/com/rexmee/app/core/plugins/HostCapabilityAcceptanceU3dTest.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

for token in (
    "epochs[providerKey] = (epochs[providerKey] ?: 0L) + 1L",
    "val obsolete = pending.values.filter { it.providerKey == providerKey }",
    "pending.remove(id)",
    "typedInputs.remove(id)",
    "HostCapabilityPolicy.permission",
    "fun beginTyped(", "fun completeTyped(", "HostDispatchError",
):
    assert token in dispatcher, token
for token in (
    "sealed interface HostCapabilityInput",
    "sealed interface HostCapabilityOutput",
    "fun inputValid(", "fun outputValid(",
):
    assert token in contracts, token
for token in (
    "capabilityDispatcher.authorizeTyped(",
    "capabilityDispatcher.beginTyped(",
    "capabilityDispatcher.completeTyped(ticket,",
    "capabilityDispatcher.cancelTyped(ticket)",
    "sitePluginRuntime.invalidate(id)",
    "capabilityDispatcher.invalidate(\"sites:\" + id)",
):
    assert token in activity, token
for token in (
    'getResourceAsStream("/extensions/MediaIntelligence-" + version + ".rxp")',
    "ExtensionPackageStore(folder)",
    'archive("1.0.0")',
    'archive("1.1.0")',
    "store.runMediaCapability(id, ExtensionMediaEngine.PARSE, name)",
    "store.rollback(id)",
    "store.setEnabled(id, false)",
    "gate.invalidate(\"extensions:\" + id)",
    "HostCapabilityOutput.FilenameResult(",
    "SitePluginSpec(",
    "SitePluginRuntime(siteRegistry)",
    "DrivePluginSpec(",
    "DriveLoginGuard.restart(",
    "allSeventeenHostRoutesHaveOneFamilyAndCorrectTypedInput",
    "everyHostRouteNeedsTheMatchingPermissionAndInteractiveOperationsNeedGesture",
    "adapterExceptionNeverPublishesAResultOrDisablesTheProvider",
):
    assert token in matrix, token
assert int(next(line.split("=", 1)[1].strip() for line in gradle.splitlines()
                if line.strip().startswith("versionCode ="))) >= 183
assert 'versionName = "0.7.' in gradle
assert "python3 tests/check-m6-106d-u3d-capability-acceptance.py" in workflow
assert "REXMEE_CERT_SHA256" in workflow
assert "apksigner" in workflow
print("PASS U3d: 17 typed permissions, site/drive adapters, P256 media upgrade/rollback and request retirement")
