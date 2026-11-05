# RexMee M6-37 — Long-press selection and clean folder rows

Version: `0.6.63-m6-37-long-press-selection`, versionCode 100.
Application ID `com.rexmee.app`; GitHub fixed-signed Release only.

## Interaction contract

**Media browsing (not selecting):**
- Folder row tap enters child folder; file row tap opens resource details.
- Long press a Media folder/file activates multi-select AND checks that exact item.
- No always-visible "选择" button; no file/folder navigation chevron.
- Standard per-resource three-dot actions are preserved.

**Media selecting:**
- Each row has a checkbox instead of a three-dot control.
- Tap file/folder row toggles its selection; long pressing again does not
  accidentally deselect it.
- Selection bar shows exact selected count, "自动整理所选" and "取消选择".
- Tap the existing breadcrumb path (now accent-colored) to navigate among
  direct child directories or back to parent while selecting; the normal
  directory back button also moves up. This is required because tapping a
  folder row now toggles the checkbox in selection mode.
- Selected identities survive intra-Media folder navigation but are cleared
  on scan refresh, library switching or leaving selection mode.
- Android Back first exits selection mode, then resumes folder/home routing.

**Automation:**
- User-selected IDs/folder subtrees are the only scope sent to M6-34's
  existing strict movie auto-organization preview.
- The one batch poster/TMDB confirmation, per-step cloud GET verification,
  pending locks, no automatic POST retries, and fixed signing remain.
- The prior full-library automatic movie preview is still available from
  the top-right "…" menu. No manual directory creation is necessary.

## Physical acceptance

Verify long press on the Movies and Videos folders, on one Media movie file,
normal file/folder taps, checkbox toggling, path navigation between folders,
cancel and Android Back, three-dot preservation, and the selected-only
poster confirmation. No cloud mutation should occur merely by selecting
files or navigating. Signed build does not constitute real-device acceptance.
