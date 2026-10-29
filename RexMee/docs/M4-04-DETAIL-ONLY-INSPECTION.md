# M4-04 — Search cards clean, checks only inside Resource Detail

**Version:** `0.4.9-m4-04` / versionCode `22`. **Baseline:** M4-03 (`0.4.8-m4-03`).

## User-directed behavior

- Search cards now contain **only** resource title, original source/post identifier and already-known tags. The **entire card** is the navigation target; no status, no "查看详情" indicator, no Copy/Reply actions, and no share payloads in results.
- Search loading reads the site search result list only. No hidden WebView requests for the 1–50 matched original threads when visiting/returning to Search.
- Opening a **Resource Detail** triggers exactly one read-only GET for that selected original thread, using the existing in-app login/cookie context and the existing real-DOM extraction/validation. Results are held only for the current search session and reused on revisits.
- Current detail displays "正在检查当前原帖…" while inspecting. Success shows complete original share URLs or App commands with Copy/Open actions. Reply-required only when the original thread confirms it, with human CAPTCHA. Failure shows explicit retry, and the user may open the original post.
- One at a time, 12-second timeout. Back/navigation, new search, manual browser open and Activity teardown cancel pending checks; stale callbacks cannot update other details.
- After a successful quick reply, the app returns to **Resource Detail** to display extracted share information rather than the Search result list.

## Boundaries

No automatic forum posts, CAPTCHA bypass, invented share URLs, unverified transfer claims, exposed secrets, package/launcher changes, changed signing identity, or workflow changes. UI-05 surfaces and navigation stay as accepted.

## Source regression gates

- `tests/check-auto-thread-source.py` verifies search has no automatic per-result scan and detail has only a single bounded inspection triggered by card tap.
- `tests/check-visible-shares-source.py` verifies clean search card and all full share/reply actions remain on detail.
- Existing flat button/surface, nav icon and core Kotlin smoke tests remain active.

This source package is a **candidate** until GitHub Actions signed Release and actual logged-in device checks; static tests alone are not device acceptance.
