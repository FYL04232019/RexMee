# M6-07: WebView keyboard focus in source authentication dialog

Version: 0.6.10-m6-07-auth-ime (versionCode 47). No package, release signing, session or login-flow changes.

Observed on device in 0.6.9: HDDUCK site login page renders in the native AlertDialog, but tapping the username/password HTML inputs does not show Android's soft keyboard.

Fix:
- Give the embedded WebView explicit touch-mode focus and request focus on a touch-down while allowing normal website touch events to propagate.
- After AlertDialog.show(), clear its FLAG_ALT_FOCUSABLE_IM window flag, which can prevent a WebView-only dialog from interacting with the IME.
- Set SOFT_INPUT_ADJUST_RESIZE to keep the dialog navigable when the keyboard is visible; keep initial keyboard hidden until the user taps an input.

Regression boundaries:
- No per-tab login checks or background auth requests.
- No credential interception, storage, fake login or change to same-origin HTTPS and TLS policy.
- No change to original CookieManager session persistence or interrupted-operation retry.
- Preserve com.rexmee.app, fixed signing and main-branch automatic publishing.

Acceptance:
- Release tests, lint and signed APK build in CI.
- Phone: source -> HDDUCK -> 登录 / 授权 -> tap username and password -> keyboard appears, input works, switch between fields and submit. Test Filmy-Hub separately.
