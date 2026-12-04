#!/usr/bin/env python3
"""Publisher-side signer for existing rexmee.extension v1, not an APK signer.

Requires Python 3 and OpenSSL. Only public package material is emitted.
Supports explicit cross-signed rotation. No key creation, publication or network access.
"""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import re
import stat
import subprocess
import tempfile
import zipfile

MAX_ARCHIVE = 1024 * 1024
MAX_ENTRY = 512 * 1024
MAX_TOTAL = 2 * 1024 * 1024
RULE = re.compile(r"rules/(?:[A-Za-z0-9_-]+/)*[A-Za-z0-9_-]+\.json")
P256_SPKI = bytes.fromhex("3059301306072a8648ce3d020106082a8648ce3d03010703420004")
HEX = re.compile(r"[a-f0-9]{64}")
PASSPHRASE = "REXMEE_PLUGIN_KEY_PASSPHRASE"
PREVIOUS_PASSPHRASE = "REXMEE_PLUGIN_PREVIOUS_KEY_PASSPHRASE"
ROTATION_STATEMENT = "signatures/rotation.json"
ROTATION_SIGNATURE = "signatures/rotation.ecdsa"
ROTATION_SPKI = "signatures/previous.spki"
ROTATION_FILES = {ROTATION_STATEMENT, ROTATION_SIGNATURE, ROTATION_SPKI}
ROOT = Path(__file__).resolve().parents[2]


def require(condition, message):
    if not condition:
        raise ValueError(message)


def sha(data):
    return hashlib.sha256(data).hexdigest()


def strict_json(data):
    def pairs(items):
        result = {}
        for key, value in items:
            require(key not in result, "Duplicate JSON key")
            result[key] = value
        return result
    return json.loads(data.decode("utf-8"), object_pairs_hook=pairs,
                      parse_constant=lambda _: (_ for _ in ()).throw(ValueError("Invalid JSON constant")))


