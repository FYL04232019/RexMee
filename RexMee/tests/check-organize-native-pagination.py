"""Native and Organize browsing must share the same page cursor, not a copied scanner."""
from pathlib import Path
root = Path(__file__).resolve().parents[1]
base = root / "app/src/main/java/com/rexmee/app"
read = lambda path: (base / path).read_text(encoding="utf-8")
ui = read("ui/LibraryMediaScanPanel.kt")
native = read("ui/QuarkNativeBrowserPanel.kt")
picker = read("ui/ScopedOrganizeDestinationPicker.kt")
pager = read("core/QuarkOrganizePager.kt")
cursor = read("core/QuarkPagedListing.kt")
scanner = read("core/QuarkDualLibraryScanner.kt")
assert "QuarkPagedListing()" in native and "if (query == null) readFolder(fid, page, cookie, ua) else searchDrive(query, page, cookie, ua)" in native
assert "listing.accept(page, result)" in native
assert "QuarkPagedListing()" in pager and "QuarkPagedListing.read(id, page" in pager
assert "cursor.accept(page, response)" in pager
assert "QuarkOrganizePager(" in ui and "QuarkOrganizePager(area)" in picker
assert "pager().cached(browsingFolder)" in ui
assert "pager().more(browsingFolder)" in ui
assert "pager.more(path)" in picker
assert "all = selectAllAfter" in ui
assert "if (all) while (folder.pages.canLoad)" in pager
assert "nextPage = page + 1" in cursor and "hasMore = response.hasMore" in cursor
assert "browsedPaths" in scanner and "listedPaths = completed" in pager
assert "recursive = false" in pager
assert "fun scanBothAreas() { start(ScanScope.BOTH) }" in ui
main = read("ui/MainActivity.kt")
assert 'RexMeeDialogs.options(this, "接入的网盘"' in main
assert 'if (drives.size < 2)' in main
assert 'selectedIndex = drives.indexOf(current)' in main
assert 'readFolder = currentDrive.readFolder' in main
assert 'reader = readFolder' in ui
assert "QuarkDualLibraryScanner.scanSelected(scope" in ui
assert "browseFirstPage(" not in scanner and "fun browseFolder(" not in scanner
assert "QuarkDriveBrowser.listFolder(" not in ui and "QuarkDriveBrowser.listFolder(" not in picker
for source in (ui, native, picker, pager, cursor):
    assert 'requestMethod = "POST"' not in source
print("PASS: shared native paging, first-page display, on-demand next page, separate full-operation evidence")
