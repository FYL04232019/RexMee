# RexMee 0.6.8 — M6-05 On-demand authentication
Base code: `0.6.6 M6-03`, with only an on-demand login redirect notice added.
Supersedes M6-04's automatic authentication status probe, retaining the current automatic GitHub Actions build workflow.

## Requirements implemented
- Never preflight a website authentication state when opening Sources, Drives, or source/drive details.
- No login-state probes, sequential WebView loads, status badges, or periodic auth validation.
- Preserve Android WebView CookieManager state and flush on pause and on loaded operation pages. Do not clear cookies, local stores or plugin data.
- Run supported searches/reading directly using existing sessions; a redirected explicit same-origin login path during the actual operation is a concrete prompt to the user, shown once per operation.
- Only such explicit redirect triggers a login-needed dialog; ordinary errors, network failures, and DOM uncertainty do not imply expired authorization.
- A provider-specific authorized authentication adapter is **not** present. The notice says so instead of showing a fake credential form. Existing manual account info entry remains accessible through source/drive details.
- Cloud file API operations remain unavailable; this change does not imply permitted Quark file transfers.

## Identity and release
- `applicationId = com.rexmee.app`, `versionCode = 45`, `versionName = 0.6.8-m6-05-on-demand-auth`.
- Fixed release-signing identity and GitHub Actions auto-trigger unchanged. Release build and real-device login-gate tests must pass before acceptance.
