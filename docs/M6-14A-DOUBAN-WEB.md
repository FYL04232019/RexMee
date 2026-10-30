# M6-14A — Discover with the official Douban website

Release: 0.6.26-m6-14a-douban-web; versionCode 63.
Application identity: com.rexmee.app; permanently pinned Release signing unchanged.

## Decision and boundaries

Discover now displays **the actual official Douban webpage**, not a recreated poster feed. No TMDB API, API key, scraping, DOM extraction, copied ratings, or unofficial Douban API. The previous TMDB catalog, encrypted credential configuration, and live TMDB panel are removed; an upgrade migrates away the obsolete encrypted preference value once, without erasing the shared Android Keystore key.

The source search/reply/CAPTCHA/thread validation, share link extraction, and tested Quark transfer paths are unchanged. Discover retains the stable navigation ID and Material Symbols icon.

## UX
- Discover defaults to https://movie.douban.com/explore.
- Native shortcuts to official Explore, chart, and Top 250 pages.
- A normal, **visible and interactive WebView in a dedicated FrameLayout between the app toolbar and bottom tabs**, not a WebView nested in RexMee's ScrollView and not the hidden site/plugin automation WebView.
- The webpage controls its own text, layout, posters and account sign-in. Its navigation history is handled by Android back; toolbar supports reload.
- If the site restricts in-app browsing or fails to load, a visible message and explicit "浏览器" button open the current official HTTPS address in the user's browser. External links require explicit confirmation and open in the system browser, not with the RexMee web session. HTTPS SSL errors are cancelled, not bypassed.
- One-tap "搜索资源" enters the existing native site search blank.
- To transfer a film name, user long-presses/copies the title on the webpage and taps "片名搜索". The app reads the clipboard **only on this explicit action** and shows a confirm/edit dialog. It does not inject JS or scrape the page. The approved text pre-fills the existing resource search.
- WebView is destroyed on page change, avoiding stale touch intercepts and the previous focus-confusion defect.

## Navigation
SEARCH remains ID 2, titled "发现"; preserves saved visible-order and default-tab preferences. Source-card "前往搜索" still goes directly to native resource search, not Discover.

## Validation and limitations
- CI checks native hierarchy, HTTPS Douban host restriction, no DOM scraping or credentials, external browser fallback, no TMDB source components, full Android release build/lint, fixed signing certificate and publish.
- Real-world website operation is subject to Douban availability, login and in-app browser restrictions. Passing CI is NOT a claim that Douban accepts WebView.
- Device acceptance: native scrolling/touch/navigation, webpage copying, explicit name search, back behavior, external browser fallback, original resource search and Quark transfer unaffected.
- Copyright: Douban's webpages remain Douban's own. The app does not mirror data or redistribute posters/ratings.

Official pages: https://movie.douban.com/explore ; https://movie.douban.com/chart ; https://movie.douban.com/top250
