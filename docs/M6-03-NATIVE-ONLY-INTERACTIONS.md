# RexMee 0.6.6 — Native interaction boundary

Candidate: `0.6.6-m6-03-native-only-shell`, versionCode **43**. Previous known head `1c8fc35695594a16973fb27e09855eba144df5eb`.

## User-visible changes

- Remove all full-page official-website screens from **来源** and **网盘** navigation, as well as legacy browser back/forward/refresh/external toolbars.
- Existing source plugins retain validated HTML parsing using an **offscreen, host-locked Android WebView** behind opaque RexMee Android UI, not a displayed browser. Existing native search results, detail, share-copy, reply selection and captcha-confirm dialogs remain.
- Source login/authorization entry, drive connection entry, and unsupported operations display native AlertDialog with honest limitations. No password, Cookie scraping, impersonated QR login or false session state.
- For Quark, existing `.rxp` declares only `WEB_LOGIN`, not file list, storage quota, upload or transfer permission. **No native Quark login/file API or transfer capability added.** See official Quark terms regarding advance permission for third-party automated operation.
- Bookmarks no longer automatically open websites; share link action copies an actual validated link instead of launching browser.
- Background source search has a 25s timeout. Plugins and existing saved local state are preserved.

## Verification

25 Python source checks **PASS** and full Kotlin plus simulated DOM/JS core smoke **PASS**.
ZIP integrity **PASS**; included Quark, HMXZ, and app-art binary resources unchanged.
Full Android release build, original fixed-signature verification, real-device UI and site auth/CAPTCHA workflow are **PENDING**: dispatch new main-branch workflow run.

Source ZIP Git blob: `f5387f3df0c76cb3b674c139e54d63b7c3479ff8`.

## Remaining milestones

1. Provider-specific consented native authentication adapters for sources, with actual CSRF/2FA/captcha/error handling.
2. Quark / other cloud-drives provider-authorized file list, destination selector and transfer APIs; until authorized, capability intentionally unavailable.
3. Device verification that background WebView DOM hydration is still functional for the enabled resource-site plugins.
