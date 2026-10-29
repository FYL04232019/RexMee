# M5-07 — All-platform Filmy-Hub resource extraction (v0.5.10)

**Host candidate:** `0.5.10-m5-07-all-platform-shares`, versionCode 36
**Stable site ID:** `filmy-hub` / **plugin version:** `0.3.0` / **manifest:** schema v6
**Previous main:** `62ead45ce57307045278205ad0b797ee752e0199`

## Implemented in host
- Accept one bounded, declarative `tabbedShares` rule block (no plugin-supplied JS). Check page URL and enabled runtime ticket; enumerate up to 8 tab buttons, click only those buttons, poll the DOM to distinguish found/empty/failed, restore original tab, and stop after bounded wait. Only the resource detail opened by the user is scanned.
- Decode observed same-origin `/api/share/go/<base64url>` paths strictly, accepting verified `pan.quark.cn/s/...` and `115cdn.com/s/...` HTTPS target formats; unknown hosts, query parameters and malformed encodings fail closed. Keep multiple links, platform, title, date and embedded password, and report individual tab failures.
- Optional v6 `titleTextSelector` supports proper catalog card title extraction. Earlier v1–v5 plugin formats remain supported; bundled Hmxz v1.2.0 unchanged.
- Update `RexMee-source.zip`, preserve app identity `com.rexmee.app`, original fixed-signature CI, icons, UI and cookies. New host build needed for schema-v6 plugin.

## Real source evidence / test caveat
Four user-provided Filmy-Hub MHTs verify **selected-tab** HTML and link formats (four Quark and one password-protected 115 link; one selected tab empty). The MHT snapshots **do not prove** live loading of unselected tabs or external share validity. They remain private and are not added to the repository.
Core Kotlin suite, synthetic DOM tests, strict decoder tests and all existing + new Python static regressions: **PASS**. Android Gradle release, GitHub fixed-signature APK and real device all-tabs acceptance: **NOT YET RUN**.

## Distribution
`plugins/RexMee-FilmyHub.rexplugin` is replaced **in-place** by v0.3.0 with the same `filmy-hub` plugin ID. This repository file replacement is separate from the user's explicit on-device plugin upgrade. No new duplicate Filmy-Hub distribution path is created.

**Acceptance:** source-level candidate only; M5-07 full end-to-end acceptance remains pending.
