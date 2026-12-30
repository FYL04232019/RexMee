#!/usr/bin/env python3
"""RexMee CI governance: fail early before Android SDK/Gradle runner setup.

Only the single canonical PR workflow may run expensive Android regression.
The separate signed Release and public-feed publisher retain their own boundaries.
This is a repository check; without GitHub branch protection it is not an
unbypassable server-side policy.
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

APPROVED_WORKFLOWS = frozenset("""
build.yml
m6-100-validate.yml
m6-101a-validate.yml
m6-101b-validate.yml
m6-101c-validate.yml
m6-101d-rexmee-validate.yml
m6-102a-quark-stream-validate.yml
m6-102a-validate.yml
m6-102b-validate.yml
m6-102c-validate.yml
m6-103a-validate.yml
m6-103b-validate.yml
m6-104b-validate.yml
m6-104c-validate.yml
m6-105a-u2-validate.yml
m6-106a-u3-validate.yml
m6-106b-u3b-validate.yml
m6-106c-u3c-validate.yml
m6-106d-u3d-validate.yml
m6-107a-u4a-validate.yml
m6-107b-u4b-validate.yml
m6-107c-u4c-validate.yml
m6-107d-u4d-publish-public-feed.yml
m6-96-validate.yml
m6-97-validate.yml
m6-98-validate.yml
m6-99-validate.yml
plugin-catalog-validate.yml
pr-full-validation.yml
u1-unified-plugin-validate.yml
""".split())

# These are existing source-only/legacy tests NOT in the official Release list.
# New check-*.py scripts must enter build.yml or be explicitly reviewed here.
EXISTING_OUTSIDE_RELEASE = frozenset("""
check-android-import-regex.py
check-auto-thread-source.py
check-catalog-abi-source.py
check-ci-single-pr-runner.py
check-desktop-webview-zoom-source.py
check-detail-tap-copy-source.py
check-drive-home-source.py
check-drive-login-source.py
check-drive-web-redirect-source.py
check-flat-button-source.py
check-flat-surface-source.py
check-host-decoupling-source.py
check-m6-101d-rexmee-integration.py
check-native-interactions-source.py
check-passcode-flow-source.py
check-plugin-lifecycle-source.py
check-plugin-migration-source.py
check-plugin-reply-source.py
check-plugin-runtime-source.py
check-plugin-v2-source.py
check-search-author-source.py
check-site-plugin-source.py
check-tabbed-import-source.py
check-tabbed-shares-source.py
check-visible-shares-source.py
""".split())

PR_WORKFLOW = "pr-full-validation.yml"
PUBLISH_WORKFLOW = "m6-107d-u4d-publish-public-feed.yml"
PLUGIN_SIGNING_GATE = "if: github.event_name == 'workflow_dispatch' && github.ref == 'refs/heads/main' && inputs.mode == 'prepare-plugin'"
RELEASE_WORKFLOW = "build.yml"
# Explicitly reviewed non-APK paths; never exclude plugins/** or build.yml.
DOCS = ("docs/**", "*.md", "RexMee/*.md", "RexMee/docs/**")
RELEASE_IGNORE = (
    *DOCS,
    "RexMee/publisher-inputs/**",
    "RexMee/publisher-requests/**",
    ".github/workflows/pr-full-validation.yml",
    ".github/workflows/*-validate.yml",
    ".github/workflows/m6-107d-u4d-publish-public-feed.yml",
    "RexMee/tests/ci-policy.py",
    "RexMee/tests/ci-policy-selftest.py",
    "RexMee/tests/ci-run-monitor.py",
    "RexMee/tests/check-*.py",
    "RexMee/app/src/test/**",
    "RexMee/app/src/androidTest/**",
)
ALLOWED_EVENTS = frozenset(("pull_request", "push", "workflow_dispatch"))


def events_and_body(source: str, name: str, errors: list[str]) -> tuple[set[str], str]:
    matches = list(re.finditer(r"(?m)^on:[ \t]*$", source))
    if len(matches) != 1:
        errors.append(f"{name}: expected exactly one literal top-level 'on:' mapping")
        return set(), ""
    start = matches[0].end()
    next_key = re.search(r"(?m)^[a-zA-Z][\w-]*:\s*", source[start:])
    body = source[start:start + next_key.start()] if next_key else source[start:]
    events: set[str] = set()
    for line in body.splitlines():
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        if line.startswith("  ") and not line.startswith("    "):
            event = re.fullmatch(r"  ([a-z_]+):\s*", line)
            if event is None:
                errors.append(f"{name}: unsupported event declaration: {line.strip()}")
            else:
                events.add(event.group(1))
    if not events or not events.issubset(ALLOWED_EVENTS):
        errors.append(f"{name}: unsupported/absent trigger events: {sorted(events)}")
    return events, body


def event_body(body: str, event: str) -> str:
    match = re.search(rf"(?m)^  {re.escape(event)}:[ \t]*$", body)
    if not match:
        return ""
    rest = body[match.end():]
    boundary = re.search(r"(?m)^  [a-z_]+:[ \t]*$", rest)
    return rest[:boundary.start()] if boundary else rest


def branches(body: str, event: str, name: str, errors: list[str]) -> list[str]:
    event_text = event_body(body, event)
    found = re.findall(r"(?m)^    branches:\s*\[([^\]]+)\]\s*$", event_text)
    if len(found) != 1:
        errors.append(f"{name}: {event} requires exactly one explicit inline branch allowlist")
        return []
    return [item.strip().strip("'\"") for item in found[0].split(",")]


def validate(root: Path) -> list[str]:
    errors: list[str] = []
    flows = root / ".github" / "workflows"
    tests = root / "RexMee" / "tests"
    actual = {p.name for p in flows.iterdir() if p.is_file() and p.suffix in (".yml", ".yaml")}
    for name in sorted(actual - APPROVED_WORKFLOWS):
        errors.append(f"Unapproved workflow {name}: update policy and obtain CI review")
    for name in sorted(APPROVED_WORKFLOWS - actual):
        errors.append(f"Approved workflow removed without policy review: {name}")

    contents = {name: (flows / name).read_text(encoding="utf-8")
                for name in sorted(actual & APPROVED_WORKFLOWS)}
    for name, text in contents.items():
        events, block = events_and_body(text, name, errors)
        expected = ({ "pull_request" } if name == PR_WORKFLOW else
                    { "push", "workflow_dispatch" } if name == RELEASE_WORKFLOW else
                    { "push", "pull_request", "workflow_dispatch" } if name == PUBLISH_WORKFLOW else
                    { "push" })
        if events != expected:
            errors.append(f"{name}: events {sorted(events)} != approved {sorted(expected)}")
        if name in (RELEASE_WORKFLOW, PUBLISH_WORKFLOW):
            if branches(block, "push", name, errors) != ["main"]:
                errors.append(f"{name}: publisher/release push must target only main")
        elif name == PR_WORKFLOW:
            if branches(block, "pull_request", name, errors) != ["main"]:
                errors.append("Canonical PR validator must target main only")
            pr_text = event_body(block, "pull_request")
            expected = ["      - '**'"] + [f"      - '!{path}'" for path in DOCS]
            if pr_text.split("    paths:\n")[-1].strip("\n").splitlines() != expected:
                errors.append("Canonical PR validator must include all non-documentation paths")
            marker = "        run: python3 -B RexMee/tests/ci-changes.py"
            if (text.count(marker) != 1 or "fetch-depth: 2" not in text or
                    "BASE_SHA: ${{ github.event.pull_request.base.sha }}" not in text):
                errors.append("Missing merge-tree publisher validation")
            tail = text.partition(marker)[2]
            for step in re.split(r"(?m)^      - ", tail)[1:]:
                if "        if: steps.changes.outputs.mode == 'full'" not in step:
                    errors.append("Unconditional Android step after PR classification")
        else:
            allowed_branches = branches(block, "push", name, errors)
            if not allowed_branches or any(
                not re.fullmatch(r"dev/[a-zA-Z0-9_/-]+", b) for b in allowed_branches
            ):
                errors.append(f"{name}: historical push must be exact dev/ branches, no glob/main")

        if name != PR_WORKFLOW and name != PUBLISH_WORKFLOW and "pull_request" in events:
            errors.append(f"{name}: duplicate PR runner")
        if name in (PR_WORKFLOW, PUBLISH_WORKFLOW):
            if re.search(r"(?m)^\s+- uses:\s+\.\/", text):
                errors.append(f"{name}: local composite/reusable Actions require an explicit policy review")
        if name == PR_WORKFLOW:
            jobs = re.split(r"(?m)^jobs:[ \t]*$", text)
            job_names = re.findall(r"(?m)^  ([\w-]+):\s*$", jobs[-1]) if len(jobs) == 2 else []
            if job_names != ["verify"]:
                errors.append(f"Canonical PR validation requires one and only one job: {job_names}")
            if "  contents: read" not in text or "  actions: read" not in text:
                errors.append("PR job must use only contents:read and actions:read")
            if "cancel-in-progress: true" not in text:
                errors.append("PR concurrency must cancel obsolete revisions")
            if "REXMEE_KEYSTORE_" in text or "secrets." in text:
                errors.append("PR validator must not access Release signing secrets")
            if "    types: [opened, synchronize, reopened, ready_for_review, converted_to_draft]" not in text:
                errors.append("PR validator must explicitly handle ready/draft transitions")
            if "    if: github.event.pull_request.draft == false" not in text:
                errors.append("Draft PRs must not allocate an Android runner")
            early = text.find("      - name: Run canonical Python regressions before Gradle and Android setup")
            setup = text.find("      - uses: gradle/actions/setup-gradle@")
            android = text.find("      - uses: android-actions/setup-android@")
            late = text.find("      - name: JVM, lint, unsigned Release and APK assets once")
            if not 0 <= early < setup < android < late:
                errors.append("Canonical Python regressions must run before Gradle/Android and APK checks after")
            for needle in (
                'cat "$early" "$late" | cmp - "$canonical"',
                'bash "$early"',
                'bash -euo pipefail "$RUNNER_TEMP/rexmee-pr-android-body.sh"',
            ):
                if needle not in text:
                    errors.append(f"Canonical split lost coverage guard: {needle}")
            if "tests/ci-policy.py" not in text or "tests/ci-run-monitor.py" not in text:
                errors.append("PR validator must run governance and read-only fan-out monitor")
        elif name == RELEASE_WORKFLOW:
            # Match the entire push mapping (except comments/blank lines).
            # Reject extra filters, missing paths, or broadened exclusions.
            push_lines = [line.rstrip() for line in event_body(block, "push").splitlines()
                          if line.strip() and not line.lstrip().startswith("#")]
            expected_push = ["    branches: [main]", "    paths-ignore:"] + [
                f"      - '{pattern}'" for pattern in RELEASE_IGNORE
            ]
            if push_lines != expected_push:
                errors.append("Release push must retain exact reviewed non-APK exclusions")
            dispatch = event_body(block, "workflow_dispatch")
            if dispatch.strip() != """inputs:
      publish_dev:
        description: Explicitly publish dev-latest
        type: boolean
        default: false""":
                errors.append("Manual Release dispatch must remain available without path filters")
            if "    if: github.ref == format('refs/heads/{0}', github.event.repository.default_branch)" not in text:
                errors.append("Manual and automatic Release must remain restricted to default branch")
            for needle in (
                "REXMEE_CERT_SHA256", "Zipalign and sign with fixed RexMee certificate",
                "apksigner", "Enforce APK-only Release inventory", "Publish dev-latest private prerelease",
                "Test release, lint release, build unsigned release",
                ":app:testReleaseUnitTest :app:lintRelease :app:assembleRelease",
                "python3 -B tests/check-m6-107a-u4a-apk-assets.py",
            ):
                if needle not in text:
                    errors.append(f"Official Release lost pinned safety/coverage check: {needle}")
            if "cancel-in-progress: true" in text:
                errors.append("Signed Release may not cancel in progress")
        elif name == PUBLISH_WORKFLOW:
            # Signing is manual. The release job separately verifies its hosted key before publication.
            jobs = text.split("\n  publish-dedicated-public-repository:\n")
            signing_name = "Sign reviewed plugin with dedicated publisher credential\n"
            check_name = "Verify managed TMDB publisher credential before feed publication\n"
            sections = re.split(r"(?m)^      - name: ", text)
            signing = [part for part in sections if "secrets.REXMEE_PLUGIN_" in part]
            publish_gate = ("    if: github.event_name != 'pull_request' && "
                            "github.ref == 'refs/heads/main' && inputs.mode != 'prepare-plugin'\n")
            if (len(jobs) != 2 or not jobs[1].startswith(publish_gate) or len(signing) != 2
                    or not signing[0].startswith(signing_name) or PLUGIN_SIGNING_GATE not in signing[0]
                    or not signing[1].startswith(check_name)
                    or not any(part.startswith(check_name) and part == signing[1]
                               for part in re.split(r"(?m)^      - name: ", jobs[1]))):
                errors.append("Plugin credentials require manual signing or the main feed publication job")
            for part in sections:
                if part.startswith(("Validate reviewed plugin request without signing credentials\n",
                                    "Upload public-only plugin release delta for review\n")):
                    if PLUGIN_SIGNING_GATE not in part:
                        errors.append("Plugin preparation steps require manual main-only gate")
            for needle in (
                "Validate reviewed plugin request without signing credentials",
                "Upload public-only plugin release delta for review",
                "inputs.mode != 'prepare-plugin'",
                "--validate-only", "retention-days: 7",
            ):
                if needle not in text:
                    errors.append(f"Plugin signer lost isolation boundary: {needle}")
            for needle in (
                "cancel-in-progress: false",
                "publish-dedicated-public-repository:",
                "github.event_name != 'pull_request'",
                "REXMEE_FEED_PUBLISH_TOKEN",
                "FYL04232019/RexMee-Plugin-Feed",
                "Signed public feed sequence rollback",
            ):
                if needle not in text:
                    errors.append(f"Public-feed publisher lost safety boundary: {needle}")
            for costly in ("setup-android@", "sdkmanager ", ":app:assembleRelease", ":app:lintRelease"):
                if costly in text:
                    errors.append(f"Feed PR must not repeat Android build: {costly}")

    release = contents.get(RELEASE_WORKFLOW, "")
    match = re.search(
        r"(?ms)^      - name: Test release, lint release, build unsigned release[ \t]*$"
        r"(.*?)^      - name: ", release
    )
    if not match:
        errors.append("Official Release canonical regression step missing")
        suite = ""
    else:
        suite = match.group(1)
        gradle = suite.find(":app:testReleaseUnitTest :app:lintRelease :app:assembleRelease")
        apk = suite.find("python3 -B tests/check-m6-107a-u4a-apk-assets.py")
        if gradle < 0 or apk < 0 or apk < gradle:
            errors.append("APK assets must be verified after full JVM/Lint/Release assemble")
    listed = re.findall(r"(?m)^\s+python3(?: -B)? (tests/check-[^\s]+\.py)\s*$", suite)
    if len(listed) < 125 or len(listed) != len(set(listed)):
        errors.append("Release regression coverage dropped below baseline 125 or contains duplicates")
    registered = {Path(p).name for p in listed}
    actual_checks = {p.name for p in tests.glob("check-*.py")}
    for name in sorted(registered - actual_checks):
        errors.append(f"Release regression references missing file: {name}")
    for name in sorted(actual_checks - registered - EXISTING_OUTSIDE_RELEASE):
        errors.append(f"New regression not registered in official Release suite: {name}")
    return errors


if __name__ == "__main__":
    repository = Path(__file__).resolve().parents[2]
    violations = validate(repository)
    if violations:
        for violation in violations:
            print(f"::error::{violation}")
        sys.exit(1)
    print("PASS CI governance: approved workflows, single PR Android job, pinned release and registered regressions")

