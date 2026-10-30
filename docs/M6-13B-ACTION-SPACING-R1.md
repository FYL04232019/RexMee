# M6-13B UI r1 — Global action button spacing

Version 0.6.23-m6-13b-action-spacing (versionCode 60).

## Confirmed input
Real Quark share transfer was confirmed working on device. Two screenshots show rounded buttons touching in (a) drive detail back + overflow and native folder back + refresh, (b) Quark share row select + enter.

## Root cause
HubWidgets.row() and SearchWidgets.row() returned basic horizontal LinearLayout with no shared spacing rule. Some call sites applied margins and others did not. Increasing button corner radius or inserting empty overlay spacers would not solve the inconsistent ownership.

## Change
- RexMeeActionRow provides the **minimum 8dp gap** between adjacent actionable direct children (both clickable). It accounts for previous right margin and next left margin, filling only the deficit.
- HubWidgets.row() and SearchWidgets.row() share this policy. It covers drive/source detail headers, file-browser back + refresh, share preview select + enter, plugin actions and search controls.
- Standalone toolbar/footer controls in SourceAuthDialog and navigation-preferences arrows now use RexMeeActionRow.
- Non-clickable icons, text, full-width list rows, bottom navigation tabs, platform AlertDialog controls, themes and visuals are unchanged.
- The gap is outside button backgrounds and therefore also separates touch targets; no extra spacer views or overlapped hitboxes.
- No changes to Quark share save API, read-only browsing, login, cookies, external requests or resource extraction. Same com.rexmee.app package and fixed release signing certificate.

## Validation
CI enforces source policy, full Android Release unit tests + lint + compile, and original signing identity. Device review must compare light/dark button bars, share row with long filenames, top action row and browser toolbar. The gap is measured in dp, not raw pixels.
