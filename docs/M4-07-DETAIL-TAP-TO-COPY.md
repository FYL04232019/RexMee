# RexMee M4-07 — Share content contrast and direct tap-to-copy

**Version:** `0.4.12-m4-07`, versionCode 25; baseline: M4-06 `0.4.11-m4-06`.

## Interaction design
- In Resource Detail, render each real observed share URL and each original App share command as its own tap target with a soft `selected` surface fill, blue accent title, normal high-contrast full value, and `点击复制` hint. Use a bounded ripple, with no strokes, shadows, ellipsis or appended synthetic text.
- A user tap copies precisely the corresponding raw share string to Android ClipboardManager; never the label or neighboring entries. Each entry is independently actionable when multiple shares exist.
- Copy confirmation uses a small Toast instead of a blocking AlertDialog. Remove the redundant large Copy button; keep the separate Open Share URL action when applicable.
- Show all original URL parameters, App command punctuation and Chinese text. Do not invent, validate live accessibility, or transform formats while displaying/copying.
- Search list remains clean title/source/thread ID/optional author/tags, and a single card tap opens detail. Detail-only read, session cookie use, reply/CAPTCHA behavior, data and navigation unchanged.

## Validation
Source tests: `check-detail-tap-copy-source.py`, `check-auto-thread-source.py`, `check-visible-shares-source.py`, `check-flat-button-source.py`, `check-flat-surface-source.py`, `check-nav-icon-source.py`, `check-search-author-source.py` — PASS.
`tests/run-core-smoke.sh` — PASS, including exact raw values for multiple share entries.

No modifications to `com.rexmee.app`, permanent Release signing, icons, Build RexMee Actions workflow, site extraction, or transfer capability. Signed Release build and phone UX acceptance are separate gates.
