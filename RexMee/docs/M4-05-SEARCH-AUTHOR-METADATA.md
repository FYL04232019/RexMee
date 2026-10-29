# M4-05 — Optional original poster on search-result metadata line

Version: `0.4.10-m4-05` / versionCode 23. Baseline: M4-04 `0.4.9-m4-04`.

## UX

- Search card displays title, then `海绵小站 · #<tid> · 分享者：<原帖作者>` if and only if a source author nickname is present in the already loaded search-list row. Site + ID remain visible when author is missing.
- The label refers to the **original thread starter** (原帖发布者), not a verified cloud-share owner or the latest replier.
- The entire search-result card remains clickable into Resource Detail; tags stay under the metadata line.
- No status button, raw share data, or detail-opening button is reintroduced into the card.

## Retrieval and limits

- Extend only the existing `HmxzSource.EXTRACT_SEARCH_RESULTS_JS` DOM projection to include an optional `author` string from recognized author/username elements **inside the same `li.thread`**.
- No per-thread HTTP requests, extra page loads or account/API calls. No reading usernames from unrelated result rows or the last-reply component.
- Missing, empty or unrecognized author is silently omitted; no invented nickname or `未知` placeholder. The nickname is plain text, length bounded, and rendered using Android TextView.
- The actual user-visible Xiuno variant should be checked on device; DOM class availability can vary between themes/templates.

## Verification

- Source checks: `tests/check-search-author-source.py` plus all existing M4-04/UI source guards: PASS.
- Pure Kotlin core smoke: PASS.
- Offline JavaScript projection test with an author-present row and an author-missing row: PASS (no false attribution to last replier).
- Signed Release build and actual website author extraction: independent verification gates, not claimed complete.
- Package `com.rexmee.app`, app label, fixed-signing workflow, accepted navigation/UI and share extraction unchanged.
