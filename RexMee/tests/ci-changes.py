"""Classify the PR merge tree. Never load publisher credentials or sign in a PR."""
from pathlib import Path
import importlib.util
import os
import re
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
INPUT = "RexMee/publisher-inputs/"
REQUEST = "RexMee/publisher-requests/"


def route(paths):
    material = [p for p in paths if not (
        p.startswith(("docs/", "RexMee/docs/")) or re.fullmatch(r"(?:RexMee/)?[^/]*\.md", p))]
    if not material:
        return "docs" if paths else "full"
    return "publisher" if all(p.startswith((INPUT, REQUEST)) for p in material) else "full"


def validate(root, paths):
    inputs = {p for p in paths if p.startswith(INPUT)}
    requests = {p for p in paths if p.startswith(REQUEST)}
    if not requests and not inputs:
        return
    spec = importlib.util.spec_from_file_location("protected", ROOT / "RexMee/tools/run-protected-plugin-release.py")
    protected = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(protected)
    stage, require = protected.stage, protected.require
    catalog = stage.strict_json((root / "plugins/catalog-v1.json").read_bytes())
    covered = set()
    for path in sorted(requests):
        source = root / path
        require(source.resolve(strict=True) == source and source.is_file(), "Invalid request file")
        digest = stage.sha(stage.read_bounded(source, 16384))
        request, _ = protected.reviewed_request(root, path, digest)
        candidate = request["sourcePath"]
        require(candidate not in covered, "Duplicate request for one input")
        covered.add(candidate)
        matches = [e for e in catalog["entries"] if e["id"] == request["pluginId"] and e["family"] == "extension"]
        require(len(matches) == 1, "Expected one catalog extension")
        entry = matches[0]
        package = root / entry["path"]
        require(package.resolve(strict=True) == package and package.is_relative_to(root / "plugins"),
                "Invalid package location")
        with tempfile.TemporaryDirectory() as scratch:
            old = stage.verify_previous(stage.read_bounded(package, stage.signer.MAX_ARCHIVE), entry, Path(scratch))
        _, new = stage.signer.read_payload(root / candidate)
        require(new["id"] == old["id"] and new["publisherKeyId"] == old["publisherKeyId"],
                "Plugin or publisher changed")
        require(stage.version_tuple(new["version"]) > stage.version_tuple(old["version"]),
                "Version must increase")
        require(candidate == INPUT + package.stem + "/" + new["version"] + "/unsigned.zip",
                "Input path differs from package or manifest version")
        print("Verified unsigned request", path, digest)
    require(inputs <= covered, "Each changed input needs a reviewed request")


def changed_paths(base):
    # The PR checkout is GitHub's merge commit. Include both sides of moves.
    actual = subprocess.check_output(["git", "rev-parse", "HEAD^1"], text=True).strip()
    if actual != base or not re.fullmatch("[0-9a-f]{40}", base):
        raise ValueError("PR checkout does not match its base")
    diff = subprocess.check_output(["git", "diff", "--no-renames", "--name-only", "-z", base, "HEAD", "--"])
    return [os.fsdecode(path) for path in diff.split(b"\0") if path]


if __name__ == "__main__":
    sys.dont_write_bytecode = True
    paths = changed_paths(os.environ["BASE_SHA"])
    validate(ROOT, paths)
    mode = route(paths)
    print("PR validation:", mode)
    with open(os.environ["GITHUB_OUTPUT"], "a") as output:
        print("mode=" + mode, file=output)
