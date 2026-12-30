#!/usr/bin/env python3
"""M6-105A U2b: exact retired Wasm fixture 1.1.0 and guarded same-version publisher recovery."""
from pathlib import Path
from zipfile import ZipFile
from hashlib import sha256
import json
root = Path(__file__).resolve().parents[2]
store = (root / "RexMee/app/src/main/java/com/rexmee/app/storage/ExtensionPackageStore.kt").read_text()
panel = (root / "RexMee/app/src/main/java/com/rexmee/app/ui/ExtensionPluginManagementPanel.kt").read_text()
main = (root / "RexMee/app/src/main/java/com/rexmee/app/ui/MainActivity.kt").read_text()
test = (root / "RexMee/app/src/test/java/com/rexmee/app/core/extensions/ExtensionPlatformM6101BTest.kt").read_text()
gradle = (root / "RexMee/app/build.gradle.kts").read_text()
pinned = (root / "RexMee/app/src/main/java/com/rexmee/app/storage/OfficialPluginPublisherRecovery.kt").read_text()
archive = root / "RexMee/tests/fixtures/plugins/WasmDemo/1.1.0/WasmDemo.rxp"
digest = sha256(archive.read_bytes()).hexdigest()
assert digest == "c66d674e518dfbf7b9678cd24efebb79bb4612013176e5b46b4b40d9f753e044"
assert digest not in pinned
with ZipFile(archive) as pkg:
    manifest = json.loads(pkg.read("manifest.json"))
    assert manifest["id"] == "org.rexmee.wasm-demo"
    assert manifest["version"] == "1.1.0"
    assert manifest["publisherKeyId"] == sha256(pkg.read("signatures/publisher.spki")).hexdigest()
    assert '"org.rexmee.wasm-demo", "1.1.0"' not in pinned
    assert manifest["publisherKeyId"] not in pinned
    for member, expected in json.loads(pkg.read("checksums.json")).items():
        assert sha256(pkg.read(member)).hexdigest() == expected
for token in [
    "sameVersionPublisherRecovery",
    "publisherChange != null && trustedRecoveryAnchors.any {",
    "approvePublisherChange && trustedRecoveryAnchors.any {",
    "it.previousPublisherFingerprint == null && it.matches(inspected)",
    "if (samePackage) return old",
    "previousFingerprint",
    "state.copy(previous = null"
]:
    assert token in store, token
for token in ["sameVersionRecovery", '"恢复官方身份"', '"确认同版本官方身份恢复"']:
    assert token in main, token
assert "恢复迁移前发行包" not in panel
assert "officialPublisherRecoveryNeedsExactPinnedBytesAndSeparateApproval" in test
assert "val migratedSameVersion" in test
assert "sameVersionRestart.find(pluginId)!!" in test
assert int(next(line.split("=", 1)[1].strip() for line in gradle.splitlines()
                if line.strip().startswith("versionCode ="))) >= 179
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
print("PASS U2b: signed retired Wasm fixture hashes, explicit same-version signer recovery, previous signer rollback guards")
