# RexMee M5-04 — Host site-adapter decoupling

**Version:** `0.5.4-m5-04-host-decoupling`, versionCode `30`. Baseline: M5-03, commit `fcd35ecf9226a6f3c623550e2d0e96fbbeddace1`.

## Implemented
- Remove the production `HmxzSource.kt` and `HmxzSiteAdapter` Kotlin classes. The common `SitePluginRegistry` takes explicit plugin specifications instead of always registering a hard-coded site adapter.
- The APK's trusted `assets/plugins/hmxz.rexplugin` v3 manifest is loaded as the built-in site definition. It provides origin, search URL, DOM extraction rules, captcha selectors and manual reply options; it remains independently updatable.
- Preserve installed v3 overrides while requiring the same site ID, HTTPS origin and search template, and **no capability escalation**. Reset acts only on the specified built-in plugin. The UI displays the effective override's version.
- Host-level `SharePayloadValidator` retains strict Quark URL / App-command validation. This validation is separate from website DOM parsing; it does **not** claim universal cloud-provider support.
- Rename host-side site result, inspection, reply and browser functions to generic site terminology. In-memory checked states use `siteId:threadId` keys to prevent two sites sharing the same post ID from contaminating each other.
- Retain search card → detail-only read → real reply/CAPTCHA → original post reinspection → exact share tap-to-copy flow. No third-party arbitrary JavaScript, automatic CAPTCHA solving, or automatic forum POST.
- Existing package `com.rexmee.app`, original signing workflow/key configuration, approved icons and UI, existing WebView cookies and account records are unchanged.

## Validation
- 12 source/static checks PASS, including `check-host-decoupling-source.py`.
- `tests/run-core-smoke.sh` PASS in a full uninterrupted run after changing to a single Kotlin compile: five Kotlin test entry points, read-only search/thread generated JS syntax and mock DOM, and reply/captcha generated JS syntax and mock DOM checks all passed.
- ZIP integrity PASS; source blob SHA-1 `3e16cb819bb77af1a82d18070e2e0d68642ed4b5`.
- **Not yet established:** Android Release Gradle/Actions build, fixed-signature APK generation for M5-04, real-device installation and logged-in forum reply tests. This is a source candidate, not device acceptance.
- Known limit: a trusted first-party plugin is still bundled as an asset and the shared Quark payload type remains built into the host. The app is more modular but not yet a fully generalized plugin-only platform.
