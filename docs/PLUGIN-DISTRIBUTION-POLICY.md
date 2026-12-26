# RexMee Plugin Distribution Policy

## Canonical directory layout

The repository distributes one **current** `.rxp` file per plugin, with a
stable **plugin-name-only** filename (PascalCase or an established acronym).
File names MUST NOT contain project milestone IDs, version numbers, date
stamps, "latest", or protocol labels. Examples:

```text
plugins/
├── sites/
│   ├── FilmyHub.rxp
│   └── HMXZ.rxp
├── drives/
│   └── Quark.rxp
└── metadata/
    ├── MediaCleanup.rxp
    ├── MediaIntelligence.rxp
    ├── MediaOrganizer.rxp
    ├── OrganizeConflictCheck.rxp
    └── TMDB.rxp
```

- `sites/`: website/source plugins, including FilmyHub and HMXZ.
- `drives/`: cloud-drive plugins (Quark).
- `metadata/`: official filename and movie metadata plugins, including Media Intelligence and TMDB.
- The two retired demo packages have no production download or catalog entry.
- Previous signed versions needed by regression tests belong under
  `RexMee/tests/fixtures/plugins/<PluginName>/<manifest-version>/<PluginName>.rxp`,
  never alongside a current distribution file in `plugins/`.
- Only one file for a plugin can be current in each distribution category.
  Upgrade history is stored in Git and the manifest `version`, never by
  renaming the distributed file.

## Stable package identity

The `.rxp` suffix is RexMee's application-defined plugin extension.
`manifest.json` determines **plugin ID, version, capabilities, and publisher
identity**; the filename is only the distribution display name.

Rename or relocate the repository path without altering the ZIP payload.
For signed extensions, publisher fingerprint stays bound to the plugin ID
across updates; a new signing key cannot silently replace it. A change to
the file name does not install, migrate, update, or grant permissions to an
already installed plugin. Manual approval remains required.

Legacy site `.rexplugin` packages stay import-compatible. The `.rxp`
suffix does not by itself assert that an archive is executable: current
formats include signed declarative extensions and the limited isolated Wasm
ABI. Existing source/drive business flows and in-app storage remain separate.

## Release boundary

The `dev-latest` release distributes **only** the signed RexMee APK, its
SHA-256 file and its signing identity report (plus GitHub-generated source
archives). Plugin packages are distributed from `plugins/`, not attached
to Releases. Sample archive byte hashes are pinned in
`RexMee/tests/fixtures/plugins/PUBLISHED-ORIGINAL-SHA256SUMS.txt` and checked
in Release CI.

Sample WasmDemo and StreamIntelligence publisher keys were generated only
for their originally shipped packages; the signing private keys were not
retained. Keep their existing signed bytes unchanged. Regenerating archives
with an unrelated key under the same ID/version is not a valid update.

Official Quark drive packages retain the existing catalog-authenticated
identity, archive SHA-256 and capabilities. From Quark 1.9.0 (manifest schema 9),
the archive includes the versioned folder-listing protocol; RexMee 0.7.160 or
later is needed to interpret it. The App must be updated before installing
that plugin update. Old manifests remain identifiable for upgrade and
management, not as a fallback folder-listing implementation.

Quark 1.10.0 (schema 10) additionally includes the versioned cloud-search and
metadata ancestor-lookup protocol. RexMee 0.7.161 or later is required for that
plugin. Version 1.9.0 can still list folders but cannot perform whole-drive
search in 0.7.161; the host must not fall back to its former search request.

Quark 1.11.0 (schema 11) adds the share-transfer and shared asynchronous task
protocol; required by RexMee 0.7.162 and later for those operations. Prior
folder/search descriptors remain compatible, but no former transfer or task
request is used. Update the App first, then the official drive plugin.

Quark 1.12.0 (schema 12) adds the file/folder mutations descriptor for create,
move, rename and trash (including sidecar replacement delete/rename). RexMee
0.7.163 requires this compatible verified descriptor for those mutations; older
packages retain their prior browse/search/transfer abilities but cannot use
the former built-in mutation requests. Update App then Quark.

Quark 1.13.0 (schema 13) adds the upload v1 recipe for new artwork and NFO
bytes. Update RexMee to 0.7.164 before installing it. The unchanged sidecar
capability alone cannot authorize an upload. Version 1.12.0 retains its other
protocols and identity. Only the Quark archive changes in feed sequence 33.

Quark 1.14.0 (schema 14, feed sequence 34) adds webSession v1 under
the existing capabilities. Install RexMee 0.7.166 first. Prior archives
remain identifiable for management and upgrade. All requests that need
the desktop session require the new descriptor, including previously
installed upload and metadata protocols. The official signed catalog
authenticates the Quark archive hash. Its publisherFingerprint remains
null. No permissions, account data or site cookies are migrated.
