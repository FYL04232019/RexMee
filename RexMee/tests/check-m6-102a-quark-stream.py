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
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert 'applicationId = "com.rexmee.app"' in gradle
for token in ("onMediaInspect", "chooseCloudMediaInspector", "runCloudMediaInspector", "QuarkMediaStreamLink.resolve", "MediaStreamReader.inspectRemote"):
    assert token not in main, token
assert "识别真实媒体参数" not in browser and "onMediaInspect" not in browser
assert "openConnection" not in resolver and "file/download" not in resolver
assert resolver.count("permanently retired") == 2
assert "setDataSource" not in extractor
assert 'publisherSignatureVerified' in store
assert "parseDownloadResponse" not in resolver and "download_url" not in resolver
assert "retiredMediaRoutesFailBeforeAnyNetworkOrExtractorCall" in test
print("PASS M6-123: no Quark stream acquisition or byte reading")
