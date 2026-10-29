# M6-01 — Quark desktop WebView zoom & scroll ergonomics

Version: 0.6.3-m6-01-desktop-webview-zoom / versionCode 40.

## Evidence

User screenshot shows the logged-in Quark desktop web page at `https://pan.quark.cn/list#/list/all` with right-side content cut off and pinch/scroll not working in RexMee. In previous Android code, `useWideViewPort` and `loadWithOverviewMode` were set only for desktop mode; `builtInZoomControls` was not enabled. Android WebView built-in zoom defaults to disabled.

## Changes

- Enable `setSupportZoom(true)`, `builtInZoomControls=true`, `displayZoomControls=false` **only** in user-chosen drive desktop mode when supported desktop browser UA is available.
- Expose native `缩小` / `放大` WebView actions in that mode. If a site denies zooming, report accurately and refer to the already present `外部` fallback instead of reporting success.
- Make native WebView horizontal and vertical scrollbars available. Do not install touch interceptors or inject code into an authenticated website, so ordinary page touch events can still reach the WebView.
- Preserve wide viewport + overview as automatic layout-fit hints; neither guarantees that a site with fixed CSS/SPA panels will be pannable.
- Retain session cookies, existing drive plugin manifest, resource-site WebViews, app package, fixed signing, identity and existing manual login semantics unchanged.

## Limits

Source/JS tests are not a real touch test. Quark may use its own fixed viewport and nested scroll containers, which the host cannot guarantee to make scrollable. On-device verification of pinch, native zoom, left/right and vertical scrolling is required; `外部` may rely on a separate browser cookie session.
