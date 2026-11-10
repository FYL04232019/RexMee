#!/usr/bin/env python3
"""Smoke release-candidate media rules and an actual OpenSSL-signed .rxp archive."""
from pathlib import Path
import hashlib
import json
import os
import subprocess
import sys
import tempfile
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
from build_media_intelligence import RULES, PLUGIN_ID, build, validate_rules

rules = validate_rules(RULES.read_bytes())
assert len(rules["entries"]) >= 30
by_field = {name: [r for r in rules["entries"] if r["field"] == name]
            for name in ("resolution", "source", "videoCodec", "audio", "spatialAudio", "hdr", "edition", "tag")}
assert all(by_field.values())
assert any(r["value"] == "H.265" and "HEVC" in r["aliases"] for r in by_field["videoCodec"])
assert any("Atmos" in r["aliases"] for r in by_field["spatialAudio"])

with tempfile.TemporaryDirectory() as td:
    td = Path(td)
    key = td / "publisher.pem"
    pub = td / "publisher.pem.pub"
    out = td / "package.rxp"
    subprocess.run(["openssl", "ecparam", "-name", "prime256v1", "-genkey", "-noout", "-out", str(key)], check=True, capture_output=True)
    build(key, "1.0.0", out)
    assert out.stat().st_size < 1024 * 1024
    with ZipFile(out) as z:
        paths = set(z.namelist())
        assert paths == {"manifest.json", "rules/filename.json", "checksums.json",
                         "signatures/publisher.spki", "signatures/package.ecdsa"}
        manifest = json.loads(z.read("manifest.json"))
        assert manifest["id"] == PLUGIN_ID
        assert len(manifest["capabilities"]) == 2
        assert manifest["permissions"] == {"networkDomains": [], "mediaBytes": False, "cloudWrite": False}
        assert z.read("rules/filename.json") == RULES.read_bytes()
        checksums = z.read("checksums.json")
        for path, hexdigest in json.loads(checksums).items():
            assert hashlib.sha256(z.read(path)).hexdigest() == hexdigest
        public = z.read("signatures/publisher.spki")
        assert hashlib.sha256(public).hexdigest() == manifest["publisherKeyId"]
        pub.write_bytes(public)
        sig = td / "signature.ecdsa"
        sig.write_bytes(z.read("signatures/package.ecdsa"))
        signed = td / "checksums.json"
        signed.write_bytes(checksums)
        verify = subprocess.run(["openssl", "dgst", "-sha256", "-verify", str(pub),
                                  "-keyform", "DER", "-signature", str(sig), str(signed)],
                                 capture_output=True, text=True)
        assert verify.returncode == 0 and "Verified OK" in verify.stdout, verify.stderr
        signed.write_bytes(checksums + b"bad")
        reject = subprocess.run(["openssl", "dgst", "-sha256", "-verify", str(pub),
                                 "-keyform", "DER", "-signature", str(sig), str(signed)],
                                capture_output=True, text=True)
        assert reject.returncode != 0
print("PASS media rules: 8 rule groups, stable schema, signed package, checksum and signature verification")
