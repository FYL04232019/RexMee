# RexMee M5-07 — Android Kotlin compile hotfix

2026-10-29. Original all-platform shares source candidate `0.5.10-m5-07-all-platform-shares`, versionCode 36.

## Failing CI evidence

- Workflow: `Build RexMee`, GitHub Actions run [40816772198](https://github.com/FYL04232019/RexMee/actions/runs/40816772198), commit `3c83adafc8f01288d1f3af1f9803bf7cd39e8622`.
- Failed at `:app:compileReleaseKotlin`, `SitePluginStore.kt:359:13`, Kotlin `Unresolved reference 'SiteTabbedShares'`.
- The class exists in `app/src/main/java/com/rexmee/app/core/SiteTabbedShares.kt`, but the Android storage file omitted `import com.rexmee.app.core.SiteTabbedShares`.
- This is a source compilation error, not a signing-key, GitHub Actions or plugin-suffix issue.

## Change

- Restore that single explicit Kotlin import in `SitePluginStore.kt`.
- Add `tests/check-tabbed-import-source.py` to detect missing imported model in the Android storage manifest parser.
- `RexMee-source.zip` rebuilt from the original version and changed only three source-archive entries (the import, the build correction documentation and the new test). Fixed signing workflow, application ID, versionCode, and both distributed `.rxp` plugins are unchanged.
- Archive blob SHA-1: `e6c6e0a9539845d7d5e3409c7ec13cd145b420d6`, size 213275 bytes.

## Validation

- Complete core Kotlin and generated JS smoke suite: **PASS**.
- All 19 Python source regression checks: **PASS**.
- Corrected ZIP integrity, contents and Git blob hash: **PASS**.
- **Android Gradle compile, signed Release, CI and real-device acceptance: not yet re-run.** GitHub Actions must be dispatched again on updated `main`. Reusing a failed run or re-running its old SHA would build the unpatched source.
