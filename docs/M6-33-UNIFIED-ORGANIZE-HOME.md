# RexMee M6-33 — Organize Home Matches Sources and Drives

Candidate: `0.6.59-m6-33-unified-organize-home` / versionCode 96.
Application ID: `com.rexmee.app` (unchanged).
Signing: existing fixed certificate, signed Release only through GitHub Actions.

## Screenshot-identified issue

M6-32 displayed oversized Library/Media toggles, a standalone search field,
a /Library path caption, and a plain list directly under the top-level "整理"
title. In the same application, Sources and Drives have independent white
rounded entry cards with a pale icon tile, two text lines, a status pill
and one right-side action. The discrepancy is the **navigation level** and
card grammar, not a missing icon.

## M6-33 structure

- Organize root has two cards: **Library** and **Media**, each using
  `HubWidgets.panel()`, the same 52x52dp icon tile, text spacing, pill and
  48x48dp overflow touch target as the Sources cards.
- Root has no search field, no Library/Media toggle buttons and no exposed
  scan results. It does not issue any cloud request merely to open the root.
- Tapping a card opens that library's separate native file-browser page:
  top toolbar changes from **整理** to **Library** or **Media**, with a back
  arrow and contextual three-dot menu, matching the Drive card-to-detail route.
- The individual browser is contained within one `ui.panel()` surface.
  It keeps the actual folder path, search, refresh, file/folder list, paging,
  Material file-type icons, and per-file contextual menu from M6-32.
- Folder navigation is progressive. Toolbar back first returns to parent
  folders, then to Organize's two-card home. Android Back mirrors this.
- Root card overflow offers area-specific entry and explicit joint read-only
  scan; Media standard directory tools and pending-operation recovery appear
  only when their existing preconditions apply.
- Inside a library, the toolbar overflow manages context-specific
  refresh/scans/tools; per-file overflow manages allowed actions. No persistent
  action panels are stacked below the list.

## Safety invariants

- Opening the Organize root does not scan or alter cloud files.
- First entry into a library may auto-start a read-only scan. A completed
  session snapshot can be used for browsing.
- Single-library scan does **not** authorize a cross-library write.
  Publishing/returning still require an explicit joint scan plus fresh
  write-time GET verification.
- The approved publisher, returner, media maintenance and care engines remain
  the only writers. Their manual approval, identity checks and pending
  interlocks stay unchanged.
- In-flight scans/writes block page and folder transitions; cloud writes
  invalidate cached scan snapshots.

## Android acceptance

1. With a signed v0.6.59 installed, compare the three app tabs:
   Sources, Drives, Organize. All should use the same root card grammar.
2. In Organize root, only Library and Media entry cards should appear.
   No Library/Media toggles, path, search bar or file rows on the root.
3. Tap Library -> enter a separate Library page. Header has back and
   contextual overflow, file listing appears within a white card.
4. Enter a nested folder; toolbar back returns to parent, then back to
   the Organize card home. Android Back does the same.
5. Repeat in Media; check search, read-only refresh, pagination and
   per-resource overflow.
6. Confirm no cloud write occurs on app opening, card tapping,
   navigation, scanning, or opening any overflow.
7. In resource details, verify contextual advanced operations and
   manual approval flows remain reachable, without performing a live
   cloud mutation for this UI acceptance.

Neither an updated source contract nor a GitHub commit is proof of a
successful Android build, signing, or real-device touch acceptance.
