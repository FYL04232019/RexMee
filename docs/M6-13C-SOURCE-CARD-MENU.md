# M6-13C — Source actions directly on source cards

Version: 0.6.24-m6-13c-source-actions; versionCode 61.
Package: com.rexmee.app; original pinned release signing remains unchanged.

## UX decision

The source detail screen introduced a redundant navigation step. The Source home card already shows source name, host and status. The only buttons on the redundant page were Login / Authorization and Go to Search; remaining actions were in the detail-page overflow.

Every source card now provides its own Material Symbols more_horiz action at the right, replacing the chevron. Tapping anywhere else on the card opens the same action sheet instead of navigating to an intermediary page. No source-detail route or state remains.

## Menu behavior

- Login / Authorization: original source-authentication flow.
- Go to Search: only if the associated plugin is enabled and supports SEARCH. Switches the active search plugin to this source.
- Source information: a lightweight dialog shows domain, plugin version, built-in / installed state and supported site/search/thread/share/reply capabilities; bookmark-only explanation when no adapter exists.
- Built-in plugin: restore built-in rules; rollback if a previous version exists.
- Other installed plugin: enable/disable, uninstall with prior confirmation, rollback if available.
- Saved website bookmark: remove only after confirmation, preserving site cookies.
- Plugin management remains reachable through the existing drawer. Search, reply, extraction and Quark transfer are unchanged.

## Boundaries

No new sources, expanded providers, background actions or automatic side effects. Existing login, plugin mutation and removal callbacks are reused; destructive actions preserve confirmation dialogs. All icon resources remain Google Material Symbols Outlined.

## Validation

CI verifies card overflow routing, absence of obsolete source detail, action coverage for supported/unsupported plugins, Android Release build and lint, original pinned certificate, and dev-latest publication.

Real-device acceptance: both source entries show overflow, pressing the icon or the rest of the card opens the same menu, login launches website authentication, the eligible source opens Search, operations affect only the chosen source and back closes menu to Sources.
