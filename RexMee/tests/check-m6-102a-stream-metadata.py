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
assert 'readSampleData' not in reader and 'selectTrack' not in reader
assert 'const val INSPECT = "media.stream.inspect"' in analysis
assert 'streamMappings' in analysis
assert 'suggestedFilename' in analysis
assert 'runStreamCapability' in store and 'publisherSignatureVerified' in store
assert 'extensionStreamPickerRequestCode' not in main
assert 'Intent.ACTION_OPEN_DOCUMENT' in main
assert 'requestMediaStreamInspect' not in main
assert 'hasStream' in panel and 'R.drawable.ms_graphic_eq' in panel
assert 'requestMediaStreamInspect' not in panel
assert 'signedPackageRequiredBeforeEnabledPluginCanInspectTracks' in unit
assert 'StreamIntelligence.rxp' in build
assert 'AccountStore' not in reader and 'CookieManager' not in reader and 'setRequestProperty("Cookie"' not in reader
assert "MediaExtractor()" not in reader
assert "setDataSource" not in reader
assert reader.count("permanently retired") == 2
assert "chooseCloudMediaInspector" not in main and "showStreamReport" not in main
assert "Media stream inspection permanently retired" in store
assert "retiredStreamOnly" in panel
print("PASS M6-123: media readers retired; historical signed mappings remain compatible")
