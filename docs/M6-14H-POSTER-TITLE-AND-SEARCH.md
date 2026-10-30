# M6-14H — Discover spacing, search icon, single-line poster title

Release: 0.6.33-m6-14h-poster-title, versionCode 70; package com.rexmee.app, original fixed-signed Release only.

- Remove the wide "搜索资源" header text button; retain the operation using the bundled native Material Symbols `ms_search` vector in a 44dp accessible button with "搜索资源" content description.
- Separate the header row (50dp tall) from the horizontally scrolling category chips with 14dp explicit bottom margin, fixing the visual collision on narrow screens.
- Keep the actual TMDB poster grid, 6dp rounded corners, blue/purple media-type dot and numeric upper-right score.
- Place the entire title inside the poster at bottom left with one line only and END ellipsis (no marquee).
- Add a 48dp bottom black-to-transparent gradient to protect title and year legibility without changing the underlying TMDB images.
- Place title and existing small year tag in the same horizontal footer row with weighted title width and wrap-content year at bottom-right, preventing horizontal overlap.
- Remove the old title line below the poster.
- Preserve full title/metadata in the existing detail dialog and accessibility description; title tap continues to open detail, and resource search remains unchanged.
- Do not change TMDB API or settings, source extraction, network drive, transfer, or five bottom destinations.

Verification: native source regression checks, Android Release unit tests/Lint/assemble, pinned signing certificate and published artifact. Check on-device long names, narrow screen, increased font scale, no year, and light/dark themes.
