# M6-14D — Native rounded TMDB poster cards

Release: 0.6.29-m6-14d-poster-cards; versionCode 66.
App identity: com.rexmee.app; fixed signed Release only, no debug variant.

Approved visual design:
- Keep three native poster columns with their real TMDB images, titles, categories, loading/error states, and tap-to-search details.
- Apply one 12dp rounded clipping frame around each poster; keep images at CENTER_CROP.
- Show "电影" / "剧集" at the top-left in separate blue / purple chips based on actual TMDB mediaType.
- Show only numeric rating + native Android star at top-right, using a compact dark/gold badge; omit the "TMDB" label from the card.
- Show the year in a subtle dark badge inside the poster at bottom-right. Omit missing values, do not invent defaults.
- Show only the title below the poster. Remove the old metadata caption.
- Hide the now-redundant category/page status during successful loads; preserve meaningful loading, error and empty messages.
- Preserve the existing TMDB source attribution in Settings, Keystore-backed token, search behavior, category switching, API requests and poster fetching.
- No changes to bottom nav, Sources, Drives, reply/captcha flows or Quark transfers.

Verification: source regression, Android Release unit test / lint / assemble, pinned signature, final APK.
Manual acceptance: check narrow device three-column badges do not overlap, long titles, dark mode, scroll/tap, and all four TMDB categories.
