# RexMee M6-01 — Desktop WebView zoom & touch support hotfix

**Version:** `0.6.3-m6-01-desktop-webview-zoom`; versionCode 40.
**Previous:** `0.6.2-m6-01-simple-login` at `48d92d8efe27a1bea1d9671f772c74ddc11c558b`.
**Root source ZIP Git blob:** `006068458bbae7136bc5511ae331f482a09cb7e8` (229368 bytes).

## Report
User opened a logged-in Quark file list at `https://pan.quark.cn/list#/list/all` in RexMee's opt-in desktop WebView. The screenshot shows a wide, cropped desktop layout. User reported pinch-to-zoom and swiping were unavailable.

## Confirmed host defect & fix
- `MainActivity.openBrowser` set `useWideViewPort=true` and `loadWithOverviewMode=true` for cloud-drive desktop mode but failed to enable Android's built-in pinch zoom. `builtInZoomControls` defaults to false.
- Enable `setSupportZoom(true)`, `builtInZoomControls=true`, `displayZoomControls=false` only for opt-in drive desktop mode, retaining the existing wide viewport and overview hints.
- Add explicit native `缩小` / `放大` controls which report when the WebView cannot zoom; keep the existing `外部` fallback. Enable native scrollbars for desktop mode.
- Preserve ordinary WebView touch dispatch (no custom touch interceptor), WebView cookie store and website DOM untouched. A site's internally fixed / nested scrolling regions can still resist touch scrolling; this is not promised solved without real-device testing.
- No changes to resource-site WebViews, account identity, App package `com.rexmee.app`, installed plugins or signing workflow.

## Validation and limits
- 22 Python source regression checks: **PASS**, including `check-desktop-webview-zoom-source.py`.
- Full combined Kotlin core + generated mock DOM JavaScript smoke: **PASS**.
- ZIP structure and unchanged embedded Quark & HMXZ package bytes: **PASS**.
- **Not yet run:** Gradle release compile/lint/sign in GitHub Actions, actual Quark login viewport gestures and list vertical/horizontal scroll on device. A new `workflow_dispatch` on updated `main` is needed; rerunning the older workflow SHA would use old code.
- The existing external browser button uses a separate browser cookie jar; external browser may require its own login.
