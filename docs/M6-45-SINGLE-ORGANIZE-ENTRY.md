# M6-45 — Single organizing entry / remove redundant sheet Cancel

Version `0.6.71-m6-45-single-organize-entry`, versionCode 108.
Release only; fixed signing identity and application ID `com.rexmee.app`.

## User-visible changes
- All `RexMeeDialogs.options` action sheets now contain only one rounded
  content card. Removed the redundant separate bottom Cancel card; close remains
  available via the 44dp top-right official Material Symbols close icon, tapping
  outside, and Android system Back. Opening a sheet does not execute an action.
- A selected Media video has **整理** as its sole everyday organizing action;
  **规范整理** is removed from the selection footer and the file-detail overflow.
  **详情** remains last.
- Whole-Media preview and selected-only Media auto organization still run through
  the original preview, TMDB candidate/poster checks, explicit approval and
  verified cloud write engine.

## Non-changes
- Retain `MediaMaintenancePanel` and `Operation.ORGANIZE` internally so a
  pending/uncertain legacy operation can still be reconciled safely; no new
  end-user entry can invoke the manual workflow.
- Existing permission gates, Library publish/care, Media return, only-Release
  fixed certificate, and dark/light dialogs are unchanged.
- No write, scan, storage or network endpoint changes.

## Device checks
Check source, drive and organize option menus for no second Cancel card,
and verify ×, outside tap and Android Back close. Check Media single-video
selection footer for **整理** and **详情** (and Return where eligible), without
**规范整理**; full-library and selected-only preview remain available.
