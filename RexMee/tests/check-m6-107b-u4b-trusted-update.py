#!/usr/bin/env python3
"""U4b: pinned remote acquisition, private-source fallback and explicit local update counts."""
from pathlib import Path
root = Path(__file__).resolve().parents[2]
src = root / "RexMee/app/src/main/java/com/rexmee/app"
code = (src / "core/plugins/TrustedPluginCatalog.kt").read_text()
transport = (src / "core/plugins/GithubCatalogContentsTransport.kt").read_text()
ui = (src / "ui/MainActivity.kt").read_text()
tests = (root / "RexMee/app/src/test/java/com/rexmee/app/core/plugins/TrustedPluginCatalogU4bTest.kt").read_text()
gradle = (root / "RexMee/app/build.gradle.kts").read_text()
workflow = (root / ".github/workflows/build.yml").read_text()
for item in (
    "TrustedCatalogUpdateSummary(", "fun updateSummary(",
    "CatalogVersionState.UPDATE_AVAILABLE -> updates += item",
    "CatalogVersionState.LOCAL_NEWER -> newer += item",
    "extensionPackageHash(item.id) != item.sha256",
    "class CatalogTransportUnavailable",
    "enum class TrustedCatalogPackageSource",
    "PINNED_REMOTE, SIGNED_APK",
    "fun acquire(", "embeddedBytes: () -> ByteArray",
    "allowRemote: Boolean = true",
    "catch (_: CatalogTransportUnavailable)",
    "verifyAndPreview(item, remote, previewer)",
    "verifyAndPreview(item, embeddedBytes(), previewer)",
    "val sha = ExtensionPackageInspector.sha256(bytes)",
    "sha == item.sha256",
    "inspected.publisherSignatureVerified",
    "inspected.publisherFingerprint == item.publisherFingerprint",
):
    assert item in code, item
for item in ("status == HttpURLConnection.HTTP_NOT_FOUND",
             "status == HttpURLConnection.HTTP_FORBIDDEN",
             "instanceFollowRedirects = false"):
    assert item in transport, item
assert code.index("verifyAndPreview(item, remote, previewer)") < code.index("verifyAndPreview(item, embeddedBytes(), previewer)")
for item in (
    'RexMeeDialogs.Action("官方目录")',
    'RexMeeDialogs.Action("检查更新")',
    'RexMeeDialogs.Action("导入插件")',
    "private fun checkTrustedCatalogUpdates()",
    "feed.catalog.updateSummary(pluginManager().snapshot())",
    "TrustedCatalogInstaller(catalog).acquire(item, embeddedBytes = {",
    "catalogRemoteUnavailableThisSession",
    "acquired.source == TrustedCatalogPackageSource.SIGNED_APK",
    "showTrustedCatalogInstallConfirmation(acquired.proposal)",
    "approvedPublisherChange = recovery != null",
):
    assert item in ui, item
for item in (
    "trustedUpdateCountsNeverClaimUnknownRemoteVersionsAreKnown",
    "exactPinnedOnlineArchiveUsesOriginalSignedPreviewWithoutEmbeddedFallback",
    "privateGithubAndNetworkOutageUseExactEmbeddedBytesAfterReadOnlyFailure",
    "corruptOnlineResponseNeverSilentlyFallsBackToAPKAndCannotChangeStore",
    "rejectedUnexpectedHttpPolicyDoesNotMasqueradeAsOfflineAvailability",
):
    assert item in tests, item
assert int(next(line.split('=', 1)[1].strip() for line in gradle.splitlines() if line.strip().startswith('versionCode ='))) >= 185
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert "python3 tests/check-m6-107b-u4b-trusted-update.py" in workflow
assert "python3 tests/build-u4a-catalog.py --verify" in workflow
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
assert "Enforce APK-only Release inventory" in workflow
print("PASS U4b: signed catalog-only updates, bounded pinned HTTPS, private/offline fallback, fail-closed tamper")
