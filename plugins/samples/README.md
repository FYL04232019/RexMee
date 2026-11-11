# RexMee signed sample plugins

Current sample distribution files have **stable names**:

| File | Embedded manifest version | Purpose |
| --- | --- | --- |
| `MediaIntelligence.rxp` | 1.1.0 | Filename parsing and naming suggestions |
| `MediaIntelligenceDemo.rxp` | 1.1.0 | Signed multi-capability management example |
| `StreamIntelligence.rxp` | 1.0.0 | Selected-file real track header comparison |
| `WasmDemo.rxp` | 1.1.0 | Isolated Wasm arithmetic (subtraction) |

Older 1.0.0 samples used by upgrade/rollback tests are in
`RexMee/tests/fixtures/plugins/`, with **the same fixed basename** in a
versioned test directory. They do not appear here as alternate distributable
versions.

**Existing signed archives were renamed/moved without touching their bytes.**
The previously published WasmDemo and StreamIntelligence hashes can be
verified from repository root:

```sh
sha256sum -c RexMee/tests/fixtures/plugins/PUBLISHED-ORIGINAL-SHA256SUMS.txt
```

These are experimental samples. They do not automatically modify media or
cloud files. The original WasmDemo and StreamIntelligence signing private
keys were ephemeral and are not available for future publisher-bound upgrades.
Do not regenerate their files with a new signing key under the same ID.