def read_payload(source):
    require(source.stat().st_size <= MAX_ARCHIVE, "Unsigned input exceeds size limit")
    with source.open("rb") as handle:
        raw = handle.read(MAX_ARCHIVE + 1)
    require(len(raw) <= MAX_ARCHIVE, "Unsigned input exceeds size limit")
    files = {}
    total = 0
    with zipfile.ZipFile(io.BytesIO(raw)) as archive:
        for info in archive.infolist():
            name = info.filename
            require(len(files) < 29 and not info.is_dir(), "Too many or invalid entries")
            require(name == info.orig_filename and
                    (name == "manifest.json" or name == "modules/main.wasm" or RULE.fullmatch(name)),
                    "Only unsigned manifest, rules or Wasm payload allowed")
            require(name.lower() not in {x.lower() for x in files}, "Duplicate archive entry")
            require(stat.S_IFMT(info.external_attr >> 16) in (0, stat.S_IFREG)
                    and not info.flag_bits & 1, "Invalid archive entry type")
            require(info.file_size <= MAX_ENTRY, "Entry exceeds size limit")
            with archive.open(info) as handle:
                data = handle.read(MAX_ENTRY + 1)
            total += len(data)
            require(len(data) == info.file_size <= MAX_ENTRY and total <= MAX_TOTAL,
                    "Payload exceeds size limit")
            files[name] = data
    require("manifest.json" in files and 0 < len(files["manifest.json"]) <= 16384,
            "Missing or oversized manifest")
    manifest = strict_json(files["manifest.json"])
    require(isinstance(manifest, dict) and manifest.get("packageType") == "rexmee.extension"
            and type(manifest.get("formatVersion")) is int and manifest["formatVersion"] == 1,
            "Only existing rexmee.extension v1 supported")
    require(isinstance(manifest.get("id"), str) and
            re.fullmatch(r"[a-z][a-z0-9-]*(\.[a-z][a-z0-9-]*){1,7}", manifest["id"])
            and len(manifest["id"]) <= 96, "Invalid plugin ID")
    require(isinstance(manifest.get("version"), str) and
            re.fullmatch(r"[0-9]{1,4}\.[0-9]{1,4}\.[0-9]{1,4}", manifest["version"]),
            "Invalid plugin version")
    require(set(manifest) == {"packageType", "formatVersion", "id", "name", "version",
                              "hostApi", "publisherKeyId", "runtime", "capabilities", "permissions"},
            "Unexpected manifest fields")
    name = manifest["name"]
    require(isinstance(name, str) and name.strip() and
            len(name.encode("utf-16-le")) <= 120 and
            not any(ord(c) <= 31 or 127 <= ord(c) <= 159 for c in name),
            "Invalid plugin name")
    host = manifest["hostApi"]
    require(isinstance(host, dict) and set(host) == {"min", "max"} and
            type(host["min"]) is int and type(host["max"]) is int and
            1 <= host["min"] <= 1 <= host["max"] <= 10000, "Host API 1 incompatible")
    caps = manifest["capabilities"]
    require(isinstance(caps, list) and 1 <= len(caps) <= 32, "Invalid capabilities")
    ids = set()
    for cap in caps:
        require(isinstance(cap, dict) and set(cap) == {"id", "version", "entry"} and
                isinstance(cap["id"], str) and len(cap["id"]) <= 96 and
                re.fullmatch(r"[a-z][a-z0-9-]*(\.[a-z][a-z0-9-]*){2,7}", cap["id"]) and
                type(cap["version"]) is int and 1 <= cap["version"] <= 1000 and
                isinstance(cap["entry"], str) and re.fullmatch(r"[A-Za-z][A-Za-z0-9_]{0,63}", cap["entry"])
                and cap["id"] not in ids, "Invalid capability contract")
        ids.add(cap["id"])
    permissions = manifest["permissions"]
    require(isinstance(permissions, dict) and set(permissions) == {"networkDomains", "mediaBytes", "cloudWrite"}
            and permissions["networkDomains"] == [] and permissions["mediaBytes"] is False
            and permissions["cloudWrite"] is False, "Unsupported permissions")
    runtime = manifest.get("runtime")
    require(isinstance(runtime, dict), "Invalid runtime")
    if runtime.get("type") == "declarative":
        require(set(runtime) == {"type", "rulesPath"} and isinstance(runtime.get("rulesPath"), str)
                and runtime["rulesPath"] in files and RULE.fullmatch(runtime["rulesPath"])
                and "modules/main.wasm" not in files, "Invalid declarative payload")
        for name, data in files.items():
            if RULE.fullmatch(name):
                require(isinstance(strict_json(data), dict), "Invalid rule JSON")
    elif runtime.get("type") == "wasm":
        module = files.get("modules/main.wasm", b"")
        require(set(runtime) == {"type", "modulePath"} and runtime.get("modulePath") == "modules/main.wasm"
                and caps == [{"id": "compute.i32.binary", "version": 1, "entry": "add"}]
                and set(files) == {"manifest.json", "modules/main.wasm"}
                and 8 <= len(module) <= 8192 and module[:8] == b"\x00asm\x01\x00\x00\x00",
                "Invalid Wasm payload")
    else:
        raise ValueError("Unsupported runtime")
    return files, manifest


def openssl(args, data=None):
    # No shell, no passphrase in command arguments, no raw OpenSSL errors in logs.
    result = subprocess.run(["openssl", *args], input=data if data is not None else b"",
                            stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=30)
    require(result.returncode == 0, "OpenSSL operation failed")
    return result.stdout


def load_signing_public_key(key, expected, passphrase_env):
    require(HEX.fullmatch(expected), "Expected publisher must be a lowercase SHA-256 fingerprint")
    require(key.is_file() and not key.resolve().is_relative_to(ROOT),
            "Private key must be stored outside the source repository")
    passin = "env:" + passphrase_env if passphrase_env in os.environ else "pass:"
    public = openssl(["pkey", "-in", str(key), "-passin", passin, "-pubout", "-outform", "DER"])
    require(len(public) == 91 and public.startswith(P256_SPKI), "Only NIST P-256 public keys supported")
    require(sha(public) == expected, "Signing key does not match expected identity")
    return public, passin


def rotation_statement(manifest, manifest_bytes, previous, next_publisher):
    return {
        "protocol": "rexmee.publisher-rotation.v1",
        "pluginId": manifest["id"],
        "targetVersion": manifest["version"],
        "previousPublisherFingerprint": previous,
        "nextPublisherFingerprint": next_publisher,
        "manifestSha256": sha(manifest_bytes),
    }


