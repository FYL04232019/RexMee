# RexMee M6-35 — Selected Resource Automatic Organize

Version 0.6.61-m6-35-selected-media-auto, versionCode 98.
Existing fixed-signed Release and package com.rexmee.app unchanged.

## Intent

The user chooses one or many resources from Media, then the automation handles
directory creation, move, rename and GET verification. Do not substitute a
manual "Standard Directory Management" menu or a hand-operated step runner.

## UX

Organize > Media > 选择 > check one or multiple file or folder rows
(possibly across nested folders) > 自动整理所选 > preview/one batch approval.
The Media overflow also offers "选择资源自动整理"; if the first scan hasn't
finished, selecting waits for the read-only scan to complete.

Folder selection includes descendants recursively; a standalone file selection
includes only that FID. Overlapping parent/child choices are unioned, not
processed twice. Leaving the area or rescanning invalidates selections.

## M6-34 remains available

The original "自动整理电影（全库预览）" menu remains independent. It keeps
the original first-24-videos preview behavior, strict TMDB matching, sidecar
and ambiguity exclusions, no direct ad-hoc POST, one cloud write at a time,
fresh Media scans, FID/size checks, pending locks, no automatic retry,
and user stop control. Selected scope uses the same engine and precautions.

"标准目录管理" is no longer a public menu action: the guarded existing
writer already creates missing /Media/Movies and movie folders automatically
when a selected movie's verified step requires them. Its internal maintenance
functions remain for compatibility, not as a required manual prerequisite.

The Library home badge is "资源库" instead of the old misleading "入库".

## Acceptance

- Verify checkbox selection persists across folders, but clears on rescan.
- Selecting a folder never adds non-descendant content.
- Selecting one media file never processes other media files.
- Full-library automation still appears and behaves independently.
- Batch approval is once per list, not once per create/move/rename step.
- Manual one-movie operation is not removed.
- Real Quark cloud writes and touch behavior require separate device testing.
