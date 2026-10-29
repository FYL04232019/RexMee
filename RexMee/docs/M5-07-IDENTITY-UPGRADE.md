# RexMee M5-07 repair — stable site ID and permission-consented upgrade

Candidate: 0.5.9-m5-07-identity-upgrade (versionCode 35). Base: 0.5.8 (versionCode 34).

## Cause and repair

v0.1.0 Filmy-Hub was released under plugin ID `filmy-hub` as OPEN-only.
The v0.2.0 catalog trial used `filmy-hub-catalog` to avoid adding privileges to the same ID.
Because plugin identity is keyed by ID, the app displayed two independent Filmy-Hub cards.

Host now understands a **declarative** v5 manifest field `replacesPluginIds` (0–3 stable-format IDs).
No Filmy-Hub site identity is hard-coded into the host. The new package uses canonical
`filmy-hub` version `0.2.1`, with `replacesPluginIds:["filmy-hub-catalog"]`.

- The host previews the *exact bounded bytes* selected via Android SAF, checks existing
  plugin ID and HTTPS baseUrl, checks strictly higher numeric version for migration,
  and presents the **additional capabilities and IDs to be removed** to the user.
- Nothing is installed, enabled, or removed before the affirmative **确认升级** action.
- If accepted, the v0.1 canonical plugin is upgraded, retaining its enabled state.
  Only after the new canonical manifest is persisted are duplicate legacy IDs removed.
  Fresh installs without any previous ID remain disabled by default. Cookies are not touched.
- A prior canonical version is preserved in `.rollback` and can be restored through
  the existing explicit rollback control (the rollback validation allows capability decreases).
- Same origin is mandatory. Existing privileges cannot be removed through a routine upgrade.
  Existing search target paths cannot be replaced silently. New privileges require exact approval;
  old built-in plugin override policy remains strict.
- All installed v1/v2/v3/v4 plugin manifests and the bundled Hmxz v3 package remain supported.
- Old test packages `filmy-hub-catalog` continue to work until user explicitly imports and
  approves the v0.2.1 migration. The app never deletes a plugin on startup.

## Validation

- Kotlin core + synthetic browser JS smoke suite passed.
- 17 Python source guards passed, including migration/permission guard.
- `.rexplugin` ZIP contains exactly root `manifest.json` and schema v5 with stable ID.
- **Pending:** GitHub Actions fixed-signature Release build, on-device installation/upgrade,
  real Filmy-Hub DOM/search and share extraction. Do **not** claim that site extraction
  succeeded based only on the manifest/JS mock.
- Original app ID `com.rexmee.app`, key settings/workflow, UI styles and cookies unchanged.
