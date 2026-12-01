#!/usr/bin/env python3
"""Offline fail-closed regression tests for the CI governance policy.

No GitHub API, Android SDK, credential, network access or additional runner.
"""
from __future__ import annotations

import importlib.util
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

        release = flows / policy.RELEASE_WORKFLOW
        original = release.read_text()
        release.write_text(original.replace("Enforce APK-only Release inventory", "skip-release-inventory", 1))
        should_fail(repo, "signed release inventory removed")
        release.write_text(original)

        validator = flows / policy.PR_WORKFLOW
        original = validator.read_text()
        validator.write_text(original.replace(".github/**", "docs/**", 1))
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
