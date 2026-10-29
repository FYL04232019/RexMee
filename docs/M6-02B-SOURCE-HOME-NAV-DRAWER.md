# RexMee M6-02B · Source Home and Navigation Drawer

**Candidate:** `0.6.5-m6-02b-source-drawer`, versionCode 42, Android package `com.rexmee.app`.
**Base:** `827a4c5d735ea140f69868027cd065606107a00f`.
**Source ZIP object SHA:** `42fe738b1fb2895e66648edf778e33b3baeaa875`.

## UI changes
- Header: native 24dp three-line (hamburger) icon **left of RexMee**, no giant top-level "全部功能 / 设置" buttons.
- Left slide-out drawer contains "全部功能", "设置", "插件管理", "关于 RexMee". Open by menu button or left-edge swipe, close by tapping the scrim, swipe left, or Android back. Bottom navigation retains user-defined five destinations, without duplication in the drawer.
- The previously titled 资源站 destination now displays **来源**. The numeric destination ID and all plugin IDs remain stable.
- 来源 homepage mirrors the native 网盘 card layout: one add action and only existing source plugins + saved HTTPS sources. A bookmark and a unique matching plugin are presented as one card. Ambiguous same-host plugin matches are not auto-bound.
- Source card opens a native details panel; plugin enable/disable, built-in restore, uninstall, rollback, optional bookmark removal, website open and search remain reachable.
- Existing legacy RSS/WebDAV account entries stay accessible from drawer's plugin-management screen for explicitly requested cleanup; no accounts or Cookie sessions are silently removed.
- Embedded web browser's five large text buttons become 24dp monochrome outline icons with accessibility descriptions; no changes to WebView login cookies or search/post/inspect/share extraction logic.
- This release has **no fake cloud files, storage metrics, or transfer status**. Web login mode, underlying drive home, Quark plugin and source plugins are unchanged.

## Verification
- **24 Python source regressions: PASS.**
- **All Kotlin core + generated JS DOM smoke tests: PASS**, including SourceHomeSmoke matching/dedup/conflict scenarios.
- Bundled Quark and HMXZ plugin payloads and original app artwork: byte-for-byte unchanged.
- ZIP integrity and SHA: checked.
- Android Release compile, signed APK and Android device UI interaction: **pending new main-branch GitHub Actions build**. This commit does not by itself prove APK acceptance.

No signing key is stored or replaced in this source ZIP; fixed signature remains exclusively the existing CI workflow.
