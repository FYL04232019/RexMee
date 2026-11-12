# RexMee CI single-run optimization — U4d-based candidate

Status: **code prepared in an isolated branch; no PR or GitHub Actions runs started; not CI accepted or merged.**

## Baseline and scope

- Source base: private RexMee main at `c44be84147aa93cb095aa1dab08893bc144eec49` (PR #46 / 0.7.50 U4d merged).
- Existing `Build RexMee` run [43292224639](https://github.com/FYL04232019/RexMee/actions/runs/43292224639) and U4d feed publishing run [43292224617](https://github.com/FYL04232019/RexMee/actions/runs/43292224617) both succeeded. The original fixed APK signature check and APK-only release remain managed by official `build.yml`.
- Separate from [CI cost-governance Issue #47](https://github.com/FYL04232019/RexMee/issues/47). This branch does not touch PR #46, the signing key, original `.rxp`, app code, or public feed repository.

## Facts behind the change

On 2026-11-12 UTC, 333 workflow runs were created for RexMee, including repeated 9–12 runs per source SHA. Ten older U1/M6 validation YAMLs each included `pull_request` and a complete historical Python/JVM/Lint/unsigned Release validation. Their overlapping triggers created unnecessary duplicate Android jobs.

## Candidate change

1. Add `.github/workflows/pr-full-validation.yml` as the **single canonical expensive** main-targeted PR job. Its path filters cover `RexMee/**`, `plugins/**`, `tools/**` and `.github/workflows/**`.
2. Retain the exact complete historical test command sequence by extracting the `Test release, lint release, build unsigned release` step from the merged official `build.yml`; this already includes all U4d checks. It executes once per PR revision, preserving `gradle clean :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease` and the post-assemble `check-m6-107a-u4a-apk-assets.py` gate.
3. Install Android SDK/JDK/Gradle once, validate the original .rxp checksums and feed generator, and compile (not invoke with secrets) the original detached-signature signer source.
4. Remove *only* `pull_request` triggers from ten historical U1/M6 validators. Keep their explicit development-branch `push` triggers and complete legacy job bodies for historical branch reviews.
5. Add `concurrency.cancel-in-progress: true` only to this PR validator so outdated PR revisions can be stopped; the merged U4d public feed publisher uses `cancel-in-progress: false` and the official signed APK Release stays independent.
6. Add `RexMee/tests/check-ci-single-pr-runner.py` source gate to prevent accidental re-introduction of multiple complete PR Android runners.

## Safety/approval and acceptance

- Release signing secrets must never enter the PR job; the job has only `contents: read`.
- No reduction in historic Python, Kotlin/JVM, Android Lint, unsigned Release compile or APK asset-check coverage.
- No changes to RexMee's private visibility, pinned certificate identity, protected release, U4d publisher, public feed signature/sequence or original plugins.
- **No automated CI has run on this candidate yet.** Before merging, review any branch-protection required check names that refer to the ten retired PR validation workflows; migrate their required checks to `RexMee Unified PR Validation / Full regression / JVM / lint / unsigned APK` if necessary. A real PR run must validate exactly one expensive Android job and the unchanged full regression outcomes.
- A new PR may itself trigger checks due to historical workflow resolution rules. Only open the validation PR when the user is ready to spend Actions minutes for one controlled acceptance cycle.
