# M5-02 Android plugin import compatibility hotfix

**Source version:** `0.5.2-m5-02-importfix`, `versionCode 28`.
**Reissued Hmxz plugin:** `1.1.1`, schema 2, single `manifest.json` ZIP entry.

## User-reported failure
On Android the M5-02 `.rexplugin` import produced `Syntax error in regexp pattern near index 21`. The host's `SiteReadRules.init` compiled `/[a-zA-Z0-9/_-]*\\{id}\\.[a-zA-Z0-9]{1,8}`. Java regex accepted the expression in local JVM smoke tests, but Android's regex engine rejected the unbalanced literal closing brace.

## Fix
Validate the `{id}` marker using a **literal** split, then separately validate the path prefix and extension. This does not compile a regexp containing the braces and preserves original strict same-origin checks, numeric ID validation and URL restrictions. Reissue builtin and external rule packages at `1.1.1` for unambiguous versioning.

## Impact and rollout
- **This is a host APK bug.** Re-downloading/reimporting the old plugin into `0.5.1-m5-02` cannot fix it. A new signed Release APK built from this source is required before importing the repaired plugin.
- No JavaScript execution privileges, automatic replies, CAPTCHA bypass, or broad network access were added.
- This source contains the full M5-02 plugin architecture; the plugin file can also be extracted independently. App ID `com.rexmee.app`, signing key, and Actions workflow are unchanged.
- Local Kotlin/JVM core tests and static Android-regex portability checks are necessary but not equal to an Android installation test. Verify real-device import after the signed build.
