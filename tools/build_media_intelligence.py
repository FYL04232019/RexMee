#!/usr/bin/env python3
"""Package the versioned, declarative RexMee media rules with an external P-256 key.

The private key MUST be managed outside Git. This tool does not create or retain
publisher credentials. Signing an APK uses a separate certificate/identity.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parents[1]
RULES = ROOT / "plugins/media-intelligence/rules/filename.json"
PLUGIN_ID = "org.rexmee.media-rules"


def run(cmd, data=None):
    proc = subprocess.run(cmd, input=data, capture_output=True, check=False)
    if proc.returncode:
        raise RuntimeError("OpenSSL operation failed (publisher key invalid or signing failed)")
    return proc.stdout


def validate_rules(raw):
    obj = json.loads(raw)
    if set(obj) != {"schemaVersion", "entries", "naming"} or obj["schemaVersion"] != 1:
        raise ValueError("unsupported media rule schema")
    entries = obj["entries"]
    if not isinstance(entries, list) or not 1 <= len(entries) <= 128:
        raise ValueError("rule count out of bounds")
    fields = {"resolution", "source", "videoCodec", "audio", "spatialAudio", "hdr", "edition", "releaseGroup", "tag"}
    aliases = set()
    for rule in entries:
        if set(rule) != {"field", "value", "aliases"} or rule["field"] not in fields:
            raise ValueError("unknown rule fields")
        value = rule["value"]
        if not isinstance(value, str) or not 1 <= len(value) <= 48 or any(ch in value for ch in ('/', chr(92), chr(10), chr(13), '<', '>', ':', chr(34), '|', '?', '*')):
            raise ValueError("invalid canonical value")
        terms = rule["aliases"]
        if not isinstance(terms, list) or not 1 <= len(terms) <= 12:
            raise ValueError("invalid alias count")
        for term in terms:
            if (not isinstance(term, str) or not 2 <= len(term) <= 48 or
                not term[0].isalnum() or not term[-1].isalnum() or any(ch in term for ch in "/\\\n\r")):
                raise ValueError("invalid alias")
            norm = term.casefold()
            if norm in aliases:
                raise ValueError("duplicate alias: " + term)
            aliases.add(norm)
    if sum(len(e["aliases"]) for e in entries) > 512:
        raise ValueError("too many aliases")
    if obj["naming"] != {"separator": ".", "normalizeKnown": True}:
        raise ValueError("unsupported naming config")
    return obj


def build(key_file, version, output):
    if not re.fullmatch(r"[0-9]{1,4}\.[0-9]{1,4}\.[0-9]{1,4}", version):
        raise ValueError("invalid semantic version")
    if not key_file.is_file() or key_file.is_relative_to(ROOT):
        raise ValueError("private key missing or stored under source tree")
    rules_bytes = RULES.read_bytes()
    validate_rules(rules_bytes)
    spki = run(["openssl", "pkey", "-in", str(key_file), "-pubout", "-outform", "DER"])
    # P-256 is the only signature curve supported by current Android 26+ host.
    detail = run(["openssl", "pkey", "-in", str(key_file), "-text", "-noout"])
    if b"prime256v1" not in detail and b"secp256r1" not in detail:
        raise ValueError("publisher key must be P-256")
    manifest = {
        "packageType": "rexmee.extension", "formatVersion": 1,
        "id": PLUGIN_ID, "name": "Media Intelligence Rules", "version": version,
        "hostApi": {"min": 1, "max": 1},
        "publisherKeyId": hashlib.sha256(spki).hexdigest(),
        "runtime": {"type": "declarative", "rulesPath": "rules/filename.json"},
        "capabilities": [
            {"id": "media.filename.parse", "version": 1, "entry": "parseFilename"},
            {"id": "media.naming.suggest", "version": 1, "entry": "suggestName"}
        ],
        "permissions": {"networkDomains": [], "mediaBytes": False, "cloudWrite": False}
    }
    encode = lambda x: (json.dumps(x, ensure_ascii=False, sort_keys=True, separators=(",", ":")) + "\n").encode("utf-8")
    payload = {"manifest.json": encode(manifest), "rules/filename.json": rules_bytes}
    checksums = encode({path: hashlib.sha256(data).hexdigest() for path, data in payload.items()})
    signature = run(["openssl", "dgst", "-sha256", "-sign", str(key_file)], checksums)
    entries = {**payload, "checksums.json": checksums,
               "signatures/publisher.spki": spki, "signatures/package.ecdsa": signature}
    output.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(output, "w", compression=ZIP_DEFLATED) as archive:
        for path, content in entries.items():
            info = ZipInfo(path, date_time=(2020, 1, 1, 0, 0, 0))
            info.compress_type = ZIP_DEFLATED
            info.external_attr = 0o600 << 16
            archive.writestr(info, content)
    print(f"Built {output} ({len(entries)} entries), version={version}")
    print(f"Publisher fingerprint SHA-256: {manifest['publisherKeyId']}")
    print(f"Archive SHA-256: {hashlib.sha256(output.read_bytes()).hexdigest()}")


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--key", type=Path, required=True, help="existing private P-256 key OUTSIDE repository")
    p.add_argument("--version", required=True)
    p.add_argument("--output", type=Path, required=True)
    a = p.parse_args()
    try:
        build(a.key.resolve(), a.version, a.output.resolve())
    except (OSError, ValueError, RuntimeError, json.JSONDecodeError) as e:
        print(f"ERROR: {e}", file=sys.stderr)
        sys.exit(1)
