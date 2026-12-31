#!/usr/bin/env python3
"""U2a/U5a: exact signed official publisher recovery identity and rollback guard."""
from hashlib import sha256
from pathlib import Path
from zipfile import ZipFile
import json
import re

root = Path(__file__).resolve().parents[2]
kotlin = (root / "RexMee/app/src/main/java/com/rexmee/app/storage/OfficialPluginPublisherRecovery.kt").read_text()
store = (root / "RexMee/app/src/main/java/com/rexmee/app/storage/ExtensionPackageStore.kt").read_text()
manager = (root / "RexMee/app/src/main/java/com/rexmee/app/storage/UnifiedPluginManager.kt").read_text()
ui = (root / "RexMee/app/src/main/java/com/rexmee/app/ui/MainActivity.kt").read_text()
tests = (root / "RexMee/app/src/test/java/com/rexmee/app/core/extensions/ExtensionPlatformM6101BTest.kt").read_text()

paths = {
    "plugins/metadata/TMDB.rxp",
    "plugins/metadata/MediaIntelligence.rxp",
}
catalog = json.loads((root / "plugins/catalog-v1.json").read_text())
expected = {
    (entry["id"], entry["version"], entry["publisherFingerprint"],
     sha256((root / entry["path"]).read_bytes()).hexdigest())
    for entry in catalog["entries"] if entry["path"] in paths
}
assert len(expected) == len(paths)
assert all(publisher is not None and len(publisher) == 64
           for _, _, publisher, _ in expected)
previous_publishers = {}
for name in ("TMDB", "MediaIntelligence"):
    old = root / f"RexMee/app/src/test/resources/extensions/{name}-1.1.0.rxp"
    with ZipFile(old) as archive:
        manifest = json.loads(archive.read("manifest.json"))
    previous = manifest["publisherKeyId"]
    previous_publishers[manifest["id"]] = previous
    expected.add((manifest["id"], manifest["version"], previous, sha256(old.read_bytes()).hexdigest()))
media_id = "org.rexmee.media-intelligence"
previous_media_versions = ("1.2.0", "1.3.0", "1.4.0", "1.5.0", "1.6.0", "1.7.0", "1.8.0", "1.9.0", "1.10.0", "1.11.0", "1.12.0", "1.13.0", "1.14.0", "1.15.0")
for version in previous_media_versions:
    prior_media = root / f"RexMee/tests/fixtures/plugins/MediaIntelligence/{version}/MediaIntelligence.rxp"
    with ZipFile(prior_media) as archive:
        prior_manifest = json.loads(archive.read("manifest.json"))
    assert (prior_manifest["id"], prior_manifest["version"]) == (media_id, version)
    expected.add((media_id, version, prior_manifest["publisherKeyId"],
                  sha256(prior_media.read_bytes()).hexdigest()))
for version in ("1.2.0","1.3.0","1.4.0","1.5.0","1.6.0"):
    past_tmdb = root / f"RexMee/tests/fixtures/plugins/TMDB/{version}/TMDB.rxp"
    with ZipFile(past_tmdb) as archive:
        prior = json.loads(archive.read("manifest.json"))
    assert (prior["id"],prior["version"]) == ("org.rexmee.tmdb",version)
    expected.add((prior["id"],prior["version"],prior["publisherKeyId"],sha256(past_tmdb.read_bytes()).hexdigest()))
anchors = re.findall(
    r'TrustedPublisherRecoveryAnchor\(\s*"([^"]+)",\s*"([0-9.]+)",'
    r'\s*"([a-f0-9]{64})",\s*"([a-f0-9]{64})"'
    r'(?:,\s*previousPublisherFingerprint\s*=\s*"([a-f0-9]{64})")?\s*\)', kotlin)
actual = {entry[:4] for entry in anchors}
assert len(anchors) == len(expected) and actual == expected, (actual - expected, expected - actual)
assert {(plugin_id, version, prior) for plugin_id, version, _, _, prior in anchors if prior} == {
    (entry["id"], entry["version"], previous_publishers[entry["id"]])
    for entry in catalog["entries"] if entry["id"] in previous_publishers
} | {("org.rexmee.tmdb",v,previous_publishers["org.rexmee.tmdb"]) for v in ("1.2.0","1.3.0","1.4.0","1.5.0","1.6.0")} | {(media_id, version, previous_publishers[media_id]) for version in previous_media_versions}
assert "inspected.publisherSignatureVerified" in kotlin
for token in ("inspected.manifest.id == id",
              "inspected.manifest.version == version",
              "inspected.publisherFingerprint == publisherFingerprint",
              "inspected.packageSha256 == packageSha256"):
    assert token in kotlin, token

# The signed, immutable recovery anchor must match before publisher rebinding.
# Ordinary installation approval is NOT publisher-change approval.
for token in [
    "it.previousPublisherFingerprint == installedFingerprint",
    "require(approvePublisherChange && authorizedPublisherTransition(inspected, old.publisherFingerprint))",
    "return crossSigned || trustedRecoveryAnchors.any {",
    "preview.publisherChange == change",
    "previousFingerprint",
    "state.copy(previous = null",
    "objectFile(id, prior).delete()",
]:
    assert token in store, token
assert "approvedPublisherChange: Boolean = false" in manager
assert "approvedPublisherChange = publisherRecovery != null" in ui
assert '"迁移并升级"' in ui
for case in ("officialPublisherRecoveryNeedsExactPinnedBytesAndSeparateApproval",
             'approvedAnchor.copy(id = "org.rexmee.other-plugin")',
             'approvedAnchor.copy(version = "1.2.0")',
             'approvedAnchor.copy(publisherFingerprint = "0".repeat(64))',
             'approvedAnchor.copy(packageSha256 = "0".repeat(64))'):
    assert case in tests, case
print("PASS U2a/U5a: official publisher identity tuples, separate consent and rollback guards")
