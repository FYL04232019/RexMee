# RexMee 0.6.13 / M6-10 — official drive website entry

## Scope
- Connect the previously inert **登录 / 连接状态** drive detail button to the existing working **SourceAuthDialog** WebView container through a user-triggered **打开官网 / 登录** action.
- Add **系统浏览器打开官网** as a deliberate alternative for provider pages that reject in-app WebView or need login on a different host. External browser cookies are NOT the app WebView's session.
- Prefer the registered, installed drive plugin's validated base HTTPS URL when a plugin is matched. A user-added bookmark without a matching plugin uses its explicitly saved HTTPS URL.
- Reject invalid URLs and disabled drive plugins; do not silently enable plugins. Do not touch app/source/drive stored cookies.
- Keep the M6-09 no per-touch focus override and Android IME fix; no tab-change checks, injected login scripts, simulated client UAs, password collection or automatic session validation.
- Drive panel explicitly states that manual website use is **not** permission to read files using an API. WEB_LOGIN remains the drive plugin's only capability.
- Preserve all two existing source plugins, search, replies, original share extraction, package **com.rexmee.app**, pinned signing certificate, and Release-only GitHub workflow.

## Limits and device checks
- Quark official website is https://pan.quark.cn/. Website login (including QR) may be limited in a mobile WebView or redirect elsewhere; these constraints are provider-controlled, not silently bypassed.
- In-app navigation restricts foreign hosts per existing dialog. Users may choose the external browser explicitly, but it does not establish an app file API.
- Verify on device: **网盘 → 夸克网盘 → 打开官网 / 登录** opens the real site; navigate/scroll/tap/type and exit without losing app state; **系统浏览器打开官网** launches externally; disabled plugin blocks the embedded action; after reopening, no false connection-status claim is shown.
- Quark REST API authorization, folder browse/selection, upload, share import and transfer remain **unimplemented** until an authorized provider adapter exists.
