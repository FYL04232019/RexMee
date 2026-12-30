# RexMee CI Long-term Governance

## Purpose and baseline

Incident: the 2026-11-12 UTC build burst created 333 workflow runs; multiple historical full Android PR validators executed for a single commit. PR #48 consolidated the full Android check into `.github/workflows/pr-full-validation.yml`; its single runner and the unchanged official signed main Release both passed.

This document defines the rules for **all subsequent RexMee versions**. It is not a new versioned plugin protocol, APK packaging mechanism, signing credential or release channel.

## Invariants — enforce before installing Android SDK

- Exactly one expensive `pull_request` Android regression job: `RexMee Unified PR Validation`, one `verify` job. It reuses the official `build.yml` complete Python + Kotlin/JVM + Lint + unsigned APK assemble sequence; APK asset checks remain after assemble.
- An explicit allowlist contains the 30 currently approved workflows. Unreviewed `.github/workflows/*.yml` or `*.yaml` files **fail preflight**. New functionality goes into the existing canonical release test list, not a copied YAML per milestone. Any exception requires updating this policy and reviewing actual cost.
- The 27 historical branch-only YAMLs use explicit `dev/...` push selectors. They are retained for legacy branch use; **never** add a broad `dev/**` / `main` selector to these legacy workflows. Avoid developing new versions on those old branch names, since the legacy push run is additional to an eventual PR run.
- A new `RexMee/tests/check-*.py` test must be registered in the canonical `build.yml` Release suite. The 25 pre-existing tests not listed there are documented as a frozen legacy exception set in `ci-policy.py`. Any future exception is reviewed explicitly, not silently accepted.
- The signed `Build RexMee` release remains a filtered `main` push/manual workflow with original pinned signing certificate, APK-only output and no PR access to keystore secrets. Release and public-feed publisher must **never** be cancelled by the PR `cancel-in-progress` setting.
- The independent U4d public plugin feed publisher retains `cancel-in-progress: false`, release-only signing, monotonic feed sequencing, and the repository-scoped `REXMEE_FEED_PUBLISH_TOKEN`. Token values must never be logged or committed.
- PR checks run with `contents: read` and `actions: read` only. No publishing or signing secrets are consumed in PR jobs.

## 0.8.2 变更分流

- 纯文档（docs、RexMee/docs、根目录和 RexMee 顶层 Markdown）免 Android。打包进 assets 或 plugins 的文件即使同名也按实现处理。
- 保留统一 PR 检查名称与只读权限。用完整 Git 差异识别签名输入，删除、移动和混合修改不能误判。仅 publisher-inputs 与 publisher-requests（可伴文档）在原 PR 作业校验请求、目录摘要与序列、归属、版本、发布者及归档内容，不安装 Android。合入 main 免重复构建。签名仍由受保护的独立流程审核和执行。
- 代码、插件、工具或工作流与上述路径混合时保留完整 PR 校验。正式版本升级仍运行全量 main 验证、原证书签名、公开回读和保留策略。独立目录任务按实际目录及验证器影响触发。变更分支规则时先核对必需检查，路径过滤不得跳过必需检查。
- 离线矩阵覆盖文档、签名输入、实现、混合变更、目录和正式版。按提交分别记录实际运行与跳过，避免人为触发验证。

## Practical controls

1. First step of the **existing** PR runner executes `RexMee/tests/ci-policy-selftest.py`, `RexMee/tests/ci-policy.py`, and `RexMee/tests/check-ci-single-pr-runner.py`, before installing Java/Android SDK/Gradle.
2. `ci-policy.py` checks approved workflow inventory and trigger classes; disallows unauthorized PR runners/new workflows, broad historical push scopes, changed release/publisher safety gates, and unregistered new regression tests. The self-test deliberately introduces temporary violations and confirms they are rejected, without touching tracked files.
3. Inside the same runner, `ci-run-monitor.py` uses the read-only GitHub Actions REST endpoint for the PR **head SHA** and last 24 hours. Unexpected PR workflow names cause an early failure; a large daily burst (more than 60 runs) or repeated same-commit executions emits a GitHub annotation and job summary. Counts are **not** billed minutes. API failures produce warnings rather than blocking unrelated tests.
4. PR `concurrency.cancel-in-progress: true` prevents superseded PR revisions from running in parallel. Main APK signing and public-feed publication remain independent.
5. GitHub account Actions metered budget remains $0 with `Stop usage when budget limit is reached` enabled, as verified in account billing UI. This is the external hard cap for chargeable overages; the CI scripts do not change billing settings.

