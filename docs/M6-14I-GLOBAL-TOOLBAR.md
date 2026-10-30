# M6-14I — One global toolbar for RexMee

Release: 0.6.34-m6-14i-global-toolbar (versionCode 71). Package and fixed Release signature remain com.rexmee.app and the pinned signing certificate. No debug builds.

## Primary destinations
- Replace the fixed "RexMee" toolbar wordmark with the currently selected tab title: 发现 / 来源 / 网盘 / 整理 / AI.
- Keep the original drawer menu at left. The only primary operation on the right is now the matching native Material Symbol: Discover search, Sources add, Drives add, AI API configuration; Organize has no top action.
- Remove the duplicated content-area title/action rows from the five pages. The header is outside the scroll container; tab list and drawer remain.
- Keep product branding in the side drawer, About dialog and installed application identity.

## Native subpages
- Resource search, resource detail and source plugin management use shared back arrow + title.
- Drive detail uses shared back arrow + selected drive name + the original overflow actions. Remove its duplicate in-content heading but retain domain details.
- Returning restores the primary toolbar, without changing source, transfer, browser or AI behavior.
- Toolbar has consistent 60dp frame, native 24dp icon, 44dp action hit target and one-line title truncation.

## Verification
- Dedicated regression check for title/action consistency and source checks updated for removed legacy headers.
- Release unit test, lint, build, original fixed-signature check and signed artifact publishing via GitHub Actions.
- On-device acceptance: all five tabs, drawer, search/add/API buttons, nested back, long drive names, light/dark modes and font scaling.
