#!/usr/bin/env python3
"""M6-103B: signed TMDB plugin, shared host delegation, and APK-only distribution."""
from pathlib import Path
from zipfile import ZipFile
import hashlib
import json
import subprocess
import tempfile

root = Path(__file__).resolve().parents[2]
app = root / "RexMee/app"
embedded = app / "src/main/assets/extensions/TMDB.rxp"
distributed = root / "plugins/metadata/TMDB.rxp"
fixtures = app / "src/test/resources/extensions"
expected = [
    ("1.0.0", embedded, "90658af4af0f5b4e5fbf6202194e3d71e8560aa023c6107fc116d0bcf1323b8d"),
    ("1.1.0", fixtures / "TMDB-1.1.0.rxp", "ccb03c68020f95a1de11b0ecc69383ead18e000697d82f6188b7287ed251c233"),
]
original_publisher = "ff7ff64f593b3b7bad210422404baaf1a0e4836174a9148f49cecd5a8418964d"
caps = {
    "metadata.catalog.discover": "discover",
    "metadata.movie.search": "searchMovie",
    "metadata.movie.detail": "movieDetail",
    "metadata.movie.titles": "movieTitles",
    "metadata.movie.images": "movieImages",
    "metadata.image.download": "downloadImage",
}
current = ("1.7.0", distributed, "db11a082d82cab57012aba8f304aee5feb7439d7a1c750e81d1af3c5f771685c")
former = ("1.6.0", root/"RexMee/tests/fixtures/plugins/TMDB/1.6.0/TMDB.rxp", "5b1fc987eb22386cb1ce5779ee65d4fdb4bbf35c65a38328361c5db0c4617164")
prior_release = ("1.5.0", root/"RexMee/tests/fixtures/plugins/TMDB/1.5.0/TMDB.rxp", "a78a4206f8b67fcdd03e27ca9f14ca49a841a4b36c7840691283108dad760f36")
last = ("1.4.0", root/"RexMee/tests/fixtures/plugins/TMDB/1.4.0/TMDB.rxp", "876adb6abb98992cd9eb29eb98a59ef57218c6fb7baf1a0cfc6f3cf6db77adb8")
prior = ("1.3.0", root/"RexMee/tests/fixtures/plugins/TMDB/1.3.0/TMDB.rxp", "5f04d0a028d66c7b5e8d5e1952102e4989a8558e7caa816675eca5fc9593bffb")
previous = ("1.2.0", root/"RexMee/tests/fixtures/plugins/TMDB/1.2.0/TMDB.rxp", "3a5224c53c1837ab21471efd47b0d7057058949e8f80523fda2c75a8bafc55fa")
for version, path, digest in [*expected, previous, prior, last, prior_release, former, current]:
    publisher = (original_publisher if version not in (current[0],former[0],last[0],prior_release[0],prior[0],previous[0]) else
                 "7216fd3ed26791933dd9a94436c53739544b4deb0b0cc654e7829510a2487c61")
    data = path.read_bytes()
    assert hashlib.sha256(data).hexdigest() == digest, path
    if version not in (current[0],former[0],last[0],prior_release[0],prior[0],previous[0]):
        assert (fixtures / ("TMDB-" + version + ".rxp")).read_bytes() == data
    with ZipFile(path) as z:
        names = set(z.namelist())
        extra = {"rules/discover/hierarchy.json"} if version in (prior[0],last[0],prior_release[0],former[0],current[0]) else set()
        assert names == extra | {"manifest.json", "rules/tmdb.json", "checksums.json",
                         "signatures/publisher.spki", "signatures/package.ecdsa"}
        assert z.testzip() is None
        manifest = json.loads(z.read("manifest.json"))
        assert manifest["id"] == "org.rexmee.tmdb"
        assert manifest["name"] == "TMDB" and manifest["version"] == version
        assert manifest["publisherKeyId"] == publisher
        assert manifest["runtime"] == {"type": "declarative", "rulesPath": "rules/tmdb.json"}
        assert manifest["permissions"] == {"networkDomains": [], "mediaBytes": False, "cloudWrite": False}
        assert {c["id"]: c["entry"] for c in manifest["capabilities"]} == caps
        assert all(c["version"] == 1 for c in manifest["capabilities"])
        assert json.loads(z.read("rules/tmdb.json")) == {
            "schemaVersion": 1, "provider": "tmdb-v3", "locale": "zh-CN"
        }
        checksums = json.loads(z.read("checksums.json"))
        assert checksums == {x: hashlib.sha256(z.read(x)).hexdigest()
                             for x in {"manifest.json", "rules/tmdb.json"} | extra}
        spki = z.read("signatures/publisher.spki")
        assert hashlib.sha256(spki).hexdigest() == publisher
        with tempfile.TemporaryDirectory() as d:
            base = Path(d)
            (base / "pub.der").write_bytes(spki)
            (base / "checksums.json").write_bytes(z.read("checksums.json"))
            (base / "sig.der").write_bytes(z.read("signatures/package.ecdsa"))
            (base / "pub.pem").write_bytes(subprocess.check_output(
                ["openssl", "pkey", "-pubin", "-inform", "DER", "-in",
                 str(base / "pub.der"), "-outform", "PEM"]))
            subprocess.run(["openssl", "dgst", "-sha256", "-verify",
                str(base / "pub.pem"), "-signature", str(base / "sig.der"),
                str(base / "checksums.json")], check=True, capture_output=True)

source = (app / "src/main/java/com/rexmee/app")
boot = (source / "ui/MainActivity.kt").read_text()
host = (source / "core/MetadataCapabilityHost.kt").read_text()
store = (source / "storage/ExtensionPackageStore.kt").read_text()
policy = (source / "core/extensions/MetadataPluginPolicy.kt").read_text()
manager = (source / "ui/ExtensionPluginManagementPanel.kt").read_text()
assert "bootstrapTmdbPlugin()" in boot
assert 'assets.open("extensions/TMDB.rxp")' in boot
assert "MetadataCapabilityHost.bind(extensionPackageStore, capabilityDispatcher)" in boot
assert 'putBoolean("initialized", true)' in boot
assert "BUNDLED_SHA256" in boot and "metadataSnapshot()" in host
assert "store.metadataSnapshot()" in host
assert "after.packageHash == before.packageHash" in host
assert "fun metadataSnapshot()" in store
assert "MetadataPluginPolicy.parse" in store
assert "rules/tmdb.json" in policy
assert "isTmdb = manifest.id ==" in manager and "R.drawable.ms_image" in manager
assert 'contains("TMDB 插件")' in (source / "ui/DiscoveryPanel.kt").read_text()
assert 'contains("TMDB 插件")' in (source / "ui/TmdbSettingsDialog.kt").read_text()
assert "TMDB_SIGNING_PASSPHRASE" in (root / "tools/build_tmdb_plugin.py").read_text()
assert int(__import__('re').search(r'versionCode = (\d+)', (app / "build.gradle.kts").read_text()).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', (app / "build.gradle.kts").read_text())
print("PASS M6-103B: historical and current signed TMDB plugins, lifecycle, host dispatch and historical metadata routes")

assert "hostDispatcher" in host and "HostPermission.METADATA_HOST_READ" in host
