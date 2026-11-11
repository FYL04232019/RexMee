#!/usr/bin/env python3
"""Sign a future TMDB.rxp using the SAME encrypted private publisher key.

Requirements: pip install cryptography
Usage:
  export TMDB_SIGNING_PASSPHRASE='<stored offline password>'
  python tools/build_tmdb_plugin.py --key /secure/TMDB-Publisher-Key.encrypted.pem \\
      --version 1.2.0 --out plugins/metadata/TMDB.rxp

The private key and password must never be stored in Git or CI logs.
Do not re-sign an already published version: ECDSA signatures vary and the
extension store accepts only increasing versions under one publisher key.
"""
import argparse
import hashlib
import json
import os
import re
import sys
import zipfile
from pathlib import Path
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives import hashes, serialization

FINGERPRINT = "ff7ff64f593b3b7bad210422404baaf1a0e4836174a9148f49cecd5a8418964d"
CAPABILITIES = {
    "metadata.catalog.discover": "discover",
    "metadata.movie.search": "searchMovie",
    "metadata.movie.detail": "movieDetail",
    "metadata.movie.titles": "movieTitles",
    "metadata.movie.images": "movieImages",
    "metadata.image.download": "downloadImage",
}

def canonical(value):
    return json.dumps(value, sort_keys=True, separators=(",", ":"),
                      ensure_ascii=False).encode("utf-8")

def sha(data):
    return hashlib.sha256(data).hexdigest()

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--key", type=Path, required=True)
    ap.add_argument("--version", required=True)
    ap.add_argument("--out", type=Path, required=True)
    args = ap.parse_args()
    if not re.fullmatch(r"[0-9]{1,4}[.][0-9]{1,4}[.][0-9]{1,4}", args.version):
        ap.error("Invalid semantic version")
    password = os.getenv("TMDB_SIGNING_PASSPHRASE", "")
    if not password:
        ap.error("Missing TMDB_SIGNING_PASSPHRASE environment variable")
    key = serialization.load_pem_private_key(args.key.read_bytes(),
                                              password=password.encode())
    if not isinstance(key, ec.EllipticCurvePrivateKey) or not isinstance(key.curve, ec.SECP256R1):
        ap.error("Publisher key must be P-256")
    spki = key.public_key().public_bytes(serialization.Encoding.DER,
        serialization.PublicFormat.SubjectPublicKeyInfo)
    if sha(spki) != FINGERPRINT:
        ap.error("Publisher key fingerprint mismatch; refusing key rotation")
    manifest = {
        "packageType": "rexmee.extension", "formatVersion": 1,
        "id": "org.rexmee.tmdb", "name": "TMDB", "version": args.version,
        "publisherKeyId": FINGERPRINT, "hostApi": {"min": 1, "max": 1},
        "runtime": {"type": "declarative", "rulesPath": "rules/tmdb.json"},
        "capabilities": [{"id": cid, "version": 1, "entry": entry}
                         for cid, entry in CAPABILITIES.items()],
        "permissions": {"networkDomains": [], "mediaBytes": False, "cloudWrite": False}
    }
    rules = {"schemaVersion": 1, "provider": "tmdb-v3", "locale": "zh-CN"}
    files = {"manifest.json": canonical(manifest),
             "rules/tmdb.json": canonical(rules)}
    checksums = canonical({name: sha(contents) for name, contents in files.items()})
    signature = key.sign(checksums, ec.ECDSA(hashes.SHA256()))
    args.out.parent.mkdir(parents=True, exist_ok=True)
    if args.out.exists():
        with zipfile.ZipFile(args.out) as old:
            oldver = json.loads(old.read("manifest.json"))["version"]
            if tuple(map(int, args.version.split("."))) <= tuple(map(int, oldver.split("."))):
                ap.error("Refusing overwrite of same or older published version")
    with zipfile.ZipFile(args.out, "w", compression=zipfile.ZIP_DEFLATED) as z:
        for name, contents in files.items():
            z.writestr(name, contents)
        z.writestr("checksums.json", checksums)
        z.writestr("signatures/publisher.spki", spki)
        z.writestr("signatures/package.ecdsa", signature)
    print(f"PASS TMDB {args.version} publisher {FINGERPRINT} sha256 {sha(args.out.read_bytes())}")

if __name__ == "__main__":
    main()
