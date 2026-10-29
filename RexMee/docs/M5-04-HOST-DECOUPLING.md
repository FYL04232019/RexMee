# RexMee M5-04 — Remove site-specific Kotlin adapter from the host

**Candidate version:** `0.5.4-m5-04-host-decoupling` / versionCode `30`.
**Based on:** M5-03 `0.5.3-m5-03-reply-protocol`, GitHub commit `fcd35ecf9226a6f3c623550e2d0e96fbbeddace1`.

## Changes

- Remove the production `HmxzSource.kt` legacy class and `HmxzSiteAdapter`. The site registry consumes explicit `SitePluginSpec` entries and never infers an adapter from a website bookmark.
- Parse the bundled `assets/plugins/hmxz.rexplugin` as an actual v3 manifest to determine the first-party site ID, origin, search URL template, read-only DOM rules and manually confirmed reply rules. The site-specific search options, form paths and captcha selectors are no longer compiled into Kotlin.
- Continue allowing an independently imported package to override the built-in rules, but only if the ID, origin and search URL template are unchanged and its declared capabilities are a subset of those in the bundled trusted manifest. Removing reply permission in an override must **not** restore elevated reply permissions from the bundled rules. The registry displays the effective override version. Reset deletes only that built-in site's override.
- Extract Quark share URL/command *format validation* to host-level `SharePayloadValidator`, separate from forum-specific parsing. This is a shared supported payload type, not a universal cloud-provider plugin system.
- Rename UI implementations from Hmxz-specific to site-generic names, while retaining search cards, detail-only inspection, cookie-backed WebView, human CAPTCHA, explicit reply submission and tap-to-copy shares. Prefix in-memory detail check state with the site ID so equal post IDs cannot cross-contaminate between sites. No new automatic forum posting or auto CAPTCHA.
- Keep original `com.rexmee.app`, app name, icons, app data, package upgrade compatibility, certificate pin and GitHub Actions signing workflow unchanged. Debug APKs remain disabled.

## Validation and limitations

- `tests/run-core-smoke.sh` now compiles the five Kotlin test entry points in one invocation: full script PASS, including mock search/thread/reply DOM behavior and generated JavaScript syntax checks. All 11 prior Python source regressions and the new `check-host-decoupling-source.py` passed.
- **No Android Gradle build or real-device signed Release has been run in this environment**. The user must build on GitHub Actions and test the resulting fixed-signature APK on Android.
- A first-party site plugin is still bundled in the APK; its manifest is independently updatable. The host's asset filename and Quark payload normalization remain supported defaults, so this release does not claim a fully generic multi-cloud plugin system or arbitrary website compatibility.
