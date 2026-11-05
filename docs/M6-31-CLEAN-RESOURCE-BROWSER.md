# RexMee M6-31 — Clean Organize Resource Browser

Version: 0.6.57-m6-31-clean-resource-browser, versionCode 94.

## Actual problem

The M6-30 Organize workbench still displayed old scan-panel cards: a large full-width Scan Library button, a Resource List card, a second Library Resource Library card, explanatory copy, and redundant empty-state wording. The file list sat under those wrappers, rather than being the primary content.

## Changes

- A single Library / Media switch remains at the top.
- Beneath it is one search input and a 48-dp refresh icon, with no oversized Scan button.
- A single Resource surface contains current folder path, concise loading/error/empty status and paginated rows. The old Resource List and Library Resource Library card wrappers are not mounted in workbench mode.
- The initial opening of Organize initiates a read-only scan automatically; the refresh icon repeats a read-only scan under the existing in-flight guard.
- Folder rows navigate into that folder. Back to parent is visible only in subfolders. When searching, the search spans the selected library and shows paths to distinguish matches.
- Selecting a file switches from the list to a focused resource detail. A Back to resources action restores the list without another scan. Other action forms are not rendered simultaneously.
- Media's standard-directory tools appear below the browser only when appropriate; pending read-only recovery stays available without selecting a file.
- Library / Media cloud writes, manual confirmation, fresh GET verification, FID/path checks and persistent pending locks are unchanged. A write invalidates the scan snapshot.

## Acceptance on Android device

1. Upgrade signed Release (same app ID and signing certificate).
2. Open Organize: the initial Library read-only load starts; no oversized Scan Library button; one Resource card, not two.
3. Check search, refresh icon, folder drilldown, back to parent, pagination, and empty states.
4. Select file: list hides, file detail appears, Back to resources returns to the same read-only snapshot.
5. Change to Media: independent directory view, no duplicate audit or scanner panel. Check movie TMDB workflow and pending recovery without issuing a cloud write.
6. When Publish or Return is selected, Scan both remains an explicit user action; independent per-library scans never become joint authorization.
7. Navigate during in-flight scan/write and verify navigation is safely blocked.
8. Confirm no cloud changes are caused by browsing or auto-loading.

CI confirms source contracts, release build and signing; real Quark connectivity and touch behavior still need on-device acceptance.
