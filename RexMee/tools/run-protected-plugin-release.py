#!/usr/bin/env python3
"""Execute a reviewed signing or rotation request inside protected CI.

Only pre-configured keys are consumed. No key creation, recovery, source changes,
network, catalog signing or direct public feed publication.
"""
import argparse
import base64
import binascii
import importlib.util
import json
import os
from pathlib import Path
import re
import sys
import tempfile

sys.dont_write_bytecode = True
spec = importlib.util.spec_from_file_location("release_preparation", Path(__file__).with_name("prepare-extension-release.py"))
release = importlib.util.module_from_spec(spec)
spec.loader.exec_module(release)
stage = release.stage
require, sha = stage.require, stage.sha
KEY_ENV = "REXMEE_PLUGIN_PUBLISHER_KEY_BASE64"
NEXT_KEY_ENV = "REXMEE_PLUGIN_NEXT_PUBLISHER_KEY_BASE64"
NEXT_PASSPHRASE = "REXMEE_PLUGIN_NEXT_KEY_PASSPHRASE"


def reviewed_request(repo, request_path, expected_hash):
    repo = repo.resolve(strict=True)
    require(re.fullmatch(r"RexMee/publisher-requests/[A-Z][A-Za-z0-9]*\.json", request_path),
            "Invalid request path")
    require(stage.signer.HEX.fullmatch(expected_hash), "Invalid request hash")

    def source(path, limit):
        requested = repo / path
        require(requested.resolve(strict=True) == requested, "Symlinks not allowed")
        return stage.read_bounded(requested, limit)

    raw = source(request_path, 16384)
    require(sha(raw) == expected_hash, "Request differs from reviewed hash")
    request = stage.strict_json(raw)
    require(isinstance(request, dict), "Invalid request fields")
    version = request.get("schemaVersion")
    require(type(version) is int and version in (1, 2), "Invalid request version")
    fields = {"schemaVersion", "pluginId", "sourcePath", "sourceSha256", "catalogSha256", "sequence"}
    if version == 2:
        fields.add("nextPublisherFingerprint")
        next_publisher = request.get("nextPublisherFingerprint")
        require(isinstance(next_publisher, str) and stage.signer.HEX.fullmatch(next_publisher),
                "Invalid reviewed next publisher")
    require(set(request) == fields, "Invalid request fields")
    require(isinstance(request["pluginId"], str) and
            re.fullmatch(r"[a-z][a-z0-9-]*(\.[a-z][a-z0-9-]*){1,7}", request["pluginId"]),
            "Invalid plugin identity")
    require(isinstance(request["sourcePath"], str) and re.fullmatch(
        r"RexMee/publisher-inputs/[A-Z][A-Za-z0-9]*/[0-9]{1,4}\.[0-9]{1,4}\.[0-9]{1,4}/unsigned\.zip",
        request["sourcePath"]), "Invalid source path")
    for field in ("sourceSha256", "catalogSha256"):
        require(isinstance(request[field], str) and stage.signer.HEX.fullmatch(request[field]),
                "Invalid hash")
    require(type(request["sequence"]) is int and 1 <= request["sequence"] < 2147483647,
            "Invalid sequence")
    candidate = source(request["sourcePath"], stage.signer.MAX_ARCHIVE)
    require(sha(candidate) == request["sourceSha256"], "Candidate changed")
    catalog = source(release.CATALOGS[0], stage.signer.MAX_ARCHIVE)
    require(sha(catalog) == request["catalogSha256"], "Catalog changed")
    control = stage.strict_json(source(release.CHANNEL, 1024))
    require(control == {"channel": "rexmee-plugin-feed-v1", "sequence": request["sequence"]}
            and type(control["sequence"]) is int, "Sequence changed")
    return request, candidate


def execute(repo, request_path, expected_hash, output):
    request, candidate = reviewed_request(repo, request_path, expected_hash)
    require(not output.exists() and not output.is_symlink(), "Output already exists")
    require(not output.resolve().is_relative_to(repo.resolve()) and
            not output.resolve().is_relative_to(stage.signer.ROOT), "Output must be external")
    with tempfile.TemporaryDirectory(prefix="rexmee-protected-plugin-") as directory:
        scratch = Path(directory)
        os.chmod(scratch, 0o700)

        def load_key(name, slot):
            encoded = os.environ.get(name, "")
            require(0 < len(encoded) <= 32768, "Protected plugin signing key is not configured")
            key_bytes = base64.b64decode(encoded, validate=True)
            require(0 < len(key_bytes) <= 16384, "Invalid protected key size")
            key = scratch / slot
            fd = os.open(key, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
            with os.fdopen(fd, "wb") as handle:
                handle.write(key_bytes)
            return key

        key = load_key(KEY_ENV, "publisher.pem")
        rotation_to = request.get("nextPublisherFingerprint")
        previous_key = None
        if rotation_to is not None:
            previous_key, key = key, load_key(NEXT_KEY_ENV, "next-publisher.pem")
        # Candidate bytes are snapshotted before use. The key never enters a repository or artifact.
        unsigned = scratch / "unsigned.zip"
        unsigned.write_bytes(candidate)
        staged_dir = scratch / "staged"
        staged_dir.mkdir()
        result = stage.stage_update(repo / release.CATALOGS[0], request["pluginId"],
                                    unsigned, key, staged_dir, rotation_to=rotation_to,
                                    previous_key=previous_key,
                                    passphrase_env=NEXT_PASSPHRASE if rotation_to else stage.signer.PASSPHRASE,
                                    previous_passphrase_env=stage.signer.PASSPHRASE)
        signed = staged_dir / Path(result["targetPath"]).name
        reviewed_request(repo, request_path, expected_hash)
        report = release.prepare(repo, signed, result["packageSha256"],
                                 request["catalogSha256"], request["sequence"], output,
                                 rotation_to=rotation_to)
    return {"status": report["status"], "pluginId": report["pluginId"],
            "version": report["version"], "publisherFingerprint": report["publisherFingerprint"],
            "sequence": report["sequence"], "requestSha256": expected_hash,
            "bundleSha256": sha(output.read_bytes())}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, required=True)
    parser.add_argument("--request", required=True)
    parser.add_argument("--request-sha256", required=True)
    parser.add_argument("--output", type=Path)
    parser.add_argument("--validate-only", action="store_true")
    args = parser.parse_args()
    try:
        if args.validate_only:
            reviewed_request(args.repo, args.request, args.request_sha256)
            result = {"status": "REQUEST_VALIDATED_NOT_SIGNED"}
        else:
            require(args.output is not None, "Output required")
            result = execute(args.repo, args.request, args.request_sha256, args.output)
    except (ValueError, OSError, KeyError, TypeError, AttributeError, AssertionError,
            binascii.Error, RuntimeError, stage.subprocess.SubprocessError, stage.zipfile.BadZipFile) as exc:
        print("ERROR: protected plugin release rejected (" + type(exc).__name__ + ")", file=sys.stderr)
        return 1
    print(json.dumps(result, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
