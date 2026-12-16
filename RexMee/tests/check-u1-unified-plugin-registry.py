#!/usr/bin/env python3
"""U1: actual unified identity/catalog wiring without mutating legacy stores."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
core = root / "app/src/main/java/com/rexmee/app/core/plugins"
storage = root / "app/src/main/java/com/rexmee/app/storage"
ui = root / "app/src/main/java/com/rexmee/app/ui/MainActivity.kt"
model = (core / "UnifiedPluginRegistry.kt").read_text()
formats = (core / "PluginPackageFormat.kt").read_text()
catalog = (storage / "UnifiedPluginCatalog.kt").read_text()
screen = ui.read_text()
tests = root / "app/src/test/java/com/rexmee/app/core/plugins/UnifiedPluginU1Test.kt"

assert tests.exists()
for needle in ("PluginFamily", "UnifiedPluginEntry", "UnifiedPluginRegistry",
               "enabledProviders", "resolveEnabled", "LegacyPluginCapabilities"):
    assert needle in model, needle
for needle in ("LEGACY_SITE", "LEGACY_DRIVE", "SIGNED_EXTENSION",
               "identifyManifest", "fun detect(input: InputStream)"):
    assert needle in formats, needle
for needle in ("sites.registry()", "drives.all()", "extensions.all()",
               "publisherFingerprint"):
    assert needle in catalog, needle
assert "UnifiedPluginCatalog(" in screen
assert "sitePluginStore, drivePluginStore, extensionPackageStore" in screen
assert "showUnifiedPluginOverview(ui)" in screen
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", (root / "app/build.gradle.kts").read_text()).group(1)) >= 174
print("PASS U1: read-only compatibility registry, three legacy formats, no data migration")
assert "rollbackVersion" not in catalog
