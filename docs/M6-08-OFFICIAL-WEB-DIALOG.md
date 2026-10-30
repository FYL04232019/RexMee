# RexMee M6-08 · Official website dialog experience

## Version
0.6.11-m6-08-official-web-dialog, versionCode 48, package `com.rexmee.app`.

## Changes
- Replaces the fixed 410dp WebView within the authentication AlertDialog with a large native Android Dialog, approximately 90% of the screen height and nearly the whole phone width (capped at 720dp on tablets).
- The embedded official WebView fills available vertical space through LinearLayout weight, and resizes with the Android keyboard instead of clipping under a fixed-height page.
- Keeps website HTML, forms, cookies, user-agent and JavaScript under website control, with no DOM rewrite, credential capture or invented auth success.
- Enables pinch zoom with hidden zoom buttons; honors mobile viewport metadata and browser-style page navigation.
- Provides native back, forward and refresh controls. Android Back traverses WebView history before dismissing the dialog.
- Shows real page loading progress, origin host, and network/HTTPS/cross-origin errors. Blocks unrecognized cross-domain login/SSO rather than silently treating a different website as trusted.
- Accepts canonical www/non-www redirects only; other subdomains still require a dedicated approved adapter. Does not expand permissions or enable third-party cookies.
- Preserves Android WebView persistent session, manual **完成并重试** action, and the earlier rule of no authentication checks when switching sections.
- Does not add file upload/download or automatic browser cookie sharing; browser parity is best effort within the WebView architecture.

## Required validation
Android Release compile, lint, original signing certificate and package identity, plus phone testing: HDDUCK, 海绵小站, Filmy-Hub; navigation, viewport, keyboard resizing, login, session reuse, and blocked external SSO notice.

## CI
The feature branch is CI-only; dev-latest release remains exclusively on main. Restore main-only CI trigger before promotion.
