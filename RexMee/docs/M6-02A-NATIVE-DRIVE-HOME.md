# RexMee M6-02A — native drive home and detail shell

Version: `0.6.4-m6-02-native-drive-home` (versionCode `41`).

## Scope
- On the **网盘** tab, only one top-right `＋` is shown, and only already-added drives appear as concise native, tappable cards.
- Existing bookmarked drive website + matching drive plugin is represented by one card, not two. Multiple plugins claiming the same host are not silently associated with a bookmark.
- `＋` opens the bundled/installed drive-plugin picker, Import `.rxp`, and a custom HTTPS website bookmark action. Unadded plugins are not displayed as home cards.
- A card opens a new **native** drive-detail shell. Official website login and plugin on/off/removal live in the detail, not on the home screen.
- A plugin is considered *added to home* via a persisted explicit flag; previous M6-01 `enabled`/login-stage preferences are recognized for migration, unless the user explicitly removed the card. Existing legacy website records and Cookie sessions are preserved.
- For the native browser page, no file list, storage quota, transfer target, or authenticated status is fabricated. The detail says that authorized file APIs are still needed. The backend has **only** the WEB_LOGIN capability in M6-02A.
- The old extra desktop WebView `缩小`/`放大` buttons and caption are removed. Existing WebView pinch-to-zoom behavior remains.
- Existing fixed signing approach, Android package `com.rexmee.app`, app icon, five main destinations, site plugins, bundled `Quark.rxp`, and site search/reply/copy behavior are unchanged.

## Validation performed
- All 22 Python source checks: PASS (including new `check-drive-home-source.py`).
- Full Kotlin core and generated DOM/JS smoke suite: PASS (including `DriveHomeSmoke.kt` migration/merge/empty/collision tests).
- ZIP integrity and original bundled drive plugin byte equality: PASS.

## Not yet validated
- GitHub Actions Android release build and on-device rendering/navigation of this version.
- Quark provider file/metadata APIs and any drive transfers; these are **not** part of M6-02A.

## Next
Add a permissioned drive file-provider adapter with a separately verified authorization mechanism. Keep HTML and Cookie internals out of third-party plugin manifests. Only after a real provider exists display filesystem folders, search, size, or capacity.
