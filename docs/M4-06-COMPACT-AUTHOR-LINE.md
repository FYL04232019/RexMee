# RexMee M4-06 — Compact author metadata

Version: `0.4.11-m4-06`, versionCode 24. Base: M4-05 `0.4.10-m4-05`.

Search result card metadata now renders `海绵小站 · #26737 · 昵称` rather than `海绵小站 · #26737 · 分享者：昵称`. The site and post ID remain visible when the original-poster nickname is absent. This is only a display-string change: source DOM author extraction, clean card layout, read-on-detail behavior, share operations, app ID, fixed release signing and Actions workflow are unchanged.

All existing search author, detail-only, share presentation, flat buttons/surfaces, navigation, and core Kotlin smoke checks passed. Signed Release build and actual device validation are separate.
