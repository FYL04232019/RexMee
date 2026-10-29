# M5-07 — Generic site routes + Filmy-Hub candidate (v4 ABI)
Version: 0.5.8-m5-07-generic-routes / versionCode 34; base commit 4fed2ed92f0cdfa1fa2c13d77b543d0f3fb07f77.

## Code
- Extend bounded SiteReadRules to generic HTTPS-local paths such as /search and /detail/{id} alongside the original Xiuno .htm routes. Derive numeric IDs from same-origin, query-free, fragment-free canonical href when no data-* ID is declared.
- Schema v4 offers only DECLARATIVE searchFormRules (path + input/button CSS selectors + exact button label). Host-generated JavaScript fills and submits search **only after the RexMee user presses Search**. No external plugin source code, arbitrary JS, automatic forum POST, or network API access is enabled.
- SPA waits briefly before form interaction; result parsing waits for actual DOM items and leaves the website open if no real cards are recognized. Strict plugin identity/permissions and original Hmxz v3 bundled rules remain in place.
- New plugin 557319f0212008d9f61f78127bf711bceab926ef: plugins/RexMee-FilmyHub-Catalog-v0.2.0.rexplugin, schema v4, ID filmy-hub-catalog. It is a separate ID because the earlier OPEN-only filmy-hub plugin must not silently acquire new permissions through update.
- No changes to APK name/package com.rexmee.app, Release-only workflow, pinned signing, icon, UI layout, stored user accounts or site cookies.

## Verification and limitations
- Full Kotlin core smoke: PASS, including new generic path/form safety fixture. Existing Xiuno search/thread/reply generated JavaScript simulated DOM: PASS.
- All 16 static checks: PASS. ZIP integrity: PASS; Git blob 5a42b582e7339bf1a8bc4763383dea2736049a85. Plugin manifest and origin rules validated in source.
- Filmy-Hub publicly exposes /search, /detail/<number>, search input and buttons labelled 夸克网盘 and 115 网盘. Selectors in the v4 plugin are **candidate guesses**, NOT verified live mobile WebView CSS. Actual site search/DOM results and share URLs behind buttons remain UNVERIFIED.
- This is a host + plugin **source candidate**, not M5-07 real-world acceptance. Android Release build, fixed signature, on-device login/search/results/detail/link extraction and second-site independence test remain pending.
- Existing M5-06 signed APK does not support v4. User must manually trigger Build RexMee from main after this commit and install its fixed-signed Release update before importing the new plugin.
