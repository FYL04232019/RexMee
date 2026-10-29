# RexMee Plugin Distribution Policy

## Stable plugin file names

The repository `plugins/` directory contains **one current `.rexplugin` per website**, without the redundant app-name prefix or version suffix:

- `plugins/FilmyHub.rexplugin` — site ID `filmy-hub`, current version **0.3.0**, schema v6.
- `plugins/HMXZ.rexplugin` — current 海绵小站 v1.2.0.

Future releases must **replace those files at their existing paths**, never add another filename merely for a new version. Git history preserves earlier releases.

Filename is presentation and distribution metadata only; manifest ID, site origin, permissions, internal version and Android installed-state handling are independent of the filename.

Changing paths in the repository does not update installed Android plugins. Re-importing the latest file is still required to upgrade a device's installed plugin, subject to the host's explicit permission and migration checks.

This commit only renames distribution files and revises this policy. `RexMee-source.zip`, Android APK, release workflow, signing keys and WebView cookies are unchanged.
