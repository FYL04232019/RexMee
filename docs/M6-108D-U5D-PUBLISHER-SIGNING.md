# RexMee 0.7.54 — M6-108D / U5d Publisher-side signing

Status: implementation candidate; PR regression, signed main APK and Owner device acceptance remain separate gates. Owner reported 0.7.53 device acceptance complete before this stage.

## Scope and workflow

The approved master plan section 7 requires publisher-controlled signing without end-user key management. U5d adds `RexMee/tools/sign-extension-package.py` for the existing signed `rexmee.extension` v1 protocol. It is publisher tooling, not a new App format or an App UI feature.

The publisher prepares an unsigned ZIP containing the manifest and its allowed declarative rules or Wasm module, with the existing publisher's public SPKI SHA-256 in `publisherKeyId`. A publisher-controlled signing environment supplies an existing P-256 PEM private key outside the repository, the independently known expected fingerprint, and a new output file with the fixed PascalCase.rxp name.

```sh
python3 RexMee/tools/sign-extension-package.py --input /path/to/unsigned.zip --key /protected/publisher.pem --expected-publisher <known-public-SPKI-SHA256> --output /staging/PluginName.rxp
```

For an encrypted PEM the publisher injects `REXMEE_PLUGIN_KEY_PASSPHRASE` via its protected secret mechanism, not a command-line password. Python 3.9+ and OpenSSL are required. No key is generated, transmitted, printed or committed by this tool. Do not put any private key in repository files or send it to end users. The temporary test keys are generated only for tests. A protected publisher environment must also control filesystem access and secret lifetime.

The tool rejects conflicting publisher identity, non-P-256 key, already-signed source, unsupported paths/permissions/runtime, duplicates, and oversized input. It hashes exact input bytes, signs exact checksums.json bytes with SHA256withECDSA, independently verifies the signature, and writes a complete new archive without overwriting an existing package (staging filesystem must support hard links). Its JSON report contains only plugin ID, version, public fingerprint and archive SHA-256. A signature is not proof of real-world publisher identity, official catalog inclusion, or runtime permission. Verify the package with the existing host and follow the normal U5a/b/c approval rules.

## Verification

`PublisherSigningU5dTest` invokes the actual publisher tool using temporary independent P-256 keys and the existing CI JVM job; the production inspector reads its outputs. Cases include declarative installation, same-key upgrade, rollback, Wasm package verification, tampered payload, wrong key/fingerprint/curve, pre-signed/invalid entries, forbidden permissions and non-overwrite. The existing historical regressions, JVM/Lint/assemble and original APK signature release remain unchanged. No additional CI workflow/job or production signing secret is introduced.

## Limits / next gates

This is the reusable signing tool prerequisite for a protected official release process, not yet proof of that process running with a real official plugin key. No production plugin bytes, publisher identity, official feed, source/drive package format or runtime logic are changed. The tool intentionally does not create U5b cross-signing proofs or a new trust root. Production key custody/recovery and actual controlled official publishing remain separate U5 work; legacy signing migration and third-party online publication must not be declared done. Do not use the APK signing key as a plugin signing key. End users do not run the tool or supply secrets.

0.7.54 / versionCode 191 advances the project delivery baseline; the App contains no new functional UI in this publisher-tool stage. Device acceptance is coverage install and existing signed extension/legacy plugin behavior retained. Do not infer device PASS from the signing tool tests.
