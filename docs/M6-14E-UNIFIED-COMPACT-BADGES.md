# M6-14E — Compact unified poster badges

Release: 0.6.30-m6-14e-unified-badges (versionCode 67). Package com.rexmee.app; only the original fixed-signed Release is deliverable.

User-approved native overlay dimensions:
- Three poster badges: top-left film/series, top-right rating, bottom-right year.
- All 20dp tall with 10sp text, 6dp corner radius, 5dp horizontal text padding, and 6dp inset from poster edges.
- Width wraps content; badges deliberately are not equal width.
- Numeric rating only; remove the Android star drawable. Retain dark badge and gold outline; retain existing blue/purple type colors and dark year badge.
- Keep 12dp poster corners, the title directly below, three columns, TMDB data and settings, and resource search.
- Use one shared Android TextView badge constructor to prevent future drift between the three styles.

Verification: check-discover-source.py + Release unit tests / Lint / assembly, pinned-signature APK verification and GitHub publishing.
On device: inspect spacing on narrow screen, all three badges in one poster, 4-digit year, title wrapping, and dark mode.
