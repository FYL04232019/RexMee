# M4-04 — Search cards without checks; on-demand Resource Detail inspection

**Version:** `0.4.9-m4-04`, versionCode 22; baseline M4-03 `0.4.8-m4-03`.

## Requested design and behavior
- Search results show only the resource title, original source/post identifier, and tags. The whole card opens Resource Detail. No inspection state, “查看详情”, URL/command, Reply or Copy control is printed inside the card.
- Search loads only the original search results. There is **no** automatic per-result scan on Search tab entry, return, or results rendering.
- Opening a selected Resource Detail performs one read-only original-thread check with the existing session cookies, site DOM extractor and strict share validators. Cached observed results from the current search session are reused. Other result threads are not fetched.
- While checking, detail shows `正在检查当前原帖…`; completed detail shows the full genuine URL or App command and Copy/Open when observed, Reply when the actual site requires it, or login/retry as appropriate.
- The single current read has a 12-second timeout. Changing tabs, leaving the detail screen, opening the browser, starting a new search or destroying the Activity cancels the read and guards callbacks.
- After an explicitly submitted successful quick reply, the app returns to Resource Detail with the newly extracted share, rather than to the result card.

## Verification
Source gates: `tests/check-auto-thread-source.py`, `tests/check-visible-shares-source.py`, `tests/check-flat-button-source.py`, `tests/check-flat-surface-source.py`, `tests/check-nav-icon-source.py`; plus `tests/run-core-smoke.sh` — PASS locally.

No automatic posts/CAPTCHA bypass, fabricated share URLs, cloud transfer claim, or change to signing workflow, app ID `com.rexmee.app`, icons or accepted UI-05 surfaces.

**Release and logged-in device checks remain independent; source checks are not device acceptance.**