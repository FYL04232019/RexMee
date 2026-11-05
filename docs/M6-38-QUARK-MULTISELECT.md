# RexMee M6-38 — Quark-style Multi-select

Release candidate: 0.6.64-m6-38-quark-multiselect, versionCode 101.
Fixed package com.rexmee.app. Only pinned-certificate signed Release from CI.

## Visual/interaction model

Reference: user's Quark Android selection screenshot ("× 已选择1项 全选",
circular selections, highlighted rows, bottom fixed operations) and public
Quark file-management documentation. No Quark private API is used.

Browse:
- Normal Media folder tap enters folder; file tap opens details.
- Long press Media file/folder enables multi-select and checks that row.
- Remove the old "选择" button and folder chevron, as in M6-37.
- Per-resource three-dot menus stay in normal browsing.

Selection:
- Replace the **global** Media header with "× / 已选择 N 项 / 全选 ○".
- "全选" checks/unchecks all items in the CURRENT browsed directory/search.
  It does not silently select the entire Media library. Selection across
  folders remains explicitly preserved. A checked parent folder means its
  descendants are included by the existing selected-only planner.
- The list highlights checked rows; a circular toggle replaces the three-dot
  action in selection mode. Row tap toggles; breadcrumb path can navigate
  while in selection mode.
- Hide the five-tab bottom navigation and show a native pinned footer containing
  "自动整理所选 · N 项"; when N=0 the action is disabled.
- Close via header × or Android Back; restore normal Media header and tabs.
- Rescan or library change clears selection, protecting against stale FIDs.

## Safety and preserved features

- The selected list is passed unchanged to existing MediaAutoOrganize preview,
  including explicit identity/poster confirmation, one batch authorization,
  exact TMDB matching, sidecar exclusions, re-scan and verified one-step writes.
- Existing full-library automatic movie preview remains in upper-right overflow
  outside selection mode.
- No new Move/Rename/Delete endpoint is introduced in selection UI.
- No background permanent write authorization; no debug signing or build.

## Device acceptance

Confirm long-press once on folder and file, circular selected rows, inline
"全选" toggling current directory without affecting other selected folders,
selected count updating, fixed footer in place of five tabs, breadcrumb
navigation without resetting the selections, close/Android Back restoration,
and original poster confirmation on "自动整理所选". This code build cannot
substitute for real touch testing.
