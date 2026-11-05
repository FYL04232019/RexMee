# RexMee M6-42 — Search icon + global native pull-to-refresh

Version `0.6.68-m6-42-global-pull-refresh`, versionCode 105.
Application ID and release-only fixed signing unchanged.

- Library/Media browser right-side 44dp refresh icon is replaced with the
  bundled Google Material Symbols `ms_search`; text input remains, search
  filters the complete current scan in memory and does not touch cloud state.
  Tapping icon focuses empty input or applies typed text and hides keyboard.
- Shared native homeScroll supports a downward pull **from the top** with a
  96dp vertical threshold. Horizontal gestures and drawer motion remain
  independent; the child receives ACTION_CANCEL before refresh to prevent
  accidental actions. Small progress indicator is shown after triggering.
- Sources: refresh installed source configurations/plug-in management UI.
- Drives: refresh installed drive configurations; Quark detail re-GETs the
  **current** folder via existing native browser and does not navigate home.
- Discover: home refresh re-renders recommendations; resource search reissues
  an existing explicit keyword read request; detail repeats the GET-only
  reply-gate inspection without posting any reply.
- Organize: home rerenders navigation; a Library/Media detail requests the
  existing bounded GET-only scan, preserving current folder when still valid;
  refuse while multi-select, scan or operation is active.
- AI: reload local conversation/profile view only; never resubmit an AI
  request or lose chat history. Busy requests refuse pull refresh.
- Native web login/HTML operations are excluded from pull handling.
- No AndroidX/dependency, no cloud write method changed.
- Requires real device validation of gesture recognition, nested paths and
  no accidental button activation; CI is a build/source validation only.
