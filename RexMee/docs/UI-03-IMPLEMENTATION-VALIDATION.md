# RexMee UI-03 — Sources, Drives, Organize and AI Layouts

**Version:** `0.4.3-ui03` / versionCode `16`  
**Baseline:** accepted `0.4.2-ui02` (Search and Resource Details)

## Scope

- `ui/HubWidgets.kt`: shared light/dark panels, labels, state pills, actions, and input geometry. No network calls or account persistence inside widgets.
- **Sources**: compact saved-site cards, explicit manual webpage login, per-site capability honesty; working Hmxz search remains accessible from Search.
- **Drives**: shows saved website entrances without falsely claiming linked native drive APIs, file access or automatic transfer.
- **Organize**: preserves local `MediaNaming` preview and shows unsupported features as pending rather than actionable fake buttons.
- **AI**: compact active provider panel, key state, chat bubbles, stream/stop, send, test and settings access. Existing encrypted profile storage and API client untouched.
- Existing source adding, browsing, deletion, legacy v1 account entries, AI switching and key editing remain the same functions, not new stubs.

## Constraints

- No edits to search result and resource detail logic, Hmxz extraction/reply/CAPTCHA, cookie storage, AI request protocol, AccountStore database, or navigation config.
- Same brand colors and shapes from UI v1.2; the approved five 24dp outline icons and default/user-defined navigation remain unchanged.
- No fake cover art, URL, account state, enabled cloud transfer, STRM, NFO, or completed task result.
- Do not alter accepted icon files, `com.rexmee.app`, signing cert, or CI workflow. Release only; no Debug artifact.

## Evidence gates

1. Compare source ZIP against UI-02 and inspect bounded file diff.
2. `tests/run-core-smoke.sh`, `tests/check-nav-icon-source.py`.
3. GitHub Actions: `:app:testReleaseUnitTest :app:lintRelease :app:assembleRelease`; fixed-certificate signed Release.
4. Device acceptance: sources add/open/delete, drives web-only states, organizing local naming preview, AI profile switch/chat/stream/stop, light/dark and five-way navigation.

**State:** source implementation; Release and device acceptance remain pending until actually checked.
