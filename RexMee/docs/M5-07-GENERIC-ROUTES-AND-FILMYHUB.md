# RexMee M5-07 — Generic routes, site search form ABI, Filmy-Hub candidate

- **Host source:** 0.5.8-m5-07-generic-routes (versionCode 34), derived from GitHub `c5c3fdbb774fcb4bf488c05b979a0f8cab5a59f1` / current source archive of M5-06. (The previous M5-07 commit only added an OPEN-only plugin; `RexMee-source.zip` was unchanged.)
- **Scope:** Generalize the declarative read-only protocol. No new executable third-party code, direct network requests from a plugin, JavaScript shipped by a plugin, backend dependencies or CAPTCHA bypass.

## ABI

- Schema v4 adds optional `searchFormRules` with `pagePath`, `inputSelector`, `buttonSelector`, `buttonText`. Host supplies a bounded script to set the text field and click *exactly the matching search button* **only after the user presses Search in RexMee**. The form must be on the plugin's exact HTTPS origin and path, with visible text/search input and a visible button with exact label.
- v1/v2/v3 plugins and original Hmxz v3 bundle remain supported. Search URL query-template plugins operate as before.
- Read-only `SiteReadRules` supports `/search`, `/detail/{id}` in addition to `/search.htm` and `/thread-{id}.htm`; optional missing `data-*` ID is extracted from the single same-origin detail link. Host rejects altered origins, missing/extra query or fragment, malformed ID and mismatched derived ID.
- Search-form mode waits briefly for SPA initialization, then checks the site-origin DOM after requesting search. Results are accepted only if the page actually produces validated items. No fake cards are returned. If selectors fail, the user stays on the real webpage to search manually.
- Per-site plugin update identity now also locks the search-form configuration. Previously installed OPEN-only `filmy-hub` cannot silently gain search/read permissions. This candidate uses distinct ID `filmy-hub-catalog` to avoid silent capability escalation.

## Filmy-Hub

- Public accessible pages show `/search`, search input/button, `/detail/<number>`, and detail page resource buttons labelled `夸克网盘` and `115 网盘`.
- `examples/filmy-hub-catalog-v4.rexplugin` is an **unverified site integration candidate** (`filmy-hub-catalog`, `v0.2.0`), using selectors `main`, `a[href^="/detail/"]`, `input[placeholder*="搜索"]`, `main button`, `a[href]`. This does not claim those exact selectors are present in live Android WebView DOM.
- Detail may render *buttons* instead of exposed anchor share URLs. This candidate does **not** click arbitrary buttons, inspect internal API traffic or manufacture share URLs. Host continues validating extracted Quark URLs; 115 link extraction and redirects are not implemented.
- Only first-party website user interaction / real logged-in WebView can establish whether links become visible. Filmy-Hub end-to-end `Search → Detail → Copy` remains **BLOCKED / not accepted** until device tests.

## Test results (local)

- `tests/run-core-smoke.sh`: Kotlin core smoke tests PASS (includes new `CatalogRulesSmoke.kt`), generated Hmxz scripts and synthetic catalog DOM checks PASS.
- All `tests/check-*.py` source gates PASS, including new catalog ABI check.
- Archive integrity and manifest whitelist checked.
- **Not yet run:** Android `:app:assembleRelease`, signing, device upgrade, login-dependent site behavior and real-world search/share extraction. CI must be manually dispatched with pinned existing keystore and no Debug artifact.
