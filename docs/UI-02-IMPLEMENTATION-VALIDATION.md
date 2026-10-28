# RexMee UI-02 — Search and resource details

**Status:** implementation candidate; awaiting GitHub Release build and device acceptance.
**Version:** 0.4.2-ui02 (versionCode 15)
**Base:** 0.4.1-ui01-iconfix, accepted for navigation icons.

## Scope
- Introduce theme-aware native widgets for the Search page (input, compact cards, badges, actions).
- Preserve the authentic Hmxz WebView search, login, reply/CAPTCHA and share extraction paths.
- Results use compact text cards without fabricated posters or metadata; click a result for a separate detail view with its real title, source and tags.
- Result status is derived from real observed post state. Share URLs and App share commands are distinguished, with clear unverified wording.
- Detail view provides copy/share selection and original-post inspection. No external API transfer or false completion state.
- Five configurable navigation destinations, signed Release certificate, application name and ID, site data and AI profiles are unchanged.

## Tests completed
- Kotlin core smoke tests including SearchPresentation states: PASS.
- UI-01 nav icon structure check: PASS.
- ZIP CRC, build version and protected icon/business asset comparison: PASS.

## Acceptance pending
- GitHub Actions: testReleaseUnitTest, lintRelease, assembleRelease, permanent-signature verification.
- Real-device light and dark theme, search input, genuine Hmxz results, detail/back, known share command copy, and locked-post reply regression.

Do not treat local source tests as an Android build or device acceptance.
