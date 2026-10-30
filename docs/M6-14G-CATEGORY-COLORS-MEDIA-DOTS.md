# M6-14G — Color-coded discovery categories and media indicators

Release: 0.6.32-m6-14g-category-colors / versionCode 69
Stable package: com.rexmee.app; retain fixed Release certificate; never ship debug.

## Visual
- Four category pills have distinct but restrained colors, light and dark: weekly trending warm orange, popular movies blue, popular series purple, top-rated movies gold.
- Add a small blue circular indicator before the two film categories, and a purple indicator before the TV series category; trending has no film-only dot because the feed mixes types.
- Replace the film / series text badge on each poster with a 9dp blue / purple round point (white hairline for poster contrast); media type comes from actual TMDB metadata.
- Keep score numeric at upper right and year in bottom right, 16dp high; do not reintroduce star.
- Reduce poster frame corner radius from 12dp to 6dp.
- Delete the visible instruction subtitle ("影视发现 · 点击海报可搜索对应资源站资源"); retain discovery title and search entry.
- Category selection still changes content and per-chip selected tint; same accessible media type announced for poster.
- TMDB API, credential settings, categories, resource search, fixed tabs and transfer workflows remain unchanged.

Validation: source checks, Release unit tests, lint, assemble, pinned fixed-signature check, Github signed artifact publish. Verify poster-dot contrast and category legibility on physical Android in both theme modes.