def verify_signature(public, signature, payload, scratch):
    require(32 <= len(signature) <= 256, "Invalid signature size")
    public_file, sig_file = scratch / "verify.der", scratch / "verify.sig"
    public_file.write_bytes(public)
    sig_file.write_bytes(signature)
    openssl(["dgst", "-sha256", "-keyform", "DER", "-verify", str(public_file),
             "-signature", str(sig_file)], payload)


def sign_package(source, key, expected, output, *, previous_key=None, previous_publisher=None,
                 passphrase_env=PASSPHRASE, previous_passphrase_env=PREVIOUS_PASSPHRASE):
    require(re.fullmatch(r"[A-Z][A-Za-z0-9]*\.rxp", output.name),
            "Output must use the stable PascalCase.rxp name")
    require(not output.exists() and not output.is_symlink(), "Output already exists")
    require((previous_key is None) == (previous_publisher is None),
            "Rotation requires both the previous key and its reviewed fingerprint")
    files, manifest = read_payload(source)
    require(manifest.get("publisherKeyId") == expected, "Manifest publisher does not match expected identity")
    public, passin = load_signing_public_key(key, expected, passphrase_env)
    if previous_key is not None:
        require(previous_publisher != expected, "Rotation must change publisher identity")
        require(len(files) <= 26, "Too many payload entries for rotation proof")
        old_public, old_passin = load_signing_public_key(
            previous_key, previous_publisher, previous_passphrase_env)
        statement = json.dumps(rotation_statement(
            manifest, files["manifest.json"], previous_publisher, expected),
            sort_keys=True, separators=(",", ":")).encode("utf-8")
        old_signature = openssl(["dgst", "-sha256", "-sign", str(previous_key),
                                 "-passin", old_passin], statement)
        with tempfile.TemporaryDirectory(prefix="rexmee-rotation-verify-") as tmp:
            verify_signature(old_public, old_signature, statement, Path(tmp))
        files.update({ROTATION_STATEMENT: statement, ROTATION_SIGNATURE: old_signature,
                      ROTATION_SPKI: old_public})
    checksums = json.dumps({name: sha(data) for name, data in sorted(files.items())},
                           separators=(",", ":"), ensure_ascii=True).encode("utf-8")
    require(len(checksums) <= 16384, "Checksum list too large")
    signature = openssl(["dgst", "-sha256", "-sign", str(key), "-passin", passin], checksums)
    with tempfile.TemporaryDirectory(prefix="rexmee-publisher-verify-") as tmp:
        verify_signature(public, signature, checksums, Path(tmp))
    files.update({"checksums.json": checksums, "signatures/publisher.spki": public,
                  "signatures/package.ecdsa": signature})
    require(sum(map(len, files.values())) <= MAX_TOTAL, "Signed payload exceeds size limit")
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", compression=zipfile.ZIP_DEFLATED) as archive:
        for name, data in sorted(files.items()):
            archive.writestr(name, data)
    signed = buffer.getvalue()
    require(len(signed) <= MAX_ARCHIVE, "Signed package exceeds size limit")
    # Publish only a complete verified byte snapshot; never replace an existing file.
    with tempfile.NamedTemporaryFile(dir=output.parent, prefix=".rexmee-sign-", delete=False) as handle:
        temporary = Path(handle.name)
        try:
            handle.write(signed)
            handle.flush()
            os.fsync(handle.fileno())
            handle.close()
            os.link(temporary, output)
        finally:
            temporary.unlink(missing_ok=True)
    return {"pluginId": manifest["id"], "version": manifest["version"],
            "publisherFingerprint": expected, "packageSha256": sha(signed)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", required=True, type=Path)
    parser.add_argument("--key", required=True, type=Path)
    parser.add_argument("--expected-publisher", required=True)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--previous-key", type=Path)
    parser.add_argument("--previous-publisher")
    args = parser.parse_args()
    try:
        report = sign_package(args.input, args.key, args.expected_publisher, args.output,
                              previous_key=args.previous_key, previous_publisher=args.previous_publisher)
    except (ValueError, OSError, KeyError, TypeError, zipfile.BadZipFile,
            RuntimeError, subprocess.SubprocessError) as exc:
        # Do not echo input/secret material, filenames or underlying stderr.
        print("ERROR: signing rejected (" + type(exc).__name__ + ")", file=__import__("sys").stderr)
        return 1
    print(json.dumps(report, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

