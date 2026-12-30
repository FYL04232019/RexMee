#!/usr/bin/env python3
"""M6-100 local mixed Chinese/English filename order, no cloud API changes."""
from pathlib import Path
r=Path(__file__).resolve().parents[1]
ui=(r/"app/src/main/java/com/rexmee/app/ui/LibraryMediaScanPanel.kt").read_text()
sort=(r/"app/src/main/java/com/rexmee/app/core/MediaMixedNameSort.kt").read_text()
native=(r/"app/src/main/java/com/rexmee/app/ui/QuarkNativeBrowserPanel.kt").read_text()
api=(r/"app/src/main/java/com/rexmee/app/core/QuarkDriveBrowser.kt").read_text()
gradle=(r/"app/build.gradle.kts").read_text()
workflow=(r.parent/".github/workflows/build.yml").read_text()
assert "MediaMixedNameSort.sorted(visible)" in ui
assert "MediaMixedNameSort.sorted(it)" in ui
assert "entries.filter { it.path.contains(q, ignoreCase = true) }" in ui
assert "MediaDirectoryRules.parentPath(it.path) == browsingFolder" in ui
assert "fun sorted(items: List<ScannedCloudItem>)" in sort
assert "compareByDescending<ScannedCloudItem> { it.folder }" in sort
assert "Pinyin.toPinyin(char)" in sort
assert ".thenBy { it.path }" in sort and ".thenBy { it.fid }" in sort
assert "entries.forEach(::addEntry)" in native
from zipfile import ZipFile
import json
with ZipFile(r.parent / "plugins/drives/Quark.rxp") as z:
    assert json.loads(z.read("manifest.json"))["folderListing"]["query"]["_sort"] == "file_name:asc"
assert "protocol.requestUrl(folderId, page, pageSize)" in api
assert "io.github.biezhi:TinyPinyin:2.0.3.RELEASE" in gradle
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", gradle).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', gradle)
assert "python3 tests/check-m6-100-mixed-name-sort.py" in workflow
assert "REXMEE_CERT_SHA256" in workflow and "apksigner" in workflow
print("PASS M6-100: stable local Pinyin/English ordering; Quark cloud browsing untouched")
