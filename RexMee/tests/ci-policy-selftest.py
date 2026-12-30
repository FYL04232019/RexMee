#!/usr/bin/env python3
"""Offline fail-closed regression tests for the CI governance policy.

No GitHub API, Android SDK, credential, network access or additional runner.
"""
from __future__ import annotations

import importlib.util
import re
import shutil
import tempfile
from pathlib import Path

here = Path(__file__).resolve().parent
source_root = here.parents[1]


def load_module(filename: str, name: str):
    spec = importlib.util.spec_from_file_location(name, here / filename)
    assert spec and spec.loader
    obj = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(obj)
    return obj


policy = load_module("ci-policy.py", "rexmee_ci_policy")
monitor = load_module("ci-run-monitor.py", "rexmee_ci_fanout")


def should_fail(root: Path, reason: str) -> None:
    errors = policy.validate(root)
    assert errors, f"Expected violation for {reason}"
    print(f"PASS rejected: {reason} ({errors[0]})")


def main() -> None:
    with tempfile.TemporaryDirectory(prefix="rexmee-ci-policy-") as tmp:
        repo = Path(tmp)
        flows = repo / ".github/workflows"
        tests = repo / "RexMee/tests"
        flows.mkdir(parents=True)
        tests.mkdir(parents=True)
        for workflow in (source_root / ".github/workflows").glob("*.yml"):
            shutil.copy2(workflow, flows / workflow.name)
        for source in (source_root / "RexMee/tests").glob("check-*.py"):
            (tests / source.name).touch()

        errors = policy.validate(repo)
        assert not errors, "Clean baseline must pass: " + "; ".join(errors)
        print("PASS accepted: complete currently approved workflow inventory")

        rogue = flows / "unreviewed-costly-stage.yml"
        rogue.write_text("name: rogue\non:\n  pull_request:\n    branches: [main]\n", encoding="utf-8")
        should_fail(repo, "new unapproved workflow")
        rogue.unlink()

        unregistered = tests / "check-new-stage.py"
        unregistered.write_text("print('test')\n", encoding="utf-8")
        should_fail(repo, "new test absent from official release suite")
        unregistered.unlink()

        legacy = flows / "m6-106a-u3-validate.yml"
        original = legacy.read_text()
        legacy.write_text(original.replace("  push:\n", "  pull_request:\n    branches: [main]\n  push:\n", 1))
        should_fail(repo, "legacy PR fan-out")
        legacy.write_text(original)

        publisher = flows / policy.PUBLISH_WORKFLOW
        original = publisher.read_text()
        publisher.write_text(original.replace("cancel-in-progress: false", "cancel-in-progress: true", 1))
        should_fail(repo, "publisher cancellation of signed feed")
        publisher.write_text(original)

        publisher.write_text(original.replace(policy.PLUGIN_SIGNING_GATE,
            "if: github.ref == 'refs/heads/main'"))
        should_fail(repo, "plugin credential exposed outside explicit manual signing")
        publisher.write_text(original.replace("inputs.mode != 'prepare-plugin'", "true"))
        should_fail(repo, "signing preparation also publishes public feed")
        publisher.write_text(original)

        release = flows / policy.RELEASE_WORKFLOW
        original = release.read_text()
        release.write_text(original.replace("Enforce APK-only Release inventory", "skip-release-inventory", 1))
        should_fail(repo, "signed release inventory removed")
        release.write_text(original)

        release.write_text(original.replace("      - 'docs/**'\n", "", 1))
        should_fail(repo, "Release non-APK exclusions removed")
        release.write_text(original.replace("      - 'docs/**'", "      - 'RexMee/**'", 1))
        should_fail(repo, "Release ignores Android project")
        release.write_text(original.replace("      - 'docs/**'", "      - 'plugins/**'", 1))
        should_fail(repo, "Release ignores embedded plugins")
        release.write_text(original.replace("      - 'docs/**'", "      - '.github/**'", 1))
        should_fail(repo, "Release ignores its own packaging and signing workflow")
        release.write_text(original.replace("  workflow_dispatch:\n", "", 1))
        should_fail(repo, "manual Release dispatch removed")
        release.write_text(original.replace("    paths-ignore:", "    paths:", 1))
        should_fail(repo, "Release exclusion changed to inclusion")
        release.write_text(original)

        validator = flows / policy.PR_WORKFLOW
        original = validator.read_text()
        validator.write_text(original.replace("      - '**'", "      - 'docs/**'", 1))
        should_fail(repo, "CI path-change blind spot")
        validator.write_text(original)
        validator.write_text(original.replace("    if: github.event.pull_request.draft == false\n", "", 1))
        should_fail(repo, "draft runner gate removed")
        validator.write_text(original.replace("ready_for_review, converted_to_draft", "edited", 1))
        should_fail(repo, "ready/draft transition triggers removed")
        validator.write_text(original.replace('cat "$early" "$late" | cmp - "$canonical"', "true", 1))
        should_fail(repo, "canonical coverage split guard removed")
        validator.write_text(original.replace("Run canonical Python regressions before Gradle and Android setup", "late regressions", 1))
        should_fail(repo, "early regression gate removed")
        validator.write_text(original)
        assert not policy.validate(repo), "Mutations must not change clean fixture"

    # Model the restricted GitHub glob subset used by RELEASE_IGNORE.
    # '*' cannot cross '/', while '**' can. The policy above checks the actual YAML.
    def ignored(path: str) -> bool:
        for pattern in policy.RELEASE_IGNORE:
            expression = re.escape(pattern).replace(r"\*\*", ".*").replace(r"\*", "[^/]*")
            if re.fullmatch(expression, path):
                return True
        return False

    def automatic_release(paths: list[str]) -> bool:
        return any(not ignored(path) for path in paths)

    non_apk = [
        "RexMee/README.md", "README.md", "RexMee/docs/example.md",
        "RexMee/publisher-inputs/TMDB/1.8.0/unsigned.zip", "RexMee/publisher-requests/TMDBV180.json",
        "docs/CI-LONG-TERM-GOVERNANCE.md", "docs/subdir/notes.md",
        ".github/workflows/pr-full-validation.yml",
        ".github/workflows/m6-106a-u3-validate.yml",
        ".github/workflows/m6-107d-u4d-publish-public-feed.yml",
        "RexMee/tests/ci-policy.py", "RexMee/tests/ci-policy-selftest.py",
        "RexMee/tests/ci-run-monitor.py", "RexMee/tests/check-new-stage.py",
        "RexMee/app/src/test/java/Test.kt", "RexMee/app/src/androidTest/java/Test.kt",
    ]
    apk_or_unknown = [
        ".github/workflows/build.yml", ".github/actions/build/action.yml",
        "RexMee/app/src/main/java/App.kt", "RexMee/app/src/main/AndroidManifest.xml",
        "RexMee/app/src/main/assets/README.md", "RexMee/app/src/main/res/values/strings.xml",
        "RexMee/app/build.gradle.kts", "RexMee/build.gradle.kts",
        "RexMee/settings.gradle.kts", "RexMee/gradle.properties",
        "RexMee/gradle/libs.versions.toml", "plugins/catalog-v1.json",
        "plugins/sites/example.rxp", "plugins/README.md",
        "RexMee/tests/build-u4a-catalog.py", "RexMee/tests/fixtures/plugin.rxp",
        "RexMee/tools/RexMeePluginFeedSigner.java", "tools/new-build-input.sh",
        "unclassified/new-input.dat",
    ]
    assert not automatic_release(non_apk)
    for path in apk_or_unknown:
        assert automatic_release([path]), path
        assert automatic_release(non_apk + [path]), path
    print("PASS: Release path exclusions, mixed changes, unknown inputs and embedded plugin coverage")

    changes = load_module("ci-changes.py", "ci_changes")
    signing = ["RexMee/publisher-inputs/TMDB/1.8.0/unsigned.zip", "RexMee/publisher-requests/TMDBV180.json"]
    docs = ["README.md", "RexMee/README.md", "docs/notes.md", "RexMee/docs/design.md"]
    feed = (source_root / ".github/workflows" / policy.PUBLISH_WORKFLOW).read_text()
    _, block = policy.events_and_body(feed, policy.PUBLISH_WORKFLOW, [])
    def triggers_feed(paths, event):
        patterns = re.findall(r"^      - '([^']+)'$", policy.event_body(block, event), re.M)
        return any(re.fullmatch(re.escape(pattern).replace(r"\*\*", ".*"), path)
                   for path in paths for pattern in patterns)

    for paths, mode, release, catalog in [
        (docs, "docs", False, False),
        (signing, "publisher", False, False),
        (docs + signing, "publisher", False, False),
        (["RexMee/app/src/main/java/App.kt"], "full", True, False),
        (["plugins/metadata/TMDB.rxp"], "full", True, True),
        (["tools/code.py"], "full", True, False),
        ([".github/workflows/pr-full-validation.yml"], "full", False, False),
        (signing + [".github/workflows/build.yml"], "full", True, False),
        (docs + signing + ["RexMee/app/build.gradle.kts"], "full", True, False),
        (signing + ["RexMee/app/src/main/assets/README.md"], "full", True, False),
        (docs + ["plugins/catalog-v1.json","RexMee/app/build.gradle.kts"], "full", True, True),
    ]:
        assert changes.route(paths) == mode and automatic_release(paths) == release, paths
        for event in ["push", "pull_request"]:
            assert triggers_feed(paths, event) == catalog, paths
    assert changes.route([]) == "full"
    for path in apk_or_unknown:
        assert changes.route(signing + [path]) == "full"
    print("PASS: docs, signing, App, plugins, tools, workflow, mixed and official release matrix")

    # Construct a future unsigned request in scratch using the current real signed baseline.
    import hashlib
    import json
    import zipfile
    with tempfile.TemporaryDirectory() as directory:
        root = Path(directory)
        shutil.copytree(source_root / "plugins", root / "plugins")
        catalog = (root / "plugins/catalog-v1.json").read_bytes()
        channel = json.loads((root / "plugins/feed-channel.json").read_bytes())
        entry = next(e for e in json.loads(catalog)["entries"] if e["path"] == "plugins/metadata/TMDB.rxp")
        version = str(int(entry["version"].split(".")[0]) + 1) + ".0.0"
        path = f"RexMee/publisher-inputs/TMDB/{version}/unsigned.zip"
        candidate = root / path
        request = root / signing[1]
        request.parent.mkdir(parents=True)
        candidate.parent.mkdir(parents=True)
        with zipfile.ZipFile(root / entry["path"]) as previous, zipfile.ZipFile(candidate, "w") as archive:
            manifest = json.loads(previous.read("manifest.json"))
            manifest["version"] = version
            archive.writestr("manifest.json", json.dumps(manifest))
            for name in previous.namelist():
                if name.startswith("rules/"):
                    archive.writestr(name, previous.read(name))
        data = dict(schemaVersion=1, pluginId=entry["id"], sourcePath=path,
                    sourceSha256=hashlib.sha256(candidate.read_bytes()).hexdigest(),
                    catalogSha256=hashlib.sha256(catalog).hexdigest(), sequence=channel["sequence"])
        request.write_text(json.dumps(data))
        changes.validate(root, [path, signing[1]])
        def reject(paths):
            try:
                changes.validate(root, paths)
            except ValueError:
                return
            raise AssertionError("Invalid signing request accepted")
        reject([path])
        for key, bad in [("sequence", channel["sequence"]+1), ("sourceSha256", "a"*64),
                         ("catalogSha256", "a"*64), ("pluginId", "org.rexmee.invalid")]:
            request.write_text(json.dumps({**data, key:bad}))
            reject([path, signing[1]])
        request.write_text(json.dumps(data))
        candidate.write_bytes(b"changed")
        reject([path, signing[1]])
        print("PASS: verified request, orphan input and tampered binding checks")

    valid = [
        {"event": "pull_request", "name": monitor.CANONICAL},
        {"event": "pull_request", "name": monitor.LIGHTWEIGHT_FEED},
    ]
    assert monitor.review_fanout(valid) == ([], [])
    assert monitor.review_fanout(valid + [{"event": "pull_request", "name": "new Android full job"}])[0]
    print("PASS: read-only fan-out classifier detects added PR workflow")
    history = [
        {"name": monitor.CANONICAL, "conclusion": "failure", "run_attempt": 1},
        {"name": monitor.CANONICAL, "conclusion": "success", "run_attempt": 2},
        {"name": monitor.CANONICAL, "conclusion": "cancelled"},
        {"name": monitor.CANONICAL, "conclusion": "skipped"},
        {"name": monitor.CANONICAL, "conclusion": None},
        {"name": monitor.LIGHTWEIGHT_FEED, "conclusion": "success"},
    ]
    summary = monitor.history_summary(history, False)
    assert "6 workflow records (partial API result)" in summary
    assert "Canonical PR records: 5; attempts: 6" in summary
    assert "success: 1; failure: 1; cancelled: 1; skipped: 1; other/in-progress: 1" in summary
    assert "not runner jobs or billed minutes" in summary
    # Simulate two pages; no GitHub API or network.
    old_fetch = monitor.fetch_runs
    try:
        pages = []
        def fake_fetch(repo, token, **query):
            page = int(query["page"])
            pages.append(page)
            assert query["branch"] == "ci/test-version"
            assert query["event"] == "pull_request"
            assert query["created"] == ">=2026-12-01T00:00:00Z"
            return {"total_count": 101, "workflow_runs": [
                {"id": i} for i in (range(1, 101) if page == 1 else [101])
            ]}
        monitor.fetch_runs = fake_fetch
        found, complete = monitor.branch_history("owner/repo", "test", "ci/test-version", "2026-12-01T00:00:00Z")
        assert complete and len(found) == 101 and pages == [1, 2]
    finally:
        monitor.fetch_runs = old_fetch
    print("PASS: version-wide branch history pagination and status accounting")
    print("PASS: CI policy self-tests completed without starting any Android runner")


if __name__ == "__main__":
    main()

