# M6-13A — Global Material Symbols Outlined migration

Version 0.6.20-m6-13a-material-global, versionCode 57. Fixed package com.rexmee.app and original release signing unchanged.

- All app-owned navigation glyphs now use Google official Material Symbols Outlined vector resources: search, language/source, cloud/drive, folder/organize, auto-awesome/AI, menu, close, arrows, refresh, open-in-new, add, more and chevrons.
- File browser uses Material Symbols even for **folders**, plus distinct material icons for videos, images, archives, Android installation packages, executables, audio, table files, source files, documents and unknown formats. All match the same 24dp style with theme tint.
- RexMee's old Canvas icon geometry and Lucide file icon paths are no longer used. Upstream official SVG paths are copied without redrawing, solely repackaged as Android VectorDrawable XML with coordinate translation for Google SVG viewBox. No icon fonts or network requests.
- The app brand launcher icon is intentionally preserved: it is the RexMee identity, not a generic UI icon.
- Source/drive add actions, overflowing source/drive menus, folder chevrons, browser navigation in SourceAuthDialog and tab navigation are migrated; behavior, color palette, layout hierarchy, touch behavior and Quark desktop-only restriction remain unchanged.
- Google Material Symbols source: https://github.com/google/material-design-icons/tree/master/symbols/web . Apache-2.0 license included at RexMee/licenses/MATERIAL-SYMBOLS-APACHE-2.0.txt.
- Test with GitHub release build, lint, fixed signature, and actual Android screenshots (light/dark, file browse, nav, sign-in dialog).

## 现行图标系统规范

此文档保留 M6-13A 的来源与迁移历史。后续 App 内图标的尺寸、主题、状态、点击区域、卡片操作入口与验收要求，统一参照 [`UI-ICON-SYSTEM.md`](UI-ICON-SYSTEM.md)。规范建立即不代表现有页面已经完成整改。
