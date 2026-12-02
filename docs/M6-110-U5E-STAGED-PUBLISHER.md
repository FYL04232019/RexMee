# RexMee 0.7.56 — M6-110 / U5e Staged publisher updates

Owner confirmed 0.7.55 device acceptance complete. Resume U5 after the scoped Organize correction. Candidate; actual PR CI, signed Release and device acceptance are separate.

The U5d tool signs a single v1 extension but does not prove that a candidate is an update to the currently published official package. U5e adds a publisher-side staging command that takes the reviewed checkout's plugins/catalog-v1.json, the existing extension ID, the unsigned candidate, an externally protected existing key and an empty external staging directory. It resolves the fixed distribution path from the catalog, verifies the exact previously published bytes, checksum inventory, P-256 signature and catalog metadata, then requires the same plugin ID and publisher fingerprint and a strictly higher numeric version. It reuses the existing unsigned validator and signer; the input snapshot cannot change between checking and signing. No repository file or feed is overwritten. A successful public-only report binds old and new hashes, reviewed catalog hash, target path and capability/permission/runtime changes. STAGED_NOT_PUBLISHED is not official publication.

Example (publisher environment only):
```sh
python3 RexMee/tools/stage-extension-update.py --catalog plugins/catalog-v1.json --plugin-id org.rexmee.tmdb --input /staging/unsigned.zip --key /protected/publisher.pem --output-dir /staging/new
```

Use only a reviewed local checkout as the trusted catalog baseline. Recheck its identity and previous package hash before committing actual release material. The existing key custody, approval, catalog parity, sequence increment, signature and public-feed publishing requirements remain mandatory. Do not use APK signing key for extension signing. No production key is provisioned or accessed, no official plugin changed or published in this stage, and no claim of completed U5. Existing lost-key migration and third-party online distribution remain separate work. The scope is deliberately same-key updates, not recovery or new identities.

The existing JVM PublisherSigningU5dTest exercises real signing and staging using temporary keys, the production Android verifier and store, upgrade/rollback, changed baseline/identity, non-increasing version, wrong key, output protection and unchanged catalog/original bytes. All existing tests and signing workflow are preserved. App version 0.7.56 / code 193; no new App UI, cloud write policy, plugin protocol or workflow. Device acceptance: original certificate cover install; existing plugin enable/update/rollback, Quark and metadata behavior unchanged. No user secret operation required.
