# RexMee 0.7.55 — M6-109 Scoped Organize Reads

Status: corrective development candidate. Owner reported Media organize stopped before submitting a write because the unrelated whole-Media scan failed; entering Library/Media also recursively scanned the area. 0.7.54 is not a complete device PASS. U5 plugin work pauses for this corrective stage.

## Changes

- Organize home remains network-free. Opening Library/Media locates the root and reads only the root listing; entering known child folders reads the actual FID via the existing Quark PC list endpoint. Parent/back navigation reuses a session snapshot. Pull/refresh reads the current directory. No change to the working Quark Native Browser or desktop-only session policy.
- Ordinary browsing fetches the current directory's pages, not its descendants. Existing UI renders batches of rows. This is not yet first-page streaming for extremely large individual directories.
- An explicit search, full audit, or whole-library automation may request the full inventory. A selected movie preview reads selected parents only; explicitly selected folders expand only their own subtrees. Snapshot metadata distinguishes recursive inventory, listed paths, and a fresh operation-scoped cross-library pair; ordinary browsing cache never constitutes permission to write. Incomplete local results cannot be represented as a complete inventory.
- Media movie/companion prepare, execute and reconciliation read the source parent and exact canonical destination chain. A changed unrelated subtree is not a reason to stop. Metadata upload, NFO, image replacement and their recovery read the target work folder, not the entire Media. Existing pending records, confirmed identity, no blind repeated POST, and file/size/FID verification are preserved.
- Library local care verifies the selected file parent, not both libraries. Library publication and Media return use a shared native on-demand destination-folder navigator, then fresh source/target directory reads; existing Move writers already check actual parent chains before/after writing. Library movie mkdir/rename preflight and recovery use the source parent and exact intended category/work folder.
- Network failure may retry only the same read-only page at most twice. Actual failure identifies directory and page. No cloud write retry or new business restriction.
- Return from an operation or finish automatic organize reloads the current directory when necessary; cached snapshots invalidated by writes are not used as current data. Explicit whole-library empty-folder review remains recursive by design.

## Verification

The JVM ScopedOrganizeReadTest uses a fake transport recording folder IDs/page numbers. Tests cover root-only reads, direct known-FID navigation, selected source and optional destination chains, selected subtree expansion, same-page retry, exact failed path/page, non-recursive snapshots rejected by inventory audit, and ordinary cache rejected by the operation-scope gate. Existing source tests are updated only where they asserted obsolete full-tree scan mechanics; identity, write guards, approval, historical checks, APK signing, plugin feeds and CI policy are retained.

Acceptance on Android: open Library and Media without a recursive scan; navigate folders, back, refresh; select a movie and review its companions; organize the movie and check only its involved directories are read (including scraper/wash); cross-library destination selection opens folder-by-folder; current file operation must not fail because of unrelated folder. Explicit full scan and full search must remain available. Cover installation with original certificate; existing app settings and plugins retained. Actual CI and signed Release plus device acceptance remain separate gates.

Version 0.7.55, versionCode 192. No new workflows, signing keys, cloud write endpoints, or plugin protocol changes.
