# RexMee M5-02 — Independently updateable read-only site plugin parsing

**Candidate** `0.5.1-m5-02` / versionCode `27`; baseline `0.5.0-m5-01`; original `com.rexmee.app` identity, icons, fixed-signing workflow and data preserved.

## Completed

- `.rexplugin` schemaVersion 2 adds a restricted `readRules` manifest: selectors for actual search results, original-post body, author, visible warnings, shared URLs and Quark App commands, plus a fixed canonical numeric thread URL template.
- A common host-owned `SiteReadRules` engine generates escaped, origin-locked *read-only* page extraction scripts. Plugins contain no executable JS/DEX/JAR, WebView bridge or native privileges.
- Hmxz rules ship as a standalone `examples/hmxz-v2.rexplugin` and bundled asset `assets/plugins/hmxz.rexplugin`, replacing the two Hmxz-specific embedded DOM extraction scripts. Users can import an updated **same-domain Hmxz v2** rules file without reinstalling the APK; **恢复内置规则** resets to bundled defaults.
- Explicitly enabled external v2 site plugins can now parse their own real search-result cards and inspect one selected original thread at a time. Search cards stay title, origin, optional poster and tags only. Detail view displays real recognized Quark links/commands with tap-to-copy.
- Existing first-party Hmxz manual quick replies, CAPTCHA and user-confirmed form submission remain in the host unchanged. No external plugin can POST or bypass verification. Generic share providers or cloud transfers are not claimed.
- v1 navigation-only packages remain valid; untrusted imported v2 packages are disabled by default and restricted to exactly one declared HTTPS origin.

## Verification

- Kotlin core and v2 contract tests, source UI regressions, origin/thread validation, security checks, generated JavaScript syntax and simulated DOM parsing (author, share URL, App code, reply gate): PASS.
- Signed Android Release build, real logged-in site behavior, and user on-device acceptance are **not yet verified**.
- M5-03 is needed to design the guarded, user-confirmed external-plugin reply/CAPTCHA protocol; the host is *not yet* fully empty.

Full implementation and schema documentation is packaged in `RexMee-source.zip` → `RexMee/docs/M5-02-READ-ONLY-PLUGIN.md`.
