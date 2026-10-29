# RexMee UI-02 — Search & Resource Details

**Status:** implementation candidate, not yet Android device accepted  
**Version:** `0.4.2-ui02` (`versionCode` 15)  
**Base:** accepted UI-01 icon-fix implementation `0.4.1-ui01-iconfix`

## Changes

- Adds `ui/SearchWidgets.kt`: reusable native, color-token-based search input, action buttons, compact panels, chips and section typography. Light/dark use the same dimensions.
- Replaces the oversized Search screen controls with a compact field, a real single-provider capability indicator, page-scoped result count and no-poster cards.
- Clicking a result opens an in-app Resource Detail view. Full original title, thread ID, source and real tags remain visible there, separate from the search listing.
- Links and App share commands are never fabricated: the existing `HmxzSource` WebView extraction continues unchanged. A single extracted item can be copied directly; multiple items use the existing selector. No raw App command is printed into every result card.
- An extracted resource is explicitly **not validated** and **not transferred**. Locked threads offer existing quick-reply/CAPTCHA flow. Already replied threads can be inspected without reposting.
- Adds pure `core/SearchPresentation.kt` for observed-state labels, with smoke tests for unchecked, reply-required, login-required, URL, App command and both types.
- Preserves AI profiles, all five configurable destinations, all non-Search pages, site cookies and persistence stores.

## Testing conducted locally

- `tests/run-core-smoke.sh`: PASS, including UI-02 state labels.
- `tests/check-nav-icon-source.py`: PASS; UI-01 accepted icon geometry unaffected.
- ZIP CRC/structure checks: pending packaging step.
- Android CI `:app:testReleaseUnitTest :app:lintRelease :app:assembleRelease`: **not yet run**.
- Real-device UI, live Hmxz search / locked replies / App share extraction: **not yet run**.

## Guardrails

- Package `com.rexmee.app`, label `RexMee`, launcher assets and original fixed Release certificate unchanged.
- No Debug APK; `.github/workflows/build.yml` remains unchanged.
- No automatic share transfer and no Quark third-party API integration claims.
- UI-02 must not be considered accepted until signed CI Release and real-device search/detail regression pass.
