# M6-13A UI r1 — Quark native browser interaction cleanup

- Version: 0.6.18-m6-13a-ui-r1; versionCode 55. Same applicationId com.rexmee.app, original fixed signing certificate and Release-only workflow.
- The two Quark actions (Open desktop login and Verify web read-only session) are in the existing drive overflow menu (...). They are no longer large blue buttons inside the Quark detail panel.
- Overflow menu order: desktop login, read-only verification, enable/disable plugin, remove from home. Non-Quark drive detail retains embedded website login and external browser fallback.
- Quark native file browser remains the main screen. It auto-loads folders using the existing read-only GET implementation. Verification from overflow updates a small on-screen status line, not a falsely authorized state.
- Old Android system ic_menu_agenda / ic_menu_save icons are replaced with 24-unit, 1.8 stroke custom folder and document outline glyphs, sized and aligned with the global RexMee icon style. Folder uses the app accent, document uses theme secondary text. Row height/spacing and chevron geometry are normalized.
- All earlier login, touch/focus, mobile-blocklist, source search/reply, file browse/pagination and signing constraints retained.
- Validation: source checks, Release compile/lint, permanent signing verification. Real Android screenshot review and tap tests outstanding.
