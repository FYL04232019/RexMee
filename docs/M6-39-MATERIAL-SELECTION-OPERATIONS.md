# RexMee M6-39 · Official Material Symbols selection action panel

Version: 0.6.65-m6-39-material-action-panel (versionCode 102).
Package and fixed release signing identity unchanged.

## Interaction
- Normal file/folder rows always display a genuine bundled Google Material
  Symbols selection circle on the right, replacing the per-row three-dot menu.
- One tap on that circle adds/removes the exact resource FID from the selection.
  Long press is no longer a requirement or row shortcut.
- Folder BODY tap still enters a folder; file BODY tap still opens its details.
- After the first circle selection the header becomes Close / 已选择N项 /
  当前目录全选 with official close and circular selection vector assets.
- A rounded floating action panel replaces the five-tab navigation and displays
  only currently valid existing operations. Removing the final check or Close
  restores normal tabs and header.
- Folder selection still expands only to the chosen folder's descendants in
  the original MediaAutoOrganize preview. Cross-folder picks persist until
  deselection, rescan, library switch or exit.

## Source of icons
These are verified official SVGs from
google/material-design-icons/symbols/web/<name>/materialsymbolsoutlined/*_24px.svg
(Apache-2.0), converted to bundled Android VectorDrawable using the exact
official pathData: info, publish, policy, auto_mode, rule_folder,
move_to_inbox, radio_button_unchecked, check_circle (FILL=1).
Existing ms_close.xml and ms_description.xml are reused. There is no
hand-drawn glyph or other icon library in the action bar.

## Operations by scope
- Single Library file: 资源信息, 查看详情, 上架至 Media (supported video),
  保全／限制.
- Single Media file: 资源信息, 查看详情, 自动整理 (supported video),
  规范整理 (supported video), 下架回 Library (when return-eligible).
- Single Media folder: 资源信息, 自动整理 (same folder descendant filter).
- Multiple Media files/folders: 自动整理所选 (same M6-34/35 engine).
- Multiple Library items: no false batch publish or batch care. The
  footer explains that the existing one-file writers do not support batch.
- Opening selected details exits selection. No selection action alone writes.

## Safety
No change to QuarkMediaMaintainer/Publisher/Returner/Care write engines,
TMDB exact matching, batch poster confirmation, fresh GET checks, pending locks
or stop-on-uncertainty. Full Media automatic movie preview stays in global
top-right overflow. No debug build and no cloud mutation from selecting.

## Device acceptance
Verify right-side circle tap (not long hold), normal folder/file tap,
select-all current directory, nested folder navigation, selected count and
dynamic bottom operations, restrictions on mixed/multiple selections,
close/restored tabs, and poster batch approval. The signed Release build
is a prerequisite, not a substitute for real-device interaction testing.
