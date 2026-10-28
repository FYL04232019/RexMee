# M4-05 — Search result original poster metadata

**Version:** `0.4.10-m4-05` / versionCode 23; baseline: M4-04 `0.4.9-m4-04`.

- Search result card remains title + metadata + tags, with whole-card tap opening Resource Detail.
- Metadata: `海绵小站 · #<帖子编号> · 分享者：<原帖发布者昵称>`, only if that nickname is explicitly present in the currently loaded search result's DOM row.
- The search projection now includes optional `author`, extracted from recognized author/username elements inside the same `li.thread` row; never infer the thread author from last-reply user elements, search title, or external data.
- Missing nickname is omitted without `未知` placeholder. No extra request, forum thread scan, or background network action.
- Only Resource Detail checks the current original post for share links, App commands, and reply requirements, as accepted in M4-04.
- Here, '分享者' means original thread poster; not a verified cloud-drive owner.
- Existing tests `check-auto-thread-source.py`, `check-visible-shares-source.py`, `check-flat-button-source.py`, `check-flat-surface-source.py`, `check-nav-icon-source.py`, new `check-search-author-source.py`, and `run-core-smoke.sh`: PASS. Offline search-DOM mock passed with missing-author/last-replier guard.
- Signed Release build and real-site nickname visibility not yet established; source checks are not user device acceptance.
- No package name, signing/certificate, Actions workflow, icons, data, reply or share-extraction changes.
