# RexMee M6-01 — Quark Web login foundation and multi-device safety (source candidate)

**Version**: `0.6.0-m6-01-drive-web-login`, versionCode **37**. Base: `d81e7c9552bcb5d1e5fd9aff1bfb34bc60d107df`.

## Implemented
- First bounded **drive-plugin** manifest schema 1, separate from resource-site plugins: `kind=drive`, `WEB_LOGIN` only, no arbitrary scripts, file API or share import privileges.
- Built-in Quark drive package at `app/src/main/assets/drive_plugins/quark.rxp`, also distributed as `plugins/drives/Quark.rxp`. Official origin is `https://pan.quark.cn/`; the same binary is used in both locations.
- New native drive-plugin UI in the existing **网盘** tab: optional import of independently packaged drive plugins; explicitly confirm official WebView login opening; user-attested web login and then phone/PC/TV session check; local PAUSED on reported logout/eviction; manual reassessment. Reopening the login site invalidates old confirmation. A paused login remains paused across enable toggles and plugin updates.
- WebView persists normal site cookies using existing CookieManager without accessing, exporting, injecting or clearing them; no Android App/desktop client impersonation, automatic relogin, CAPTCHA or QR bypass.
- Packaged plugin updates must preserve stable ID, HTTPS site origin and capability, and increase version; imports are bounded ZIP with only root `manifest.json`. New non-bundled plugins start disabled.
- Existing identity (`com.rexmee.app`), fixed Release-only signing configuration, navigation and source-site plugins remain intact.

## Validation
- `DriveLoginSmoke.kt`: PASS for HTTPS/origin/capability validation and state transitions.
- Android-specific `DrivePluginStore.kt` compiled against minimal test stubs to catch Kotlin syntax/reference mistakes; this **does not** replace Android Gradle compilation.
- All **20** Python source/static checks: PASS; ZIP integrity checks: PASS.
- Full core M5 Kotlin/JS regression script **timed out**, not counted as PASS. CI `:app:testReleaseUnitTest`, `lintRelease`, `assembleRelease`, fixed certificate check and phone/PC/TV real-device acceptance are still **pending**.

## Important safety limit
The official Quark website displays QR/phone/WeChat login options, but a WebView may still consume a server-side device slot. RexMee does **not** claim it can prevent remote logout or verify other devices automatically. The two confirmation stages represent the user's explicit reports only. M6-01 cannot list personal files, choose directories or transfer shares.
