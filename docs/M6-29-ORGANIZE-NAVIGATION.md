# RexMee M6-29 — Organize navigation and collapsed working screens

Version: 0.6.55 (versionCode 92); signed APK uses the same permanently pinned RexMee release identity.

## Problem

The old MainActivity.showOrganize() appended all Media audit/organize, dual-library scan, Library policy, publication, return, Move test, Create Folder/Rename test, naming preview and unfinished placeholders to a single huge vertical page. Everything was expanded regardless of the user's current operation.

## New structure

- **Organize home** contains four native navigation entries only: **Media 整理**, **资源上架**, **资源下架**, **Library 管理**. Tapping an entry opens an independent screen. Android back and global top-toolbar Back return to the home.
- **Media 整理**: read-only Media audit and a single-video TMDB-driven maintenance panel. Detailed audit findings default collapsed. Movie-specific identification/operation fields appear only after selecting a video.
- **资源上架**: select Library video from the read-only scanner. Then reveal TMDB/category/target/confirmation controls progressively. Recovery actions remain available before selecting a file.
- **资源下架**: dual scan, published-file selection, and only then return target/reason controls. Normal browse sections default collapsed.
- **Library 管理**: Library scan, policy state management, most recent policy history collapsed.
- **扫描区域详情**: native reusable accessible collapse/expand control. Library rows expand by default only in the two screens where tapping Library files is essential. Media and read-only audit lists start collapsed.

## Safe navigation and snapshots

The screens are lazily created and disposed when navigating. Their one active worker cannot be silently canceled by tapping another Organize page, tab, Android Back, or the toolbar Back; navigation is denied with a visible explanation while a scan or a cloud action is in flight. Cloud writes remain single-action, independently approved and verified.

A complete session scan can be displayed again when switching between related screens. Cached data is read-only: the original Quark write-path always requires its own independent fresh GET and exact FID/path checks. Performing an actual cloud write immediately invalidates session scan snapshots. A Media-only scan explicitly invalidates joint-scan eligibility. The last selected Media file and Library file FIDs are restored only if still present in the matching complete snapshot.

The previous Move and Create Folder/Rename isolated probe UI classes and underlying test logic remain in source for diagnostic work, but are **not** mounted in any user-facing Organize screen. The unfinished feature roadmap and filename-demo cards also leave Organize. No new cloud permission or write endpoint was added.

## Acceptance

1. Overwrite the current fixed-signed RexMee with v0.6.55 without clearing data.
2. Tap Organize: only four feature entries, no massive stacked form.
3. Open Media 整理: audit summary/scan then file list, audit issues collapsed. Choose a movie: its identity, proposed action, and pending recovery become visible. Back returns to Organize home.
4. Open 资源上架: scan Library or both; Library files are tappable. Selecting one opens its current workflow. Unselected forms remain hidden. Open another screen and return: valid session Library scan and selected FID are restored.
5. Open 资源下架: scan both and select an existing published resource; only after selection appear return target and reason. Published resources and audit details do not fill the entire page by default.
6. Open Library 管理: Library file select, state edit, detailed history collapsed.
7. While a real cloud action or scanner is processing, attempt Back or switch tab: the operation should continue, navigation should be blocked, and no duplicate POST should be issued.
8. No Move/Create Folder/Rename test probes should appear in Organize. Confirm that no file is changed merely by opening an entry.

Actual Quark-account actions and real device UI interactions are not exercised by CI; they require phone testing.
