#!/usr/bin/env python3
"""U4a catalog: immutable verified asset, private signed APK trust and safe installer glue."""
from pathlib import Path
from zipfile import ZipFile
from hashlib import sha256
import json
import re

root = Path(__file__).resolve().parents[2]
repo = root / "plugins/catalog-v1.json"
asset = root / "RexMee/app/src/main/assets/plugin_catalog/catalog-v1.json"
fixture = root / "RexMee/app/src/test/resources/plugin_catalog/catalog-v1.json"
code = (root / "RexMee/app/src/main/java/com/rexmee/app/core/plugins/TrustedPluginCatalog.kt").read_text()
transport = (root / "RexMee/app/src/main/java/com/rexmee/app/core/plugins/GithubCatalogContentsTransport.kt").read_text()
ui = (root / "RexMee/app/src/main/java/com/rexmee/app/ui/MainActivity.kt").read_text()
tests = (root / "RexMee/app/src/test/java/com/rexmee/app/core/plugins/TrustedPluginCatalogU4aTest.kt").read_text()
version = (root / "RexMee/app/build.gradle.kts").read_text()
workflow = (root / ".github/workflows/build.yml").read_text()

assert repo.read_bytes() == asset.read_bytes() == fixture.read_bytes()
catalog = json.loads(repo.read_bytes())
assert catalog["schemaVersion"] == 1
assert catalog["origin"] == "FYL04232019/RexMee"
assert len(catalog["entries"]) == 8
# The shipped Filmy-Hub archive can merge an older installed plugin. Both
# confirmation paths must disclose the actual installed IDs before committing.
with ZipFile(root / "plugins/sites/FilmyHub.rxp") as package:
    assert "filmy-hub-catalog" in json.loads(package.read("manifest.json"))["replacesPluginIds"]
migration_details = ui.split("private fun StringBuilder.appendSitePluginReplacements(", 1)[1].split(
    "private fun showTrustedCatalogInstallConfirmation(", 1)[0]
assert "preview?.replacesInstalledIds" in migration_details
assert "合并旧插件：" in migration_details
for method, next_method in [
    ("showTrustedCatalogInstallConfirmation(", "requestUnifiedPluginImport("),
    ("handleUnifiedPluginImport(", "driveHomeItems("),
]:
    confirmation = ui.split("private fun " + method, 1)[1].split("private fun " + next_method, 1)[0]
    assert confirmation.index("appendSitePluginReplacements(proposal)") < confirmation.index(".setPositiveButton(")

ids, paths = set(), set()
for item in catalog["entries"]:
    identity = (item["family"], item["id"])
    assert identity not in ids
    ids.add(identity)
    assert item["path"] not in paths
    paths.add(item["path"])
    assert re.fullmatch(r"plugins/(sites|drives|metadata|samples)/[A-Z][A-Za-z0-9]*[.]rxp",
                        item["path"])
    payload = (root / item["path"]).read_bytes()
    assert item["size"] == len(payload)
    assert item["sha256"] == sha256(payload).hexdigest()
    with ZipFile(root / item["path"]) as zipped:
        manifest = json.loads(zipped.read("manifest.json"))
        assert manifest["id"] == item["id"]
        assert manifest["name"] == item["name"]
        assert manifest["version"] == item["version"]
    if item["family"] == "extension":
        assert item["publisherFingerprint"] == manifest["publisherKeyId"]
    else:
        assert item["publisherFingerprint"] is None
    assert item["hostApi"] == {"min": 1, "max": 1}
assert ids == {
    ("site", "filmy-hub"),
    ("site", "hmxz"),
    ("drive", "quark"),
    ("extension", "org.rexmee.tmdb"),
    ("extension", "org.rexmee.media-intelligence"),
    ("extension", "org.rexmee.organize-conflict-check"),
    ("extension", "org.rexmee.media-cleanup"),
    ("extension", "org.rexmee.media-organizer"),
}
for token in (
    'const val SNAPSHOT_COMMIT = "6e92f899e12eab8c0c71f68990818ce1722151a0"',
    'const val ORIGIN = "FYL04232019/RexMee"',
    "catalog.find(item.family, item.id) == item",
    "item.size && bytes.isNotEmpty()",
    "sha == item.sha256",
    "inspected.publisherSignatureVerified",
    "inspected.publisherFingerprint == item.publisherFingerprint",
    "item.capabilities.toSet()",
    "CatalogPackageTransport",
    "PluginVersionPolicy.compare",
):
    assert token in code, token
for token in ("instanceFollowRedirects = false", "connectTimeout = 12_000",
              "readTimeout = 20_000", "HttpURLConnection.HTTP_OK",
              'url == this.url(path)', 'RAW_MEDIA_TYPE = "application/vnd.github.raw+json"'):
    assert token in transport, token
assert "GithubCatalogContentsTransport(" in code
for token in (
    'RexMeeDialogs.Action("官方目录")',
    'RexMeeDialogs.Action("检查更新")',
    'RexMeeDialogs.Action("导入插件")',
    "private fun showTrustedPluginCatalog()",
    "TrustedPluginCatalog.parse(input.readBytes())",
    "TrustedCatalogInstaller(catalog)",
    "assets.open(assetPath).use { input ->",
    "TrustedCatalogInstaller(catalog).acquire(item, embeddedBytes = {",
    "catalogDownloadInProgress",
    "setNegativeButton(\"取消\", null)",
    "pluginManager().install(",
    "approvedPublisherChange = recovery != null",
    "showTrustedPluginCatalog()",
):
    assert token in ui, token
for method in (
    "approvedEntriesHaveExactIdentityAndImmutableSourceUrls",
    "alteredCatalogOriginFilesCapsSignersAndDuplicateKeysNeverBecomeTrusted",
    "fullVerifiedSignedPackageUpgradesViaOriginalStoreAndRollsBack",
    "corruptOrAlternateDownloadsFailBeforeInstallerPreviewOrStorageMutation",
    "offlineAndUnexpectedPackageFailureCannotChangeActiveSignedPlugin",
):
    assert method in tests, method
assert 'addGeneratedSourceDirectory(prepareCatalogAssets' in version
assert 'exclude("drives/Quark.rxp")' in version
assert int(next(line.split("=",1)[1].strip() for line in version.splitlines() if line.strip().startswith("versionCode ="))) >= 184
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', version)
assert "python3 tests/build-u4a-catalog.py --verify" in workflow
assert "python3 tests/check-m6-107a-u4a-catalog.py" in workflow
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
assert "Enforce APK-only Release inventory" in workflow
print("PASS U4a: 8 exact archives, app-pinned catalog, immutable download, original installer, APK-only")
