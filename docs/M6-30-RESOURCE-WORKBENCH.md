# RexMee M6-30 — Library / Media resource workbench

Version: **0.6.56-m6-30-resource-workbench**, versionCode 93. Package and original fixed release signing remain unchanged.

## The previous problem

M6-29 divided the former long Organize page into four operation-first subpages. Media audit and maintenance, Library publishing, Media return, and Library status management still had separate scanning, selection, and forms. The new layout removed that division.

## Current design

The **Organize** tab opens a single workbench:

1. Select **Library** or **Media** at the top.
2. Scan the selected library, search its files by path or name, and tap a file.
3. The selected file shows only actions relevant to its actual location:
   - Library video: **Publish to Media**, and **Preserve / restrict state**.
   - Other Library files: **Preserve / restrict state**.
   - Media video: **Organize**; **Return to Library** is offered only with an exact locally verified RexMee publication record.
4. Selecting an action opens its existing guarded detail form. Unrelated forms are hidden.
5. An explicit **Scan both** control appears for cross-library workflows. One Library scan and one Media scan must never be combined to claim a joint authorization.
6. **Standard directories** is a separate Media tool for explicitly creating missing root folders, not a permanent large panel.
7. **Recover pending operation** is reachable without first selecting a file.

## What is no longer user-facing

- No four operation cards on the Organize home.
- No standalone Media audit panel; its read-only checks supply conservative status hints in the Media file list.
- No duplicate Media picker in the Media action details.
- No duplicate published-file picker in Return details.
- No isolated Move/Create Folder/Rename test panels or unimplemented roadmap cards.

## Safety and scope

This version unifies the **resource browse, selection and operation entrypoint**. It intentionally does **not** claim to have merged the independently verified cloud writer implementations. QuarkMediaMaintainer, QuarkMovieOrganizer, QuarkLibraryPublisher, QuarkMediaReturner and LibraryResourcePolicy retain their existing file-operation and policy-authority rules.

Browsing, search, area switching and file selection are read-only. Each actual write requires its original explicit confirmation and fresh cloud readback; same-FID verification, pending interlocks and single-request constraints remain. Switching the library or navigating away during in-flight scan, TMDB lookup or cloud work is blocked. When a cloud write begins, the shared scan snapshot becomes invalid, the result/pending details stay visible, and the user must scan again. A library status change is local but is checked against live cloud records.

**Status hints are not final publication certification.** In particular, a Media movie folder's naming conformance is not equivalent to a human-confirmed TMDB binding or verified publication.

## Physical-device acceptance

1. Install the new fixed-signed Release over the previous app without clearing data.
2. Enter Organize: see Library/Media selector directly, not the old four-card menu.
3. Scan Library and search/select a video: only Publish and Policy options. Nonvideo shows Policy only.
4. Scan Media and search/select a movie: only Organize, plus Return when an exact publication record exists.
5. Confirm that the underlying TMDB confirmation, step preview, and GET-only recovery controls remain usable.
6. Open Publish/Return: Scan both becomes visible; individual scans never authorize cross-library Move.
7. Switch Library/Media and return without rescanning an unchanged area; ensure selected-file details do not bleed between areas.
8. Begin a safe scan or lookup and try to navigate: the active request must not be silently canceled.
9. After an intentionally authorized cloud write, previous scan list becomes unavailable until a fresh scan; never duplicate POST.
10. Confirm that audit and isolated probe panels have no visible entry.

GitHub CI checks source contracts, Android Release compilation, lint and signature. It cannot substitute for Quark-account or touchscreen testing.
