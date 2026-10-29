# RexMee M5-02 — Independent read-only site plugin rules

**Candidate:** `0.5.1-m5-02`, `versionCode 27`, package `com.rexmee.app`; baseline `0.5.0-m5-01` (M5-01). This is a source implementation candidate, not device acceptance.

## Delivered

- `.rexplugin` **schemaVersion 2** extends the M5-01 manifest with a validated `readRules` object. It declares search-list container, row selectors, the exact thread URL template, visible first-post selectors, warnings and share candidates. There is no packaged JS, DEX, JAR or native bridge.
- `core/SiteReadRules.kt` is a host-owned, read-only DOM interpreter. It generates predefined `evaluateJavascript` snippets from escaped selector strings; origin and thread path checks execute before DOM inspection. Host validates every parsed thread URL against the selected site's exact origin and numeric thread ID. The reply/CAPTCHA code remains privileged first-party code, and can only run via an explicit user's action on Hmxz.
- An actual **`hmxz-v2.rexplugin`** is delivered in `examples/` and bundled as `app/src/main/assets/plugins/hmxz.rexplugin`. The accepted Hmxz search-list and visible-first-post selectors, author selector, share HTML location and reply/login indicators live in this separate package rather than hard-coded JS constants. Imported Hmxz v2 rules override the bundled default without rebuilding the APK. A **恢复内置规则** action discards the override; neither operation clears cookies or saved accounts.
- Other user-installed v2 site packages can declare `SEARCH_RESULTS`, `THREAD_INSPECT`, and `SHARE_EXTRACT` plus required navigation capabilities; after explicit enablement their real search pages can be parsed into RexMee's existing clean result cards and original post detail screen, using the same controlled WebView session. For now the host recognizes and validates **Quark share URLs and App commands**, not arbitrary providers.
- The search list still makes no background per-post requests; opening one resource detail reads only the selected original thread. Back/leave cancels the read, the timeout is 12s, and an observed result is cached within that search session.

## Plugin v2 schema

The `.rexplugin` ZIP contains exactly one root-level UTF-8 `manifest.json` (max 16 KiB uncompressed; max 128 KiB ZIP). Its `schemaVersion` is `2` and `readRules` must contain exactly these 14 string fields:

`searchPath`, `listSelector`, `rowSelector`, `idAttribute`, `titleLinkSelector`, `tagSelector`, `authorSelector`, `threadPathTemplate`, `firstPostSelector`, `warningSelector`, `linkSelector`, `commandSelector`, `replyWarning`, `loginWarning`.

The `threadPathTemplate` accepts a single numeric `{id}`, e.g. `/thread-{id}.htm`. It must resolve to the same HTTPS host as `baseUrl`; the search page path and origin are also locked. The `readRules` selectors cannot target input/form/script/iframe elements, carry control characters or include executable JS. The host limits extraction to 50 search rows, 12 tags per row, and 5 recognized share links + 5 App commands per thread. Plugin JS is never executed.

A v1 manifest (website open and search URL navigation only) remains supported, and imported v2 packages are initially disabled. `hmxz` is a reserved identity with `https://www.hmxz.org` and the existing search URL locked when updating first-party rules.

## Explicitly not implemented

- Full external plugin quick-reply, POST, CAPTCHA workflow, arbitrary JavaScript, cloud-drive upload/transfer, generic link-provider validators, or provider OAuth APIs.
- All site plugins working automatically: each new website requires accurate selectors and site-specific acceptance. Hmxz quick reply and CAPTCHA remain inside the app until M5-03 designs narrowly-scoped user-confirmed side-effect actions; therefore RexMee is **not yet a completely empty host shell**.
- Live logged-in site/device acceptance, signed Release build, end-to-end Android instrumentation, or full Android compilation in this environment are not claimed.

## Validation performed

`bash tests/run-core-smoke.sh`, all `tests/check-*.py`, and Node-based simulated page DOM tests. Checked scheme+origin+thread identity, rejecting fake thread URLs, no search bulk requests, full Quark share command retention, URL/command/captcha/quick-reply regression, UI flat buttons and navigational icons. Android `:app:testReleaseUnitTest :app:lintRelease :app:assembleRelease` and fixed certificate sign/verification remain the next separate CI gates.
