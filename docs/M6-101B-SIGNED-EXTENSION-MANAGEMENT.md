# RexMee M6-101B — Signed declarative extension management

**Version:** 0.7.28-m6-101b-extension-management, versionCode 165, appId com.rexmee.app. Existing fixed release signing remains controlled by GitHub Actions.

## What is implemented

- User-chosen .rxp imports via the existing Android Storage Access Framework in **Plugin Management → 扩展插件**.
- New plugins default to disabled. User sees all declared capabilities, existing/new version, and complete SHA-256 publisher public-key fingerprint before confirmation.
- Signed declarative packages with valid host API are installed into app-private, version-addressed immutable objects. A file-level atomic state switch selects the active version; the previous version is preserved for explicit rollback. Reopening the app loads the committed state; unfinished .pending files are ignored.
- Enable, disable, update (import a higher version signed by the same key), rollback and uninstall are independent of APK upgrades. Uninstall only deletes extension package-local files, not media, account, cloud, source site or legacy drive data.
- Installed enabled manifests can be looked up via ExtensionCapabilityIndex. This stage **does not execute or apply** third-party rules to media. M6-101C provides the actual declarative interpreter and integration.

## Signed package format (v1)

This milestone fixes the signed-package transport to **P-256 ECDSA with SHA-256**, compatible with the Android 26+ Java crypto APIs. This supersedes the provisional Ed25519 filename in the original design candidate until the latter can be supported on all targeted Android versions.

Required ZIP entries:

    manifest.json
    rules/filename.json                 # or other exact manifest.runtime.rulesPath
    checksums.json
    signatures/publisher.spki
    signatures/package.ecdsa

Optional: additional rules/*.json, all listed in checksums.json.

- checksums.json is a UTF-8 JSON object mapping EVERY non-signature, non-checksum ZIP entry name to its lowercase SHA-256 hex digest. No unlisted or unknown payload entries are allowed.
- signatures/publisher.spki is the DER SubjectPublicKeyInfo of the P-256 EC public key.
- manifest.publisherKeyId MUST equal SHA-256 hex of the exact SPKI bytes.
- signatures/package.ecdsa is a DER-encoded ECDSA-with-SHA-256 signature over the EXACT bytes of checksums.json.
- The host checks manifest/capabilities/path/size, all digest values, P-256 public key, derived publisher fingerprint and signed checksums BEFORE preview can be installed.
- First use of a signing key is trust-on-first-use with explicit user confirmation displaying the complete fingerprint. A cryptographically correct signature alone does NOT establish a real-world publisher identity. Upgrades must have the same plugin ID and same original public-key fingerprint, a strictly higher version, and a compatible Host API. Silent identity or privilege changes are not allowed.
- The old site .rxp/.rexplugin and drive .rxp are still handled by their existing stores and retain their current state. The new parser never implicitly converts old packages.

For backwards-compatible M6-101A inspection fixtures, an unsigned package may still be *inspected* to show its manifest, but the M6-101B install store will reject it. The static manifest examples in docs/protocols/extensions/v1/examples are illustrative; they do not contain a signature and are NOT installable.

**Security:** declarative only. No DEX/JAR/SO/Wasm execution, network access, cloud writes, Android/host file access, or automatic rule subscription in this milestone. Legacy RexMee media operations remain independent and unchanged.

## User flow

1. Open plugin management and find the new **扩展插件** section below **来源插件**.
2. Tap **导入 .rxp**, select a signed extension. Inspect its publisher key fingerprint, version and declared capabilities.
3. Confirm installation; it starts disabled. Tap 启用 to register its declared capabilities. UI correctly says "仅注册能力，尚未开放执行".
4. Import an updated package with the same ID/signer and higher version. "回退上一版" becomes available.
5. Rollback switches back to the verified previous version; disable or uninstall affects only that extension.

## Verification requirements

- Gradle :app:testReleaseUnitTest, :app:lintRelease and :app:assembleRelease.
- Signed P-256 fixture and tampered-checksum tests; no implicit publisher trust; same-ID key rotation rejected; old version rejected; old and new versions coexist for rollback.
- Power loss simulation: uncommitted state.pending cannot replace active state; active state survives a new Store instance.
- M6-101A regression + M6-95 cloud business-policy regression + all preexisting main branch CI tests.
- GitHub main release uses fixed signing cert and original app identity, produces an actual signed release APK; no debug artifacts.

## Explicitly not yet implemented

- Plugin rules actively parsing filenames / metadata.
- Real media stream inspection or arbitrary code plugins.
- Automatic remote subscriptions and background updates.
- M6-101B unit/CI success does not imply on-device acceptance; a phone test of import, upgrade, rollback, process restart and app update still needs to be recorded.

## Signed demo archives for user acceptance

Two **test-only** ZIP archives, signed by one temporary P-256 key, are bundled in the repository:
- plugins/samples/MediaIntelligenceDemo-1.0.0.rxp — filename parsing capability only.
- plugins/samples/MediaIntelligenceDemo-1.1.0.rxp — adds naming suggestion capability.

Publisher public-key SHA-256 fingerprint:
    4a4014b29de28548256d2c7310fb2a52f9524168b8e6e62accff44ea141a59b1

This is a demonstrator, not an endorsement of any external vendor, and it **does not parse filenames yet**. The private test-signing key was never checked into the repo. For phone acceptance, install v1.0.0, enable it, upgrade to v1.1.0, roll back to v1.0.0, disable and uninstall. On every step verify the original sources, drive plugin, and media operation paths still work normally.
