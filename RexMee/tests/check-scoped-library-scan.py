#!/usr/bin/env python3
"""M6-21 source regression: independently scoped read-only browsing, no stitched Move permit."""
from pathlib import Path

r = Path(__file__).resolve().parents[1]
app = r / "app/src/main/java/com/rexmee/app"
scanner = (app / "core/QuarkDualLibraryScanner.kt").read_text()
panel = (app / "ui/LibraryMediaScanPanel.kt").read_text()
pub = (app / "core/extensions/MediaOrganizerRules.kt").read_text()
ret = (app / "core/QuarkMediaReturner.kt").read_text()
pubui = (app / "ui/LibraryPublishPanel.kt").read_text()
care = (app / "ui/LibraryCarePanel.kt").read_text()
policy = (app / "core/LibraryResourcePolicy.kt").read_text()
retui = (app / "ui/MediaReturnPanel.kt").read_text()
gradle = (r / "app/build.gradle.kts").read_text()
workflow = (r.parent / ".github/workflows/build.yml").read_text()

for needle in [
    "enum class ScanScope { LIBRARY, MEDIA, BOTH }",
    "fun scanSelected(scope: ScanScope",
    "if (scope != ScanScope.MEDIA)",
    "if (scope != ScanScope.LIBRARY)",
    "scope == ScanScope.BOTH",
    "scanSelected(ScanScope.BOTH",
    "jointlyScanned: Boolean",
    'missing("Library", "本次未扫描")',
    'missing("Media", "本次未扫描")',
]:
    assert needle in scanner, needle
for needle in [
    '"扫描 Library"', '"扫描 Media"', '"扫描全部"',
    "QuarkDualLibraryScanner.scanSelected(scope",
    "lastLibraryAt", "lastMediaAt", "SimpleDateFormat",
    "scope == ScanScope.BOTH &&",
    "onScan(snapshot)", "onLibraryFileTap(item)",
]:
    assert needle in panel, needle
assert "snapshot.coversOperation(source, target)" in pub
assert "snapshot.coversOperation(source, target)" in ret
assert "QuarkDualLibraryScanner.scanOperation(file, candidate" in retui
assert "QuarkDualLibraryScanner.scanOperation(file, candidate" in pubui
assert "else mediaOrganizer.readScope(file, candidate" in pubui
assert "QuarkDualLibraryScanner.scanPaths(sourceArea" in pub
assert "QuarkDualLibraryScanner.scanPaths(targetArea, setOf(target.path), emptySet()," in pub
assert "operationScoped: Boolean = false" in scanner
assert "if (!operationScoped" in scanner
assert "movieMatch.selectSource(item)" in pubui
assert "if (!current.library.readable(file) ||" in care
assert "deny(snapshot.library.readable(file)," in policy
assert "val fresh = QuarkDualLibraryScanner.scanPaths(\"Library\"," in policy
assert "deny(fresh.complete && fresh.rootFid == snapshot.library.rootFid" in policy
import re
version_match = re.search(r'versionCode\s*=\s*(\d+)', gradle)
assert version_match and int(version_match.group(1)) >= 84
assert 'versionName = "' in gradle
assert "python3 tests/check-scoped-library-scan.py" in workflow
for source in (scanner, panel):
    assert 'requestMethod = "POST"' not in source
    assert 'requestMethod = "DELETE"' not in source
print("PASS M6-21: scoped scan, browse cache, joint-scan gate, fresh policy checks")
