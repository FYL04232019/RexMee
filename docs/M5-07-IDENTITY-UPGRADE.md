# RexMee M5-07 — stable Filmy-Hub ID, explicit capability grants and duplicate migration

**Version:** `0.5.9-m5-07-identity-upgrade`, versionCode **35**, based on `92d3e578e55418a1c46a0ccd253ad431ebf52b52`.

## Fix
- Filmy-Hub originally installed as `filmy-hub` v0.1.0, OPEN-only; the 0.2.0 catalog test used a different ID `filmy-hub-catalog` and was displayed as a second independent plugin.
- v5 manifest format introduces optional, bounded `replacesPluginIds` (max 3) so data-only plugins can declaratively describe prior IDs to retire, with no site-specific Kotlin branches.
- New plugin `RexMee-FilmyHub-v0.2.1.rexplugin` uses stable ID `filmy-hub`, requests the prior read-only catalog abilities and declares replacement of `filmy-hub-catalog`.
- Host previews bounded selected bytes, displays added capabilities and IDs to be retired, and requires explicit **确认升级** before modifying any state. Insertion must retain the same exact site HTTPS origin and a strictly increasing numeric version. Existing privileges cannot be dropped.
- Canonical manifest is installed and checked before retiring the duplicate, retains existing canonical enablement, and preserves the previous canonical version in the existing rollback slot. If no canonical plugin existed, an enabled duplicate's enabled state is migrated. Cookies are untouched.
- User-declined migration leaves both plugins unchanged. Existing v1–v4 plugin packages and the bundled Hmxz v3 plugin remain compatible. The plugin remains declarative and never runs arbitrary JS or unattended replies.

## Tested
- Complete Kotlin core and synthetic DOM/JS smoke script: **PASS**.
- All 17 Python source regression scripts, including new M5-07 identity/migration guard: **PASS**.
- ZIP integrity, v5 root manifest and GitHub binary blob verification: **PASS**.
- **Still pending:** Android fixed-signature Release build, real-device migration with two installed entries, live Filmy-Hub search/share extraction. The catalog selectors remain test-only, not real-site-accepted.

## Invariants
`com.rexmee.app`, original keystore/Actions workflow, existing app UI and WebView cookie store unchanged. Only `RexMee-source.zip` and the new plugin/document files are updated.
