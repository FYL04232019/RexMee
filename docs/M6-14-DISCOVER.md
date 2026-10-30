# RexMee M6-14 — Discover replaces the Search main destination

Version 0.6.25-m6-14-discover / versionCode 62. Permanent package com.rexmee.app and release signing pinned; no debug APK.

## Navigation and behavior
- Existing stable destination ID SEARCH=2 remains unchanged, preserving user navigation ordering/default visibility preferences, but title now reads "发现" and icon is the official Google Material Symbols Outlined explore resource.
- Discover is the default screen for that destination. Original source "搜索资源" remains accessible as an internal screen from Discover, and when arriving from a Source's "前往搜索" menu.
- Existing site plug-in search, CAPTCHA, original thread loading, extracted share links, and Quark web-session transfer operations are untouched. A discovered movie's title is prefilled into original source search; the user triggers the existing search action.
- Discover provides native three-column film posters, Chinese labels, four TMDB categories, year and TMDB rating, title details, pagination, and a resource-search transition.
- If no TMDB credentials exist, it shows a truthful setup state rather than a fake ranking; the user can always enter resource search without credential setup.

## Metadata and security
- Official TMDB v3 endpoint only: HTTPS api.themoviedb.org GET, API Read Access Token as Bearer (configured by the user, never committed).
- Token encrypted on device via existing Android Keystore-based CredentialVault; no logs of tokens, no VPS.
- Poster images only from HTTPS image.tmdb.org via fixed format validated relative paths, bounded transfers, no redirects. If an image fails, show the existing Material placeholder.
- No TMDB data is presented as Douban. Categories labeled "本周热门 / 热门电影 / 热门剧集 / 高分电影"; popularity and scores are from TMDB.
- TMDB attribution and notice in Discover and About. Prior to external/commercial distribution verify official logo usage and licensing with TMDB; public demo key is not embedded.
- Request and response size limits, basic rate-limit/auth feedback; no fabricated records when access fails.

## Device acceptance
1. Bottom main tab becomes "发现", explore icon, previous custom nav order preserved.
2. With no TMDB token show setup and still access "搜索资源".
3. With valid TMDB Read Access Token obtain real Chinese movie/TV posters, category switching, detail and pagination.
4. Tap "搜索资源" for a movie: original search screen prefilled with title, source selector and all previous search functionality works.
5. Source card -> "前往搜索" navigates directly to source search rather than Discover, preserving chosen plugin.
6. Back from search returns to Discover; browser/Sources/Drives/Organize/AI behavior and Quark transfers unchanged.
7. No invalid token or failed network operation may display fabricated films. Validate on device.

Official docs: https://developer.themoviedb.org/docs/getting-started and https://developer.themoviedb.org/docs/faq .
