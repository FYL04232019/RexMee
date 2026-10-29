# RexMee Plugin Package Distribution

## File extension

Canonical RexMee plugin files use **`.rxp`** (RexMee Plugin), following the common practice of short, application-specific extension suffixes. This is a RexMee-defined convention, **not an industry-registered plugin file standard**.

- `plugins/FilmyHub.rxp` — stable plugin ID `filmy-hub`, version `0.3.0`, schema v6.
- `plugins/HMXZ.rxp` — plugin ID `hmxz`, version `1.2.0`, schema v3.

Current RexMee imports packages by their bounded ZIP data and exact root `manifest.json`, not by file suffix. Therefore existing `.rexplugin` packages remain importable on the same app version. A `.rxp` package is the same restricted ZIP format, **not executable code**.

Use a stable, site-only filename and replace its contents on each release. Preserve the plugin manifest ID across updates. Historical versions remain in Git history; do not create parallel versions under `plugins/`.

Renaming the repository file does not update user-installed plugins, change plugin identity or grant additional capabilities. User import/upgrade approval remains required where relevant. No APK, root `RexMee-source.zip`, signing workflow, embedded plugin or cookies are modified in this commit.
