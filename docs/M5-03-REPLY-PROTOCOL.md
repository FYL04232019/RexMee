# M5-03 — Site plugin reply protocol (source candidate)

**Version:** `0.5.3-m5-03-reply-protocol`, versionCode 29. Baseline: M5-02 Android plugin import hotfix `0.5.2`.

## Plugin ABI v3
- New optional `replyRules` with six bounded selectors, a site-local exact POST path template, captcha image path and up to 20 on-site quick-reply options. Permissions require `QUICK_REPLY` plus existing read-only thread/search/share rules. v1/v2 packages remain supported.
- New host-owned `SiteReplyRules` validates all inputs and generates predefined, site-bound JavaScript from escaped data strings; no third-party executable JavaScript, DEX/JAR or native API bridge.
- Hmxz rules moved to downloadable `plugins/RexMee-HMXZ-v1.2.0.rexplugin`, also bundled in the app as `assets/plugins/hmxz.rexplugin`. Existing M5-02 DOM parsing, search cards and read-only detail check remain.
- The native reply dialog now uses current-plugin options and selectors, captures/refreshes the real captcha image and gates form submission behind explicit **提交回复**. Rechecks original site, POST method, exact action path, selected on-page option and page origin at submission time. Only one request is queued on explicit submit; the host does not solve CAPTCHA.
- Post-submission status is `SUBMIT_REQUESTED` (not verified success). The app returns to the real original post and verifies actual visible shares before showing a copy action.
- Older `HmxzSource.kt` reply scripts remain for backward compatibility in old tests but are no longer used by the UI. Third-party v3 plugin forms must match the constrained protocol; arbitrary forum actions are not supported.
- Identity, fixed-signature CI workflow, existing data/cookies, search/AI/Nav UI and share link validation unchanged.

## Validation
- 11 individual Python source regressions passed; `ReplyRulesSmoke.kt` passed with negative safety cases; `check-reply-generated-dom.js` passed with matched/changed action, altered option, wrong-origin and no-implicit-POST checks; generated reply scripts passed `node --check`. Existing Kotlin core, plugin and read-rule tests plus generated read-only DOM smoke passed in prior partial execution.
- Full sequential `run-core-smoke.sh` execution was interrupted by environment timeout, so a full uninterrupted suite PASS is not claimed. Android `testReleaseUnitTest`, `lintRelease`, `assembleRelease`, fixed-signature Release build, and live logged-in forum acceptance remain **pending**.
