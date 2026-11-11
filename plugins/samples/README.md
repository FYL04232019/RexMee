# Signed extension sample packages

These are the **original signed bytes** previously published with RexMee
M6-101D / M6-102A. They were copied directly from the original
`dev-latest` release before that release was returned to APK-only packaging.
Their package IDs, publisher fingerprints and versions have not changed.

- `M6-101D-WasmDemo-1.0.0.rxp` — isolated Wasm addition demo
- `M6-101D-WasmDemo-1.1.0.rxp` — same-publisher subtraction upgrade/rollback demo
- `M6-102A-StreamIntelligence-1.0.0.rxp` — selected-file media track header mappings

Verify integrity using `sha256sum -c PUBLISHED-SAMPLE-SHA256SUMS.txt`
from within this folder. Signed demo packages live in `plugins/samples/`;
they are **not** APK Release assets.

Do not regenerate these with a new random signing key and overwrite the same
package ID/version. That would break publisher-bound install/upgrade. The
original demo signing private keys were ephemeral, so future signed upgrades
need a separately approved stable publisher identity and new ID where needed.
