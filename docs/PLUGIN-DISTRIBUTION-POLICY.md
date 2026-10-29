# RexMee Plugin Distribution Policy

## One stable download path per site

The `plugins/` directory is a **current-distribution directory**, not a version archive. It contains exactly one file for each currently supported site:

- `plugins/RexMee-FilmyHub.rexplugin` — manifest ID `filmy-hub`, current version 0.2.1; declares migration from legacy `filmy-hub-catalog` in hosts that support M5-07 v5.
- `plugins/RexMee-HMXZ.rexplugin` — current Hmxz manifest v1.2.0, compatible with current host.

Both paths **must stay unchanged** on subsequent plugin updates. Update the blob contents at those same paths, without creating version-suffixed files in `plugins/`. Releases and Git history provide historical versions.

## Separation of states

Updating a repository file does not automatically update plugins installed on Android devices. Installing/re-importing a `.rexplugin` package must still pass the host's ID, origin, version, permission and migration checks; previously installed aliases are merged only after explicit user confirmation.

This commit only tidies the GitHub distribution directory. No host source ZIP, APK, build workflow, keystore, signed artifact, or user device state is changed.

Old versioned files remain available in prior Git commits, but their `main` branch paths are removed and should no longer be linked as current downloads.
