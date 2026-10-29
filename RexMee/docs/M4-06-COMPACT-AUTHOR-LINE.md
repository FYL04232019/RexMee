# M4-06 — Compact source and author metadata line

**Version**: `0.4.11-m4-06` / versionCode 24. Baseline: `0.4.10-m4-05`.

Search card metadata is exactly `海绵小站 · #<帖子编号> · <昵称>` when the original poster nickname is present in the already fetched search DOM. If missing, it remains `海绵小站 · #<帖子编号>`. Remove only the redundant `分享者：` label; do not alter extraction, resource detail, read-on-demand, card layout, logging, or navigation. No extra GET or batch scan. Identity and signing remain unchanged.

Source checks and Kotlin smoke test are required. Android Release build and logged-in real-device checks remain independent.
