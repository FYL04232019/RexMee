#!/usr/bin/env python3
"""Prepare a reviewable release delta from a verified update or an explicitly reviewed rotation.

No secrets, signing, network, source writes or publication. Apply the delta only
to its exact reviewed base, then run the existing validation/publication flow.
"""
import argparse
import importlib.util
import io
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import zipfile

sys.dont_write_bytecode = True


def module(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    result = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(result)
    return result


HERE = Path(__file__).resolve().parent
stage = module("release_stage", HERE / "stage-extension-update.py")
catalog_builder = module("release_catalog", HERE.parent / "tests/build-u4a-catalog.py")
feed_builder = module("release_feed", HERE.parent / "tests/build-u4c-online-feed.py")
require, sha, strict_json = stage.require, stage.sha, stage.strict_json
CATALOGS = ("plugins/catalog-v1.json",
            "RexMee/app/src/main/assets/plugin_catalog/catalog-v1.json",
            "RexMee/app/src/test/resources/plugin_catalog/catalog-v1.json")
CHANNEL = "plugins/feed-channel.json"
LOCK = "RexMee/tests/fixtures/plugins/PUBLISHED-ORIGINAL-SHA256SUMS.txt"


def prepare(repo, package, expected_package, expected_catalog, expected_sequence, output, *, rotation_to=None):
    repo = repo.resolve(strict=True)
    require(stage.signer.HEX.fullmatch(expected_package) and
            stage.signer.HEX.fullmatch(expected_catalog), "Invalid expected hashes")
    require(not output.exists() and not output.is_symlink(), "Output already exists")
    require(not output.resolve().is_relative_to(repo) and
            not output.resolve().is_relative_to(stage.signer.ROOT), "Output must be outside checkout")
    snapshots = {}

    def read(path, limit=16 * 1024 * 1024):
        source = (repo / path).resolve(strict=True)
        require(source.is_relative_to(repo), "Source outside checkout")
        data = stage.read_bounded(source, limit)
        snapshots[path] = data
        return data

    original_catalog = read(CATALOGS[0])
    require(sha(original_catalog) == expected_catalog, "Reviewed catalog changed")
    index = strict_json(original_catalog)
    require(index.get("schemaVersion") == 1 and index.get("origin") == "FYL04232019/RexMee"
            and isinstance(index.get("entries"), list) and 1 <= len(index["entries"]) <= 64,
            "Invalid catalog")
    for path in CATALOGS[1:]:
        require(read(path) == original_catalog, "Catalog copies differ")
    control = strict_json(read(CHANNEL))
    require(set(control) == {"channel", "sequence"} and
            control["channel"] == "rexmee-plugin-feed-v1" and
            type(control["sequence"]) is int and
            1 <= control["sequence"] == expected_sequence < 2147483647,
            "Feed sequence changed or exhausted")
    signed = stage.read_bounded(package, stage.signer.MAX_ARCHIVE)
    require(sha(signed) == expected_package, "Reviewed candidate changed")
    # This untrusted manifest selects an entry only. Full byte/signature verification follows.
    with zipfile.ZipFile(io.BytesIO(signed)) as archive:
        with archive.open("manifest.json") as handle:
            manifest_raw = handle.read(16385)
    require(len(manifest_raw) <= 16384, "Manifest too large")
    candidate = strict_json(manifest_raw)
    matches = [e for e in index["entries"] if e.get("family") == "extension"
               and e.get("id") == candidate.get("id")]
    require(len(matches) == 1, "Exactly one existing extension required")
    entry = matches[0]
    target = entry["path"]
    require(re.fullmatch(r"plugins/(metadata|samples)/[A-Z][A-Za-z0-9]*\.rxp", target)
            and target.split("/")[1] == entry["category"], "Invalid target")
    locked = read(LOCK).decode("utf-8")
    for line in locked.splitlines():
        if line.strip():
            digest, path = line.split(maxsplit=1)
            path = path.lstrip("*")
            require(re.fullmatch(r"[a-f0-9]{64}", digest) and
                    not Path(path).is_absolute() and ".." not in Path(path).parts,
                    "Invalid immutable inventory")
            require(sha(read(path)) == digest, "Immutable archive changed")
            require(path != target, "Target requires a separately reviewed archive migration")

    with tempfile.TemporaryDirectory(prefix="rexmee-release-review-") as directory:
        scratch = Path(directory)
        copy = scratch / "checkout"
        seen = set()
        for item in index["entries"]:
            path = item["path"]
            require(isinstance(path, str) and re.fullmatch(
                r"plugins/(sites|drives|metadata|samples)/[A-Z][A-Za-z0-9]*\.rxp", path)
                and path not in seen, "Invalid or duplicate distribution path")
            seen.add(path)
            data = read(path)
            require(type(item["size"]) is int and len(data) == item["size"] and
                    sha(data) == item["sha256"], "Distribution differs from catalog")
            destination = copy / path
            destination.parent.mkdir(parents=True, exist_ok=True)
            destination.write_bytes(data)
        require({p.relative_to(repo).as_posix() for p in (repo / "plugins").glob("*/*.rxp")} == seen,
                "Unindexed distribution archive")
        old = stage.verify_previous(snapshots[target], entry, scratch)
        next_entry = {**entry, **stage.catalog_fields(candidate),
                      "size": len(signed), "sha256": sha(signed)}
        previous_publisher = entry["publisherFingerprint"]
        if rotation_to is None:
            require(next_entry["publisherFingerprint"] == previous_publisher,
                    "Publisher change requires an explicitly reviewed next publisher")
        else:
            require(stage.signer.HEX.fullmatch(rotation_to)
                    and rotation_to != previous_publisher
                    and next_entry["publisherFingerprint"] == rotation_to,
                    "Candidate does not match the reviewed next publisher")
        new = stage.verify_previous(signed, next_entry, scratch,
                                    rotation_from=previous_publisher if rotation_to else None)
        require(stage.version_tuple(new["version"]) > stage.version_tuple(old["version"]),
                "Version must increase")
        catalog_builder.ROOT, catalog_builder.PLUGIN_ROOT = copy, copy / "plugins"
        # Require the reviewed catalog to describe exactly the source packages.
        require(strict_json(catalog_builder.build()) == index, "Catalog metadata differs")
        (copy / target).write_bytes(signed)
        catalog_bytes = catalog_builder.build()
        control["sequence"] += 1
        channel_bytes = (json.dumps(control, sort_keys=True, separators=(",", ":")) + "\n").encode()
        (copy / CATALOGS[0]).write_bytes(catalog_bytes)
        (copy / CHANNEL).write_bytes(channel_bytes)
        feed_builder.ROOT = copy
        feed_builder.CATALOG, feed_builder.CHANNEL = copy / CATALOGS[0], copy / CHANNEL
        feed_bytes, _ = feed_builder.build_bytes()
        historical = "RexMee/tests/fixtures/plugins/" + Path(target).stem + "/" + old["version"] + "/" + Path(target).name
        history_path = repo / historical
        if history_path.exists() or history_path.is_symlink():
            require(read(historical) == snapshots[target], "Historical version conflict")
        changes = {path: catalog_bytes for path in CATALOGS}
        changes.update({target: signed, CHANNEL: channel_bytes, historical: snapshots[target]})
        report = {
            "status": "PREPARED_NOT_PUBLISHED", "pluginId": new["id"], "targetPath": target,
            "previousVersion": old["version"], "version": new["version"],
            "previousSequence": expected_sequence, "sequence": control["sequence"],
            "publisherFingerprint": next_entry["publisherFingerprint"],
            "previousPublisherFingerprint": previous_publisher,
            "capabilitiesChanged": old["capabilities"] != new["capabilities"],
            "permissionsChanged": old["permissions"] != new["permissions"],
            "runtimeChanged": old["runtime"] != new["runtime"],
            "baseFiles": {path: sha(data) for path, data in sorted(snapshots.items())},
            "absentBaseFiles": [] if historical in snapshots else [historical],
            "files": {path: sha(data) for path, data in sorted(changes.items())},
            "unsignedFeedSha256": sha(feed_bytes),
        }
        # Fail if the reviewed source changed while preparing the bundle.
        for path, data in list(snapshots.items()):
            require(read(path) == data, "Source changed during preparation")
        require(not report["absentBaseFiles"] or not history_path.exists(), "History appeared")
        buffer = io.BytesIO()
        with zipfile.ZipFile(buffer, "w", compression=zipfile.ZIP_DEFLATED) as archive:
            for path, data in sorted(changes.items()):
                archive.writestr(path, data)
            archive.writestr("release-review.json", json.dumps(report, sort_keys=True, indent=2) + "\n")
        with tempfile.NamedTemporaryFile(dir=output.parent, prefix=".rexmee-release-", delete=False) as handle:
            temporary = Path(handle.name)
            try:
                handle.write(buffer.getvalue())
                handle.flush()
                os.fsync(handle.fileno())
                handle.close()
                os.link(temporary, output)
            finally:
                temporary.unlink(missing_ok=True)
        return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", required=True, type=Path)
    parser.add_argument("--package", required=True, type=Path)
    parser.add_argument("--expected-package-sha256", required=True)
    parser.add_argument("--expected-catalog-sha256", required=True)
    parser.add_argument("--expected-sequence", required=True, type=int)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--expected-next-publisher")
    args = parser.parse_args()
    try:
        result = prepare(args.repo, args.package, args.expected_package_sha256,
                         args.expected_catalog_sha256, args.expected_sequence, args.output,
                         rotation_to=args.expected_next_publisher)
    except (ValueError, OSError, KeyError, TypeError, AttributeError, AssertionError,
            zipfile.BadZipFile, RuntimeError, subprocess.SubprocessError) as exc:
        print("ERROR: release preparation rejected (" + type(exc).__name__ + ")", file=sys.stderr)
        return 1
    print(json.dumps(result, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
