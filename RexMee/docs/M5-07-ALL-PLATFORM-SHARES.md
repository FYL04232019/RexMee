# M5-07 Filmy-Hub all-platform resource discovery — source candidate

**Version:** `0.5.10-m5-07-all-platform-shares` (versionCode 36)
**Baseline:** v0.5.9 (versionCode 35), fixed Android ID `com.rexmee.app`.

## What this change implements

- Extends the declarative site-plugin schema to **v6**, adding optional `tabbedShares` with nine validated properties. Prior v1–v5 plugins continue to parse unchanged. The trusted host generates all JavaScript; plugin packages still contain no arbitrary executable code.
- When the user opens an actual resource detail, the host enumerates up to **8** declared tab **BUTTON** elements; visits them in sequence (no external link click, automatic forum reply or POST), polls the active tab and snapshot to distinguish `FOUND`, `EMPTY`, `PENDING` and `FAILED`, and restores the original tab after inspection.
- The scanning code has a **30-second total timeout**, at most 8 polls per tab, and checks origin, current detail ID, runtime ticket and WebView identity before accepting results. A broken tab is reported separately rather than hiding other successful tabs. Results are checked only for the opened resource, never pre-fetched for every search result.
- Strictly decodes observed, **same-origin** `/api/share/go/<base64url>` links into allowlisted HTTPS Quark (`pan.quark.cn/s/...`) or 115 (`115cdn.com/s/...`) shares; unknown domains, unknown queries, cross-origin URLs and invalid encoding are rejected. Resource item names, dates, platform and existing passwords are retained; links are not auto-opened or transferred.
- Adds a v6 optional read-only `titleTextSelector` for accurate catalog titles; Filmy-Hub plugin uses observed `a.media-card`, `.media-card__title` and `.media-card__meta`. The search-form selectors stay unchanged for same-ID migration compatibility.
- Delivers the unchanged stable Filmy-Hub ID `filmy-hub` version **0.3.0** as `plugins/RexMee-FilmyHub.rexplugin`, replacing the prior v0.2.1 blob at the **same repository path**. `replacesPluginIds` continues to name legacy `filmy-hub-catalog` for previously installed duplicates.

## Local source evidence

Four user-supplied MHT snapshots were examined as distinct test cases:

- 西游记之大圣归来: 2 selected Quark links, two platform tabs.
- 西游记 (1986): 2 selected Quark links, two platform tabs.
- 西游记续集: 1 selected 115 link with `password=LGNB`, two platform tabs.
- 西游伏妖篇: empty selected 115 tab, two platform tabs.

The MHT files **do not prove** that the unselected tabs load correctly during runtime, nor that all decoded links remain alive. They are *not* copied into the source archive or GitHub.

## Validation and limitations

- Full existing Kotlin core smoke suite and generated-JS tests: **PASS**. New tests for bounded tab activation, origin/path checks, empty panel, strict Base64URL decoding and Quark/115 providers: **PASS**.
- All existing + new Python source regressions: **PASS**. User-MHT selected-tab raw links checked locally against decoder inputs.
- **Pending:** Android Gradle `assembleRelease`, fixed-signature workflow, APK installation, actual WebView tab switching, device UX and full two-site acceptance.
- Only two observed cloud-domain formats are enabled for this plugin. An unknown provider fails validation instead of being falsely marked as successfully extracted.

## Identity/security guarantees

Existing UI icon, stable app package name, signing workflow/key/certificate policy, Hmxz bundled v1.2.0 plugin, on-device WebView cookies and existing site login records remain untouched. The GitHub source ZIP changes the host and therefore **requires one signed Release rebuild** before importing schema-v6 plugins. Future CSS selector changes in v6 plugins do not require a new APK.

## Build correction (2026-10-29)

The first Android GitHub Actions Release attempt, workflow run 40816772198, failed at `:app:compileReleaseKotlin`: `SitePluginStore.kt:359 Unresolved reference SiteTabbedShares`. The type exists in `core/SiteTabbedShares.kt` but its import was omitted from the Android storage class. Restored the explicit import and added `tests/check-tabbed-import-source.py` as a static guard. The candidate versionCode remains **36** because the failed build generated no installable Release. This local correction does not establish a successful Android Gradle compile; rerun GitHub Actions on the patched source.
