# M6-01 mobile-web login redirection compatibility patch

**Release candidate:** `0.6.1-m6-01-web-login-redirect`, versionCode 38.
**Base commit:** `bc5d1da57145a6b7ebaf14cb171f467973beede1`
**Uploaded source blob:** `5da916ceadd767f67580a489799e4fb70cc87ddd`

## User-reported defect

On Android, the Quark official web portal `https://pan.quark.cn/` redirected the normal mobile WebView to an `https://h5.sm.cn/blm/mobile-entry-97/...` "立即下载" promotion. This is **not** an authenticated drive page.

## Source changes

- Preserve Quark's bundled data-only `Quark.rxp`, its official HTTPS origin and existing login/session-guard protocol.
- On deliberate drive-login launch, explicitly offer **普通手机版** or **桌面网页版** after warning that a desktop browser UA may be counted as another browser or PC session and could cause phone/PC/TV login conflicts.
- Only after the user selects desktop mode, use the installed WebView Chromium version for a generic desktop Chrome browser UA; do not mimic the native Quark mobile app or automatically log in.
- Detect the specifically observed `h5.sm.cn/blm/mobile-entry-` HTTPS promotion on main-frame navigation or loaded page and warn that authentication **has not happened**. With explicit user action, offer desktop retry or external official browser.
- Leave all site-search/detail WebViews, Android identity, fixed signing key workflow, App icon, plugins and WebView cookies unchanged.
- Existing manually reported login and three-device checks remain required and are not inferred from page navigations.

## Verification

- `DriveWebLoginPolicySmoke.kt`: PASS (desktop UA, real/false-flag promotion URL cases).
- 21 Python source regression checks: PASS.
- ZIP integrity and unchanged built-in Quark plugin bytes: checked.
- A full single-run Kotlin/JavaScript core smoke was attempted but its compilation exceeded the runtime limit, so full-suite PASS is **not claimed**.
- Android Gradle `testReleaseUnitTest`, `lintRelease`, signed APK, mobile website redirection and phone/PC/TV session coexistence must be verified in a new GitHub Actions run and on an actual device; desktop login is a compatibility experiment, not a promise of success.

**Important:** Repository plugin distribution files `plugins/Quark.rxp`, `plugins/FilmyHub.rxp`, `plugins/HMXZ.rxp` remain unchanged. Updating this source ZIP requires a **new main-branch workflow_dispatch**, not a rerun of an old SHA.
