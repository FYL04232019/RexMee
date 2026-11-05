# RexMee M6-32 — Organize aligned to the built-in Drive browser

Version: `0.6.58-m6-32-drive-style-organize` (versionCode 95).
Application ID: `com.rexmee.app`. Existing permanent signing identity is unchanged.

## Reference and scope

The reference is **RexMee's own Netdisk/Drive tab**, especially
`QuarkNativeBrowserPanel.kt` and `MainActivity.showDriveActions`, not a new
third-party file manager. This is a UI/interaction change; scanner and cloud
writers are not replaced.

## Layout and interaction

- Keep compact Library / Media tabs. The active tab has the selected accent,
  including after switching to Media.
- Opening a tab without a complete session snapshot automatically starts a read-only
  scan, like opening a folder in the native Drive tab. Returning to a previously
  scanned tab reuses its session snapshot; no scan authorizes a write.
- Keep search and inline read-only refresh as directly visible controls.
- Render the current folder path with a contextual "up one level" control.
- Display flat native rows (24 dp type icon, 14 sp title, secondary metadata,
  minimum 60 dp touch-friendly height, per-row divider) rather than a large
  "Resources" card or vertically indented tree.
- Tapping a folder enters it; back up restores its parent. Searching spans the
  selected library. Existing page loading, file-type icons, and read-only scan
  snapshots are retained.
- Tapping a file opens a focused file detail with a return-to-resources control.
- Each row has an overflow action. Folder overflow is information-only.
  File overflow includes view/info and only the actions valid for its library,
  file type and verified complete snapshot.
- The **existing global header** now uses the same horizontal ellipsis as the
  Drive detail header. Root overflow: read-only refresh, explicit joint scan,
  Media standard directory tools (when an adequate scan exists), and available
  pending-operation read-only recovery. File-detail overflow shows applicable
  Publish / Care / Organize / Return actions; a joint scan is explicitly
  accessible for cross-library operations.
- Operation panels stay in the resource detail, not simultaneously mounted
  below the root file listing.

## Invariants

- Folder entry and resource information are read-only.
- A single-library scan can browse; it does not authorize cross-library writes.
- Publish/Return still require a joint scan plus fresh verification.
- Original cloud writers, manual confirmation, FID/path/size checks, persistent
  pending-operation locks, and post-write snapshot invalidation remain in place.
- No automatic rename, move, delete, directory creation or publishing is
  triggered by opening Organize, switching a tab, viewing or selecting a row,
  or opening an overflow menu.
- Scan or write in flight blocks navigation and changing selection.

## Physical Android acceptance (not implied by a passing source contract)

1. Upgrade the signed release on top of the existing RexMee install; check the
   app ID and pinned release certificate are unchanged.
2. Open Organize: the first Library scan starts read-only and displays one flat
   file listing, without the old enclosing "资源" card.
3. Compare directory browsing against RexMee's own Drive tab. Enter a nested
   folder, return to its parent, search across folders, refresh and load more.
4. Check selected Library/Media tab accent after switching either way.
5. Check root header overflow: refresh, joint scan, Media standard directories,
   and recovery only when applicable.
6. Check per-row overflow: folder metadata only; file actions constrained by
   current library and verified scan. Tap the file to enter detail and return.
7. Select a file's advanced operation. Its native approval form is reachable,
   and the joint scan remains a user-triggered step. Do not execute a real
   cloud write solely for a navigation acceptance.
8. Navigate during active scanning, verify the existing guard still protects
   in-flight work. Confirm browsing makes no cloud changes.

Source tests run in GitHub Actions. Release build, fixed signing verification,
and real-device touch behavior require their separate checks.
