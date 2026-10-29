# M4-07 — Share value contrast and direct tap-to-copy

Version `0.4.12-m4-07` / versionCode 25, based on accepted search-card layout M4-06.

Resource Detail alone displays each *real extracted* share URL or App share command in a separate flat, clickable tile, with tinted selected fill, accent label, dark/light primary text and a compact “点击复制” hint. Tapping anywhere in a tile copies **only that exact original raw value**, preserving full commands, punctuation, URLs and query parameters. Multiple items are separate; no selector or accidental combined value. Uses a bounded ripple and non-modal Toast (not an AlertDialog). Redundant large copy button removed; optional Open Share URL remains.

The search result card remains title / source / post ID / optional author / tags, with **no** extra body GET, inspection state, raw share data, or copy entry. Existing read-on-detail inspection, login/reply/CAPTCHA, source validators, no link-validity claim, cloud transfer and App identity are unchanged.

Static source and Kotlin core smoke checks PASS. Fixed signing cert and GitHub Action workflow unchanged. Signed Release and phone-level verification remain separate.
