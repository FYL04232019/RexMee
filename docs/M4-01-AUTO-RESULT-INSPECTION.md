# RexMee M4-01 — Automatic real-thread checks and direct result actions

**Candidate:** `0.4.6-m4-01` / versionCode `19`. Baseline: user-accepted UI-05. Source archive: `RexMee-source.zip`.

## Root cause

Search results previously contained only thread metadata. The real-thread inspection ran only after the user opened a thread, so all fresh search cards showed **尚未检查**, including already-replied threads. The app did not auto-read the authenticated first post.

## Changes

- Read-only single WebView, attached 1dp high at phone viewport width and using existing Android WebView cookie session, checks up to the actual 50 visible results sequentially with a 450ms gap and 12s per-thread limit.
- Reuse the original on-site DOM inspection and strict Quark share URL/App command validators. Do not infer reply history from search titles. `复制` appears only after a genuine share payload is extracted. `回复` appears only if the site's original post explicitly shows a reply requirement and no share payload is accessible.
- Show `登录` if the original post indicates login is needed; `重试` for failed or unrecognized checks; `查看原帖` for a verified post with no extractable share. While checking show `自动检查中…`, not `尚未检查`.
- Update search cards in place without jumping the scroll position. Cancel scan on screen change, manual browser open or Activity teardown; return to unfinished items on the search screen. Recheck uses authentic original pages and does not submit forms.

## Scope/limits

No automatic forum replies or CAPTCHA solutions, no invented links, no claimed link-validity verification and no cloud transfer. Fixed signature, app ID `com.rexmee.app`, CI signing workflow, and accepted UI-05 surfaces remain unchanged.

## Source checks

`tests/run-core-smoke.sh`, `tests/check-auto-thread-source.py`, `tests/check-flat-button-source.py`, `tests/check-flat-surface-source.py`, `tests/check-nav-icon-source.py`: PASS.

**Pending verification:** Signed Release build and logged-in real-device site verification. Source tests do not establish those gates.
