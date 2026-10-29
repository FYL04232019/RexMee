# M6-01 — Mobile WebView redirected to download promotion

Screenshot on Android: starting official `https://pan.quark.cn/` from the embedded WebView ultimately lands at `https://h5.sm.cn/blm/mobile-entry-97/...`, a promotional app-download page, not a successful web login. A standalone WebView cookie jar is not known to inherit the signed-in Quark mobile app session.

## Fix
- Keep the first-party drive manifest as-is, with `baseUrl: https://pan.quark.cn/`.
- Add explicit choice between ordinary mobile browser and desktop-web UA mode. Desktop mode uses the installed WebView Chromium version in a browser UA, not Quark's mobile app UA; it may still count as a new PC/browser login or be rejected.
- Detect and stop the observed HTTPS mobile-promotional redirect. Display a warning and let the user explicitly try desktop mode; in desktop mode, offer external official browser as a manual fallback.
- Never mark the account as authenticated based on page redirect. Existing two-step manual verification for login and phone/PC/TV remains unchanged. No automatic login, CAPTCHA, Cookie extraction, desktop mode activation or account file reads.
- Scope this to explicit drive-login WebViews; all existing resource-site WebViews stay in their original mobile mode.

## Verification
Pure Kotlin redirect/UA unit test and Python source checks validate the routing. The M6-01 smoke suite covers unrelated resource-site parsing as well. GitHub Actions Android Release, actual desktop web login, and effects on the user's existing phone/PC/TV logins require subsequent live verification. **No assurance of zero session conflicts.**
