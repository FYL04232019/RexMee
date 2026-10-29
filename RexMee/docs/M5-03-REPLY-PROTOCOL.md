# M5-03 — User-confirmed site replies through independent plugin rules

**Candidate:** 0.5.3-m5-03-reply-protocol, versionCode 29, based on M5-02 Android import fix.

- Schema v3 extends v2 read-only rules with `replyRules`: six CSS selectors, exact same-origin POST path template, exact CAPTCHA-image path and up to 20 on-site quick reply options.
- The first-party Hmxz v1.2.0 rules are supplied as an independently replaceable `.rexplugin`. Search and extraction behavior is preserved; no plugin executable code is imported.
- Native RexMee UI now builds prefill, CAPTCHA image capture/refresh, exact form POST and option verification from the active plugin rules. Selecting a reply never submits it. The only submit trigger is the user's explicit **提交回复** tap; the host verifies the live form/action/selected option again.
- Submission means **request sent to website**, not proven forum success. RexMee reopens/reloads the actual thread and extracts newly visible links. No duplicate automatic POST, CAPTCHA solving or success fabrication.
- External v1/v2 plugins continue to work unchanged, without granted reply permission; new v3 plugins need explicit user enablement and must declare QUICK_REPLY and read rules. Plugin ID Hmxz remains constrained to the official origin/search endpoint.
- Critical limitations: Captcha support assumes a real image rendered in the forum's native form. The protocol covers this form shape only, not arbitrary forum login/JS challenges. `HmxzSource.kt` retains legacy methods for old smoke tests, but the native reply UI uses `SiteReplyRules`.
- **Validation:** Kotlin contract and source/UI regressions, simulated DOM and syntax tests. Android signed Release build, real user session/manual CAPTCHA acceptance remain unverified.

App ID `com.rexmee.app`, Release fixed-signature workflow, all installed accounts, cookies and UI navigation remain unchanged.