## Change acceptance protocol

A CI-changing PR must explicitly state why an existing workflow cannot be reused, the triggers and affected branches, secrets/permissions, expected number of Actions jobs, and expected runner-minute impact. The developer/Work must inspect the policy check and actual Actions run list before merging.

For each normal future RexMee release, record:

- All runs for the entire version cycle: unique development branch, PR number, every PR revision, every rerun/attempt, cancelled/failed/skipped jobs, final main merge SHA and signed Release run. Never substitute final head SHA counts for version-wide consumption. Record each job start/end, status, runner type, estimated rounded minutes and source links; zero-runner skips consume no job minutes. Distinguish workflow elapsed time (including queue) from job duration, and estimates from Billing actuals. The lightweight feed validation/publisher may run separately when inputs change and must be included when attributable.
- Full Python regressions, Kotlin/JVM, Lint and unsigned Release checks pass; for an APK-affecting version or manual Release also verify original certificate signing and APK-only inventory checks.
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

## December 2026 supplement — version-cycle consumption

Observed 0.7.53 / PR #52: 15 development commits; eight canonical PR records (#9–16), of which three failed on the same installer Python regression, four were cancelled (one before allocation), one succeeded. Signed Release #376 succeeded. Estimated PR runner consumption: 12 minutes; Release approximately 5 minutes from workflow elapsed time, not a Billing measurement. This exposed repeated revisions, not duplicate canonical workflows per SHA.

### Required development sequence

1. Use one unique non-legacy branch per version. Finish a coherent change set and run available offline checks before opening a ready PR. If an open PR must receive iterative work, convert it to draft first; use ready-for-review only when the candidate is complete. Draft job condition prevents allocating the canonical runner; skipped workflow records may still appear. Conversion to draft also cancels obsolete PR work through the existing concurrency group. Do not merge a draft or an unvalidated latest head.
2. The existing canonical PR job runs policy/self-tests, read-only telemetry, JDK/official feed verification, then the complete pre-Gradle Python prefix extracted from the unchanged Release workflow. The split is checked for an exact reconstruction and a single Gradle marker. Only after that prefix passes are Gradle and Android SDK configured; execute the remaining Gradle/JVM/Lint/assemble and APK asset checks exactly once. No new workflow, signing credential or runner is introduced. The signed Release test and signing steps and independent public feed publisher stay unchanged; see the later Release trigger supplement.
3. The read-only monitor also queries the dedicated PR branch from its creation time across revisions, paginated with a bounded API result. It reports success/failure/cancelled/skipped/other and attempts, warns on additional canonical records, and explicitly labels incomplete telemetry. This in-run summary is provisional; it cannot include the future Release or final job duration. Do not treat workflow records as billed minutes.
4. Before merge verify the **latest** ready head's single canonical job passed all stages. If fixes are required, return to draft, consolidate fixes, run available offline checks, and mark ready again. Normal target: one successful canonical PR job and one signed main Release job per functional version, not a hard cap that suppresses necessary regressions or failures.
5. After Release, include a version-cycle cost table in the delivery report: run ID/attempt, result, runner duration, estimated billable minutes, and totals for success/failure/cancelled/skipped; note unknowns and reconcile actual monthly Billing separately. This remains a required delivery review, not an additional Actions workflow. A CI-only governance change does not advance App version; whether Release runs is governed by the trigger supplement below. If no Release is expected, record the reason and verify no signed publication occurred.

## Release trigger supplement — no redundant signed APK publication

Use GitHub native `push.paths-ignore` only on `Build RexMee`, scoped to main. Skip automatic signed Release if **all** changed paths are within the reviewed non-APK exclusions in `ci-policy.py: RELEASE_IGNORE`: root docs, top-level Markdown in the repository and RexMee project, RexMee/docs, reviewed publisher inputs and requests, standalone PR/legacy/feed validation workflows, the three CI policy/monitor scripts, standalone Python regression check scripts, and Android JVM/instrumentation test source sets. The existing PR validation remains mandatory for CI/test changes; no test coverage is removed. The independent feed publisher and its triggers are unchanged.

All other paths trigger Release by default. In particular, production Android code/resources/assets, all `plugins/**` (including documentation in that tree, because the whole tree is packaged), Gradle/config/dependencies, catalog-generation scripts and fixtures, tools, unknown paths, and `.github/workflows/build.yml` itself must not be excluded. A mixed change with any non-excluded file requires Release. Do not use a global extension filter or exclude the whole tests/ or .github/ directory. The signed build's own YAML remains a Release input so changes to packaging or signing cannot silently skip validation; this trigger-change PR itself will therefore cause one main Release. A new regression registration that edits build.yml also conservatively triggers Release. No version increment is needed for governance-only work.

