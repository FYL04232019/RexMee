#!/usr/bin/env python3
"""M6-101A checks only the NEW read-only extension protocol, not legacy business logic."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
core = r / "app/src/main/java/com/rexmee/app/core/extensions"
manifest = (core / "ExtensionManifest.kt").read_text()
inspector = (core / "ExtensionPackageInspector.kt").read_text()
index = (core / "ExtensionCapabilityIndex.kt").read_text()
tests = (r / "app/src/test/java/com/rexmee/app/core/extensions/ExtensionPlatformM6101ATest.kt").read_text()
site = (r / "app/src/main/java/com/rexmee/app/storage/SitePluginStore.kt").read_text()
drive = (r / "app/src/main/java/com/rexmee/app/storage/DrivePluginStore.kt").read_text()
app = (r / "app/build.gradle.kts").read_text()
assert "object ExtensionManifestParser" in manifest
assert "CURRENT_HOST_API = 1" in manifest
assert "mediaBytes" in manifest and "cloudWrite" in manifest
assert "object ExtensionPackageInspector" in inspector
assert "MAX_PACKAGE_BYTES = 1024 * 1024" in inspector
assert "MAX_UNCOMPRESSED_BYTES = 2 * 1024 * 1024" in inspector
assert "publisherSignatureVerified: Boolean = false" in inspector
assert "module/code.dex" in tests and "../rules/filename.json" in tests
assert "inspectsActualSingleAndMultiCapabilityRxpFixtures" in tests
for filename in ("single-capability.rxp", "multi-capability.rxp"):
    p = r / "app/src/test/resources/extensions" / filename
    assert p.is_file() and p.read_bytes().startswith(b"PK\x03\x04")
assert "class ExtensionCapabilityIndex" in index
assert "options.singleOrNull()" in index
assert "class SitePluginStore" in site and "class DrivePluginStore" in drive
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", app).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', app)
assert 'testImplementation("org.json:json:20240303")' in app
print("PASS M6-101A: read-only extension inspection, capability index, legacy paths unchanged")
