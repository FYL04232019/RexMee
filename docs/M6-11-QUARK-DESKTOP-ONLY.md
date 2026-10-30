# M6-11 — Quark desktop-only website

- RexMee 0.6.14-m6-11-quark-desktop-only, versionCode 51; same package and permanent signing certificate.
- Quark alone uses Chromium desktop User-Agent **before any network navigation**. It never opens a mobile WebView first or silently falls back to one.
- Block known Quark mobile/H5 hostnames, paths and mobile query flags, plus the observed h5.sm.cn mobile-entry promotion. Block mobile-target subresource and main-frame requests. All unrelated cross-host or non-HTTPS navigation remains restricted.
- When installed WebView Chromium desktop UA is unavailable, refuse to open Quark (fail closed).
- Quark's Android external-browser fallback is disabled because normal Android ACTION_VIEW cannot enforce desktop mode. Other drive sites keep this option.
- Only Quark drive flow is affected; 海绵小站 and Filmy-Hub stay on original mobile WebView defaults and unchanged touch/input behavior.
- No separate background Quark drive WebView exists in this release. The common policy covers Quark requests within its active WebView.
- Cookie persistence, website-owned login and file API limitations remain unchanged. A desktop-looking page is not file-API authorization.
- CI: source regression, drive entry regression, Release build/lint, permanent signing verification. Device verification remains outstanding.
