#!/usr/bin/env python3
"""U4c source gate: detached signed feed, original signer, public-only site and safe offline fallback."""
from pathlib import Path
import json
root = Path(__file__).resolve().parents[2]
app = root / "RexMee/app/src/main/java/com/rexmee/app"
core = (app / "core/plugins/TrustedOnlinePluginFeed.kt").read_text()
transport = (app / "core/plugins/GithubCatalogContentsTransport.kt").read_text()
cert = (app / "core/plugins/InstalledOnlineCatalogTrust.kt").read_text()
ui = (app / "ui/MainActivity.kt").read_text()
tests = (root / "RexMee/app/src/test/java/com/rexmee/app/core/plugins/TrustedOnlinePluginFeedU4cTest.kt").read_text()
sign = (root / "RexMee/tools/RexMeePluginFeedSigner.java").read_text()
build = (root / "RexMee/app/build.gradle.kts").read_text()
workflow = (root / ".github/workflows/build.yml").read_text()
pages = (root / ".github/workflows/m6-107d-u4d-publish-public-feed.yml").read_text()
channel = (root / "plugins/feed-channel.json").read_text()
for term in (
    '"FYL04232019/RexMee-Plugin-Feed", "main", allowFeed = true',
    'const val CHANNEL = "rexmee-plugin-feed-v1"',
    'const val SIGNER_CERT_SHA256 =',
    'fun signatureAlgorithm(key: PublicKey)',
    '"SHA256withRSA"', '"SHA256withECDSA"',
    'Signature.getInstance(signatureAlgorithm(apkSignerKey))',
    'TrustedPluginCatalog.parse(catalogBytes)',
    'require(sequence >= minimumSequence)',
    'require(digest == knownDigest)',
    'fun fetchAndVerify(',
    'class VerifiedOnlineCatalogInstaller(',
    'TrustedCatalogInstaller(feed.catalog).verifyAndPreview(item, bytes, previewer)',
):
    assert term in core, term
for term in (
    'https://api.github.com/repos/$repository/contents/',
    'url == this.url(path)', 'private val packagePath = Regex(',
    'connection.instanceFollowRedirects = false',
    'connection.setRequestProperty("Accept", RAW_MEDIA_TYPE)',
    'RAW_MEDIA_TYPE = "application/vnd.github.raw+json"',
    'out.size() + count <= maxBytes',
):
    assert term in transport, term
assert 'raw.githubusercontent.com' not in core + transport
for term in (
    'getPackageInfo(', 'PackageManager.GET_SIGNING_CERTIFICATES',
    'signers.single().toByteArray()', 'digest == TrustedOnlinePluginFeed.SIGNER_CERT_SHA256',
    'class VerifiedOnlineCatalogCache', '.putLong("sequence", verified.sequence)',
    '.putString("digest", verified.digest)', '.commit()',
    'TrustedOnlinePluginFeed.verify(raw, sig, key(),',
    'TrustedOnlinePluginFeed.fetchAndVerify(',
):
    assert term in cert, term
for term in (
    'private fun openTrustedPluginCatalog()',
    'private fun checkTrustedCatalogUpdates()',
    'VerifiedOnlineCatalogCache(this).refresh()',
    'private var verifiedOnlineCatalog: VerifiedOnlinePluginFeed? = null',
    'verifiedOnlineCatalog?.catalog ?: readTrustedPluginCatalog()',
    'private fun downloadTrustedCatalogItem(',
    'VerifiedOnlineCatalogInstaller(online)',
    'signedOnlineInstaller.downloadAndPreview(item, previewer)',
    'val pinned = embeddedIndex.find(item.family, item.id)',
    'if (pinned != item) throw failure',
    'TrustedCatalogInstaller(embeddedIndex).verifyAndPreview(',
    'showTrustedCatalogInstallConfirmation(acquired.proposal)',
    'approvedPublisherChange = recovery != null',
):
    assert term in ui, term
for term in (
    'genuineEcAndRsaSignaturesValidateOverTheExactFeedBytes',
    'signatureForgeryAndModifiedIndexAndWrongSignerFailClosed',
    'replayOfOlderSequenceAndChangedSameSequenceCannotBeAccepted',
    'signedOnlineFeedCanDiscoverPluginVersionBeyondBundledApk',
    'signedFeedStillRequiresTheRealPackagePublisherAndDigest',
    'onlineTransportRejectsUntrustedOriginsAndTraversalBeforeNetworking',
):
    assert term in tests, term
for term in (
    'PKCS12','"rexmee-release"', 'SHA256withRSA', 'SHA256withECDSA',
    'certificate.getPublicKey()', 'signature.sign()', 'Files.writeString',
    'Feed signer differs from fixed APK signer',
):
    assert term in sign, term
for term in (
    'REXMEE_FEED_PUBLISH_TOKEN', 'raw.githubusercontent.com',
    'REXMEE_KEYSTORE_BASE64', 'RexMeePluginFeedSigner',
    'python3 RexMee/tests/build-u4c-online-feed.py',
    'push origin main', 'clone --depth 1',
):
    assert term in pages, term
sequence = json.loads(channel)["sequence"]
assert type(sequence) is int and 1 <= sequence <= 2147483647
assert int(next(line.split('=', 1)[1].strip() for line in build.splitlines() if line.strip().startswith('versionCode ='))) >= 186
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', build)
assert "python3 tests/check-m6-107c-u4c-online-feed.py" in workflow
assert "python3 tests/check-m6-107a-u4a-catalog.py" in workflow
assert "python3 tests/check-m6-107b-u4b-trusted-update.py" in workflow
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
assert "Enforce APK-only Release inventory" in workflow
print("PASS U4c: detached signer, strict dedicated-public-feed, sequence rollback, original plugin installer and APK-only")
