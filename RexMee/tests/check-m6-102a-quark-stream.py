#!/usr/bin/env python3
"""M6-102A Quark selected-file online track inspection; no cloud write path changes."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
app = root / "app/src/main/java/com/rexmee/app"
main = (app / "ui/MainActivity.kt").read_text()
browser = (app / "ui/QuarkNativeBrowserPanel.kt").read_text()
resolver = (app / "core/QuarkMediaStreamLink.kt").read_text()
extractor = (app / "core/extensions/MediaStreamReader.kt").read_text()
store = (app / "storage/ExtensionPackageStore.kt").read_text()
gradle = (root / "app/build.gradle.kts").read_text()
test = (root / "app/src/test/java/com/rexmee/app/core/QuarkMediaStreamLinkTest.kt").read_text()
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
assert 'onMediaInspect = { entry -> chooseCloudMediaInspector(entry) }' in main
assert 'QuarkDriveEntry' in main and 'runCloudMediaInspector' in main
assert '选择媒体分析插件' in main
assert 'QuarkMediaStreamLink.resolve(entry.fid, cookie, userAgent)' in main
assert 'QuarkMediaStreamLink.verifyRange(url, userAgent)' in main
assert 'MediaStreamReader.inspectRemote(url, entry.name, userAgent)' in main
assert 'extensionPackageStore.runStreamCapability(pluginId, facts)' in main
assert "it.packageHash == ticket.packageEvidence" in main and "capabilityDispatcher.complete(ticket, report)" in main
assert '识别真实媒体参数' in browser and 'onMediaInspect(entry)' in browser
assert 'onMediaInspect: (QuarkDriveEntry) -> Unit' in browser
assert 'requestMethod = "POST"' in resolver and 'file/download' in resolver
assert 'setRequestProperty("Cookie", domainCookie)' in resolver
assert 'if (status != 206)' in resolver and 'setRequestProperty("Range"' in resolver
assert 'signedUrl(result.getString("download_url"))' in resolver
assert '"https"' in resolver and 'endsWith(".quark.cn")' in resolver
assert 'extractor.setDataSource(url.toExternalForm()' in extractor
assert 'fun inspect(context: Context, uri: Uri)' in extractor
assert 'publisherSignatureVerified' in store
assert 'QuarkResponseMustBeExactlyOneMatchingFile' in test
print("PASS Quark selected remote stream host read + signed extension summary and source isolation")
