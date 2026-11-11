#!/usr/bin/env python3
"""M6-102A read-only selected-document stream track inspection source gates."""
from pathlib import Path
r = Path(__file__).resolve().parents[1]
c = r / "app/src/main/java/com/rexmee/app/core/extensions"
u = r / "app/src/main/java/com/rexmee/app/ui"
app = (r / "app/build.gradle.kts").read_text()
reader = (c / "MediaStreamReader.kt").read_text()
analysis = (c / "MediaStreamComparisonEngine.kt").read_text()
store = (r / "app/src/main/java/com/rexmee/app/storage/ExtensionPackageStore.kt").read_text()
panel = (u / "ExtensionPluginManagementPanel.kt").read_text()
main = (u / "MainActivity.kt").read_text()
unit = (r / "app/src/test/java/com/rexmee/app/core/extensions/MediaStreamComparisonM6102ATest.kt").read_text()
build = (r.parent / "tools/build_m6102a_stream_plugin.py").read_text()

assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", app).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', app)
assert 'applicationId = "com.rexmee.app"' in app
assert 'MediaExtractor()' in reader and 'extractor.release()' in reader
assert 'require(uri.scheme == "content")' in reader
assert 'OpenableColumns.DISPLAY_NAME' in reader
assert 'MediaFormat.KEY_WIDTH' in reader and 'MediaFormat.KEY_CHANNEL_COUNT' in reader
assert 'readSampleData' not in reader and 'selectTrack' not in reader
assert 'const val INSPECT = "media.stream.inspect"' in analysis
assert 'streamMappings' in analysis
assert '原始 MIME' in main and '文件名推断' in main
assert 'suggestedFilename' in analysis
assert 'runStreamCapability' in store and 'publisherSignatureVerified' in store
assert 'manifest.permissions.mediaBytes' in store
assert 'extensionStreamPickerRequestCode' not in main
assert 'Intent.ACTION_OPEN_DOCUMENT' in main
assert 'requestMediaStreamInspect' not in main
assert 'hasStream' in panel and 'R.drawable.ms_graphic_eq' in panel
assert 'requestMediaStreamInspect' not in panel
assert 'signedPackageRequiredBeforeEnabledPluginCanInspectTracks' in unit
assert 'StreamIntelligence.rxp' in build
assert 'AccountStore' not in reader and 'CookieManager' not in reader and 'setRequestProperty("Cookie"' not in reader
print("PASS M6-102A: explicit-only selected media, signed mapping, read-only comparison")
