#!/usr/bin/env python3
"""Stage an official extension update or cross-signed rotation against a reviewed catalog.

No catalog modification, feed publication, key creation, network or APK signing.
The catalog is trusted input from a reviewed checkout, not a remote trust root.
"""
import argparse
import importlib.util
import io
import json
from pathlib import Path
import re
import stat
import subprocess
import sys
import tempfile
import zipfile

sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location(
    "rexmee_extension_signer", Path(__file__).with_name("sign-extension-package.py"))
signer = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(signer)
require, sha, strict_json = signer.require, signer.sha, signer.strict_json
SIGNATURE_FILES = {"checksums.json", "signatures/publisher.spki", "signatures/package.ecdsa"}
VERSION = re.compile(r"[0-9]{1,4}(?:\.[0-9]{1,4}){2}")


def read_bounded(path, limit):
    with path.open("rb") as handle:
        value = handle.read(limit + 1)
    require(len(value) <= limit, "File exceeds size limit")
    return value


def version_tuple(value):
    require(isinstance(value, str) and VERSION.fullmatch(value), "Invalid version")
    return tuple(map(int, value.split(".")))


def catalog_fields(manifest):
    return {
        "id": manifest["id"], "name": manifest["name"], "version": manifest["version"],
        "publisherFingerprint": manifest["publisherKeyId"], "hostApi": manifest["hostApi"],
        "capabilities": sorted(
            [{"id": c["id"], "apiVersion": c["version"]} for c in manifest["capabilities"]],
            key=lambda c: (c["id"], c["apiVersion"])),
        "declaredPermissions": manifest["permissions"],
    }


def verify_previous(raw, entry, scratch, *, rotation_from=None):
    require(type(entry["size"]) is int and len(raw) == entry["size"]
            and sha(raw) == entry["sha256"], "Published package differs from reviewed catalog")
    files = {}
    total = 0
    with zipfile.ZipFile(io.BytesIO(raw)) as archive:
        for item in archive.infolist():
            name = item.filename
            require(len(files) < 32 and name == item.orig_filename and not item.is_dir()
                    and name.lower() not in {x.lower() for x in files}
                    and (name in SIGNATURE_FILES or name in signer.ROTATION_FILES or name == "manifest.json"
                         or name == "modules/main.wasm" or signer.RULE.fullmatch(name))
                    and stat.S_IFMT(item.external_attr >> 16) in (0, stat.S_IFREG)
                    and not item.flag_bits & 1 and item.file_size <= signer.MAX_ENTRY,
                    "Invalid published archive entry")
            with archive.open(item) as handle:
                data = handle.read(signer.MAX_ENTRY + 1)
            total += len(data)
            require(len(data) == item.file_size <= signer.MAX_ENTRY
                    and total <= signer.MAX_TOTAL, "Published payload exceeds limit")
            files[name] = data
    require(SIGNATURE_FILES.issubset(files) and "manifest.json" in files,
            "Missing published signature")
    checksums = files.pop("checksums.json")
    public = files.pop("signatures/publisher.spki")
    signature = files.pop("signatures/package.ecdsa")
    require(len(checksums) <= 16384 and len(public) == 91
            and public.startswith(signer.P256_SPKI)
            and 32 <= len(signature) <= 256, "Invalid published signature envelope")
    require(strict_json(checksums) == {name: sha(data) for name, data in files.items()},
            "Published checksum inventory differs")
    require(sha(public) == entry["publisherFingerprint"], "Published signer differs from catalog")
    signer.verify_signature(public, signature, checksums, scratch)
    proof = signer.ROTATION_FILES & files.keys()
    require(not proof or proof == signer.ROTATION_FILES, "Incomplete publisher rotation proof")
    require(rotation_from is None or proof, "Publisher change requires a cross-signed proof")
    manifest_bytes = files["manifest.json"]
    if proof:
        statement = files.pop(signer.ROTATION_STATEMENT)
        old_signature = files.pop(signer.ROTATION_SIGNATURE)
        old_spki = files.pop(signer.ROTATION_SPKI)
        old_fingerprint = sha(old_spki)
        require(len(old_spki) == 91 and old_spki.startswith(signer.P256_SPKI)
                and old_fingerprint != sha(public) and 80 <= len(statement) <= 2048,
                "Invalid previous signer or rotation statement")
        require(rotation_from is None or old_fingerprint == rotation_from,
                "Rotation proof does not match reviewed prior publisher")
        signer.verify_signature(old_spki, old_signature, statement, scratch)
    # Reuse the unsigned manifest/payload validator, rather than accept a second protocol.
    unsigned = scratch / "previous.zip"
    with zipfile.ZipFile(unsigned, "w", compression=zipfile.ZIP_DEFLATED) as archive:
        for name, data in files.items():
            archive.writestr(name, data)
    _, manifest = signer.read_payload(unsigned)
    require(all(entry.get(key) == value for key, value in catalog_fields(manifest).items()),
            "Published manifest differs from reviewed catalog")
    if proof:
        require(strict_json(statement) == signer.rotation_statement(
            manifest, manifest_bytes, old_fingerprint, sha(public)),
            "Rotation statement does not match verified package")
    return manifest


