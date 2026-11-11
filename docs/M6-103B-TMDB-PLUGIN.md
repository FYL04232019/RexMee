# M6-103B — Signed TMDB metadata extension

## Implementation
- The original M6-103A metadata capability host is now backed by the **installed, enabled, publisher-verified** declarative TMDB extension.
- `plugins/metadata/TMDB.rxp` is the signed **v1.1.0** upgrade; its basename is always TMDB.rxp.
- APK contains a signed **v1.0.0** bootstrap extension. On first install only, RexMee installs/enables it before rendering any TMDB-backed screen; it never silently re-enables or reinstalls after user disable or uninstall.
- Six already-working metadata capabilities in Discovery, Library, Media, organizing, translations and scraping resolve against the ACTIVE signed plugin. Disabled/uninstalled providers do not initiate TMDB network calls.
- TMDB token stays in RexMee's existing encrypted store; only the host's existing allowlisted TMDB REST and image implementation issues HTTPS, and the imported .rxp cannot see token, raw responses, or arbitrary URLs.
- In-flight plugin changes invalidate the returning result; imports and upgrades do not bypass signature and same-publisher checks.
- Native extension manager shows TMDB and its lifecycle controls (enable/disable/uninstall/rollback), with the same existing .rxp import flow.

## On-device test
1. Update RexMee without clearing data. Open 插件管理: TMDB v1.0.0 should be installed and enabled.
2. Verify original TMDB discovery/Library/Media/organize/candidate and scrape preview behavior.
3. Disable TMDB: its metadata calls should not proceed. Then enable it and confirm they work again.
4. Download `plugins/metadata/TMDB.rxp` from the repository and import through the existing plugin manager. Confirm v1.1.0 and the same publisher fingerprint.
5. Roll back to 1.0.0 and confirm all metadata entries still work. Do not execute cloud writes just to test the plugin.

## Limits and publisher identity
This is a deliberately **host-delegated** declarative TMDB provider. No executable plugin code or raw HTTP/credential access is enabled. The service code still lives in RexMee's existing host adapters; arbitrary third-party metadata providers are not supported by this single-purpose ABI.
The plugin publisher key is **not** committed to Git. Its encrypted PKCS#8 private key must be preserved offline to sign v1.2.0 or later. The source repository includes only signed packages and the public signing fingerprint. Losing the private key means new versions cannot replace the same ID without breaking the trusted-publisher continuity.
