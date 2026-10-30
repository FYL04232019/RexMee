# M6-14F — Smaller unified Discover badges

Version: 0.6.31-m6-14f-small-badges / versionCode 68, original com.rexmee.app package and fixed Release certificate.

User reports all three badges remain oversized at 20dp height. Reduce all three through their shared native badge helper:
- 16dp fixed height, 9sp text, 4dp corner radius, 3dp left/right padding.
- Disable TextView extra font padding to keep vertical text alignment balanced.
- Edge inset 5dp on all three badges, wrap_content width (no equal-width enforcement).
- Keep top-left film/series, numeric-only score top-right and year bottom-right.
- Preserve existing colors, poster rounded mask, three-column grid, titles, TMDB request/attribution settings, search and navigation.
- No new icons or graphics. No change to source, drive, transfer or authentication.

Verify Android Release tests, lint, unsigned assembly, pinned Release signature and publish. Real device check recommended for text legibility in different system font scale settings.