def stage_update(catalog, plugin_id, source, key, output_dir, *, rotation_to=None,
                 previous_key=None, passphrase_env=signer.PASSPHRASE,
                 previous_passphrase_env=signer.PREVIOUS_PASSPHRASE):
    catalog = catalog.resolve(strict=True)
    require(catalog.name == "catalog-v1.json" and catalog.parent.name == "plugins",
            "Expected reviewed plugins/catalog-v1.json")
    checkout = catalog.parent.parent
    output_dir = output_dir.resolve(strict=True)
    require(output_dir.is_dir() and not output_dir.is_relative_to(checkout)
            and not output_dir.is_relative_to(signer.ROOT), "Staging must be outside source checkouts")
    catalog_raw = read_bounded(catalog, signer.MAX_ARCHIVE)
    index = strict_json(catalog_raw)
    require(isinstance(index, dict) and index.get("schemaVersion") == 1
            and index.get("origin") == "FYL04232019/RexMee"
            and isinstance(index.get("entries"), list)
            and 1 <= len(index["entries"]) <= 64, "Invalid reviewed catalog")
    matches = [e for e in index["entries"] if e["id"] == plugin_id and e["family"] == "extension"]
    require(len(matches) == 1, "Exactly one existing extension catalog entry required")
    entry = matches[0]
    path = entry["path"]
    require(isinstance(path, str) and re.fullmatch(
        r"plugins/(metadata|samples)/[A-Z][A-Za-z0-9]*\.rxp", path)
        and path.split("/")[1] == entry["category"], "Invalid official extension path")
    require(isinstance(entry["publisherFingerprint"], str)
            and signer.HEX.fullmatch(entry["publisherFingerprint"]), "Invalid reviewed publisher")
    previous = (checkout / path).resolve(strict=True)
    require(previous.is_relative_to(checkout), "Published package outside checkout")
    raw = read_bounded(previous, signer.MAX_ARCHIVE)
    candidate = read_bounded(source, signer.MAX_ARCHIVE)
    with tempfile.TemporaryDirectory(prefix="rexmee-stage-update-") as directory:
        scratch = Path(directory)
        old = verify_previous(raw, entry, scratch)
        snapshot = scratch / "candidate.zip"
        snapshot.write_bytes(candidate)
        _, new = signer.read_payload(snapshot)
        require((rotation_to is None) == (previous_key is None),
                "Rotation requires a reviewed next publisher and the previous key")
        expected = old["publisherKeyId"] if rotation_to is None else rotation_to
        require(new["id"] == old["id"] and new["publisherKeyId"] == expected,
                "Update does not match reviewed identity")
        require(version_tuple(new["version"]) > version_tuple(old["version"]),
                "Update version must increase")
        require(read_bounded(catalog, signer.MAX_ARCHIVE) == catalog_raw
                and read_bounded(previous, signer.MAX_ARCHIVE) == raw,
                "Reviewed baseline changed during preparation")
        result = signer.sign_package(
            snapshot, key, expected, output_dir / Path(path).name, previous_key=previous_key,
            previous_publisher=old["publisherKeyId"] if rotation_to else None,
            passphrase_env=passphrase_env, previous_passphrase_env=previous_passphrase_env)
        return {**result, "targetPath": path, "previousVersion": old["version"],
                "previousPackageSha256": sha(raw), "catalogSha256": sha(catalog_raw),
                "capabilitiesChanged": old["capabilities"] != new["capabilities"],
                "permissionsChanged": old["permissions"] != new["permissions"],
                "runtimeChanged": old["runtime"] != new["runtime"],
                "status": "STAGED_NOT_PUBLISHED"}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--catalog", required=True, type=Path)
    parser.add_argument("--plugin-id", required=True)
    parser.add_argument("--input", required=True, type=Path)
    parser.add_argument("--key", required=True, type=Path)
    parser.add_argument("--output-dir", required=True, type=Path)
    args = parser.parse_args()
    try:
        report = stage_update(args.catalog, args.plugin_id, args.input, args.key, args.output_dir)
    except (ValueError, OSError, KeyError, TypeError, AttributeError, zipfile.BadZipFile,
            RuntimeError, subprocess.SubprocessError) as exc:
        print("ERROR: staging rejected (" + type(exc).__name__ + ")", file=sys.stderr)
        return 1
    print(json.dumps(report, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

