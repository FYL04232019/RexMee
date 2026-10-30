# M6-09 WebView touch/focus hotfix

Version 0.6.12-m6-09-webview-touch-focus, versionCode 49. Package remains `com.rexmee.app`.

Reported on 0.6.11 for three independent websites (海绵小站/HMXZ, Filmy-Hub, HDDUCK): taps and scrolls may snap back to top; a touched on-screen item may behave as if an unrelated element at the top were selected.

## Root-cause candidate
In 0.6.11, the shared SourceAuthDialog added a global View.OnTouchListener. For EVERY MotionEvent.ACTION_DOWN it unconditionally called `requestFocusFromTouch()` on the WebView. Touch-forced focus has a documented history of unintended WebView scroll-to-top behavior. This is a shared container-level source of interference affecting all providers.

## Change
- Remove the WebView-wide OnTouchListener and all per-touch focus changes.
- Acquire native WebView focus **once**, after the dialog and IME flags have been configured and before initial navigation. Subsequent touches are owned by the Android WebView and the live website.
- Preserve window flag `FLAG_ALT_FOCUSABLE_IM` clearing and `SOFT_INPUT_ADJUST_RESIZE` for HTML inputs, viewport settings, back/forward/reload, SSL and same-origin restrictions, and CookieManager persistence.
- Do not intercept, remap, synthesize, or modify touch events or DOM, nor inject JS, nor manipulate scrollTop/scrollTo.

## Acceptance and uncertainty
- CI: Release compile, lint, fixed-signature APK verification.
- Real device: scroll long HMXZ thread, tap lower links; Filmy-Hub posters/menu; HDDUCK links and forms. Verify no jump-to-top, no phantom top-element clicks, and no keyboard regression.
- A successful build DOES NOT establish that touch hit-testing is fixed. If position mapping remains wrong, capture short interaction reproduction and Android WebView version before adding another layout or rendering workaround.
