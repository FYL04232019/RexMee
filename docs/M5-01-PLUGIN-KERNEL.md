# RexMee M5-01 — Site plugin kernel

**Version:** `0.5.0-m5-01`, versionCode 26. Baseline: accepted M4-07 `0.4.12-m4-07`.

- The native Android host now has a typed site plugin ABI, capability policy and registry, with a first-party `HmxzSiteAdapter` wrapping the accepted Hmxz implementation.
- **资源站 → 站点插件 → 导入插件** supports user-selected `.rexplugin` files. A package must contain exactly one root `manifest.json`, limited to 128 KiB compressed and 16 KiB manifest text. JSON v1 declares ID, name, version, HTTPS origin, optionally a same-host search URL template, and `OPEN`/`SEARCH_NAVIGATION` capabilities. External plugin JSON is app-private, disabled by default, and can be enabled, disabled or uninstalled by the user.
- **搜索** can select an enabled plugin; external plugins open their real website search page but do not parse RexMee results in M5-01. Hmxz retains existing search card/detail, reply/CAPTCHA and share extraction flows. No additional search-page background thread reads.
- No third-party JS, WebView native bridge, DEX/JAR, arbitrary code execution, native permissions or cloud transfer access is granted.
- The host is **not yet a fully empty shell**: advanced Hmxz logic is still built into this iteration. Independently updateable DOM extraction and user-confirmed forum actions are future M5 steps, not represented as implemented.
- Source includes `docs/M5-01-PLUGIN-KERNEL.md`, `examples/sample-site.rexplugin` (documentation-only example.org placeholder), JVM plugin unit tests and the retained M4/UI regression guards.
- Kotlin smoke + plugin contract tests PASS, existing UI/source regression checks PASS. This does not establish Android Release build, real-world plugin search functionality or phone acceptance.

Original package `com.rexmee.app`, fixed signing certificate workflow, app icon and existing account/AI data unchanged.
