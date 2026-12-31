#!/usr/bin/env python3
"""U4d source gate: dedicated PUBLIC raw feed, signer, least-scope publisher, no private Pages."""
from pathlib import Path
from hashlib import sha256
import runpy
root = Path(__file__).resolve().parents[2]
core = (root / "RexMee/app/src/main/java/com/rexmee/app/core/plugins/TrustedOnlinePluginFeed.kt").read_text()
transport = (root / "RexMee/app/src/main/java/com/rexmee/app/core/plugins/GithubCatalogContentsTransport.kt").read_text()
tests = (root / "RexMee/app/src/test/java/com/rexmee/app/core/plugins/TrustedOnlinePluginFeedU4cTest.kt").read_text()
flow = (root / ".github/workflows/m6-107d-u4d-publish-public-feed.yml").read_text()
main = (root / ".github/workflows/build.yml").read_text()
gradle = (root / "RexMee/app/build.gradle.kts").read_text()
origin = "https://api.github.com/repos/FYL04232019/RexMee-Plugin-Feed/contents/"
assert '"FYL04232019/RexMee-Plugin-Feed", "main", allowFeed = true' in core
assert 'https://api.github.com/repos/$repository/contents/' in transport
assert 'url == this.url(path)' in transport
assert 'connection.instanceFollowRedirects = false' in transport
assert 'raw.githubusercontent.com' not in core + transport
assert 'SIGNER_CERT_SHA256' in core
assert 'Signature.getInstance(signatureAlgorithm(apkSignerKey))' in core
assert 'require(digest == knownDigest)' in core
assert 'require(sequence >= minimumSequence)' in core
assert 'VerifiedOnlineCatalogInstaller' in core and 'verifyAndPreview' in core
assert 'https://fyl04232019.github.io/RexMee/' not in core
assert origin in tests
for forbidden in ('actions/deploy-pages@', 'actions/upload-pages-artifact@',
                  'pages: write', 'id-token: write'):
    assert forbidden not in flow, forbidden
for required in (
    'FYL04232019/RexMee-Plugin-Feed',
    'https://raw.githubusercontent.com/FYL04232019/RexMee-Plugin-Feed/main',
    'REXMEE_FEED_PUBLISH_TOKEN',
    'REXMEE_KEYSTORE_BASE64',
    'RexMeePluginFeedSigner',
    'python3 RexMee/tests/build-u4a-catalog.py --verify',
    'python3 RexMee/tests/build-u4c-online-feed.py',
    'PUBLISHED-ORIGINAL-SHA256SUMS.txt',
    'validate-public-files',
    'publish-dedicated-public-repository',
    "github.event_name != 'pull_request' && github.ref == 'refs/heads/main'",
    'clone --depth 1', 'git -C "$checkout" -c credential.helper= push origin main',
    'checkout/feed/catalog-v1.json', 'sequence rollback',
    'sequence increment', 'cmp -s "$fetched" "$root/$item"',
    'and .private == false and .default_branch == "main"',
):
    assert required in flow, required
# A joint release must wait before accessing the publication credentials.
publication = flow.split("\n  publish-dedicated-public-repository:\n", 1)[1]
gate, signer = publication.split("      - name: Verify managed TMDB publisher credential", 1)
for required in ("github.event_name == 'push'", 'github.event.before', 'releases/tags/$tag',
                 '.draft == false and .prerelease == false', '.name == $apk', '.state == "uploaded"',
                 'git/ref/tags/$tag', '/commits/main', 'Catalog not published.', 'exit 1'):
    assert required in gate, required
assert 'secrets.' not in gate and 'REXMEE_PLUGIN_PUBLISHER_KEY_BASE64' in signer
mint = flow.split("      - name: Mint a token restricted to the public plugin repository\n", 1)[1].split("      - name:", 1)[0]
assert "if: vars.REXMEE_FEED_PUBLISH_APP_CLIENT_ID != ''" in mint
assert "uses: actions/create-github-app-token@f418cff399f7aef4c2f0ad47e25ca7a6abbdd6fc" in mint
assert "repositories: RexMee-Plugin-Feed" in mint and "owner: FYL04232019" in mint
assert "permission-contents: write" in mint
assert flow.count("steps.feed-app.outputs.token || (vars.REXMEE_FEED_PUBLISH_APP_CLIENT_ID == '' && secrets.REXMEE_FEED_PUBLISH_TOKEN)") == 2
assert flow.count("secrets.REXMEE_FEED_PUBLISH_APP_PRIVATE_KEY") == 1
assert '/installation/repositories?per_page=2' in flow and '.total_count == 1' in flow
# U4d is a historical regression: later milestone versions must not be blocked.
version_code = int(next(line.split("=", 1)[1].strip() for line in gradle.splitlines()
    if line.strip().startswith("versionCode =")))
version_name = next(line.split('"', 2)[1] for line in gradle.splitlines()
    if line.strip().startswith("versionName ="))
# UI-only 0.8.9 must embed the same trusted catalogue as the previous release.
# build_bytes also checks the size and digest of every archive against that index.
if version_code == 342:
    payload, catalog = runpy.run_path(str(root / "RexMee/tests/build-u4c-online-feed.py"))["build_bytes"]()
    assert len(catalog["entries"]) == 8
    assert sha256(payload).hexdigest() == "c0964764b00df358a87e9e159dd26dd925d71f42f498c2b8cdc12d3adca2efb9"
    assert (root / "RexMee/app/src/main/assets/plugin_catalog/catalog-v1.json").read_bytes() == (
        root / "plugins/catalog-v1.json").read_bytes()
assert version_code >= 187
assert tuple(map(int, version_name.split("-", 1)[0].split("."))) >= (0, 7, 50)
assert 'python3 tests/check-m6-107c-u4c-online-feed.py' in main
assert 'python3 tests/check-m6-107d-u4d-public-feed.py' in main
assert 'REXMEE_CERT_SHA256' in main and 'apksigner' in main
assert 'Enforce APK-only Release inventory' in main
print("PASS U4d: distinct public API origin, fixed signer, explicit scoped publisher, private APK-only Release")
