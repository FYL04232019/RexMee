# M6-01 web login UI simplification (v0.6.2)

**Version:** `0.6.2-m6-01-simple-login`, versionCode 39. **Previous:** `0.6.1-m6-01-web-login-redirect` at `e7374a7f079203ef58acc476e82d0f3b9877a513`.

## Changes
- Remove the two unnecessary controls **手机、PC、电视均保持登录** and **检测到顶号 / 登录冲突 → 暂停**, their confirmation dialogs, and the old pause-reset UI.
- Remove the obsolete pause gating from official drive login and bookmarked official drive homepages.
- Preserve `我已在网页确认登录可用` as a *user-attested* website-availability hint, not proof of authorization or device coexistence.
- Migrate existing local status without deleting cookies: legacy `DEVICES_CONFIRMED` => `WEB_REPORTED`; legacy `PAUSED` => `NOT_STARTED`, so no hidden login restriction survives.
- Continue to allow explicit mobile/desktop WebView browser modes and detect official-site promotional download redirects; no automated login, Cookie extraction, drive file access or transfers.
- Existing `com.rexmee.app` app ID, icons, original fixed release signing workflow, bundled Quark plugin ZIP and all resource-site plugins unchanged. This is a new signed APK candidate (not a plug-in-only change).

## Validation
- All 21 Python source and UI regression checks: **PASS**.
- Complete Kotlin core and generated JavaScript/mock-DOM smoke suite: **PASS**.
- Source ZIP integrity: **PASS**; 227015 bytes, blob `77ed980b47177f16f27371e54c67af376a0e2333`.
- **Android release, CI signing and on-device UI check: PENDING**; a new `workflow_dispatch` is required to build this newer commit. Neither existing signed APK nor user device has been modified by this commit.

This is not a claim about Quark server-side session or membership limits; website authentication still follows the official service.
