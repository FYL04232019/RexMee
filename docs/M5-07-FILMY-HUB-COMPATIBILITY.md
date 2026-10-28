# M5-07 — Filmy-Hub second-site plugin evaluation

**Date:** 2026-10-29

## Verified website characteristics

- Site: https://filmy-hub.com/
- Public search page: https://filmy-hub.com/search ; the live keyword-query parameter and actual DOM search-result selectors have **not** been verified.
- Public detail sample: https://filmy-hub.com/detail/317326 ; page exposes buttons labelled **夸克网盘** and **115 网盘**. The links behind these buttons have **not** been verified, and site account access may be needed.
- Different from Xiuno: catalog pages use `/search` and `/detail/<number>`, not `/search.htm` and `/thread-<number>.htm`.

## Compatibility with unmodified M5-06 host

- `SitePluginStore` accepts schema v1/2/3 ZIP packages consisting of exactly one root `manifest.json`. Newly installed external plugins start disabled.
- `SiteReadRules` currently requires `searchPath` to match an `.htm` path and a thread path with `{id}` followed by a file extension. Extraction also recognizes Quark shares only; it does not implement 115 links.
- As a consequence, M5-06 **cannot** natively parse Filmy-Hub search and detail pages using an external `readRules` manifest alone. A fully functional M5-07 adapter requires a **generalized host ABI** and verified site page structures, followed by a new host release. Do not misrepresent this as completed.

## Supplied artifact

`plugins/RexMee-FilmyHub-v0.1.0.rexplugin`: independent ZIP with one JSON manifest declaring `OPEN` only, matching site HTTPS origin and no guessed query format or unverified selectors. Allows installing/enabling/opening the Filmy-Hub website in RexMee without changing the APK.

- ZIP integrity and schema checked locally.
- M5-06 Kotlin `SitePluginSpec` and `SitePluginRegistry` checks passed (default disabled; enable/open allowed; native search correctly rejected).
- Android device import, dynamic web search, and link extraction were not verified.
- No APK, `RexMee-source.zip`, package ID, signing workflow, cookies or existing site plugin changed.

**M5-07 acceptance: PARTIAL / BLOCKED for full second-site search → detail → share extraction.**
