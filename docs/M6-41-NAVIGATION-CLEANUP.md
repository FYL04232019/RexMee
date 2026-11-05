# M6-41 — Single Back navigation

Version: `0.6.67-m6-41-navigation-cleanup` (versionCode 104).
Single UI change: remove the duplicate inline "上一级" button in the
Library/Media browsing path row. Path fills the row.

Top-left global toolbar Back already calls `OrganizeWorkbenchPanel.navigateBack()`:
- resource details: returns to list
- selection: exits selection mode
- search: clears search first
- subdirectory: navigates to its parent
- library root: returns to Organize home

The breadcrumb remains a path display during normal browsing. During selection,
its existing directory navigator can still move across directories without
discarding checked resources.

No new selection or cloud write behavior. Fixed-signing Release only;
real-device interaction acceptance remains pending.
