#!/usr/bin/env python3
"""U2a: pin current official archives and keep publisher recovery an explicit exception."""
from hashlib import sha256
from pathlib import Path
import re

root = Path(__file__).resolve().parents[2]
kotlin = (root / "RexMee/app/src/main/java/com/rexmee/app/storage/OfficialPluginPublisherRecovery.kt").read_text()
store = (root / "RexMee/app/src/main/java/com/rexmee/app/storage/ExtensionPackageStore.kt").read_text()
manager = (root / "RexMee/app/src/main/java/com/rexmee/app/storage/UnifiedPluginManager.kt").read_text()
ui = (root / "RexMee/app/src/main/java/com/rexmee/app/ui/MainActivity.kt").read_text()
tests = (root / "RexMee/app/src/test/java/com/rexmee/app/core/extensions/ExtensionPlatformM6101BTest.kt").read_text()

paths = [
    "plugins/metadata/TMDB.rxp",
    "plugins/samples/MediaIntelligence.rxp",
    "plugins/samples/MediaIntelligenceDemo.rxp",
    "plugins/samples/StreamIntelligence.rxp",
    "plugins/samples/WasmDemo.rxp",
]
expected = {sha256((root / path).read_bytes()).hexdigest() for path in paths}
actual = set(re.findall(r'"([a-f0-9]{64})"', kotlin))
assert actual == expected, (actual - expected, expected - actual)

# Full package hash is checked independently of the verified package signature;
# neither comes from user-editable manifest metadata.
for token in [
    "inspected.packageSha256 in trustedRecoveryPackageHashes",
    "require(approvePublisherChange && inspected.packageSha256 in trustedRecoveryPackageHashes)",
    "preview.publisherChange == change",
    "previousFingerprint",
    "verified(id, previous, priorFingerprint)",
    "state.fingerprint.takeIf { it != priorFingerprint }",
]:
    assert token in store, token
assert "approvedPublisherChange: Boolean = false" in manager
assert "approvedPublisherChange = publisherRecovery != null" in ui
assert '"迁移并升级"' in ui
assert "officialPublisherRecoveryNeedsExactPinnedBytesAndSeparateApproval" in tests
print("PASS U2a: official archive hashes, separate publisher consent, legacy state and rollback guards")
