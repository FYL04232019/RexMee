# RexMee M5-01 — Site plugin kernel (installable manifest-only phase)

**Source:** 0.5.0-m5-01, versionCode 26, Android package `com.rexmee.app`. Baseline: 0.4.12-m4-07. No signing workflow, fixed certificate, AI storage, browser cookie, Hmxz reply/CAPTCHA, UI icon or navigation migration.

## Delivered in this phase

- `core/SitePlugins.kt`: typed site capabilities, constrained URL policy, runtime registry, adapter interface, and `HmxzSiteAdapter` bridging the previously accepted Hmxz parsing/search internals.
- `storage/SitePluginStore.kt`: import `.rexplugin` via Android Storage Access Framework, bounded 128 KiB ZIP and 16 KiB JSON manifest, one `manifest.json` entry exactly, allowlisted keys/permissions, single-host HTTPS search navigation, app-private persistence, explicit enable, disable and uninstall. External imports cannot overwrite the built-in `hmxz` ID.
- `MainActivity`: **资源站 → 站点插件 → 导入插件**. Installed plugins appear with status and controls. **搜索** presents enabled plugin selectors. For external plugins M5-01 opens the selected website's real search page, while retaining no result scraping claim.
- First-party `HmxzSiteAdapter`: search URLs, site/thread identification and the existing DOM extraction scripts are now exposed through a `SiteAdapter` contract. The accepted reply/CAPTCHA workflow remains as-is. A site being marked `builtin` means native logic is still packaged in the app in M5-01.
- APK stays a single native RexMee app, not one APK per website. No VPS or external service required.

## Current extension boundary and limitations

| Capability | Built-in Hmxz adapter | External `.rexplugin` |
|---|---|---|
| Open website | Yes | Yes |
| Search page navigation | Yes | Yes (URL template only) |
| Parse search results to RexMee cards | Yes | **Not yet** |
| Inspect thread / extract share | Yes | **Not yet** |
| Reply/CAPTCHA | Existing manual-confirmed flow | **Not yet** |
| Arbitrary JS, DEX, JAR, permissions, native bridges | No | **Not allowed** |

The host is *not yet a fully empty shell*. This is a deliberate incremental boundary. M5-02 should define a declarative read-only DOM extraction runtime and migrate the first site's parsing rules to an independently updateable package. M5-03 should define tightly scoped, user-confirmed side-effect operations for sites that need replies or human CAPTCHA. Until those are implemented and verified, never claim that third-party site plugins can search and parse arbitrary forums.

## External `.rexplugin` v1 package

ZIP archive with **only** a root `manifest.json` (UTF-8). Schema:

```json
{
  "schemaVersion": 1,
  "id": "sample-site",
  "name": "示例资源站",
  "version": "1.0.0",
  "baseUrl": "https://example.org",
  "searchUrlTemplate": "https://example.org/search?q={query}",
  "capabilities": ["OPEN", "SEARCH_NAVIGATION"]
}
```

For a site without a search page, omit `searchUrlTemplate` and use `["OPEN"]`. IDs use lowercase ASCII letters, numbers, hyphen (3–48 chars); versions are `major.minor.patch`. `baseUrl` must be an HTTPS root origin without username/password, custom ports, URL fragment or local IP/localhost. Search URL template must use exactly one `{query}` in a query parameter on the same host. All user keywords are URL-encoded by RexMee. The example domain is documentation only: **no claim that it contains resources or supports the sample endpoint**.

Install only from a file explicitly selected by the user. Imported plugins are **disabled by default**; the user activates them in the plugin list. They receive no direct cookie API, filesystem, native Android API or arbitrary script execution rights. They are local app-private JSON configurations, not independently executable code.

## Verification and acceptance gates

1. Core smoke, M5 plugin ABI/registry/origin policy tests and UI-04/05 M4 regression static checks: run via `bash tests/run-core-smoke.sh`, `python3 tests/check-site-plugin-source.py`, and `python3 tests/check-*.py`.
2. Android Release compile, lint, fixed signing certificate verification: only GitHub Actions after pushing the source ZIP.
3. On-phone test: install the sample `.rexplugin`, confirm disabled state, enable, open/search/disable/uninstall; confirm Hmxz search and one known thread inspection/reply still work; confirm 3–5 configurable navigation tabs, Android light/dark and existing data persist.

**Source/static tests alone are not a Release build or device acceptance.**
