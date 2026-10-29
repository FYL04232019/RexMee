# RexMee M4-01 — Automatic thread inspection and direct result actions

**Candidate:** `0.4.6-m4-01`, versionCode `19`.
**Baseline:** user-accepted UI-05 `0.4.5-ui05`; app ID, fixed signing certificate, release workflow and UI components preserved.

## Root cause

`EXTRACT_SEARCH_RESULTS_JS` populated search items only. Native cards read `hmxzChecked`, but `inspectHmxzThread()` was only run on explicitly opened thread pages. Thus a freshly searched result always appeared as `尚未检查` regardless of the account's prior reply history. The page itself, not the native app's guessed reply history, is authoritative.

## Implementation

- On returning from a real search results page, start one attached, non-interactive, 1dp WebView using the same WebView CookieManager session as login. Inspect canonical `https://www.hmxz.org/thread-ID.htm` pages **sequentially**, with a 450ms inter-item delay and a finite 12s timeout. Search list is capped at the already existing 50 results. No independent cookie store, injected credential or background service.
- Reuse the exact same DOM script and share-link/Quark-command validators as explicit manual thread inspection. No clickable state derives from title or search metadata alone.
- Update the search card **in place**, preserving the user's scroll position. Share link or authentic App command visibly obtained -> `复制`; original post explicitly displays reply lock and no extracted share -> `回复`; login required -> `登录`; failed/unknown inspection -> `重试`/`查看原帖`. Never present Copy without an extracted payload.
- Changing screen, opening a manual browser, or Activity destruction cancels the scanner. Generation checks and timeout disposal prevent stale callbacks from modifying a later search. Interrupted unverified items are eligible for checking on return.
- No automatic reply, CAPTCHA submission, hidden POST, guessed link, share validity assertion, or cloud transfer. Replies still require an explicit choice and human verification.

## Checks

`bash tests/run-core-smoke.sh`; `python tests/check-auto-thread-source.py`; `python tests/check-flat-button-source.py`; `python tests/check-flat-surface-source.py`; `python tests/check-nav-icon-source.py`.

**Not asserted:** Signed Android Release build and logged-in real-device confirmation are separate verification gates. Site behavior may vary with account state or site-side bot controls.
