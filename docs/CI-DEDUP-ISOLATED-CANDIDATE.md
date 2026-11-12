# RexMee CI duplicate-run reduction — isolated candidate

Status: **Prepared branch only, NOT merged, NOT CI-accepted.** Tracked as Issue #47.

## Why

On 2026-11-12 UTC, GitHub recorded 333 workflow runs for RexMee; a single source SHA could trigger 9–12 workflows, many of which repeated Android SDK setup, all official Python regressions, JVM, lint and unsigned Release assemble. The existing 10 historical PR validators duplicate one another.

## Implementation

- Add `.github/workflows/pr-full-validation.yml`, the **one** canonical expensive `pull_request` workflow for main-bound PRs touching application files, plugins, tools or workflows.
- It first runs `RexMee/tests/check-ci-single-pr-runner.py` to enforce exactly one PR Android full validation entry, and checks original .rxp SHA-256s, original application id/name.
- It prepares JDK 17 / Gradle 8.14 / SDK 35 once. Offline public feed bytes are verified; original signer source is compiled without loading signing Secrets.
- It executes the complete historical regression + JVM/Lint/assemble script **extracted from the official protected `build.yml`** at the exact `Test release, lint release, build unsigned release` step. This avoids creating a second manually duplicated 100+ command suite, and preserves the official ordering: **`check-m6-107a-u4a-apk-assets.py` runs after assemble**, not before.
- Add PR-level `concurrency: cancel-in-progress: true` for replaced commits only. This is never applied to `main` Release or signed public feed publication.
- Remove `pull_request` triggers from the 10 older U1/M6 validator workflows. Their original *explicit historical development-branch push triggers and complete job bodies remain untouched*. The dedicated feed publishing validation is lightweight and remains separately controlled.
- No changes to `build.yml`, official APK signer, Android production code, app version, `.rxp` package bytes, release inventory, public feed source or secret handling.

## Isolation and next steps

This branch is based on private `main` at `7ec1019258be30bd23639a79e4cd4ba919167825`; Work currently handles PR #46/U4d on a **different branch**. Do not touch PR #46 or trigger a second 10-run CI fan-out just to test this proposal. After Work has completed the U4d publication and a stable main base exists, reconcile this branch against that base and then open **one** cost-controlled validation PR. Review any current branch-protection required checks before disabling legacy check names on main. A single PR may initially use its head workflow before it exists on main; only a real run can confirm trigger deduplication and savings.

Acceptance requires one full Android PR job (original Python, JVM, lint, unsigned Release) plus separate minimal feed checks, unchanged official main signed APK release and unchanged public feed verification. No CI PASS claim without an actual run.

Note: GitHub Actions budget $0 with `Stop usage when budget limit is reached` was confirmed via user GitHub screenshot; this branch itself does not change that account budget.