Manual `workflow_dispatch` remains available on main; permissions, full regression suite, pinned signing certificate, APK-only checks and publication are unchanged. Policy checks the exact push filter and manual trigger; offline self-tests model pure and mixed changes and reject expanded exclusions.

GitHub native path filtering has finite diff limits and is not an artifact-equivalence proof. Before merge, review all changed paths; for large/batched changes, moves/deletions from production to excluded paths, or ambiguous generated/build inputs, explicitly verify the main Release run and manually dispatch on main if an APK-affecting change was missed. Keep changes small and do not broaden exclusions without documented build-input review. Never suppress a required Release simply to save minutes.

Acceptance: one existing full PR job with policy/self-test PASS; verify normal mixed changes remain eligible, pure excluded-path changes do not request a new APK, and the first later naturally occurring excluded-only main change produces no signed build. No extra workflow or artificial verification commit is required. Until that live observation, distinguish static/self-test PASS from real-world skip evidence.

## Continuous delivery execution — incident correction after 0.7.55

The owner authorizes a version target, not each intermediate operation. The developer/Work owns the complete cycle: inspect existing code and constraints, implement the coherent candidate, run available offline regressions, submit one ready PR, follow the canonical validation, fix actual failures, merge the exact passing head, verify the signed main Release and deliver the verified APK and concise device acceptance scope. Do not stop at a status report when the next authorized action is available. Owner involvement is required for changed scope, consequential decisions outside the approved target, genuine authorization/access blockers, or final device acceptance. Do not advance to the next version before the owner accepts this one.

- Keep the draft/ready lifecycle for actual code revisions only. Never toggle draft or submit empty changes simply to query or retrigger an unchanged candidate. A draft event can cancel a valid running job; skipped draft records are not a reason to cancel or replace a running validation. When an unchanged current-head job is cancelled for orchestration reasons, verify no equivalent job is active and retry that job once through the existing Actions retry mechanism; do not retry a stale SHA or automatically repeat a failed test without diagnosis.
- Prefer repository-wide Actions records plus direct run/job detail; correlate exact PR head or main merge SHA, event, workflow, attempt and conclusion. Head-filtered, branch-filtered and repository-wide views can disagree or be delayed. An empty filtered response is not proof that a build never started, and missing records do not establish a billing problem. Do not mutate PR state on that evidence alone.
- On validation success, verify the exact latest ready head and merge without another routine owner prompt. Follow the main Release, confirm the pinned signing step, APK-only asset checks, publication, dev-latest tag/merge identity and APK asset. A skipped workflow, unsigned PR APK, or successful merge alone is not delivery. Keep existing CI cost, signing, publishing and monitoring rules intact.
- Execute continuously within the available Work/task runtime; use genuine active execution and verified tool results. If the runtime ends, permissions fail, or observation is unavailable, report the precise remaining action and limitation instead of claiming unattended progress. An automation or reminder is not a substitute for active development execution. Do not create new workflows, servers, or duplicate builds to compensate for execution interruptions.

## Formal App Release retention

Keep no more than five latest formal RexMee App Releases in the canonical App repository, sorted by numerical version tag (not creation or lexical order). The protected existing `Build RexMee` publication step runs retention only after a new official Release is published, downloaded byte-for-byte, signature verified, and its notes finalized. No additional workflow, runner, secret, PAT, tag or App version is introduced.

- Enumerate all pages and require the just-verified release to be newest and marked Latest. Validate the retained APK, digest and signature-report asset inventory; fail closed on missing or inconsistent evidence, unexpected inventory change or immutable deletion target.
- Delete only expired formal Release records by their exact Release IDs via the existing contents-write token. Preserve Git tags, commits, PRs, release candidates authorized separately, and the independent plugin catalog and package repository. Do not touch an explicitly authorized prerelease or draft as part of formal App retention.
- Verify the surviving IDs and total after each deletion; retry only readback if delayed, never a destructive call. Do not run retention after build, signing, download or release-verification failure. If retention alone fails after publication, leave the verified APK in place, investigate the reported expired release IDs and resume only retention after independently verifying the newest release (no repeated build or signing).
- The canonical offline regression exercises numeric sorting, exclusion of other release types, missing assets, wrong latest, changed inventory, immutable Releases, and stale readback. CI must retain the post-verification placement and exact repository scope.
