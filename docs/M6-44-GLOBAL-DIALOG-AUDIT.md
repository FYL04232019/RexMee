# RexMee M6-44 · Global dialog UI audit and unified components

Version `0.6.70-m6-44-global-dialog-unification`, versionCode 107. Release-only, fixed signer and unchanged package ID.

## Audit coverage

The entire native UI Kotlin layer under `app/src/main/java/com/rexmee/app/ui`
(23 existing modules) was reviewed for default Android AlertDialog,
`.setItems`, `.setSingleChoiceItems`, popup menus, full-height
website login dialogs, TMDB/candidate forms, transfer previews, confirmation
buttons and destructive operations.

## Changes

- One global light/dark dialog/alert style in `styles.xml`, with a shared
  20dp-rounded window surface, theme-appropriate colors and toned-down dim
  background. Automatically applies to all existing `AlertDialog.Builder`
  calls, including sensitive confirmation and editable form dialogs. No
  callback, positive-button validation or network writer is replaced.
- Native reusable `RexMeeDialogs.options` replaces all 14 option menus.
  The sheet sits at the bottom in a 22dp-rounded, theme-aware surface, with
  compact rows, official bundled Google Material Symbols where a matching
  icon exists, a separate cancel row, proper system Back/outside dismissal,
  and capped height for long options. No auto-execution on open or dismiss.
- Full-height official WebView authentication keeps its original lifecycle,
  host allowlist, focus/IME and no cross-site redirect rules. The surrounding
  custom Dialog and controls inherit the shared palette/rounded surface.
- Theme single selection uses the official Material Symbols check-circle
  instead of a hand-drawn tick glyph.

## Preserved security and behavior

- Cloud move/return/publish/organize and plugin reply flows retain their
  independent explicit confirmation and identity/generation gates.
- Candidate/TMDB dialogs, token forms, password access, confirmation and
  double-confirmation alerts continue to use the original builders/buttons
  with their original callbacks and OnShow listeners.
- No automatic plugin action, reply, WebView login, cloud write or AI request.
- No debug APK; fixed-signature release only.

## Acceptance

On device verify: five navigation/menu sources, long option lists, light/dark
rendering, folder navigation and selection, all cancel/Back behaviors, TMDB
poster/candidate approval, AI settings, plugin permission confirmation, and
the website WebView keyboard/focus/scroll behavior.
