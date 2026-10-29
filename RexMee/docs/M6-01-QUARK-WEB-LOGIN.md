# M6-01 — Quark Web login and manual multi-device safety gate

Candidate: `0.6.0-m6-01-drive-web-login` / `versionCode 37`.

## Scope

- First-party data-only drive plugin: `app/src/main/assets/drive_plugins/quark.rxp`; separately distributed as `plugins/drives/Quark.rxp`, same bytes. `kind=drive`, `schemaVersion=1`, stable ID `quark`, `WEB_LOGIN` capability **only**.
- `DrivePluginSpec`, `DrivePluginStore`, and `DriveLoginGuard` form a separate drive-plugin namespace. Imports are bounded ZIP packages containing exactly root `manifest.json`. An imported plugin is disabled by default. Updates preserve ID, origin, and capabilities, reject downgrade, and require explicit user selection.
- New drive UI: the user explicitly confirms before opening official `https://pan.quark.cn/` in the existing Android WebView. No custom user-agent impersonation, password collection, cookie extraction/injection, QR bypass, automatic sign-in or logout.
- Two-step **user attestation**: confirm the official web drive can actually be used; then manually verify phone, PC and TV are all still logged in. These are user reports, **not** automated server-login checks, and do not guarantee ongoing sessions.
- User can mark a conflict and pause new login-homepage opens. This local pause persists through plugin enable toggles and updates. Re-evaluation is manual and resets confirmations. Existing cookies are left untouched. Browser manually opened again requires fresh device confirmations.
- No cloud file listing, transfer, upload, API calls or privileged drive operations. A webpage being usable does not imply that RexMee has file-management authorization.
- Existing resource-site `.rxp` ABI, Filmy-Hub/海绵小站 source rules, application ID `com.rexmee.app`, original fixed Release-signing workflow, app icon, navigation and cookies unchanged.

## Known limitations and safety notes

- The official Quark web flow is rendered in Android WebView. Quark may classify that browser session as an additional device. The app **cannot guarantee** no server-side session eviction. Login via external QR, phone or WeChat depends on the official page and WebView compatibility.
- Android WebView cookies are shared within this application; the new drive plugin does not get raw cookie access. It cannot read active sessions on the user's other devices.
- A user-reported paused state protects M6-01 drive-homepage launches, including the app's generic saved-bookmark entry for the same origin/root. It does not control the external Quark app or arbitrary system browsers.
- Full Android Gradle Release build, fixed-signature check, real Quark login, and the phone/PC/TV concurrency check still require CI and on-device validation.

## Checks

- `tests/DriveLoginSmoke.kt`: HTTPS-only validation, restricted capabilities, identity/version comparison and safety-state transitions.
- `tests/check-drive-login-source.py`: packaging, UI connection, session state, non-extraction of cookies and version/package invariants.
- Existing Python source regression checks were run. Original M5 Kotlin/JS smoke tests are unchanged other than including the new drive core, but the full run timed out in the execution environment and is not claimed as PASS here.
