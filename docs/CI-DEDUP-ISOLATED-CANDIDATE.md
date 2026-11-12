# RexMee CI deduplication — accepted historical record

**Status: PASS / merged on 2026-11-12 UTC.** PR [#48](https://github.com/FYL04232019/RexMee/pull/48) consolidated repeated PR Android validation. This document preserves the incident and acceptance evidence; new development must use [CI-LONG-TERM-GOVERNANCE.md](./CI-LONG-TERM-GOVERNANCE.md), not the legacy staged workflow pattern.

## Incident

On 2026-11-12 UTC GitHub returned 333 RexMee Actions runs, including 9–12 workflow runs for some single source commits. Ten historical U1/M6 workflows repeated the same Android SDK setup, historical Python regressions, JVM/Lint and Release assemble. This drove up metered usage, although the user's GitHub billing screenshot showed $0 actual charge.

## Implemented in PR #48

- Ten historical validators no longer trigger on PR changes; their original explicitly named `dev/...` push validation remains.
- The main-targeted `RexMee Unified PR Validation` runs the exact historical Python/JVM/Lint/unsigned Release command sequence from the production `build.yml` once per PR revision.
- PR cancellation only affects superseded PR checks. The independent signed main APK Release and U4d public plugin-feed publisher remain unchanged, including the original signing certificate.
- Verification: [one PR workflow and one full Android validation job, PASS](https://github.com/FYL04232019/RexMee/actions/runs/43297791525).
- Verification: [merged-main original APK Release build, PASS](https://github.com/FYL04232019/RexMee/actions/runs/43298650798).
- Cost-governance Issue [#47](https://github.com/FYL04232019/RexMee/issues/47) closed after passing.

## Subsequent prevention

The accepted deduplication alone cannot force future developers to keep one PR Android workflow. The separate **long-term governance** update adds an explicit workflow allowlist, regression registration rules, offline policy self-tests and read-only fan-out telemetry inside the same PR runner. It must be tested and merged independently before being called accepted.

Historical values and results here describe the previous incident, **not a standing guarantee of a fixed percentage reduction in billed minutes**. Monitor actual subsequent PR runs and account Actions usage.
