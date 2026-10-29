# RexMee UI-01 — Implementation & Validation

Version: `0.4.0-ui01` (`versionCode=13`)
Source baseline: `0.3.6-m3-04` (`versionCode=12`)
Date: 2026-10-28

## Implementation in this revision

- Added stable destination IDs, validated default configuration and sorting/visibility policy.
- Default bottom tabs in this order: 搜索 / 资源站 / 网盘 / 整理 / AI.
- Added 3–5 selectable tabs, up/down reorder, startup page, reset and All features entry.
- Added separate local SharedPreferences for navigation/theme; preserves site, AI and cookie stores.
- Added common color palette, native vector tab icons, consistent header, buttons and cards.
- Added System / Light / Dark modes and native Activity themes for dialog consistency.
- Preserved existing business code for forum search, login, CAPTCHA and AI.

## Completed local tests

- `tests/run-core-smoke.sh` — PASS, including NavigationPolicy defaults, hide limit, ordering, startup fallbacks, corruption recovery, existing site and AI policies.
- XML parsed successfully for Android Manifest and resource styles.
- ZIP CRC / file integrity verified.
- Existing adaptive launcher art bytes unchanged.
- Confirmed `com.rexmee.app`, `RexMee` and unsigned Release + CI-only signing structure unchanged.
- No Debug APK produced or requested.

## Outstanding (must not label PASS prematurely)

- Android Gradle `testReleaseUnitTest`, `lintRelease`, `assembleRelease`: **NOT RUN LOCALLY** (no Android SDK/Gradle installation).
- GitHub Actions signed Release: **PENDING**.
- Device QA: **PENDING** — 3, 4, 5 tabs; switch hidden feature through All features; restart, upgrade, reset; theme light/dark/system; account and forum search/reply/link extraction; AI profile and chat behavior; phone gesture/insets/small screens.

## Acceptance rule

UI-01 remains an implementation candidate until a fixed-signature GitHub Release build succeeds and user verifies phone navigation, themes and regressions. The UI design is the reference for UI-02 through UI-05, not proof those screens have been fully redesigned.
