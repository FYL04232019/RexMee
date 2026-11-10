# Media Intelligence Rules — release candidate

This directory is the **single source** of expanded declarative filename rules.
`rules/filename.json` is not a standalone installable plugin. The release `.rxp`
archive is produced and signed by `tools/build_media_intelligence.py`.

Current release-candidate plugin ID: `org.rexmee.media-rules` (distinct from the
M6-101C test-only `org.rexmee.media-intelligence` and demo plugin IDs).
Capabilities: `media.filename.parse@1` and `media.naming.suggest@1`.
No network, media-byte access, file modifications, or cloud-write permissions.
Both capabilities are based on filename inference, never verified stream data.

A production release requires a **stable** privately managed P-256 publisher key.
Do not check private keys into Git or CI artifacts. Never use a CI ephemeral test
key for a production plugin. The APK signing certificate is separate.

To package using an already provisioned key stored outside this checkout:

    python3 tools/build_media_intelligence.py --key /secure/private/publisher.pem \
      --version 1.0.0 --output /safe/output/MediaIntelligenceRules-1.0.0.rxp

On first install the host shows the public-key fingerprint for explicit approval.
Future updates must use the SAME plugin ID and SAME publisher key, with a higher
version. To preserve test sample installations, we intentionally do not reuse
those test IDs or promise an upgrade path from test-only signatures.

No `.rxp` is committed as a production release yet: this candidate is pending
publisher-key provisioning, verification on device, and owner acceptance.
The user must manually import and enable any approved signed package.
