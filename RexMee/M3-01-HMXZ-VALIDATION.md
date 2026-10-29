# RexMee M3-01 — Hmxz source adapter

## Evidence and scope

Built against **two user-provided MHTML snapshots** captured 2026-10-27.

- Search page: `https://www.hmxz.org/search.htm?keyword=%E8%B6%85%E7%BA%A7%E9%A9%AC%E5%8A%9B%E6%AC%A7`
- First-post page: `https://www.hmxz.org/thread-26737.htm`

The search form is GET to `/search.htm`, with input `keyword`; the title search range is selected.
The results are `ul.threadlist > li.thread[data-tid]`. Each row's `.subject a[href*="thread-"]`
contains the thread URL/title, and `.subject a.badge` contains forum tags. The captured search
returned thread IDs 26737, 23749 and 22880. The captured first post contains
`.message[isfirst="1"] .alert-warning` and says the resource text requires a reply.

## Implementation

- `core/HmxzSource.kt`: validated search URL and thread/share-link policies; DOM extraction scripts.
- `ui/MainActivity.kt`: native search field/results; user-initiated HTTPS WebView search using its
  existing CookieManager session; convert actual DOM entries to existing `ResourceHit` objects.
- User may navigate/login/solve checks on the real website and retry extraction.
- Native per-thread inspection reads only human-visible first post and recognizes `REPLY_REQUIRED`,
  `LINK_AVAILABLE`, `NO_LINK_VISIBLE` or `UNRECOGNIZED`. It never posts replies or bypasses the site's restrictions.
- Native result list shows a maximum of 50 **current-page** entries. Pagination, other source
  adapters, automatic reply, drive login, import and transfer are **not** implemented.
- Only canonical hmxz.org thread URLs and https://pan.quark.cn/s/... share URLs are accepted.

## Verified locally

1. Core Kotlin smoke checks: PASS (URL construction, origin protection, share URL checks).
2. Chromium executed actual extraction JavaScript against supplied HTML snapshots: PASS,
   parsed exactly 3 results with IDs 26737/23749/22880, and detected REPLY_REQUIRED for 26737.
3. ZIP CRC integrity to be checked before GitHub upload.

## Not verified

- Live requests and logged-in session on user's Android device.
- Android Gradle :app:compileReleaseKotlin, unit tests, lint, Release APK signing/identity.
- Real thread with visible, valid Quark share URL and any save/import workflow.

The build workflow is unchanged and generates only the existing fixed-key signed Release APK.
