# RexMee M6-43 — Minimal refresh and clean lists

Version `0.6.69-m6-43-clean-refresh-and-rows`, versionCode 106.
Fixed package and signed Release only, no debug variant.

Only two visual adjustments:
1. The native global pull-to-refresh indicator retains its existing centered
   Material/themed indeterminate spinner. Remove the trailing "正在刷新当前页面…"
   label and its 8dp spacer. All five destination refresh dispatches and
   selection/write guards remain unchanged.
2. Remove thin horizontal dividers between Library/Media file and folder
   rows, in both native workbench browsing and legacy list rendering.
   Keep item spacing, labels, selection circles, touch handling, and
   separate audit preview content unchanged.

This is a styling-only follow-up to M6-42. Revalidate on device.
