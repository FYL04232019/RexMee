#!/usr/bin/env python3
"""Canonical plugin distribution layout and immutable signed sample payloads."""
from hashlib import sha256
from pathlib import Path
from zipfile import ZipFile
import json
import re

root = Path(__file__).resolve().parents[2]
plugins = root / "plugins"
tests = root / "RexMee/tests/fixtures/plugins"
expected = {
    "sites/FilmyHub.rxp": ("filmy-hub", None),
    "sites/HMXZ.rxp": ("hmxz", None),
    "drives/Quark.rxp": (None, None),
    "metadata/TMDB.rxp": ("org.rexmee.tmdb", "1.7.0"),
    "metadata/MediaIntelligence.rxp": ("org.rexmee.media-intelligence", "1.16.0"),
    "metadata/MediaCleanup.rxp": ("org.rexmee.media-cleanup", "1.0.0"),
    "metadata/MediaOrganizer.rxp": ("org.rexmee.media-organizer", "1.19.0"),
    "metadata/OrganizeConflictCheck.rxp": ("org.rexmee.organize-conflict-check", "1.0.0"),
}
actual = {str(f.relative_to(plugins)) for f in plugins.rglob("*.rxp")}
assert actual == set(expected), f"plugin catalog mismatch: {actual ^ set(expected)}"
assert not any(plugins.glob("*.rxp")), "root-level plugins must be categorized"

for path, (plugin_id, version) in expected.items():
    filepath = plugins / path
    assert re.fullmatch(r"[A-Z][A-Za-z0-9]*[.]rxp", filepath.name), filepath
    with ZipFile(filepath) as archive:
        manifest = json.loads(archive.read("manifest.json"))
        if plugin_id is not None:
            assert manifest["id"] == plugin_id, (path, manifest.get("id"))
        if version is not None:
            assert manifest["version"] == version, (path, manifest.get("version"))
        assert not archive.testzip(), f"damaged zip {path}"

# Versioned directories are acceptable for test fixtures, not filenames.
fixtures = {
    "MediaIntelligence/1.0.0/MediaIntelligence.rxp": "org.rexmee.media-intelligence",
    "MediaIntelligenceDemo/1.0.0/MediaIntelligenceDemo.rxp": "org.rexmee.demo-media",
    "WasmDemo/1.0.0/WasmDemo.rxp": "org.rexmee.wasm-demo",
}
for path, plugin_id in fixtures.items():
    file = tests / path
    assert file.is_file(), file
    with ZipFile(file) as archive:
        manifest = json.loads(archive.read("manifest.json"))
        assert manifest["id"] == plugin_id
        assert manifest["version"] == "1.0.0"

# Confirm byte-for-byte continuity with previously released samples and official drive fixture.
lines = (tests / "PUBLISHED-ORIGINAL-SHA256SUMS.txt").read_text().splitlines()
assert {line.split("  ", 1)[1] for line in lines} == {
    "RexMee/tests/fixtures/plugins/WasmDemo/1.0.0/WasmDemo.rxp",
    "RexMee/tests/fixtures/plugins/WasmDemo/1.1.0/WasmDemo.rxp",
    "RexMee/tests/fixtures/plugins/Quark/1.8.0/Quark.rxp",
    "RexMee/tests/fixtures/plugins/Quark/1.9.0/Quark.rxp",
    "RexMee/tests/fixtures/plugins/Quark/1.10.0/Quark.rxp",
    "RexMee/tests/fixtures/plugins/Quark/1.11.0/Quark.rxp",
    "RexMee/tests/fixtures/plugins/Quark/1.12.0/Quark.rxp",
    "RexMee/tests/fixtures/plugins/Quark/1.13.0/Quark.rxp",
    "RexMee/tests/fixtures/plugins/TMDB/1.6.0/TMDB.rxp",
    "RexMee/tests/fixtures/plugins/MediaIntelligence/1.12.0/MediaIntelligence.rxp",
    "RexMee/tests/fixtures/plugins/MediaIntelligence/1.13.0/MediaIntelligence.rxp",
    "RexMee/tests/fixtures/plugins/MediaIntelligence/1.14.0/MediaIntelligence.rxp",
    "RexMee/tests/fixtures/plugins/MediaIntelligence/1.15.0/MediaIntelligence.rxp",
    "RexMee/tests/fixtures/plugins/MediaOrganizer/1.16.0/MediaOrganizer.rxp",
    "RexMee/tests/fixtures/plugins/MediaOrganizer/1.17.0/MediaOrganizer.rxp",
}
with ZipFile(tests / "Quark/1.8.0/Quark.rxp") as z:
    manifest = json.loads(z.read("manifest.json"))
    assert manifest["id"] == "quark" and manifest["version"] == "1.8.0"
with ZipFile(tests / "Quark/1.9.0/Quark.rxp") as z:
    manifest = json.loads(z.read("manifest.json"))
    assert manifest["id"] == "quark" and manifest["version"] == "1.9.0"
with ZipFile(tests / "Quark/1.10.0/Quark.rxp") as z:
    manifest = json.loads(z.read("manifest.json"))
    assert manifest["id"] == "quark" and manifest["version"] == "1.10.0"
with ZipFile(tests / "Quark/1.11.0/Quark.rxp") as z:
    manifest = json.loads(z.read("manifest.json"))
    assert manifest["id"] == "quark" and manifest["version"] == "1.11.0"
with ZipFile(tests / "Quark/1.12.0/Quark.rxp") as z:
    manifest = json.loads(z.read("manifest.json"))
    assert manifest["id"] == "quark" and manifest["version"] == "1.12.0"
    assert "SIDECAR_WRITE" in manifest["capabilities"] and "upload" not in manifest
with ZipFile(tests / "Quark/1.13.0/Quark.rxp") as old, ZipFile(root / "plugins/drives/Quark.rxp") as new:
    previous, current = [json.loads(z.read("manifest.json")) for z in (old,new)]
    assert previous["version"] == "1.13.0" and previous["schemaVersion"] == 13
    assert current.pop("webSession")["version"] == 1
    assert current == dict(previous,version="1.14.0",schemaVersion=14)
for line in lines:
    digest, file = line.split("  ", 1)
    path = root / file
    assert path.is_file(), path
    assert sha256(path.read_bytes()).hexdigest() == digest, file

workflow = (root / ".github/workflows/build.yml").read_text()
assert "dist/*.rxp" not in workflow
assert "Enforce APK-only Release inventory" in workflow
assert "sha256sum -c RexMee/tests/fixtures/plugins/PUBLISHED-ORIGINAL-SHA256SUMS.txt" in workflow
print("PASS: sites/drives/metadata canonical stable names, signed payloads unchanged, APK-only Releases")
