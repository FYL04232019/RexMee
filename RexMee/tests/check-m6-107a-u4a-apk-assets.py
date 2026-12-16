#!/usr/bin/env python3
"""Verify the final release APK embeds exact catalog-approved archives without altering bytes."""
import json
from hashlib import sha256
from pathlib import Path
from zipfile import ZipFile

root = Path(__file__).resolve().parents[2]
apk = root / "RexMee/app/build/outputs/apk/release/app-release-unsigned.apk"
expected = root / "plugins/catalog-v1.json"
signed_asset = root / "RexMee/app/src/main/assets/plugin_catalog/catalog-v1.json"
assert apk.is_file(), "Release APK has not been assembled"
catalog = json.loads(expected.read_bytes())
with ZipFile(apk) as package:
    all_files = set(package.namelist())
    pinned_path = "assets/plugin_catalog/catalog-v1.json"
    assert pinned_path in all_files
    assert package.read(pinned_path) == expected.read_bytes() == signed_asset.read_bytes()
    for entry in catalog["entries"]:
        path = "assets/" + entry["path"].removeprefix("plugins/")
        if entry["id"] in ("hmxz", "quark", "org.rexmee.media-cleanup"):
            assert path not in all_files, "Online-only plugin embedded"
            continue
        assert path in all_files, "Missing APK-pinned archive: " + path
        actual = package.read(path)
        assert len(actual) == entry["size"], path
        assert sha256(actual).hexdigest() == entry["sha256"], path
        assert actual == (root / entry["path"]).read_bytes(), path
    published = {name for name in all_files
                 if any(name.startswith("assets/" + category + "/")
                        for category in ("sites", "drives", "metadata", "samples"))
                 and name.endswith(".rxp")}
    assert len(published) == len(catalog["entries"]) - 3, published
    assert not any(name.lower().endswith(("/quark.rxp", "/mediacleanup.rxp")) for name in all_files)
    assert "assets/plugins/hmxz.rexplugin" not in all_files
    assert "assets/extensions/TMDB.rxp" in all_files
print("PASS U4a APK: trusted index and five pinned packages present; HMXZ, Quark and Media Cleanup absent")
