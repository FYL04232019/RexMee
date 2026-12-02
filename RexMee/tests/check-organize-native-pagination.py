from pathlib import Path

ui = Path("app/src/main/java/com/rexmee/app/ui/LibraryMediaScanPanel.kt").read_text()
scanner = Path("app/src/main/java/com/rexmee/app/core/QuarkDualLibraryScanner.kt").read_text()
native = Path("app/src/main/java/com/rexmee/app/ui/QuarkNativeBrowserPanel.kt").read_text()

assert "QuarkDriveBrowser.listFolder(fid, page, cookie, ua)" in ui
assert "cloudMore = response.hasMore" in ui
assert "cloudPage = page + 1" in ui
assert "browseFirstPage(" in ui
assert "fun browseFirstPage(" in scanner
assert "reader(fid, 1, cookie, ua)" in scanner
assert "if (response.hasMore) emptySet() else setOf(path)" in scanner
assert "if (shown < count) more(activeArea)" in ui
assert "nextPage = page + 1" in native and "hasMore = result.hasMore" in native
assert "fun scanBothAreas() { start(ScanScope.BOTH) }" in ui
assert "QuarkDualLibraryScanner.scanSelected(scope" in ui
print("PASS: Organize folder paging matches native Quark single-page GET and hasMore contract")
