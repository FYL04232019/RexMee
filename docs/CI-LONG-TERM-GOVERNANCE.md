# RexMee CI Long-term Governance

## Purpose and baseline

Incident: the 2026-11-12 UTC build burst created 333 workflow runs; multiple historical full Android PR validators executed for a single commit. PR #48 consolidated the full Android check into `.github/workflows/pr-full-validation.yml`; its single runner and the unchanged official signed main Release both passed.

This document defines the rules for **all subsequent RexMee versions**. It is not a new versioned plugin protocol, APK packaging mechanism, signing credential or release channel.

## Invariants — enforce before installing Android SDK

- Exactly one expensive `pull_request` Android regression job: `RexMee Unified PR Validation`, one `verify` job. It reuses the official `build.yml` complete Python + Kotlin/JVM + Lint + unsigned APK assemble sequence; APK asset checks remain after assemble.
- An explicit allowlist contains the 30 currently approved workflows. Unreviewed `.github/workflows/*.yml` or `*.yaml` files **fail preflight**. New functionality goes into the existing canonical release test list, not a copied YAML per milestone. Any exception requires updating this policy and reviewing actual cost.
- The 27 historical branch-only YAMLs use explicit `dev/...` push selectors. They are retained for legacy branch use; **never** add a broad `dev/**` / `main` selector to these legacy workflows. Avoid developing new versions on those old branch names, since the legacy push run is additional to an eventual PR run.
- A new `RexMee/tests/check-*.py` test must be registered in the canonical `build.yml` Release suite. The 25 pre-existing tests not listed there are documented as a frozen legacy exception set in `ci-policy.py`. Any future exception is reviewed explicitly, not silently accepted.
- The signed `Build RexMee` release remains a `main` push/manual workflow with original pinned signing certificate, APK-only output and no PR access to keystore secrets. Release and public-feed publisher must **never** be cancelled by the PR `cancel-in-progress` setting.
- The independent U4d public plugin feed publisher retains `cancel-in-progress: false`, release-only signing, monotonic feed sequencing, and the repository-scoped `REXMEE_FEED_PUBLISH_TOKEN`. Token values must never be logged or committed.
- PR checks run with `contents: read` and `actions: read` only. No publishing or signing secrets are consumed in PR jobs.

## Practical controls

1. First step of the **existing** PR runner executes `RexMee/tests/ci-policy-selftest.py`, `RexMee/tests/ci-policy.py`, and `RexMee/tests/check-ci-single-pr-runner.py`, before installing Java/Android SDK/Gradle.
2. `ci-policy.py` checks approved workflow inventory and trigger classes; disallows unauthorized PR runners/new workflows, broad historical push scopes, changed release/publisher safety gates, and unregistered new regression tests. The self-test deliberately introduces temporary violations and confirms they are rejected, without touching tracked files.
3. Inside the same runner, `ci-run-monitor.py` uses the read-only GitHub Actions REST endpoint for the PR **head SHA** and last 24 hours. Unexpected PR workflow names cause an early failure; a large daily burst (more than 60 runs) or repeated same-commit executions emits a GitHub annotation and job summary. Counts are **not** billed minutes. API failures produce warnings rather than blocking unrelated tests.
4. PR `concurrency.cancel-in-progress: true` prevents superseded PR revisions from running in parallel. Main APK signing and public-feed publication remain independent.
5. GitHub account Actions metered budget remains $0 with `Stop usage when budget limit is reached` enabled, as verified in account billing UI. This is the external hard cap for chargeable overages; the CI scripts do not change billing settings.

## Change acceptance protocol

A CI-changing PR must explicitly state why an existing workflow cannot be reused, the triggers and affected branches, secrets/permissions, expected number of Actions jobs, and expected runner-minute impact. The developer/Work must inspect the policy check and actual Actions run list before merging.

For each normal future RexMee release, record:

- Actual GitHub workflow runs and expensive jobs for the PR head SHA (normally one full Android run; the lightweight feed validation may run separately when its paths change).
- Full Python regressions, Kotlin/JVM, Lint, unsigned Release, original certificate signing and APK-only inventory checks pass.
- Independent plugin feed signature/sequence and anonymous HTTPS validation when feed inputs change.
- Compare monthly runner minutes from GitHub Billing and Actions: reductions are measured, never inferred by counting workflow names alone.

**Limits:** GitHub Free private repository currently has no enforced branch protection/required status checks. A repository script can be edited or removed by someone who can merge; this is a *review/process-controlled* guard, not platform-level enforcement. Reviewers must not merge a failing/unreviewed CI change. If enforced branch rules become available, require this single preflight and full validation check.

## Commands for local review

Run from the private repository root with Python 3 (no third-party dependencies):

```bash
python3 RexMee/tests/ci-policy-selftest.py
python3 RexMee/tests/ci-policy.py
python3 RexMee/tests/check-ci-single-pr-runner.py
```

The first two commands need no Android SDK, signing key, GitHub credentials or internet access. The monitor runs automatically within PR Actions, with least-privilege `actions: read` token.
