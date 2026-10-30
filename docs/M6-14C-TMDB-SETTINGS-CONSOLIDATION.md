# M6-14C — Consolidate TMDB settings in navigation drawer

Release: 0.6.28-m6-14c-tmdb-settings, versionCode 65.
Package: com.rexmee.app. Keep the original pinned Release signing certificate; no debug APK.

## Scope
- The existing left drawer's Settings menu has a single "TMDB 数据源" entry.
- Token edit/save, removal confirmation and real network connection test are available there.
- TMDB rating attribution and the English non-endorsement statement are in that settings dialog.
- Discover retains the native three-column poster grid, four categories, resource search, title detail and search-by-title actions.
- Discover no longer shows the two TMDB setup actions, setup card, inline configuration notices or footer attribution. When unconfigured, show a small empty-state message without fake posters.
- Leave DiscoverySettingsStore's Keystore-backed local encryption untouched; no shared token, VPS, or new service.
- After saving or clearing while Discover is shown, rerender its native content immediately.
- No changes to source plugins, captcha / reply, link extraction, transfer, fixed tabs, or search.

## Verification
- Update source regression to require the attribution in TmdbSettingsDialog and forbid Discover config controls.
- Existing Android CI: source regression, release unit tests, release lint, fixed-certificate Release APK.
- Manual check on device: unconfigured state, save, success/failure test, clear, return to Discover, and resource search.
