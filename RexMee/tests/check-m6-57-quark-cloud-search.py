#!/usr/bin/env python3
"""M6-57: honest, read-only, paged Quark whole-drive cloud search and FID location."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
core = root / "app/src/main/java/com/rexmee/app/core"
ui = root / "app/src/main/java/com/rexmee/app/ui"
cloud = (core / "QuarkCloudSearch.kt").read_text()
browser = (core / "QuarkDriveBrowser.kt").read_text()
screen = (ui / "QuarkNativeBrowserPanel.kt").read_text()
main = (ui / "MainActivity.kt").read_text()
build = (root / "app/build.gradle.kts").read_text()
workflow = (root.parent / ".github/workflows/build.yml").read_text()

assert 'file/search?' in cloud and 'q=" + URLEncoder.encode(q, "UTF-8")' in cloud
assert '_page=$page&_size=$PAGE_SIZE&_fetch_total=1' in cloud
assert 'requestMethod = "GET"' in cloud and 'instanceFollowRedirects = false' in cloud
assert 'url.host != HOST' in cloud and 'MAX_RESPONSE = 512 * 1024' in cloud
assert 'cookie.any' in cloud and 'desktop' not in cloud.lower() or 'agent.contains("X11; Linux x86_64")' in cloud
assert 'QuarkDriveBrowser.parsePage(result.json.toString(), page)' in cloud
assert 'file/sort?' in cloud and '_fetch_full_path=1' in cloud
assert 'file?pr=ucpro&fr=pc&fids=' in cloud
assert 'if (id != "0") return null' in cloud
assert 'val parentFid: String? = null' in browser
assert 'val filePath: String? = null' in browser
assert 'item.optString("pdir_fid").takeIf(::validFolderId)' in browser

assert 'ui.input("搜索网盘文件")' in screen
assert 'contentDescription = "搜索整个网盘"' in screen
assert 'searchHandler.postDelayed(next, 400L)' in screen
assert 'cancelPendingSearch()' in screen
assert 'if (activeQuery != null)' in screen
cursor = (core / 'QuarkPagedListing.kt').read_text()
assert 'else QuarkCloudSearch.search(query, page, cookie, ua)' in cursor
assert 'QuarkPagedListing.read(fid, page, cookie, ua, query, reader = readFolder)' in screen
assert 'entries.forEach(::addEntry)' in screen
assert 'QuarkCloudSearch.folderPath(target, cookie, ua)' in screen
assert 'folders.lastOrNull()?.fid != target' in screen
assert 'stack.add(Folder("0", "根目录"))' in screen
assert 'if (activeQuery != null) openSearchResult(entry) else enter(entry)' in screen
assert 'if (activeQuery != null) {' in screen
assert 'actionLabel = "网盘操作"' in main
assert 'requestMethod = "POST"' not in cloud
assert 'requestMethod = "DELETE"' not in cloud
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", build).group(1)) >= 173
assert __import__("re").search(r'versionName = "0\.7\.\d+-m6-[^"]+"', build)
assert 'beforeVariants(selector().withBuildType("debug"))' in build
assert 'REXMEE_CERT_SHA256' in workflow
assert 'python3 tests/check-m6-57-quark-cloud-search.py' in workflow
print("PASS M6-57: cloud search, pagination, verified folder path and release identity")
