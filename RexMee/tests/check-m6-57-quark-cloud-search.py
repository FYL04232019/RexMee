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

from zipfile import ZipFile
import json
protocol = (core / "DriveSearchProtocol.kt").read_text()
with ZipFile(root.parent / "plugins/drives/Quark.rxp") as z:
    manifest = json.loads(z.read("manifest.json"))
search = manifest["cloudSearch"]
assert search["endpoint"] == "https://drive-pc.quark.cn/1/clouddrive/file/search"
assert search["infoEndpoint"] == "https://drive-pc.quark.cn/1/clouddrive/file"
assert search["query"] == {"pr":"ucpro","fr":"pc","q":"{query}","_page":"{page}","_size":"{size}",
    "_fetch_total":"1","_sort":"file_name:asc","_is_hl":"1"}
assert search["infoQuery"] == {"pr":"ucpro","fr":"pc","fids":"{folder}"}
assert search["maxQuery"] == 120 and search["maxPage"] == 1000 and search["maxPathDepth"] == 32
assert 'search.searchUrl(query, page, pageSize)' in cloud and 'search.infoUrl(id)' in cloud
assert 'URLEncoder.encode(substitutions[value] ?: value, "UTF-8")' in protocol
assert 'requestMethod = "GET"' in browser and 'instanceFollowRedirects = false' in browser
assert 'url.host == HOST' in browser and 'MAX_RESPONSE_BYTES = 512 * 1024' in browser
assert 'domainCookie.any' in browser and 'web.accepts(desktopUserAgent)' in browser
assert 'metadata.parsePage(requireNotNull(reply.body), page, pageSize)' in cloud
assert 'QuarkDriveBrowser.folderPath(spec, folderId, cookie, agent, current, open)' in cloud
assert 'search.parseInfo(requireNotNull(reply.body), id, metadata)' in cloud
assert 'if (id != "0") return null' in cloud
assert 'spec.cloudSearch ?: return' in cloud and 'current() != spec' in cloud
assert '"/1/clouddrive/file/search"' not in cloud and 'fids=' not in cloud
assert 'DriveSearchProtocol.parse(j.getJSONObject("cloudSearch"))' in (root / "app/src/main/java/com/rexmee/app/storage/DrivePluginStore.kt").read_text()
assert 'val parentFid: String? = null' in browser
assert 'val filePath: String? = null' in browser
assert 'item.optString(field("parent")).takeIf(QuarkDriveBrowser::validFolderId)' in (core / "DriveFolderProtocol.kt").read_text()

assert 'ui.input("搜索网盘文件")' in screen
assert 'contentDescription = "搜索整个网盘"' in screen
assert 'searchHandler.postDelayed(next, 400L)' in screen
assert 'cancelPendingSearch()' in screen
assert 'if (activeQuery != null)' in screen
cursor = (core / 'QuarkPagedListing.kt').read_text()
assert 'QuarkCloudSearch' not in cursor and 'QuarkCloudSearch.search(' not in screen and 'QuarkCloudSearch.folderPath(' not in screen
adapter = main.split('private fun <T> readQuarkPluginSearch(', 1)[1].split('private fun showDriveActions(', 1)[0]
assert 'HostPermission.DRIVE_SEARCH_READ' in adapter and 'providerKey = "drives:quark"' in adapter
assert adapter.index('beginTyped(') < adapter.index('read(pageSize)') < adapter.index('completeTyped(')
assert 'cancelTyped(ticket)' in adapter and 'spec?.searchPageSize' in adapter
assert 'readQuarkPluginSearch(HostCapabilityInput.DriveSearch(query, page))' in main
assert 'readQuarkPluginSearch(HostCapabilityInput.DriveSearchPath(folderId))' in main
assert 'if (query == null) readFolder(fid, page, cookie, ua) else searchDrive(query, page, cookie, ua)' in screen
assert 'entries.forEach(::addEntry)' in screen
assert 'resolveSearchPath(target, cookie, ua)' in screen
assert 'folders.lastOrNull()?.fid != target' in screen
assert 'stack.add(Folder("0", "根目录"))' in screen
assert 'if (activeQuery != null) openSearchResult(entry) else enter(entry)' in screen
assert 'if (activeQuery != null) {' in screen
assert 'actionLabel = "网盘操作"' in main
assert 'requestMethod = "POST"' not in cloud
assert 'requestMethod = "DELETE"' not in cloud
assert int(__import__("re").search(r"versionCode\s*=\s*(\d+)", build).group(1)) >= 173
assert __import__("re").search(r'versionName = "(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-m6-[^"]+"', build)
assert 'beforeVariants(selector().withBuildType("debug"))' in build
assert 'REXMEE_CERT_SHA256' in workflow
assert 'python3 tests/check-m6-57-quark-cloud-search.py' in workflow
print("PASS M6-57: cloud search, pagination, verified folder path and release identity")
